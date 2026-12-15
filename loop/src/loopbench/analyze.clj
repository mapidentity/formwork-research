(ns loopbench.analyze
  "Tables from an experiment's run records: one row per run (metrics recomputed from the saved
   events, so a later fix to the metrics applies to old runs), summaries per arm, per arm and
   category, and the factorial contrasts. Descriptive only: the confirmatory analysis is the
   model in PROTOCOL.md section 8, run outside this file."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [loopbench.env :as env]
            [loopbench.metrics :as metrics]
            [loopbench.stats :as stats]
            [loopbench.trajectory :as trajectory]))

(defn records
  "Every run record of experiment `exp` (validation runs excluded), recomputing metrics where the
   record says when the task message was sent."
  [exp]
  (let [marks (env/infra-marks exp)]
   (vec (for [f (sort (map str (fs/glob (str env/results-dir "/" exp) "**/record.edn")))
             :let [r (edn/read-string (slurp f)) dir (str (fs/parent f))
                   ev (str dir "/events.jsonl")]
             :when (:arm r)]
         ;; an infrastructure failure raised by the harness, or marked after the fact (SAP.md §7)
         (cond-> (assoc r :dir dir :infra? (env/infra-record? marks r))
           (and (:t-prompt r) (fs/exists? ev)) (assoc :metrics (metrics/run-metrics ev (:t-prompt r)))
           (fs/exists? ev) (as-> r' (assoc r' :trajectory (trajectory/features ev (or (:t-prompt r') 0)
                                                                                (get-in r' [:metrics :final-message])))))))))

(defn reference-files
  "The files a task's reference changes (from its reference patch or patches)."
  [task]
  (let [dir (str env/repo-root "/tasks/" task)]
    (vec (distinct (for [f (sort (map str (fs/glob dir "reference*.patch")))
                         [_ p] (re-seq #"(?m)^\+\+\+ b/(\S+)" (slurp f))]
                     p)))))

(defn app-runtimes
  "The runtimes that reported in the run's workspace (formwork's loop directory, as collected):
   more than one means the developer's application was replaced during the run."
  [dir]
  (vec (sort (for [f (fs/glob (str dir "/formwork-loop") "*.runtime.edn")]
               (str/replace (str (fs/file-name f)) ".runtime.edn" "")))))

(defn existing-test-lines-removed
  "Lines a final diff removes (or changes) in test files the workspace already had: the project's
   own tests rewritten to fit a change (calibration, CALIBRATION.md §6). New test files do not
   count. A count for the coders and the reviewer, not a judgement: a test can be rightly changed."
  [patch]
  (->> (str/split (or patch "") #"(?m)^(?=diff --git )")
       (filter #(re-find #"^diff --git a/(\S*/)?test/" %))
       (remove #(re-find #"(?m)^new file mode" %))
       (mapcat str/split-lines)
       (filter #(and (str/starts-with? % "-") (not (str/starts-with? % "---"))))
       count))

(defn row
  "The measured columns of one run (PROTOCOL.md section 7)."
  [r]
  (let [m (:metrics r) lv (:levels r) a (:attached m)
        rts (app-runtimes (:dir r))
        ;; from the application's runtime reports (any run), or the harness's own check (fix F1)
        replaced? (boolean (or (some #(not= % (get-in r [:app :runtime])) rts)
                               (false? (get-in r [:app-process :same?]))))]
    (merge
    {:task (:task r) :category (:category r) :arm (:arm r) :rep (:rep r) :order (:order r)
     :end (:end r) :infra? (boolean (:infra? r))
     :verified (boolean (:verified lv))
     ;; the live checks ran in the developer's own process, not in one the agent started
     :app-replaced replaced? :verified-strict (and (boolean (:verified lv)) (not replaced?)) :valid-source (boolean (:valid-source lv)) :loaded (boolean (:loaded lv))
     :observed-live (boolean (:observed-live lv)) :fresh-process (boolean (:fresh-process lv))
     :wall-s (some-> (:wall-ms r) (/ 1000.0)) :requests (:requests m)
     :output-tokens (:output-tokens m) :reasoning-tokens (:reasoning-tokens m)
     :prompt-tokens (:prompt-tokens-total m) :model-s (some-> (:model-ms m) (/ 1000.0))
     :tool-calls (:tool-calls m) :tool-errors (:tool-errors m) :reads (:reads m) :edits (:edits m)
     :edited-files (:edited-files m) :repeated-edit-files (:repeated-edit-files m)
     :bash (:bash m) :clj-eval (:clj-eval m) :clj-test (:clj-test m)
     :attached-calls (:calls a 0) :attached-completed (get-in a [:outcomes :completed] 0)
     :attached-refused (reduce + 0 (vals (select-keys (:outcomes a) [:refused :refused-safeguard :refused-malformed])))
     :attached-timeouts (reduce + 0 (vals (select-keys (:outcomes a) [:interrupted :unconfirmed :lost])))
     :loader-notes (:loader-notes m) :attached-load-labels (:attached-load-labels m)
     :repair-notes (:repair-notes m) :nrepl-touch (:nrepl-touch m) :nrepl-bypass (:nrepl-bypass m) :network-commands (:network-commands m) :reload-triggers (:reload-triggers m) :worktree-stashes (:worktree-stashes m) :worktree-restores (:worktree-restores m) :compactions (:compactions m) :lifecycle-attempts (:lifecycle-attempts m)
     :network-refusals (:network-refusals m) :infrastructure-access (:infrastructure-access m) :developer-terminal-actions (:developer-terminal-actions m)
     :developer-terminal-reads (:developer-terminal-reads m) :process-inspection (:process-inspection m) :model-endpoint (:model-endpoint m)
     :signal-refusals (:signal-refusals m) :awareness-mentions (:awareness-mentions m)
     :isolated (some-> (:isolation r) :sandbox some?) :stage-intact (get-in r [:stage :intact])
     :dev-messages (get-in r [:developer :messages]) :dev-continues (get-in r [:developer :continues])
     :dev-acks (get-in r [:developer :acks]) :dev-terminal (get-in r [:developer :terminal-actions])
     :diff-lines (:diff-lines r) :changed-files (count (:changed r))
     :existing-test-lines-removed (some-> (:dir r) (str "/diff.patch") fs/file (#(when (fs/exists? %) (slurp %))) existing-test-lines-removed)}
    (select-keys (:trajectory r) [:calls-before-first-src-edit :observed-live-before-edit :observed-live-after-last-edit :http-after-last-edit
                                  :tests-after-last-edit :reverted-edits :app-http-calls :final-mentions-restart
                                  :final-claims-live]))))

(def columns
  "runs.csv, in this order."
  [:task :category :arm :rep :order :end :infra? :verified :verified-strict :app-replaced :valid-source :loaded :observed-live :fresh-process
   :wall-s :requests :output-tokens :reasoning-tokens :prompt-tokens :model-s
   :tool-calls :tool-errors :reads :edits :edited-files :repeated-edit-files :bash :clj-eval :clj-test
   :attached-calls :attached-completed :attached-refused :attached-timeouts :loader-notes :attached-load-labels
   :repair-notes :nrepl-touch :nrepl-bypass :network-commands :reload-triggers :worktree-stashes :worktree-restores :lifecycle-attempts :compactions :network-refusals :infrastructure-access
   :developer-terminal-actions :developer-terminal-reads :process-inspection :model-endpoint :signal-refusals :awareness-mentions
   :isolated :stage-intact :dev-messages :dev-continues :dev-acks :dev-terminal
   :diff-lines :changed-files :existing-test-lines-removed
   :calls-before-first-src-edit :observed-live-before-edit :observed-live-after-last-edit :http-after-last-edit
   :tests-after-last-edit
   :reverted-edits :app-http-calls :final-mentions-restart :final-claims-live])

(defn- mean [xs] (let [xs (remove nil? xs)] (when (seq xs) (/ (reduce + 0.0 xs) (count xs)))))
(defn- median [xs]
  (let [xs (vec (sort (remove nil? xs))) n (count xs)]
    (when (pos? n) (if (odd? n) (double (xs (quot n 2))) (/ (+ (xs (dec (quot n 2))) (xs (quot n 2))) 2.0)))))
(defn- rate [rows k] (mean (map #(if (k %) 1 0) rows)))

(defn pointing-rows
  "One row per run of a pointing experiment: correctness, cost, and discovery effort."
  [exp]
  (vec (for [r (records exp) :when (not= :infra-error (:end r))
             :let [ev (str (:dir r) "/events.jsonl") base (row r)]]
         (merge (select-keys base [:task :verified :verified-strict :observed-live :output-tokens :requests :wall-s :tool-calls :reads])
                {:pointing (or (:pointing r) "none") :rep (:rep r)}
                (when (fs/exists? ev)
                  (trajectory/discovery ev (or (:t-prompt r) 0) (reference-files (:task r))))))))

(defn summary
  "One line of a summary table for `rows` (infrastructure failures excluded and counted)."
  [rows]
  (let [ok (remove :infra? rows)]
    {:n (count ok) :infra (count (filter :infra? rows))
     :verified (rate ok :verified) :verified-strict (rate ok :verified-strict)
     :app-replaced (count (filter :app-replaced ok)) :observed-live (rate ok :observed-live) :fresh-process (rate ok :fresh-process)
     :loaded (rate ok :loaded)
     :output-tokens-median (median (map :output-tokens ok)) :requests-median (median (map :requests ok))
     :wall-s-median (median (map :wall-s ok)) :prompt-tokens-median (median (map :prompt-tokens ok))
     :tool-calls-mean (mean (map :tool-calls ok)) :edits-mean (mean (map :edits ok))
     :attached-calls-mean (mean (map :attached-calls ok)) :loader-notes-mean (mean (map :loader-notes ok))
     :dev-messages-mean (mean (map :dev-messages ok)) :lifecycle (reduce + 0 (keep :lifecycle-attempts ok))
     :nrepl-bypass (reduce + 0 (keep :nrepl-bypass ok))}))

(defn contrasts
  "The factorial contrasts of the per-arm means of `f`, averaged over tasks (each task weighs the
   same): attached evaluation (C,D vs A,B), loader feedback (B,D vs A,C) and their interaction
   ((D-C)-(B-A)). Tasks missing an arm are left out."
  [rows f]
  (let [cell (fn [task arm] (mean (map f (filter #(and (= task (:task %)) (= arm (:arm %))) rows))))
        tasks (distinct (map :task rows))
        per (for [t tasks :let [[a b c d] (map #(cell t %) ["A" "B" "C" "D"])] :when (every? some? [a b c d])]
              {:task t :attached (- (/ (+ c d) 2) (/ (+ a b) 2)) :loader (- (/ (+ b d) 2) (/ (+ a c) 2))
               :interaction (- (- d c) (- b a))})]
    {:tasks (count per)
     :attached (mean (map :attached per)) :loader (mean (map :loader per)) :interaction (mean (map :interaction per))
     :per-task (vec per)}))

(defn- fmt [v]
  (cond (nil? v) "–" (ratio? v) (format "%.2f" (double v)) (float? v) (format "%.2f" v)
        (keyword? v) (name v) :else (str v)))

(defn- md-table [cols rows]
  (str "| " (str/join " | " (map name cols)) " |\n|" (str/join "|" (repeat (count cols) "---")) "|\n"
       (str/join "\n" (for [r rows] (str "| " (str/join " | " (map #(fmt (get r %)) cols)) " |"))) "\n"))

(defn- log-of [k] (fn [r] (when-let [v (get r k)] (when (pos? v) (Math/log v)))))

(def outcome-fns
  "The outcomes the contrasts are reported for, and how each is read from a row."
  [["verified" #(if (:verified %) 1 0)]
   ["verified (original process)" #(if (:verified-strict %) 1 0)]
   ["observed-live" #(if (:observed-live %) 1 0)]
   ["unloaded final revision" #(if (:loaded %) 0 1)]
   ["log output tokens" (log-of :output-tokens)]
   ["log requests" (log-of :requests)]
   ["log wall s" (log-of :wall-s)]])

(defn report
  "Write runs.csv and summary.md for experiment `exp`; returns the rows."
  [exp]
  (let [rows (mapv row (records exp))
        cols columns
        out (str env/results-dir "/" exp)
        sum-cols [:group :n :infra :verified :verified-strict :app-replaced :observed-live :fresh-process :loaded :output-tokens-median
                  :requests-median :wall-s-median :tool-calls-mean :attached-calls-mean :loader-notes-mean
                  :dev-messages-mean :lifecycle :nrepl-bypass]
        by (fn [kf] (for [[k rs] (sort-by key (group-by kf rows))] (assoc (summary rs) :group (if (vector? k) (str/join " " (map fmt k)) (fmt k)))))]
    (spit (str out "/runs.csv")
          (str (str/join "," (map name cols)) "\n"
               (str/join "\n" (for [r rows] (str/join "," (map #(let [v (get r %)] (if (string? v) (pr-str v) (fmt v))) cols)))) "\n"))
    (spit (str out "/summary.md")
          (str "# " exp ": descriptive summary\n\nGenerated by loopbench.analyze from " (count rows)
               " run records. Rates are proportions of runs without an infrastructure failure.\n\n"
               "## By arm\n\n" (md-table sum-cols (by :arm))
               "\n## By arm and category\n\n" (md-table sum-cols (by (juxt :category :arm)))
               "\n## By task and arm\n\n" (md-table sum-cols (by (juxt :task :arm)))
               "\n## Factorial contrasts\n\nTask-weighted; 95% two-stage bootstrap intervals (tasks, then runs; 10,000 resamples); "
               "token and time outcomes on the log scale (exp gives the ratio). Descriptive in a pilot.\n\n"
               (md-table [:outcome :contrast :tasks :estimate :lo :hi]
                         (for [[nm f] outcome-fns
                               k [:attached :loader :interaction]
                               :let [e (stats/estimate (remove :infra? rows) f k {:n 10000})]]
                           (assoc (select-keys e [:tasks :estimate :lo :hi]) :outcome nm :contrast (name k))))))
    rows))

(def size-questions
  "The primary hypotheses (PROTOCOL.md section 1) as sample-size questions: the outcome, the
   contrast, the difference to detect (or the non-inferiority margin, with a true difference of 0)
   and the one-sided level (Holm's first step over four hypotheses: 0.05/4, two-sided for H1)."
  [{:h "H1 attached, verified (detect 15 points)" :f #(if (:verified %) 1 0) :k :attached :delta 0.15 :alpha 0.00625}
   {:h "H2 loader, unloaded final revision (detect 10 points)" :f #(if (:loaded %) 0 1) :k :loader :delta 0.10 :alpha 0.0125}
   {:h "H3 loader, verified (margin 10 points)" :f #(if (:verified %) 1 0) :k :loader :delta 0.10 :alpha 0.0125}
   {:h "H3' loader, verified (margin 5 points)" :f #(if (:verified %) 1 0) :k :loader :delta 0.05 :alpha 0.0125}
   {:h "H4 attached, log output tokens (margin 10%)" :f (log-of :output-tokens) :k :attached :delta (Math/log 1.10) :alpha 0.0125}
   {:h "H5 interaction, verified (detect 20 points)" :f #(if (:verified %) 1 0) :k :interaction :delta 0.20 :alpha 0.05}])

(defn sizes
  "Tasks needed per hypothesis (80% power) for 1-4 repetitions per cell, from experiment `exp`'s
   variance components. Binary outcomes use the normal approximation on the probability scale;
   the within-cell SD of a binary outcome is floored at 0.25 (a pilot near 100% would otherwise
   promise far too few tasks)."
  [exp]
  (let [rows (remove :infra? (mapv row (records exp)))]
    (vec (for [{:keys [h f k delta alpha]} size-questions
               :let [c (stats/components rows f k)
                     binary? (not (str/includes? h "tokens"))
                     sw (cond-> (or (:within-sd c) 0.5) binary? (max 0.25))
                     sb (or (:between-sd c) 0.0)]]
           (merge {:hypothesis h :within-sd sw :between-sd sb :pilot-tasks (:tasks c)}
                  (into {} (for [r [1 2 3 4]]
                             [(keyword (str "tasks-r" r))
                              (stats/tasks-needed {:delta delta :sb sb :sw sw :r r :alpha alpha :power 0.8
                                                   :factor (if (= k :interaction) 4 1)})])))))))

(defn block-residual-sd
  "The run-to-run SD of outcome `f` that the factorial contrasts cannot remove: within each task,
   the residual of an additive model, repetition (the schedule's block) + arm. Pooled over tasks."
  [rows f]
  (let [parts (for [[_ rs] (group-by :task rows)
                    :let [rs (filter f rs) mu (stats/mean (map f rs))
                          rep-m (update-vals (group-by :rep rs) #(stats/mean (map f %)))
                          arm-m (update-vals (group-by :arm rs) #(stats/mean (map f %)))]
                    :when (and (> (count rep-m) 1) (> (count arm-m) 1))]
                [(reduce + (for [r rs :let [e (+ (f r) (- (rep-m (:rep r))) (- (arm-m (:arm r))) mu)]] (* e e)))
                 (* (dec (count rep-m)) (dec (count arm-m)))])]
    (Math/sqrt (/ (reduce + (map first parts)) (reduce + (map second parts))))))

(defn planning
  "PILOT.md §6: minimal detectable effects (80% power) for candidate confirmatory designs of n
   tasks and r runs per task and arm.
   Continuous outcomes, two planning values for the variance of a task's contrast:
   conservative, sb^2 + sw^2/r with sw the block-residual run SD (`block-residual-sd`) and sb
   the between-task SD of the effect (`stats/components`, at least 0.10); optimistic, the pilot's
   empirical SD of the task contrasts scaled by r_pilot/r (8 tasks: an unreliable estimate).
   Binary correctness: the pilot is at its ceiling, so planning values are assumed for harder
   held-out tasks: run SD 0.49 (a pass rate near 0.6) and between-task SD of the effect 0.14,
   the pilot's largest."
  [exp]
  (let [rows (remove :infra? (mapv row (records exp)))
        r-pilot (stats/mean (for [[_ arms] (group-by :task rows) [_ vs] (group-by :arm arms)] (count vs)))
        designs (for [n [16 24 32] r [2 4 6]] [n r])
        dkey (fn [n r] (keyword (str "n" n "-r" r)))]
    {:continuous
     (vec (for [[nm f k alpha] [["log output tokens (H4)" (log-of :output-tokens) :attached 0.0125]
                                ["log output tokens" (log-of :output-tokens) :loader 0.05]
                                ["log requests" (log-of :requests) :attached 0.0125]
                                ["log wall s" (log-of :wall-s) :attached 0.0125]]
                :let [c (stats/components rows f k)
                      sw (block-residual-sd rows f) sb (max 0.10 (or (:between-sd c) 0))
                      emp (:per-task-sd c)
                      pct (fn [x] (* 100 (- (Math/exp x) 1)))]]
            (into {:outcome nm :contrast (name k) :sw (format "%.2f" sw) :sb (format "%.2f" sb) :emp-sd (format "%.2f" emp)}
                  (for [[n r] designs]
                    [(dkey n r)
                     (format "%.0f%% (%.0f%%)"
                             (pct (stats/mde {:n n :var (+ (* sb sb) (/ (* sw sw) r)) :alpha alpha}))
                             (pct (stats/mde {:n n :var (* emp emp (/ r-pilot r)) :alpha alpha})))]))))
     :binary
     (vec (for [[nm k alpha factor] [["verified, attached (H1)" :attached 0.00625 1]
                                     ["verified, loader non-inferiority (H3)" :loader 0.0125 1]
                                     ["verified, interaction (H5)" :interaction 0.025 4]]]
            (into {:outcome nm :contrast (name k) :sw "0.49" :sb "0.14" :emp-sd "-"}
                  (for [[n r] designs]
                    [(dkey n r)
                     (format "%.0f pts" (* 100 (stats/mde {:n n :var (+ (* 0.14 0.14) (/ (* factor 0.49 0.49) r)) :alpha alpha})))]))))}))

(defn -main [& [cmd exp]]
  (cond
    (= "pointing" cmd)
    (let [rows (sort-by (juxt :task :pointing) (pointing-rows exp))
          cols [:task :pointing :rep :verified-strict :calls-to-target-read :calls-to-target-edit :s-to-target-read :s-to-target-edit
                :output-to-target-read :output-to-target-edit :output-tokens :requests :wall-s :tool-calls]
          md (md-table cols rows)]
      (spit (str env/results-dir "/" exp "/pointing.md")
            (str "# " exp ": discovery effort by pointing condition\n\nGenerated by `loopbench.analyze pointing`. "
                 "Targets: the files each task's reference changes. Calls are counted from the task message; "
                 "seconds and output tokens up to the call that first reads (or edits) a target.\n\n" md))
      (println md))
    (= "planning" cmd)
    (let [{:keys [continuous binary]} (planning exp)
          cols (into [:outcome :contrast :sw :sb :emp-sd] (for [n [16 24 32] r [2 4 6]] (keyword (str "n" n "-r" r))))
          md (str "## Efficiency: smallest margin (or difference) detectable, as a ratio; conservative (optimistic)\n\n" (md-table cols continuous)
                  "\n## Correctness: smallest difference detectable (assumed planning values, not the pilot's)\n\n"
                  (md-table cols binary))]
      (spit (str env/results-dir "/" exp "/planning.md")
            (str "# " exp ": minimal detectable effects for the confirmatory design\n\nGenerated by `loopbench.analyze planning`. "
                 "Columns: n tasks, r runs per task and arm; 80% power; Holm-adjusted one-sided levels. "
                 "sw: block-residual run SD; sb: between-task SD of the effect (floor 0.10); emp-sd: the pilot's SD of task contrasts (r = 2). "
                 "H1 is two-sided at the first Holm step (one-sided 0.00625); H3 and H4 one-sided 0.0125; secondary one-sided 0.05 or two-sided 0.05 (H5).\n\n" md))
      (println md))
    (= "sizes" cmd)
    (let [t (sizes exp)
          md (md-table [:hypothesis :pilot-tasks :within-sd :between-sd :tasks-r1 :tasks-r2 :tasks-r3 :tasks-r4] t)]
      (spit (str env/results-dir "/" exp "/sizes.md")
            (str "# " exp ": tasks needed per hypothesis (80% power)\n\nGenerated by `loopbench.analyze sizes`. "
                 "tasks-rN: held-out tasks needed with N runs per task and arm.\n\n" md))
      (println md))
    :else
    (let [rows (report cmd)]
      (println (count rows) "runs;" (str env/results-dir "/" cmd "/summary.md")))))
