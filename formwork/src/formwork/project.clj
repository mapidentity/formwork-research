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
            [formwork.config :as config]
            [formwork.discovery :as discovery]
            [formwork.lint :as lint]
            [formwork.repl :as repl]
            [formwork.runtime :as runtime]))

(defn root
  "The project (module) root for `path`: the nearest ancestor holding a project file, else
   the directory itself. In a monorepo this is the module, not the repository."
  [path]
  (or (discovery/module-root (or path "."))
      (let [p (fs/canonicalize (or path "."))]
        (str (if (fs/directory? p) p (fs/parent p))))))

(defn- sha1 [s]
  (let [d (.digest (java.security.MessageDigest/getInstance "SHA-1") (.getBytes (str s) "UTF-8"))]
    (apply str (map #(format "%02x" %) d))))

(defn resolve-path
  "Absolute path of `path` given relative to the project root (absolute paths stay)."
  [project-root path]
  (let [p (str path)]
    (str (fs/normalize (if (fs/absolute? p) (fs/path p) (fs/path project-root p))))))

(defn state-path
  "Where formwork keeps what it remembers about a project (not created here)."
  [project-root]
  (let [base (or (System/getenv "FORMWORK_STATE_DIR")
                 (str (or (System/getenv "XDG_CACHE_HOME") (str (System/getProperty "user.home") "/.cache")) "/formwork"))]
    (str (fs/path base (str (fs/file-name project-root) "-" (subs (sha1 project-root) 0 12))))))

(defn state-dir [project-root]
  (let [dir (state-path project-root)]
    (fs/create-dirs dir)
    dir))

(defn inventory
  "What the project has (formwork.discovery), cached in the state dir and read again when one
   of the files it came from changes. Nothing is written for a directory that is not a
   Clojure project."
  [project-root]
  (let [f (str (fs/path (state-path project-root) "discovery.edn"))
        fp (discovery/fingerprint project-root)
        cached (when (fs/exists? f) (try (edn/read-string (slurp f)) (catch Exception _ nil)))]
    (if (and cached (= fp (:fingerprint cached)))
      (:inventory cached)
      (let [inv (discovery/inventory project-root)]
        (when (seq (:markers inv))
          (try (fs/create-dirs (fs/parent f))
               (spit f (binding [*print-length* nil *print-level* nil] (pr-str {:fingerprint fp :inventory inv})))
               (catch Exception _ nil)))
        inv))))

(defn context
  "Everything a command needs to know about the project at `project-root`: its inventory, the
   effective configuration (formwork.config) and its runtime backend. `opts` are the
   invocation's options."
  [project-root & [opts]]
  (let [inv (inventory project-root)
        cfg (config/resolve-config inv opts)
        choice (config/value cfg :runtime)]
    {:root project-root
     :inventory inv
     :config cfg
     :runtime (runtime/select project-root (when-not (= :auto choice) (name choice)))}))

(defn kondo-project
  "Where clj-kondo finds the project's configuration and keeps its analysis cache: the
   project's own .clj-kondo directory (the nearest one up to the repository root) and its
   cache when the project already has one; otherwise a cache in formwork's state dir, so that
   nothing is written into the project."
  [project-root]
  (let [{:keys [config-dir cache-dir]} (:kondo (inventory project-root))]
    (cond-> {:root project-root
             :cache-dir (or cache-dir (str (fs/path (state-path project-root) "kondo")))}
      config-dir (assoc :config-dir config-dir))))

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

(defn- module-of
  "A function from a file path relative to `project-root` to its module root (memoized by
   directory)."
  [project-root]
  (let [by-dir (memoize (fn [dir] (or (discovery/module-root dir) project-root)))]
    (fn [rel] (by-dir (str (fs/parent (fs/path project-root rel)))))))

(defn modules
  "The module roots of the Clojure files under `project-root`: in a monorepo every module
   with files, otherwise just the project."
  [project-root]
  (let [of (module-of project-root)
        root (str (fs/canonicalize project-root))]
    (->> (clojure-files project-root)
         (map of)
         (map #(str (fs/canonicalize %)))
         (filter #(fs/starts-with? % root))
         (cons root)
         distinct
         vec)))

(def config-file-names ["deps.edn" "bb.edn" "project.clj" "shadow-cljs.edn"])

(defn test-stamps
  "Stamps of everything a test result of the module at `project-root` depends on: its Clojure
   files (not those of modules nested in it) and its project files."
  [project-root]
  (let [of (module-of project-root)
        root (str (fs/canonicalize project-root))]
    (into {} (for [rel (concat config-file-names
                               (filter #(= root (str (fs/canonicalize (of %)))) (clojure-files project-root)))
                   :when (fs/exists? (fs/path project-root rel))]
               [rel (stamp project-root rel)]))))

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
    ;; the files as the session found them: what "changed" means for formatting
    (spit (str (fs/path (state-dir project-root) "baseline.edn"))
          (binding [*print-length* nil *print-level* nil] (pr-str (update-vals snap :text))))
    ;; a session starts here: nothing has changed yet, so there is nothing to verify
    (doseq [m (modules project-root)]
      (write-verify-state! m (merge (select-keys (read-verify-state m) [:names :keys :shown :disabled])
                                    {:tested (test-stamps m)})))
    (count snap)))

(defn changes-since-baseline
  "Clojure files whose text differs from the session baseline (new files included), or nil
   without a baseline."
  [project-root]
  (let [f (fs/path (state-dir project-root) "baseline.edn")]
    (when (fs/exists? f)
      (let [base (try (edn/read-string (slurp (str f))) (catch Exception _ {}))]
        (vec (for [rel (clojure-files project-root)
                   :let [text (slurp (str (fs/path project-root rel)))]
                   :when (not= text (get base rel))]
               {:path rel}))))))

(defn baseline
  "The text of `rel` when the session started (nil for a file the session created), or
   ::none when there is no session baseline."
  [project-root rel]
  (let [f (fs/path (state-dir project-root) "baseline.edn")]
    (if (fs/exists? f)
      (get (try (edn/read-string (slurp (str f))) (catch Exception _ {})) rel)
      ::none)))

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
        cfg (:config (context project-root))
        r (check/change {:path rel :old-text old-text :new-text new-text :project project
                         :repair? repair?
                         :lint? (and lint? (boolean (config/value cfg :lint/enabled)))
                         :report (config/value cfg :lint/report)})]
    (when (= :repaired (:status r)) (spit (str f) (:text r)))
    (when (and (not= :unreadable (:status r)) (#{"clj" "cljc" "cljs" "bb"} (fs/extension f)))
      (try (lint/lint-paths [f] project) (catch Exception _ nil)))
    (remember! project-root rel)
    r))

;; ------------------------------------------------------------------ runtime / tests

(defn deps-edn [project-root] (runtime/deps-edn project-root))

(defn runtime
  "The runtime backend for the project (see formwork.runtime), as configured."
  [project-root & [opts]]
  (:runtime (context project-root opts)))

(defn classpath
  "The project's classpath, {:classpath s} or {:error message}."
  [project-root & [rt]]
  (runtime/classpath project-root (or rt (runtime project-root))))

(def project-side-resources
  "Code that runs inside the project's own process, not in formwork's."
  ["formwork/hang.clj" "formwork/test_guard.clj" "formwork/repl_server.clj"      ; JVM
   "formwork/bb_test_guard.clj" "formwork/bb_test_runner.clj" "formwork/bb_repl_server.clj"]) ; Babashka

(defn- materialize-resources!
  "Copies the project-side files into the state dir (the project's process needs them as
   files, next to each other) and returns {resource path}."
  [project-root]
  (into {}
        (for [r project-side-resources]
          (let [target (str (fs/path (state-dir project-root) (fs/file-name r)))
                content (slurp (io/resource r))]
            (when-not (and (fs/exists? target) (= content (slurp target)))
              (spit target content))
            [r target]))))

(defn test-command
  "How to run the project's tests (`target`: all | a namespace | ns/var): {:command [...]
   :source s} or {:error message}, :no-tests true when the project has no tests to run."
  [{:keys [root runtime config]} target]
  (runtime/test-command root runtime target (materialize-resources! root) (:test/command config)))

;; ------------------------------------------------------------------ REPL daemon

(defn- daemon-info [project-root]
  (let [f (fs/path (state-dir project-root) "repl.edn")]
    (when (fs/exists? f) (try (edn/read-string (slurp (str f))) (catch Exception _ nil)))))

(defn- pid-alive? [pid]
  (boolean (some-> (java.lang.ProcessHandle/of (long pid)) (.orElse nil) (.isAlive))))

(defn- deps-stamp
  "When the project configuration last changed (a running REPL then has a stale classpath)."
  [project-root]
  (some->> ["deps.edn" "bb.edn"]
           (map #(fs/path project-root %))
           (filter fs/exists?)
           seq
           (map #(fs/file-time->millis (fs/last-modified-time %)))
           (apply max)))

(defn stop-daemon! [project-root]
  (when-let [{:keys [pid]} (daemon-info project-root)]
    (when (pid-alive? pid)
      (some-> (java.lang.ProcessHandle/of (long pid)) (.orElse nil) (.destroyForcibly)))
    (fs/delete-if-exists (fs/path (state-dir project-root) "repl.edn"))
    true))

(defn- start-daemon! [project-root rt]
  (let [dir (state-dir project-root)
        files (materialize-resources! project-root)
        cmd (runtime/repl-command project-root rt files
                                  [repl/marker "--socket" dir (or (System/getenv "FORMWORK_REPL_IDLE_MINUTES") "30")])]
    (if (:error cmd)
      cmd
      (let [token (str (java.util.UUID/randomUUID))
            token-file (fs/path dir "token")]
        (fs/delete-if-exists (fs/path dir "repl.edn"))
        (spit (str token-file) token)
        (try (fs/set-posix-file-permissions token-file "rw-------") (catch Exception _ nil))
        ;; a session of its own, so that the daemon outlives the hook or command that started it
        (apply p/process {:dir project-root
                          :out :write :out-file (io/file dir "repl.log")
                          :err :out
                          :in :pipe}
               (concat (when (fs/which "setsid") ["setsid"]) (:command cmd)))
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
   after deps.edn or bb.edn changed), or {:error message}."
  [project-root & [rt]]
  (let [info (daemon-info project-root)
        dir (state-dir project-root)]
    (cond
      (and info (pid-alive? (:pid info)) (= (:deps-stamp info) (deps-stamp project-root)))
      (assoc info :token (str/trim (slurp (str (fs/path dir "token")))))
      :else
      (let [restart? (boolean (and info (pid-alive? (:pid info))))]
        (when info (stop-daemon! project-root))
        (cond-> (start-daemon! project-root (or rt (runtime project-root)))
          restart? (assoc :note ";; the project configuration changed: the REPL was restarted with the new classpath")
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
