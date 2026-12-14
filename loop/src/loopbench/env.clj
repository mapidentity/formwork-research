(ns loopbench.env
  "Where things are, and how the harness acts as a worker's user.

   The harness runs as root. Everything the model, the developer's application, formwork and
   Pi do runs as the worker's unprivileged user (agentN), with an explicit environment that
   never inherits the harness's own. Hidden checks run as a separate checker user."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.string :as str]))

(def repo-root (str (fs/canonicalize (fs/path (fs/parent *file*) ".." "..")))) ; loop/
(def research-root (str (fs/parent repo-root)))
(def opt "/opt/loopbench")
(def bases-dir (str opt "/bases"))
(def templates-dir (str opt "/templates"))
;; what a run can see of the harness: the recorder (in Pi's command line) and its state
;; directory. Named neutrally, so that they do not tell the agent it is in an experiment
;; (ISOLATION.md §6).
(def run-tools "/opt/devtools")
(def recorder (str run-tools "/pi-recorder.ts"))
(def recorder-env "RECORDER_EVENTS")
(def results-dir (str research-root "/results"))

(def sandbox (str opt "/bin/sandbox"))
(def probe (str opt "/bin/probe"))
(def model-port
  "The model proxy, the only port a run may reach that was listening before it started."
  8089)

(defn sandboxed
  "`cmd` (a shell command) in a new per-run Landlock domain (harness/sandbox.py): no reads
   outside the system, the runtimes and the worker's home; no names resolved; no TCP to ports
   below 1024 or to services that were listening before the run, except the model proxy."
  [cmd]
  (str sandbox " --allow-port " model-port " -- bash -c '" (str/replace cmd "'" "'\\''") "'"))

(def scripted-file (str opt "/scripted/script.json"))

(def pi-provider "unsloth")
(def pi-model "unsloth/Qwen4-35B-A3B-GGUF")

(defn user [w] (str "agent" w))
(defn home [w] (str "/home/" (user w)))
(defn state-dir
  "The worker's directory for the recorder's events, the application's log and pastes."
  [w] (str (home w) "/.local/state/dev"))
(def checker 169)

(defn formwork-bin [w] (str (home w) "/.pi/agent/git/github.com/mapidentity/formwork/bin/formwork"))

(defn base-env [w]
  {"HOME" (home w) "USER" (user w) "LOGNAME" (user w) "SHELL" "/bin/bash"
   "TERM" "xterm-256color" "LANG" "C.UTF-8" "LC_ALL" "C.UTF-8"
   "JAVA_HOME" "/usr/lib/jvm/temurin-25-jdk-amd64"
   "PATH" "/opt/node/bin:/usr/local/bin:/usr/bin:/bin"})

(defn now [] (System/currentTimeMillis))

(defn sh!
  "Run a command as root; throws on a non-zero exit unless :continue."
  [opts & args]
  (let [r (apply p/shell (merge {:out :string :err :string :continue true} opts) args)]
    (when (and (not (:continue opts true)) (not (zero? (:exit r))))
      (throw (ex-info (str "failed: " (str/join " " args) "\n" (:err r)) r)))
    r))

(defn as!
  "Run `cmd` with bash as worker `w` in `dir` (default: home). Returns {:exit :out :err :ms}.
   `env` adds variables. Times out after `timeout-s` (TERM, then KILL)."
  [w cmd & [{:keys [dir env timeout-s in] :or {timeout-s 120}}]]
  (let [t0 (now)
        r (p/shell {:out :string :err :string :continue true :in (or in "")
                    :dir (or dir (home w)) :env (merge (base-env w) env)}
                   "setpriv" "--reuid" (user w) "--regid" (user w) "--init-groups"
                   "timeout" "--signal=TERM" "--kill-after=5" (str timeout-s)
                   "bash" "-c" cmd)]
    (assoc r :ms (- (now) t0))))

(defn kill-all!
  "Kill every process of the worker's user, and remove its files from the shared /tmp,
   /var/tmp and /dev/shm (all three are writable in the run's sandbox)."
  [w]
  (sh! {} "pkill" "-KILL" "-u" (user w))
  (dotimes [_ 20]
    (when (zero? (:exit (sh! {} "pgrep" "-u" (user w))))
      (Thread/sleep 250)))
  (doseq [d ["/tmp" "/var/tmp" "/dev/shm"]]
    (sh! {} "find" d "-xdev" "-mindepth" "1" "-maxdepth" "1" "-user" (user w) "-exec" "rm" "-rf" "{}" "+"))
  nil)

(defn model-kind
  "What answers on the model port: :scripted (harness/scripted_model.py, for targeted tests),
   :model (the proxy to the model), or :none."
  []
  (let [r (sh! {} "curl" "-s" "-m" "3" "-o" "/dev/null" "-w" "%{http_code}" (str "http://127.0.0.1:" model-port "/scripted"))
        code (str/trim (:out r))]
    (cond (= code "200") :scripted
          (= code "000") :none
          :else :model)))

(defn restore-home!
  "The worker's home exactly as its template: Pi's configuration and formwork 0.5.0, caches,
   no state of any earlier run (sessions, grants, loop reports, scratch files)."
  [w]
  (kill-all! w)
  (let [tpl (str templates-dir "/" (user w) "/")]
    (when-not (fs/exists? tpl) (throw (ex-info (str "no template for " (user w)) {})))
    (sh! {:continue false} "rsync" "-a" "--delete" tpl (str (home w) "/"))))

(defn sha256 [^String s]
  (let [d (.digest (java.security.MessageDigest/getInstance "SHA-256") (.getBytes s "UTF-8"))]
    (apply str (map #(format "%02x" (bit-and % 0xff)) d))))

(defn file-sha256 [path]
  (let [d (.digest (java.security.MessageDigest/getInstance "SHA-256") (fs/read-all-bytes path))]
    (apply str (map #(format "%02x" (bit-and % 0xff)) d))))

(defn log!
  "Append a timestamped line to the run's harness log, and print it."
  [run-dir & parts]
  (let [line (str (java.time.LocalTime/now) " " (str/join " " parts))]
    (println line)
    (when run-dir (spit (str run-dir "/harness.log") (str line "\n") :append true))))
