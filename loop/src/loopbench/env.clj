(ns loopbench.env
  "Where things are, and how the harness acts as a worker's user.

   The harness runs as root. Everything the model, the developer's application, formwork and
   Pi do runs as the worker's unprivileged user (agentN), with an explicit environment that
   never inherits the harness's own. Hidden checks run as a separate checker user."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [cheshire.core :as json]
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
(def results-dir
  "Where runs are written. LOOP_RESULTS_DIR moves held-out validation runs (their diffs are the
   reference solutions) into private storage."
  (or (System/getenv "LOOP_RESULTS_DIR") (str research-root "/results")))
(def private-tasks-dir
  "The held-out tasks: root's only, outside this repository (heldout/BRIEF.md)."
  "/workspace/research-private/heldout/tasks")
(def apparatus
  "The version of the experimental apparatus (PROTOCOL.md §17.1); the record also carries the
   harness commit and the hashes of what is installed."
  "loop-harness-5")

(def sandbox
  "The per-run sandbox (harness/sandbox.py). Installed under a neutral name: its supervisor stays
   alive for the run, and its command line is visible to the run."
  (str run-tools "/sandbox"))
(def probe (str opt "/bin/probe"))
(def model-port
  "The model proxy, the only port a run may reach that was listening before it started."
  8089)
(def net-log-dir
  "Where the sandbox's supervisors log refused connections: outside every run's domain."
  "/var/log/devtools")

(declare net-log)

(defn sandboxed
  "`cmd` (a shell command), as worker `w`'s run, in a new sandbox (harness/sandbox.py): no reads
   outside the system, the runtimes and the worker's home; no names resolved; IPv4 and IPv6 only
   as TCP; connections only to the run's own servers on loopback and to the model proxy."
  [w cmd]
  (str sandbox " --allow-port " model-port " --log " (net-log w)
       " -- bash -c '" (str/replace cmd "'" "'\\''") "'"))

(def scripted-file (str opt "/scripted/script.json"))

(def pi-provider "unsloth")
(def pi-model "unsloth/Qwen4-35B-A3B-GGUF")

(defn user [w] (str "agent" w))
(defn home [w] (str "/home/" (user w)))
(defn state-dir
  "The worker's directory for the recorder's events, the application's log and pastes."
  [w] (str (home w) "/.local/state/dev"))
(def checker 169)
(defn net-log [w] (str net-log-dir "/net-" (user w) ".jsonl"))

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

(defn reset-net-log!
  "An empty refusal log for worker `w`'s sandboxes: owned by the worker (its supervisors write
   it), in a root-owned directory that no run's domain can reach."
  [w]
  (sh! {:continue false} "install" "-d" "-m" "711" "-o" "root" "-g" "root" net-log-dir)
  (sh! {:continue false} "install" "-m" "600" "-o" (user w) "-g" (user w) "/dev/null" (net-log w)))

(defn net-log-summary
  "What worker `w`'s sandboxes refused, from its log: {:refused n :kinds {kind n} :probe n}.
   The probe's own refusals (its tests of the sandbox, before the agent starts) are counted
   apart. The log itself is kept with the run."
  [w]
  (let [lines (keep #(try (json/parse-string % true) (catch Exception _ nil))
                    (str/split-lines (or (try (slurp (net-log w)) (catch Exception _ nil)) "")))
        refused (filter :refused lines)
        {probe true other false} (group-by #(= "probe" (:comm %)) refused)]
    {:refused (count other) :kinds (frequencies (keep :kind other)) :probe (count probe)}))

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

(defn infra-marks
  "Trials found after the fact to meet an infrastructure criterion decided from apparatus records
   only (SAP.md §7.1, criteria 4 and 5): `<exp>/infra-marks.jsonl`, one JSON object per line with
   task, arm, rep, pointing, started-at, criterion and reason (loop/scripts/infra_check.py
   --mark). Written before the reruns, and never from an outcome."
  [exp]
  (let [f (str results-dir "/" exp "/infra-marks.jsonl")]
    (if-not (fs/exists? f)
      #{}
      (set (for [l (str/split-lines (slurp f)) :when (seq (str/trim l))
                 :let [m (json/parse-string l true)]]
             [(:task m) (:arm m) (long (:rep m)) (or (:pointing m) "none") (:started-at m)])))))

(defn infra-record?
  "Whether a run's record (runs.jsonl or record.edn) is an infrastructure failure: raised by the
   harness, or marked after the fact (infra-marks)."
  [marks r]
  (boolean (or (= "infra-error" (some-> (:end r) name))
               (contains? marks [(:task r) (:arm r) (some-> (:rep r) long) (or (:pointing r) "none")
                                 (:started-at r)]))))

(defn file-sha256 [path]
  (let [d (.digest (java.security.MessageDigest/getInstance "SHA-256") (fs/read-all-bytes path))]
    (apply str (map #(format "%02x" (bit-and % 0xff)) d))))

(defn log!
  "Append a timestamped line to the run's harness log, and print it."
  [run-dir & parts]
  (let [line (str (java.time.LocalTime/now) " " (str/join " " parts))]
    (println line)
    (when run-dir (spit (str run-dir "/harness.log") (str line "\n") :append true))))
