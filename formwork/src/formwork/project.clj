(ns formwork.project
  "Per-project state for command-line use: where formwork keeps its analysis cache, the
   snapshot of Clojure files it uses to see what a command changed, and the REPL daemon.

   Nothing is written into the project itself: state lives under
   $XDG_CACHE_HOME/formwork/<hash of the project path> (default ~/.cache/formwork/…)."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [formwork.check :as check]
            [formwork.lint :as lint]
            [formwork.repl :as repl]))

(defn root
  "The project root for `dir`: the nearest ancestor holding a project file, else `dir`."
  [dir]
  (let [start (fs/canonicalize (or dir "."))]
    (or (some (fn [d] (when (some #(fs/exists? (fs/path d %)) ["deps.edn" "project.clj" "bb.edn" "shadow-cljs.edn"]) (str d)))
              (take-while some? (iterate fs/parent start)))
        (str start))))

(defn- sha1 [s]
  (let [d (.digest (java.security.MessageDigest/getInstance "SHA-1") (.getBytes (str s) "UTF-8"))]
    (apply str (map #(format "%02x" %) d))))

(defn resolve-path
  "Absolute path of `path` given relative to the project root (absolute paths stay)."
  [project-root path]
  (let [p (str path)]
    (str (fs/normalize (if (fs/absolute? p) (fs/path p) (fs/path project-root p))))))

(defn state-dir [project-root]
  (let [base (or (System/getenv "FORMWORK_STATE_DIR")
                 (str (or (System/getenv "XDG_CACHE_HOME") (str (System/getProperty "user.home") "/.cache")) "/formwork"))
        dir (fs/path base (str (fs/file-name project-root) "-" (subs (sha1 project-root) 0 12)))]
    (fs/create-dirs dir)
    (str dir)))

(defn kondo-project [project-root]
  {:root project-root :cache-dir (str (fs/path (state-dir project-root) "kondo"))})

;; ------------------------------------------------------------------ snapshot

(def ^:private skip-dirs #{".git" ".cpcache" ".clj-kondo" "target" "node_modules" ".lsp" ".shadow-cljs" ".formwork"})

(defn clojure-files [project-root]
  (let [r (fs/path project-root)]
    (->> (fs/glob r "**" {:hidden true})
         (filter #(and (fs/regular-file? %) (check/clojure-file? %)))
         (map #(str (fs/relativize r %)))
         (remove (fn [rel] (some skip-dirs (str/split rel #"/"))))
         (filter #(< (fs/size (fs/path r %)) 400000)))))

(defn- stamp [project-root rel]
  (let [f (fs/path project-root rel)]
    [(fs/file-time->millis (fs/last-modified-time f)) (fs/size f)]))

(defn- snapshot-file [project-root] (str (fs/path (state-dir project-root) "snapshot.edn")))

(defn read-snapshot [project-root]
  (let [f (snapshot-file project-root)]
    (when (fs/exists? f) (try (edn/read-string (slurp f)) (catch Exception _ nil)))))

(defn- write-snapshot! [project-root snap]
  (spit (snapshot-file project-root) (binding [*print-length* nil *print-level* nil] (pr-str snap))))

;; ------------------------------------------------------------------ verification state

(defn test-stamps
  "Stamps of everything a test result depends on: the Clojure files and deps.edn."
  [project-root]
  (into {} (for [rel (cons "deps.edn" (clojure-files project-root))
                 :when (fs/exists? (fs/path project-root rel))]
             [rel (stamp project-root rel)])))

(defn- verify-file [project-root] (str (fs/path (state-dir project-root) "verify.edn")))

(defn read-verify-state
  "What the agent knows about the tests: {:tested stamps :names :keys :shown :disabled}
   (see formwork.verify), or nil before the first snapshot or test run."
  [project-root]
  (let [f (verify-file project-root)]
    (when (fs/exists? f) (try (edn/read-string (slurp f)) (catch Exception _ nil)))))

(defn write-verify-state! [project-root state]
  (spit (verify-file project-root) (binding [*print-length* nil *print-level* nil] (pr-str state))))

(defn snapshot!
  "Records the current text of every Clojure file and primes the analysis cache (project
   sources; with `deps?` also the dependencies on the classpath, which takes longer)."
  [project-root & [{:keys [classpath]}]]
  (let [project (kondo-project project-root)
        snap (into {} (for [rel (clojure-files project-root)]
                        [rel {:stamp (stamp project-root rel) :text (slurp (str (fs/path project-root rel)))}]))]
    (fs/create-dirs (:cache-dir project))
    (when classpath (lint/prime! project {:classpath classpath :source-paths []}))
    (lint/prime! project)
    (write-snapshot! project-root snap)
    ;; a session starts here: nothing has changed yet, so there is nothing to verify
    (write-verify-state! project-root {:tested (test-stamps project-root)})
    (count snap)))

(defn changes!
  "Clojure files created or modified since the snapshot: [{:path rel :old text|nil :new text}].
   Updates the snapshot. Without a snapshot, creates one and returns nil."
  [project-root]
  (if-let [old (read-snapshot project-root)]
    (let [files (clojure-files project-root)
          changed (doall
                   (for [rel files
                         :let [st (stamp project-root rel) prev (get old rel)]
                         :when (not= st (:stamp prev))
                         :let [text (slurp (str (fs/path project-root rel)))]
                         :when (not= text (:text prev))]
                     {:path rel :old (:text prev) :new text :stamp st}))]
      (write-snapshot! project-root
                       (into (select-keys old files)
                             (map (fn [{:keys [path new stamp]}] [path {:stamp stamp :text new}]) changed)))
      changed)
    (do (snapshot! project-root) nil)))

(defn remember!
  "Updates the snapshot entry of one file after formwork itself checked (or rewrote) it."
  [project-root rel]
  (let [snap (or (read-snapshot project-root) {})
        f (fs/path project-root rel)]
    (write-snapshot! project-root
                     (if (fs/exists? f)
                       (assoc snap rel {:stamp (stamp project-root rel) :text (slurp (str f))})
                       (dissoc snap rel)))))

(defn check-file!
  "Checks Clojure file `rel` after a change: repairs it in place when that is safe, refreshes
   the analysis cache and returns the formwork.check/change result. The baseline for 'new'
   diagnostics is `before` when given, else the snapshot text."
  [project-root rel & [{:keys [before repair? lint?] :or {repair? true lint? true}}]]
  (let [f (fs/path project-root rel)
        new-text (slurp (str f))
        old-text (or before (:text (get (read-snapshot project-root) rel)))
        project (kondo-project project-root)
        r (check/change {:path rel :old-text old-text :new-text new-text :project project
                         :repair? repair? :lint? lint?})]
    (when (= :repaired (:status r)) (spit (str f) (:text r)))
    (when (and (not= :unreadable (:status r)) (#{"clj" "cljc" "cljs" "bb"} (fs/extension f)))
      (try (lint/lint-paths [f] project) (catch Exception _ nil)))
    (remember! project-root rel)
    r))

;; ------------------------------------------------------------------ classpath / tests

(defn deps-edn [project-root]
  (let [f (fs/path project-root "deps.edn")]
    (when (fs/exists? f) (try (edn/read-string (slurp (str f))) (catch Exception _ nil)))))

(defn classpath
  "The project's classpath (with the :test alias when the project has one), or
   {:error message}."
  [project-root]
  (let [deps (deps-edn project-root)]
    (if-not deps
      {:error "No deps.edn found: formwork's eval and test commands currently need a deps.edn project."}
      (let [alias? (contains? (:aliases deps) :test)
            r @(apply p/process {:dir project-root :out :string :err :string}
                      (cond-> ["clojure" "-Spath"] alias? (conj "-A:test")))]
        (if (zero? (:exit r))
          {:classpath (last (str/split-lines (str/trim (:out r))))}
          {:error (str "Could not compute the project classpath:\n" (str/trim (str (:out r) (:err r))))})))))

(def guard-resource "formwork/test_guard.clj")
(def server-resource "formwork/repl_server.clj")
(def jvm-resources ["formwork/hang.clj" guard-resource server-resource])

(defn- materialize-resource!
  "Copies the bundled JVM-side files into the state dir (the project JVM needs them as
   files, next to each other) and returns the path of `resource`."
  [project-root resource]
  (doseq [r jvm-resources]
    (let [target (str (fs/path (state-dir project-root) (fs/file-name r)))
          content (slurp (io/resource r))]
      (when-not (and (fs/exists? target) (= content (slurp target)))
        (spit target content))))
  (str (fs/path (state-dir project-root) (fs/file-name resource))))

(defn test-command
  "The project's own test command with formwork's report guard loaded first (see
   resources/formwork/test_guard.clj). `target` is all | a namespace | ns/var."
  [project-root target]
  (let [main-opts (get-in (deps-edn project-root) [:aliases :test :main-opts])
        guard (materialize-resource! project-root guard-resource)
        target (str/trim (str target))
        selector (cond (or (str/blank? target) (= "all" (str/lower-case target))) []
                       (str/includes? target "/") ["-v" target]
                       :else ["-n" target])]
    (if (and (= "-m" (first main-opts)) (every? string? main-opts))
      (into ["clojure" "-Sdeps" (pr-str {:aliases {:formwork/test {:main-opts (into ["-i" guard] main-opts)}}})
             "-M:test:formwork/test"]
            selector)
      (into ["clojure" "-M:test"] selector))))

;; ------------------------------------------------------------------ REPL daemon

(defn- daemon-info [project-root]
  (let [f (fs/path (state-dir project-root) "repl.edn")]
    (when (fs/exists? f) (try (edn/read-string (slurp (str f))) (catch Exception _ nil)))))

(defn- pid-alive? [pid]
  (boolean (some-> (java.lang.ProcessHandle/of (long pid)) (.orElse nil) (.isAlive))))

(defn- deps-stamp [project-root]
  (let [f (fs/path project-root "deps.edn")]
    (when (fs/exists? f) (fs/file-time->millis (fs/last-modified-time f)))))

(defn stop-daemon! [project-root]
  (when-let [{:keys [pid]} (daemon-info project-root)]
    (when (pid-alive? pid)
      (some-> (java.lang.ProcessHandle/of (long pid)) (.orElse nil) (.destroyForcibly)))
    (fs/delete-if-exists (fs/path (state-dir project-root) "repl.edn"))
    true))

(defn- start-daemon! [project-root]
  (let [cp (classpath project-root)]
    (if (:error cp)
      cp
      (let [dir (state-dir project-root)
            server (materialize-resource! project-root server-resource)
            token (str (java.util.UUID/randomUUID))
            token-file (fs/path dir "token")]
        (fs/delete-if-exists (fs/path dir "repl.edn"))
        (spit (str token-file) token)
        (try (fs/set-posix-file-permissions token-file "rw-------") (catch Exception _ nil))
        (apply p/process {:dir project-root
                          :out :write :out-file (io/file dir "repl.log")
                          :err :out
                          :in :pipe}
               (concat ["setsid" "java"] repl/default-java-opts
                       ["-cp" (:classpath cp) "clojure.main" server repl/marker "--socket" dir
                        (or (System/getenv "FORMWORK_REPL_IDLE_MINUTES") "30")]))
        (loop [n 0]
          (let [info (daemon-info project-root)]
            (cond
              (and info (pid-alive? (:pid info)))
              (do (spit (str (fs/path dir "repl.edn")) (pr-str (assoc info :deps-stamp (deps-stamp project-root))))
                  (assoc info :token token :started? true))
              (> n 900) {:error (str "The project REPL did not start within 90 s. Log:\n"
                                     (let [log (fs/path dir "repl.log")]
                                       (when (fs/exists? log)
                                         (str/join "\n" (take-last 25 (str/split-lines (slurp (str log))))))))}
              :else (do (Thread/sleep 100) (recur (inc n))))))))))

(defn ensure-daemon!
  "Returns {:port :pid :token} of the project's REPL daemon, starting it when needed (also
   after deps.edn changed), or {:error message}."
  [project-root]
  (let [info (daemon-info project-root)
        dir (state-dir project-root)]
    (cond
      (and info (pid-alive? (:pid info)) (= (:deps-stamp info) (deps-stamp project-root)))
      (assoc info :token (str/trim (slurp (str (fs/path dir "token")))))
      :else
      (let [restart? (boolean (and info (pid-alive? (:pid info))))]
        (when info (stop-daemon! project-root))
        (cond-> (start-daemon! project-root)
          restart? (assoc :note ";; deps.edn changed: the REPL was restarted with the new classpath")
          (and info (not restart?)) (assoc :note ";; the REPL process had exited and was restarted; earlier REPL definitions are gone"))))))

(defn request!
  "Sends one request to the daemon. Returns {:response m} | {:timeout true} | {:dead true}.
   On timeout the JVM is killed: a tight loop cannot be interrupted reliably."
  [project-root {:keys [port token]} req timeout-ms]
  (try
    (with-open [sock (java.net.Socket.)]
      (.connect sock (java.net.InetSocketAddress. (java.net.InetAddress/getLoopbackAddress) (int port)) 5000)
      (.setSoTimeout sock (int timeout-ms))
      (let [out (java.io.PrintWriter. (java.io.OutputStreamWriter. (.getOutputStream sock) "UTF-8") true)
            in (java.io.BufferedReader. (java.io.InputStreamReader. (.getInputStream sock) "UTF-8"))]
        (.println out (binding [*print-length* nil *print-level* nil] (pr-str (assoc req :token token))))
        (if-let [line (.readLine in)]
          {:response (edn/read-string {:default (fn [_ v] v)} line)}
          {:dead true})))
    (catch java.net.SocketTimeoutException _
      (stop-daemon! project-root)
      {:timeout true})
    (catch java.io.IOException _
      (stop-daemon! project-root)
      {:dead true})))
