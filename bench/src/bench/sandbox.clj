(ns bench.sandbox
  "Isolation for agent-executed commands.

   User namespaces are not available in this container (bubblewrap fails), so isolation is
   by dedicated unprivileged users: worker N runs everything the model asks for as `agentN`.
   File permissions keep benchmark internals (hidden tests, reference solutions, other runs)
   unreadable, and `pkill -u agentN` gives reliable cleanup of stray processes."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.string :as str]))

(def cache-root "/opt/clj-cache")
(def m2-dir (str cache-root "/m2"))
(def gitlibs-dir (str cache-root "/gitlibs"))

(defn user [worker] (str "agent" worker))
(defn home [worker] (str "/home/" (user worker)))

(defn- sh! [& args]
  (let [r (apply p/shell {:out :string :err :string :continue true} args)]
    (when-not (zero? (:exit r))
      (throw (ex-info (str "command failed: " (str/join " " args) "\n" (:err r)) r)))
    (:out r)))

(defn ensure-user!
  "Create the worker user (idempotent) and point its Clojure CLI at the shared dependency cache."
  [worker]
  (let [u (user worker) h (home worker)]
    (when-not (zero? (:exit (p/shell {:out :string :err :string :continue true} "id" u)))
      (sh! "useradd" "-m" "-s" "/bin/bash" u))
    (fs/create-dirs (str h "/.clojure"))
    (spit (str h "/.clojure/deps.edn") (pr-str {:mvn/local-repo m2-dir}))
    (sh! "chown" "-R" (str u ":" u) (str h "/.clojure"))
    u))

(defn user-deps!
  "Writes the worker's user-level deps.edn: the shared dependency cache plus `extra` (a
   deps.edn map, merged in). Called at the start of every run, so that what one
   configuration adds - formwork's JVM guard - never leaks into the next run on the worker."
  [worker extra]
  (let [u (user worker) f (str (home worker) "/.clojure/deps.edn")]
    (spit f (pr-str (merge {:mvn/local-repo m2-dir} extra)))
    (sh! "chown" (str u ":" u) f)
    nil))

(def base-env
  {"PATH" "/usr/local/bin:/usr/bin:/bin"
   "JAVA_HOME" "/usr/lib/jvm/temurin-25-jdk-amd64"
   "LANG" "C.UTF-8"
   "LC_ALL" "C.UTF-8"
   "GITLIBS" gitlibs-dir
   "TERM" "dumb"})

(defn env-for
  "The complete environment of a process run for `worker`. Processes started for a worker
   must never inherit the harness's own environment."
  [worker]
  (let [u (user worker)]
    (merge base-env {"HOME" (home worker) "USER" u "LOGNAME" u})))

(def max-capture-bytes 2000000)

(defn exec!
  "Run `cmd` with bash as the worker's user in `dir`.
   Returns {:exit n :out str :timed-out? bool :ms n}. stdout and stderr are interleaved."
  [{:keys [worker dir cmd timeout-s env] :or {timeout-s 60}}]
  (let [u (user worker)
        t0 (System/nanoTime)
        full-env (merge (env-for worker) env)
        proc (p/process {:dir (str dir) :out :string :err :string :env full-env :in ""}
                        "setpriv" "--reuid" u "--regid" u "--init-groups"
                        "timeout" "--signal=TERM" (str "--kill-after=3") (str timeout-s)
                        "bash" "-c" (str "{ " cmd "\n} 2>&1 | head -c " max-capture-bytes "; exit ${PIPESTATUS[0]}"))
        r @proc
        ms (/ (- (System/nanoTime) t0) 1e6)
        exit (:exit r)]
    {:exit exit
     :out (str (:out r) (:err r))
     :timed-out? (boolean (#{124 137} exit))
     :ms ms}))

(defn kill-all!
  "Kill every process owned by the worker's user and remove what it left in the shared /tmp
   (agents like to write /tmp/t.clj; a leftover file of one worker makes the same name
   unwritable for the others because /tmp is sticky and there are no mount namespaces here)."
  [worker]
  (p/shell {:out :string :err :string :continue true} "pkill" "-KILL" "-u" (user worker))
  (p/shell {:out :string :err :string :continue true}
           "find" "/tmp" "-xdev" "-mindepth" "1" "-maxdepth" "1" "-user" (user worker) "-exec" "rm" "-rf" "{}" "+")
  nil)

(defn clean-home!
  "Removes everything a previous run left in the worker's home (workspaces of other tasks,
   scratch files, caches) except the Clojure CLI configuration."
  [worker]
  (let [h (home worker)]
    (when (fs/exists? h)
      (doseq [f (fs/list-dir h)
              :when (not= ".clojure" (fs/file-name f))]
        (sh! "rm" "-rf" (str f))))
    nil))

(defn chown!
  [worker path]
  (let [u (user worker)]
    (sh! "chown" "-R" (str u ":" u) (str path))))

(defn fresh-dir!
  "Create an empty directory owned by the worker user."
  [worker path]
  (when (fs/exists? path) (sh! "rm" "-rf" (str path)))
  (fs/create-dirs path)
  (chown! worker path)
  path)
