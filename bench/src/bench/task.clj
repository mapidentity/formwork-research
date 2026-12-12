(ns bench.task
  "Task loading, workspace materialisation and clean-process evaluation.

   Task layout (bench/tasks/<tier>/<id>/):
     task.edn   metadata and the prompt given to the agent
     repo/      initial project state (what the agent sees)
     hidden/    overlay copied over the final workspace before evaluation (hidden tests)
     solution/  reference overlay; used only by `validate` and never exposed to the agent

   A task may instead point at a shared base project with :base \"<dir relative to tasks/>\"
   plus an optional repo/ overlay (e.g. to inject a bug into a larger shared codebase)."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [bench.paths :as paths]
            [bench.sandbox :as sb]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def tasks-root (or (System/getenv "BENCH_TASKS") (paths/path "bench/tasks")))

(defn load-task [dir]
  (let [t (edn/read-string (slurp (str (fs/path dir "task.edn"))))]
    (assoc t :dir (str dir))))

(defn all-tasks []
  (->> (fs/glob tasks-root "**/task.edn")
       (map (comp load-task fs/parent))
       (sort-by :id)))

(defn select-tasks
  "Select tasks by comma-separated ids/globs matched against the id, or by keyword filters."
  [{:keys [ids tier split]}]
  (let [pats (when ids (map #(re-pattern (str "^" (str/replace % "*" ".*") "$")) (str/split ids #",")))]
    (cond->> (all-tasks)
      pats (filter (fn [t] (some #(re-matches % (:id t)) pats)))
      tier (filter #(= (keyword tier) (:tier %)))
      split (filter #(= (keyword split) (:split %))))))

(defn- sh [opts & args]
  (apply p/shell (merge {:out :string :err :string :continue true} opts) args))

(defn- copy-tree!
  "Copy the contents of src into dst (dst exists), overwriting."
  [src dst]
  (when (fs/exists? src)
    (let [r (sh {} "cp" "-a" (str src "/.") (str dst "/"))]
      (when-not (zero? (:exit r)) (throw (ex-info (str "cp failed: " (:err r)) {}))))))

(defn materialize!
  "Create the agent's workspace for a task. Returns the workspace path."
  [task worker]
  (let [ws (str (sb/home worker) "/" (or (:project task) "project"))]
    (sb/kill-all! worker)
    (sb/fresh-dir! worker ws)
    (when-let [base (:base task)]
      (copy-tree! (fs/path tasks-root base) ws))
    (copy-tree! (fs/path (:dir task) "repo") ws)
    (sb/chown! worker ws)
    (let [r (sb/exec! {:worker worker :dir ws :timeout-s 60
                       :cmd (str "git init -q . && git add -A && "
                                 "git -c user.name=bench -c user.email=bench@localhost commit -q -m initial")})]
      (when-not (zero? (:exit r)) (throw (ex-info (str "git init failed: " (:out r)) {}))))
    ws))

(defn diff
  "Unified diff of the workspace against its initial commit (tracked and new files)."
  [worker ws]
  (let [r (sb/exec! {:worker worker :dir ws :timeout-s 60
                     :cmd "git add -A -N . >/dev/null 2>&1; git diff --no-color HEAD"})]
    (:out r)))

(defn diff-stats [patch]
  (let [lines (str/split-lines (or patch ""))
        files (count (filter #(str/starts-with? % "diff --git") lines))
        added (count (filter #(and (str/starts-with? % "+") (not (str/starts-with? % "+++"))) lines))
        removed (count (filter #(and (str/starts-with? % "-") (not (str/starts-with? % "---"))) lines))]
    {:files-changed files :lines-added added :lines-removed removed}))

(def summary-re #"Ran (\d+) tests containing (\d+) assertions\.\s*(\d+) failures, (\d+) errors\.")

(defn parse-test-summary [out]
  (when-let [[_ t a f e] (last (re-seq summary-re (or out "")))]
    {:tests (parse-long t) :assertions (parse-long a) :failures (parse-long f) :errors (parse-long e)}))

(defn evaluate!
  "Evaluate a finished workspace in a fresh directory and fresh processes:
   copy the workspace, overlay the hidden files, run the task's eval command."
  [task worker ws]
  (sb/kill-all! worker)
  (let [eval-dir (str (sb/home worker) "/eval")
        {:keys [cmd timeout-s] :or {cmd "clojure -M:test" timeout-s 240}} (:eval task)]
    (sb/fresh-dir! worker eval-dir)
    (let [r (sh {} "bash" "-c"
                (str "cd " ws " && tar cf - --exclude=.git --exclude=.cpcache --exclude=.clj-kondo/.cache --exclude=target --exclude=.nrepl-port . | tar xf - -C " eval-dir))]
      (when-not (zero? (:exit r)) (throw (ex-info (str "copy to eval dir failed: " (:err r)) {}))))
    (copy-tree! (fs/path (:dir task) "hidden") eval-dir)
    (sb/chown! worker eval-dir)
    (let [{:keys [exit out timed-out? ms]} (sb/exec! {:worker worker :dir eval-dir :cmd cmd :timeout-s timeout-s})
          summary (parse-test-summary out)
          pass? (and (zero? exit)
                     (some? summary)
                     (pos? (:tests summary))
                     (zero? (:failures summary))
                     (zero? (:errors summary)))]
      (sb/kill-all! worker)
      ;; the evaluation copy contains the hidden tests: it must not outlive the evaluation,
      ;; or the next run on this worker could read it
      (fs/delete-tree eval-dir)
      {:pass (boolean pass?)
       :exit exit
       :timed-out timed-out?
       :summary summary
       :ms (Math/round (double ms))
       :output-tail (let [o (or out "")] (subs o (max 0 (- (count o) 6000))))})))

(defn lint
  "clj-kondo findings for the given paths inside dir. Returns {:error n :warning n :findings [...]}."
  [dir paths]
  (let [existing (filter #(fs/exists? (fs/path dir %)) paths)]
    (if (empty? existing)
      {:error 0 :warning 0 :findings []}
      (let [r (apply sh {:dir (str dir)} "clj-kondo" "--config" "{:output {:format :json}}" "--lint" existing)
            parsed (try (json/parse-string (:out r) true) (catch Exception _ nil))
            findings (:findings parsed)]
        {:error (count (filter #(= "error" (:level %)) findings))
         :warning (count (filter #(= "warning" (:level %)) findings))
         :findings (mapv #(select-keys % [:filename :row :col :level :type :message]) findings)}))))

(defn validate!
  "Check a task definition: hidden tests must FAIL on the initial repo and PASS with the reference solution."
  [task worker]
  (let [ws (materialize! task worker)
        before (evaluate! task worker ws)
        _ (copy-tree! (fs/path (:dir task) "solution") ws)
        _ (doseq [path (:solution-delete task)] (fs/delete-tree (fs/path ws path)))
        _ (sb/chown! worker ws)
        after (evaluate! task worker ws)]
    {:id (:id task)
     :fails-before (not (:pass before))
     :passes-after (:pass after)
     :before (select-keys before [:exit :summary :timed-out])
     :after (select-keys after [:exit :summary :timed-out])
     :after-tail (when-not (:pass after) (:output-tail after))
     :ok (and (not (:pass before)) (:pass after))}))
