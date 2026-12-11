(ns bench.analyze
  "Trajectory analysis: where do an agent's turns and tokens go?

   Every tool result is tagged with what it revealed (reader error, compile error, runtime
   exception, test failure, clean run, failed edit, shell error). Turns are then attributed to
   a phase: `build` (exploring / implementing, nothing known to be broken), `task-tests` (tests
   that already failed before the agent changed anything - the task itself - have not passed
   yet) or `fix-<class>` (the last verification showed a problem of that class and it has not
   been cleared: by a passing test run, or - except for failing tests - by code that ran to its
   end without an error).

   Usage:
     bb -m bench.analyze phases --exp NAME [--config C]     ; aggregate per config
     bb -m bench.analyze runs   --exp NAME [--config C]     ; one line per run
     bb -m bench.analyze tags   --exp NAME [--config C]     ; frequency of result tags"
  (:require [bench.report :as report]
            [clojure.string :as str]))

(def patterns
  "Ordered: the first matching class wins when a result is reduced to a single status."
  [[:reader-error #"(?i)EOF while reading|Unmatched delimiter|Syntax error reading source|Invalid token|Unsupported character|Invalid number:|Map literal must contain an even number|Unsupported escape character|does not read as Clojure"]
   [:compile-error #"Syntax error (?:\([^)]*\) )?(?:compiling|macroexpanding)|Unable to resolve symbol|No such var:|No such namespace:|Could not locate \S+ on classpath|did not conform to spec|Can only recur from tail|requires an even number of forms|CompilerException"]
   ;; "Command timed out" is the shell tool's own limit; "Full report at:" is all that is left of
   ;; an error message when the agent pipes the output through tail
   [:exec-error #"Execution error|ERROR in \(|Exception in thread|Uncaught exception|TEST STALLED in|TEST TIMED OUT in|Evaluation (?:timed out|stalled)|did not finish|Command timed out after|Full report at:"]
   [:test-fail #"FAIL in \(|[1-9]\d* failures, \d+ errors|\d+ failures, [1-9]\d* errors"]
   ;; the condensed reports of clj_test ("… assertions: all passed.") and of the automatic
   ;; verification ("all 6 pass (10 assertions)") are a clean result like the raw summary line
   [:tests-pass #"0 failures, 0 errors|assertions: all passed\.|: all \d+ pass \("]])

(def evaluating-tools
  "Tools whose every call runs project code in a JVM, like `clojure …` through the shell."
  #{"clj_eval" "clj_test" "clojure_eval"})

(def shell-error #"(?m)^(?:bash|sh): .*(?:command not found|No such file or directory|syntax error|unexpected EOF)|unexpected EOF while looking for matching")
(def jvm-command
  "A shell command that executes Clojure code (not `java -version` or `clojure -Spath`); the same
   rule as scripts/tracelib.py `runs_code`."
  #"(?:^|[\s;&|(])(?:clojure|clj)\s+(?:\S+\s+)*?(?:-e\b|-M\S*|-X\S*|-T\S*|-m\b|-i\b|\S+\.clj\b)|(?:^|[\s;&|(])bb\s+(?!--version|--help|-h\b)\S|\blein\s+(?:test|run|repl)\b|\bjava\s+(?:\S+\s+)*(?:-cp|-classpath|-jar)\s")
(def test-report #"(?:FAIL|ERROR) in \(|\d+ failures?, \d+ errors?")
(def bash-edit #"(?:cat|tee)\s*>>?\s*\S+|<<-?\s*['\"]?\w+['\"]?|sed\s+-i|perl\s+-p?i|>>?\s*\S+\.(?:cljc?|cljs|edn)\b|python3?\s+-c|\bmv\s|\bcp\s|git (?:checkout|restore|stash|mv)")

(defn result-tags [{:keys [name args result meta]}]
  (let [text (str result)
        cmd (str (:command args))]
    (cond-> (into #{} (keep (fn [[tag re]] (when (re-find re text) tag))) patterns)
      (:edit-failed meta) (conj (keyword (str "edit-" (clojure.core/name (:edit-failed meta)))))
      (and (= "bash" name) (re-find shell-error text)) (conj :shell-error)
      ;; code ran to its end: only then can the absence of an error message mean anything
      (and (= "bash" name) (re-find jvm-command cmd) (= 0 (:exit meta)) (not (:timed-out meta))) (conj :jvm)
      (and (evaluating-tools name) (not (:stopped meta))) (conj :jvm)
      (re-find test-report text) (conj :test-report)
      (or (and (#{"edit" "write" "clj_replace_form" "clj_insert_form" "file_edit" "file_write" "clojure_edit" "clojure_edit_replace_sexp"} name)
               (not (:edit-failed meta)))
          (and (= "bash" name) (or (:check-status meta) (re-find bash-edit cmd)))) (conj :change)
      (re-find #"TEST STALLED in|TEST TIMED OUT in|Evaluation (?:timed out|stalled)|Command timed out after|did not finish" text) (conj :hang)
      (and (= "bash" name) (re-find bash-edit cmd)) (conj :bash-edit)
      ;; :check-status is one status for edit tools and a list (one per changed file) for the shell
      (or (some #{"repaired"} (let [st (:check-status meta)] (if (coll? st) (map str st) [(str st)])))
          (:code-repaired meta)) (conj :auto-repaired)
      (seq (:check-findings meta)) (conj :diagnostics))))

(defn status
  "The single verification status a tool result establishes, or nil when it says nothing
   about whether the code works."
  [tags]
  (cond (:reader-error tags) :reader-error
        (:compile-error tags) :compile-error
        (:exec-error tags) :exec-error
        (:test-fail tags) :test-fail
        (:tests-pass tags) :ok
        ;; code that ran to its end without any error signature clears an error, but not a
        ;; failing test: only a passing test run does that
        (and (:jvm tags) (not (:shell-error tags))) :ran-clean))

(defn analyse-run
  "Returns {:phases {phase {:turns n :out-tokens n :ms n}}
            :tags {tag n}
            :episodes [{:class fix-phase :from turn :turns n :out-tokens n}]}.
   A turn's cost is attributed to the state the agent was in when it produced that turn."
  [events]
  (let [by-turn (group-by :turn events)
        ;; changed?: has the agent changed a file yet; start?: the task's own failing tests
        ;; (seen before any change) have not passed yet - they are the task, not an error
        steps (loop [ts (sort (keys by-turn)), state :build, changed? false, start? false, acc []]
                (if-let [t (first ts)]
                  (let [evs (get by-turn t)
                        resp (first (filter #(= "response" (:type %)) evs))
                        tools (filter #(= "tool" (:type %)) evs)
                        tool-tags (map result-tags tools)
                        statuses (set (keep status tool-tags))
                        failing-report? (boolean (some #(and (:test-report %) (#{:exec-error :test-fail} (status %))) tool-tags))
                        change-now? (boolean (some :change tool-tags))
                        start? (cond (:ok statuses) false
                                     (and failing-report? (not changed?) (not change-now?)) true
                                     :else start?)
                        ;; within one turn the worst status wins
                        new-status (some statuses [:reader-error :compile-error :exec-error :test-fail :ok :ran-clean])
                        next-state (cond
                                     (nil? new-status) state
                                     (= :ok new-status) :build
                                     (= :ran-clean new-status) (if (#{:fix-test-fail :task-tests} state) state :build)
                                     (and start? failing-report? (#{:exec-error :test-fail} new-status)) :task-tests
                                     :else (keyword (str "fix-" (name new-status))))]
                    (recur (rest ts) next-state (or changed? change-now?) start?
                           (conj acc {:turn t :state state
                                      :out-tokens (or (get-in resp [:usage :completion]) 0)
                                      :ms (+ (or (:wall-ms resp) 0) (reduce + 0 (keep :ms tools)))
                                      :tags (mapcat seq tool-tags)})))
                  acc))]
    {:phases (reduce (fn [m {:keys [state out-tokens ms]}]
                       (-> m
                           (update-in [state :turns] (fnil inc 0))
                           (update-in [state :out-tokens] (fnil + 0) out-tokens)
                           (update-in [state :ms] (fnil + 0) ms)))
                     {} steps)
     :tags (frequencies (mapcat :tags steps))
     ;; an episode still running at the last turn was never cleared: :open?
     :episodes (let [parts (vec (partition-by :state steps))]
                 (->> (map-indexed vector parts)
                      (remove #(#{:build :task-tests} (:state (first (second %)))))
                      (mapv (fn [[i ep]] {:class (:state (first ep)) :from (:turn (first ep))
                                          :turns (count ep) :out-tokens (reduce + (map :out-tokens ep))
                                          :open? (= i (dec (count parts)))}))))}))

(defn load-analysed
  "Runs with their phase analysis. `exp` may name several experiments, comma-separated: their
   runs are pooled (useful for one configuration that ran in two experiments)."
  [exp config]
  (for [exp (str/split exp #",")
        r (report/load-runs exp)
        :when (or (nil? config) (= config (:config r)))
        :let [events (try (report/load-trace exp (:config r) (:task r) (:rep r)) (catch Exception _ nil))]
        :when events]
    (merge r (analyse-run events))))

(def phase-order [:build :task-tests :fix-reader-error :fix-compile-error :fix-exec-error :fix-test-fail])

(defn phases-report [exp config]
  (let [runs (load-analysed exp config)]
    (doseq [[cfg rs] (sort-by key (group-by :config runs))
            :let [n (count rs)
                  total-turns (reduce + (map #(get-in % [:totals :turns] 0) rs))
                  total-out (reduce + (map #(get-in % [:totals :completion-tokens] 0) rs))]]
      (println (format "\n== %s  (%d runs, %d turns, %d output tokens)" cfg n total-turns total-out))
      (println (format "%-20s %8s %7s %10s %7s %9s %12s" "phase" "turns" "share" "out-tok" "share" "runs≥1" "turns/run"))
      (doseq [p phase-order
              :let [turns (reduce + (map #(get-in % [:phases p :turns] 0) rs))
                    out (reduce + (map #(get-in % [:phases p :out-tokens] 0) rs))
                    with (count (filter #(pos? (get-in % [:phases p :turns] 0)) rs))]]
        (println (format "%-20s %8d %6.1f%% %10d %6.1f%% %6d/%-3d %11.1f"
                         (name p) turns (* 100.0 (/ turns (max 1 total-turns)))
                         out (* 100.0 (/ out (max 1 total-out))) with n (/ (double turns) (max 1 n))))))))

(defn episodes-report
  "How long does it take to get out of an error? Fix episodes (consecutive turns with the same
   unresolved error class) per configuration: count, length in turns, and the episodes that
   were still open when the run ended."
  [exp config]
  (doseq [[cfg rs] (sort-by key (group-by :config (load-analysed exp config)))
          :let [eps (for [r rs e (:episodes r)] (assoc e :pass (boolean (:pass r))))]]
    (println (format "\n== %s  (%d runs, %d fix episodes)" cfg (count rs) (count eps)))
    (println (format "%-20s %8s %8s %8s %8s %10s %18s" "class" "episodes" "median" "p90" "max" "> 5 turns" "open at the end"))
    (doseq [[cls es] (sort-by #(.indexOf ^java.util.List phase-order (key %)) (group-by :class eps))
            :let [ts (vec (sort (map :turns es)))
                  q (fn [p] (ts (min (dec (count ts)) (int (* p (count ts))))))
                  open (filter :open? es)]]
      (println (format "%-20s %8d %8d %8d %8d %10d %18s" (name cls) (count es) (q 0.5) (q 0.9) (peek ts)
                       (count (filter #(> % 5) ts))
                       (str (count open) " (" (count (remove :pass open)) " in failed runs)"))))))

(defn runs-report [exp config]
  (println (format "%-12s %-30s %3s %5s %5s | %s" "config" "task" "rep" "pass" "turns" "turns by phase (build / task tests / reader / compile / exec / test)   episodes"))
  (doseq [r (sort-by (juxt :config :task :rep) (load-analysed exp config))]
    (println (format "%-12s %-30s %3d %5s %5d | %s   %s"
                     (:config r) (:task r) (:rep r) (boolean (:pass r)) (get-in r [:totals :turns] 0)
                     (str/join " / " (map #(format "%2d" (get-in r [:phases % :turns] 0)) phase-order))
                     (str/join " " (map (fn [e] (str (subs (name (:class e)) 4) "×" (:turns e))) (:episodes r)))))))

(defn tags-report [exp config]
  (doseq [[cfg rs] (sort-by key (group-by :config (load-analysed exp config)))
          :let [n (count rs)]]
    (println (format "\n== %s (%d runs)" cfg n))
    (println (format "%-22s %8s %10s %10s" "tag" "events" "per run" "runs≥1"))
    (doseq [[tag total] (sort-by (comp - val) (apply merge-with + (map :tags rs)))]
      (println (format "%-22s %8d %10.2f %6d/%-3d" (name tag) total (/ (double total) n)
                       (count (filter #(pos? (get-in % [:tags tag] 0)) rs)) n)))))

(defn -main [cmd & args]
  (let [opts (apply hash-map args)
        exp (get opts "--exp")
        config (get opts "--config")]
    (case cmd
      "phases" (phases-report exp config)
      "episodes" (episodes-report exp config)
      "runs" (runs-report exp config)
      "tags" (tags-report exp config))))
