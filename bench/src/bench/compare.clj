(ns bench.compare
  "Compare configurations, possibly from different experiments, on the tasks they share.

   Usage: bb -m bench.compare EXP:CONFIG EXP:CONFIG [...] [--by-task]

   The first spec is the reference. Costs are contention-free: `compute-s` is the server's own
   prompt+generation time plus tool time, not wall-clock (experiments share one model slot)."
  (:require [bench.analyze :as analyze]
            [bench.report :as report]
            [clojure.string :as str]))

(defn- run-metrics [exp r]
  (let [events (report/load-trace exp (:config r) (:task r) (:rep r))
        responses (filter #(= "response" (:type %)) events)
        llm-ms (reduce + 0.0 (map #(+ (get-in % [:timings :predicted_ms] 0) (get-in % [:timings :prompt_ms] 0)) responses))
        phases (:phases (analyze/analyse-run events))
        t (:totals r)]
    {:task (:task r) :rep (:rep r)
     :pass (if (:pass r) 1.0 0.0)
     :turns (double (:turns t 0))
     :out-tok (double (:completion-tokens t 0))
     :think-tok (double (:reasoning-tokens t 0))
     :in-tok (double (:prompt-tokens t 0))
     :max-ctx (double (:max-prompt-tokens t 0))
     :compute-s (/ (+ llm-ms (:tool-ms t 0)) 1000.0)
     :tool-calls (double (:tool-calls t 0))
     :failed-calls (double (:failed-tool-calls t 0))
     :reader-fix-turns (double (get-in phases [:fix-reader-error :turns] 0))
     :compile-fix-turns (double (get-in phases [:fix-compile-error :turns] 0))
     :lint-err (double (- (get-in r [:lint :after :error] 0) (get-in r [:lint :before :error] 0)))
     :lint-warn (double (- (get-in r [:lint :after :warning] 0) (get-in r [:lint :before :warning] 0)))}))

(defn load-spec [spec]
  (let [[exp config] (str/split spec #":")]
    {:spec spec
     :runs (vec (for [r (report/load-runs exp) :when (= config (:config r))] (run-metrics exp r)))}))

(def metrics [:pass :turns :out-tok :think-tok :compute-s :in-tok :max-ctx :tool-calls :failed-calls
              :reader-fix-turns :compile-fix-turns :lint-err :lint-warn])

(defn- mean [xs] (if (seq xs) (/ (reduce + xs) (count xs)) 0.0))

(defn- task-means
  "{task {metric mean-over-reps}}"
  [runs]
  (into {} (for [[task rs] (group-by :task runs)]
             [task (into {} (for [m metrics] [m (mean (map m rs))]))])))

(defn- bootstrap-ci
  "95% percentile bootstrap CI of the mean of `xs` (resampling tasks)."
  [xs]
  (let [n (count xs)
        v (vec xs)
        rng (java.util.Random. 42)
        means (sort (repeatedly 4000 #(mean (repeatedly n (fn [] (nth v (.nextInt rng n)))))))]
    [(nth means 100) (nth means 3899)]))

(defn- fmt [m x]
  (case m
    :pass (format "%.1f%%" (* 100.0 x))
    (:out-tok :think-tok :in-tok :max-ctx) (format "%.0f" x)
    (format "%.2f" x)))

(defn compare-specs [specs {:keys [by-task]}]
  (let [loaded (mapv load-spec specs)
        shared (apply clojure.set/intersection (map #(set (map :task (:runs %))) loaded))
        loaded (mapv (fn [l] (update l :runs (fn [rs] (filterv #(shared (:task %)) rs)))) loaded)
        tm (mapv #(task-means (:runs %)) loaded)
        tasks (sort shared)]
    (println (count tasks) "shared tasks;" (str/join ", " (map #(str (:spec %) " n=" (count (:runs %))) loaded)))
    (println)
    (println (format "%-18s %s" "metric (task-mean)" (str/join " " (map #(format "%22s" (:spec %)) loaded))))
    (doseq [m metrics]
      (println (format "%-18s %s" (name m)
                       (str/join " " (for [t tm] (format "%22s" (fmt m (mean (map #(get-in t [% m]) tasks)))))))))
    (when (> (count loaded) 1)
      (println "\npaired difference vs" (:spec (first loaded)) "(mean over tasks of per-task means; 95% bootstrap CI over tasks; * = CI excludes 0)")
      (println (format "%-18s %s" "metric" (str/join " " (map #(format "%34s" (:spec %)) (rest loaded)))))
      (doseq [m metrics]
        (println (format "%-18s %s" (name m)
                         (str/join " "
                                   (for [t (rest tm)
                                         :let [diffs (map #(- (get-in t [% m]) (get-in (first tm) [% m])) tasks)
                                               d (mean diffs)
                                               [lo hi] (bootstrap-ci diffs)
                                               base (mean (map #(get-in (first tm) [% m]) tasks))
                                               scale (if (= m :pass) 100.0 1.0)]]
                                     (format "%34s" (str (format "%+.2f" (* scale d))
                                                         (when (and (not= m :pass) (pos? base)) (format " (%+.0f%%)" (* 100.0 (/ d base))))
                                                         (format " [%+.2f,%+.2f]" (* scale lo) (* scale hi))
                                                         (if (or (pos? lo) (neg? hi)) " *" "")))))))))
    (when by-task
      (doseq [m [:pass :turns :out-tok :compute-s :reader-fix-turns]]
        (println (str "\n" (name m) " by task"))
        (doseq [task tasks]
          (println (format "  %-30s %s" task (str/join " " (for [t tm] (format "%12s" (fmt m (get-in t [task m]))))))))))))

(defn -main [& args]
  (require 'clojure.set)
  (let [specs (remove #(str/starts-with? % "--") args)]
    (compare-specs specs {:by-task (some #{"--by-task"} args)})))
