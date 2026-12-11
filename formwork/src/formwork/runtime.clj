(ns formwork.runtime
  "Runtime backends: how formwork runs a project's own code — its tests (`formwork test`, the
   automatic verification) and its persistent REPL (`formwork eval`).

   formwork itself needs nothing but Babashka. A backend's requirements apply only to the
   projects that use it:

     :jvm   deps.edn projects   the Clojure CLI and a JDK (`clojure`, `java`)
     :bb    bb.edn projects     Babashka — the one that runs formwork
     :none                      no runtime: repair, diagnostics and form tools only

   The backend follows from the project files: deps.edn means :jvm (it wins over a bb.edn,
   which JVM projects often carry for tasks), a bb.edn alone means :bb, anything else :none.
   `--runtime` or FORMWORK_RUNTIME chooses one explicitly. When a backend's tools are not
   installed, the commands that need them say so and everything else keeps working."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def ids #{:jvm :bb :none})

(defn- read-edn-file [f]
  (when (fs/exists? f)
    (try (edn/read-string {:default (fn [_ v] v)} (slurp (str f)))
         (catch Exception _ nil))))

(defn deps-edn [root] (read-edn-file (fs/path root "deps.edn")))
(defn bb-edn [root] (read-edn-file (fs/path root "bb.edn")))

(defn select
  "{:id :jvm|:bb|:none :why text} for the project at `root`. `choice` (from --runtime or
   FORMWORK_RUNTIME) overrides the detection."
  [root & [choice]]
  (let [choice (some-> (or choice (System/getenv "FORMWORK_RUNTIME")) str/trim str/lower-case not-empty)]
    (cond
      (and choice (not= "auto" choice))
      (let [id (keyword choice)]
        (if (ids id)
          {:id id :why "chosen explicitly"}
          (throw (ex-info (str "Unknown runtime " (pr-str choice) ": use jvm, bb, none or auto.") {}))))
      (fs/exists? (fs/path root "deps.edn")) {:id :jvm :why "deps.edn"}
      (fs/exists? (fs/path root "bb.edn")) {:id :bb :why "bb.edn"}
      (fs/exists? (fs/path root "project.clj"))
      {:id :none :why "project.clj (Leiningen has no runtime backend yet)"}
      (fs/exists? (fs/path root "shadow-cljs.edn"))
      {:id :none :why "shadow-cljs.edn (ClojureScript has no runtime backend yet)"}
      :else {:id :none :why "no deps.edn or bb.edn"})))

(defn config-files
  "Files whose change makes a running REPL stale and test results outdated."
  [{:keys [id]}]
  (case id :jvm ["deps.edn"] :bb ["bb.edn"] []))

;; ------------------------------------------------------------------ tools

(defn java-executable
  "The java the Clojure CLI would use: $JAVA_CMD, $JAVA_HOME/bin/java or java on the PATH."
  []
  (or (some-> (System/getenv "JAVA_CMD") not-empty)
      (some-> (System/getenv "JAVA_HOME") not-empty (fs/path "bin" "java") (#(when (fs/exists? %) (str %))))
      (some-> (fs/which "java") str)))

(defn bb-executable
  "The Babashka that runs formwork (so a project gets the same version), else bb on the PATH."
  []
  (or (some-> (System/getenv "FORMWORK_BB") not-empty)
      (let [self (try (-> (java.lang.ProcessHandle/current) .info .command (.orElse nil))
                      (catch Exception _ nil))]
        (when (and self (re-find #"(?:^|[/\\])bb(?:\.exe)?$" self)) self))
      (some-> (fs/which "bb") str)))

(defn missing
  "nil when the backend can run, else a sentence saying what is not installed."
  [{:keys [id]}]
  (case id
    :jvm (let [clj (fs/which "clojure") java (java-executable)]
           (when-not (and clj java)
             (str "This is a deps.edn project: running its code needs the Clojure CLI and a JDK, and "
                  (cond (and (not clj) (not java)) "neither `clojure` nor `java` was"
                        (not clj) "`clojure` was"
                        :else "no `java` was")
                  " found. Repair, diagnostics and form tools work without them.")))
    :bb (when-not (bb-executable) "No `bb` executable was found to run the project with.")
    :none "No runtime for this project: formwork can check, lint and edit it, but not run it."))

;; ------------------------------------------------------------------ the JVM backend

(defn- jvm-classpath [root]
  (let [deps (deps-edn root)]
    (if-not deps
      {:error "No deps.edn found."}
      (let [alias? (contains? (:aliases deps) :test)
            r @(apply p/process {:dir (str root) :out :string :err :string}
                      (cond-> ["clojure" "-Spath"] alias? (conj "-A:test")))]
        (if (zero? (:exit r))
          {:classpath (last (str/split-lines (str/trim (:out r))))}
          {:error (str "Could not compute the project classpath:\n" (str/trim (str (:out r) (:err r))))})))))

(defn- jvm-test-command
  "The project's own test command (its :test alias) with formwork's report guard loaded first
   (see resources/formwork/test_guard.clj). `guard` is the path of test_guard.clj."
  [root target guard]
  (let [deps (deps-edn root)
        main-opts (get-in deps [:aliases :test :main-opts])
        selector (cond (= :all target) []
                       (str/includes? target "/") ["-v" target]
                       :else ["-n" target])]
    (cond
      (not (contains? (:aliases deps) :test))
      {:error "No :test alias in deps.edn: formwork runs the tests of a deps.edn project with `clojure -M:test` and needs that alias."
       :no-tests true}
      (and (= "-m" (first main-opts)) (every? string? main-opts))
      {:command (into ["clojure" "-Sdeps" (pr-str {:aliases {:formwork/test {:main-opts (into ["-i" guard] main-opts)}}})
                       "-M:test:formwork/test"]
                      selector)}
      :else {:command (into ["clojure" "-M:test"] selector)})))

(def jvm-opts
  ["-XX:-OmitStackTraceInFastThrow" "-XX:+UseSerialGC" "-Xmx1g" "-Dclojure.main.report=stderr"])

;; ------------------------------------------------------------------ the Babashka backend

(defn- bb-test-task [root]
  (let [t (get-in (bb-edn root) [:tasks 'test])]
    (when (map? t) t)))

(defn bb-test-paths
  "Directories with test code: the :extra-paths of the project's `test` task, and test/."
  [root]
  (->> (concat (:extra-paths (bb-test-task root)) ["test"])
       (filter string?)
       (map #(str (fs/normalize (fs/path root %))))
       (filter fs/directory?)
       distinct
       vec))

(defn- bb-source-paths
  "With a bb.edn, Babashka puts its :paths on the classpath itself; without one, src/ and
   resources/ are used."
  [root]
  (if (fs/exists? (fs/path root "bb.edn"))
    []
    (->> ["src" "resources"] (map #(fs/path root %)) (filter fs/directory?) (map str) vec)))

(defn- bb-base-command [root]
  (cond-> [(bb-executable)]
    (fs/exists? (fs/path root "bb.edn")) (into ["--config" (str (fs/path root "bb.edn"))])))

(defn- bb-options
  "What the runner and the REPL server need to know beyond bb.edn: extra classpath entries
   and the extra dependencies of the `test` task."
  [root]
  {:root (str root)
   :paths (into (bb-source-paths root) (bb-test-paths root))
   :test-paths (bb-test-paths root)
   :extra-deps (or (:extra-deps (bb-test-task root)) {})})

(defn- bb-has-tests? [root]
  (some (fn [dir] (some #(re-find #"\.(clj|cljc|bb)$" (str %)) (fs/glob dir "**")))
        (bb-test-paths root)))

;; ------------------------------------------------------------------ dispatch

(defn classpath
  "The project's classpath, {:classpath s} or {:error message}."
  [root rt]
  (or (when-let [m (missing rt)] {:error m})
      (case (:id rt)
        :jvm (jvm-classpath root)
        :bb (let [r @(apply p/process {:dir (str root) :out :string :err :string}
                            (concat (bb-base-command root)
                                    ["-e" "(println (babashka.classpath/get-classpath))"]))]
              (if (zero? (:exit r))
                {:classpath (str/join (System/getProperty "path.separator")
                                      (remove str/blank? (concat [(str/trim (:out r))] (:paths (bb-options root)))))}
                {:error (str "Could not compute the project classpath:\n" (str/trim (str (:out r) (:err r))))})))))

(defn test-command
  "How to run the project's tests: {:command [...]} or {:error message} (with :no-tests true
   when the project simply has none). `target` is :all, a namespace or ns/var; `files` maps
   resource names to the paths where the project-side files were put."
  [root rt target files]
  (let [target (let [t (str/trim (str target))]
                 (if (or (str/blank? t) (= "all" (str/lower-case t))) :all t))]
    (or (when-let [m (missing rt)] {:error m})
        (case (:id rt)
          :jvm (jvm-test-command root target (get files "formwork/test_guard.clj"))
          :bb (if (bb-has-tests? root)
                {:command (into (bb-base-command root)
                                [(get files "formwork/bb_test_runner.clj")
                                 (pr-str (assoc (bb-options root) :target (if (= :all target) "all" target)))])}
                {:error "No test directory with Clojure files (test/ or the :extra-paths of the bb.edn `test` task)."
                 :no-tests true})))))

(defn repl-command
  "The command that starts the project's REPL daemon (the protocol is the same for every
   backend: see resources/formwork/repl_server.clj), or {:error message}. `server-args` are
   the server's own arguments."
  [root rt files server-args]
  (or (when-let [m (missing rt)] {:error m})
      (case (:id rt)
        :jvm (let [cp (jvm-classpath root)]
               (if (:error cp)
                 cp
                 {:command (concat ["java"] jvm-opts
                                   ["-cp" (:classpath cp) "clojure.main" (get files "formwork/repl_server.clj")]
                                   server-args)}))
        :bb {:command (concat (bb-base-command root)
                              [(get files "formwork/bb_repl_server.clj")]
                              server-args
                              [(pr-str (bb-options root))])})))

(defn describe
  "One paragraph for `formwork doctor`."
  [root rt]
  (let [m (when-not (= :none (:id rt)) (missing rt))]
    (str "runtime: " (name (:id rt)) " (" (:why rt) ")"
         (case (:id rt)
           :jvm (str "; clojure: " (or (some-> (fs/which "clojure") str) "not found")
                     "; java: " (or (java-executable) "not found"))
           :bb (str "; bb: " (bb-executable)
                    "; test paths: " (let [ps (bb-test-paths root)]
                                       (if (seq ps) (str/join ", " (map #(str (fs/relativize root %)) ps)) "none")))
           "")
         (when m (str "\n  " m)))))
