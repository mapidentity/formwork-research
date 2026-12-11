(ns bench.compare
  "Compare configurations, possibly from different experiments, on the tasks they share.

   Usage: bb -m bench.compare EXP:CONFIG EXP:CONFIG [...] [--by-task]

   The first spec is the reference. Costs are not wall-clock (experiments share one model slot):

     gen-s      generation time as the server reports it
     prompt-s   prompt evaluation time as the server reports it. This one depends on what else
                ran: when another conversation used the slot in between, the cached prefix is
                gone and the whole prompt is evaluated again
     tool-s     time spent inside tools
     compute-s  gen-s + tool-s + the prompt time the run would have needed alone on the server:
                only the tokens added since its previous request, at the measured evaluation
                speed (`prompt-ms-per-token`). This is the cost figure to compare
     measured-s gen-s + prompt-s + tool-s as they happened

   Paired differences are over tasks (mean over tasks of per-task means); the interval is a
   paired t-interval over tasks, which for 8 tasks is wider than a percentile bootstrap."
  (:require [bench.analyze :as analyze]
            [bench.report :as report]
            [clojure.string :as str]))

(def prompt-ms-per-token
  "Prompt evaluation speed of the server, measured on evaluations of more than 2,000 tokens
   (median 0.1635 ms/token, E08 conv traces, 2026-12-11)."
  0.1635)

(defn- alone-prompt-ms
  "Prompt evaluation time of a conversation that has the server to itself: each request
   evaluates only what was added after the previous request and its answer."
  [responses]
  (loop [rs responses, held 0, ms 0.0]
    (if-let [r (first rs)]
      (let [prompt (or (get-in r [:usage :prompt]) 0)
            fresh (max 0 (- prompt held))]
        (recur (rest rs)
               (+ prompt (or (get-in r [:usage :completion]) 0))
               (+ ms (* fresh prompt-ms-per-token))))
      ms)))

(defn- run-metrics [exp r]
  (when-let [events (seq (report/load-trace exp (:config r) (:task r) (:rep r)))]
   (let [responses (filter #(= "response" (:type %)) events)
        gen-ms (reduce + 0.0 (map #(get-in % [:timings :predicted_ms] 0) responses))
        prompt-ms (reduce + 0.0 (map #(get-in % [:timings :prompt_ms] 0) responses))
        phases (:phases (analyze/analyse-run events))
        t (:totals r)]
    {:task (:task r) :rep (:rep r)
     :pass (if (:pass r) 1.0 0.0)
     :turns (double (:turns t 0))
     :out-tok (double (:completion-tokens t 0))
     :think-tok (double (:reasoning-tokens t 0))
     :in-tok (double (:prompt-tokens t 0))
     :max-ctx (double (:max-prompt-tokens t 0))
     :compute-s (/ (+ gen-ms (alone-prompt-ms responses) (:tool-ms t 0)) 1000.0)
     :gen-s (/ gen-ms 1000.0)
     :prompt-s (/ prompt-ms 1000.0)
     :tool-s (/ (:tool-ms t 0) 1000.0)
     :measured-s (/ (+ gen-ms prompt-ms (:tool-ms t 0)) 1000.0)
     :tool-calls (double (:tool-calls t 0))
     :failed-calls (double (:failed-tool-calls t 0))
     :reader-fix-turns (double (get-in phases [:fix-reader-error :turns] 0))
     :compile-fix-turns (double (get-in phases [:fix-compile-error :turns] 0))
     :lint-err (double (- (get-in r [:lint :after :error] 0) (get-in r [:lint :before :error] 0)))
     :lint-warn (double (- (get-in r [:lint :after :warning] 0) (get-in r [:lint :before :warning] 0)))})))

(defn load-spec
  "Runs of one arm. `spec` is EXP:CONFIG, or several of them joined by commas (pooled into one
   arm), optionally named: NAME=EXP:CONFIG,EXP:CONFIG. EXP:CONFIG:rN takes repetitions 1..N only
   (for an experiment whose design was reduced after some further repetitions had been run)."
  [spec]
  (let [[label parts] (if (str/includes? spec "=") (str/split spec #"=" 2) [spec spec])
        runs (vec (for [part (str/split parts #",")
                        :let [[exp config reps] (str/split part #":")
                              max-rep (when reps (parse-long (subs reps 1)))
                              recs (filter #(and (= config (:config %))
                                                 (or (nil? max-rep) (<= (:rep %) max-rep)))
                                           (report/load-runs exp))
                              runs (keep #(run-metrics exp %) recs)]
                        :let [_ (when (< (count runs) (count recs))
                                  (binding [*out* *err*]
                                    (println (format "note: %s: %d of %d runs have no trace and are left out"
                                                     part (- (count recs) (count runs)) (count recs)))))]
                        r runs]
                    r))]
    {:spec label :runs runs}))

(def metrics [:pass :turns :out-tok :think-tok :compute-s :gen-s :tool-s :prompt-s :measured-s :in-tok :max-ctx
              :tool-calls :failed-calls :reader-fix-turns :compile-fix-turns :lint-err :lint-warn])

(defn- mean [xs] (if (seq xs) (/ (reduce + xs) (count xs)) 0.0))

(defn- task-means
  "{task {metric mean-over-reps}}"
  [runs]
  (into {} (for [[task rs] (group-by :task runs)]
             [task (into {} (for [m metrics] [m (mean (map m rs))]))])))

(defn- median [xs]
  (if (seq xs)
    (let [v (vec (sort xs)) n (count v)]
      (if (odd? n) (v (quot n 2)) (/ (+ (v (dec (quot n 2))) (v (quot n 2))) 2.0)))
    0.0))

(def ^:private t-975
  "Two-sided 95% critical values of Student's t by degrees of freedom."
  [nil 12.706 4.303 3.182 2.776 2.571 2.447 2.365 2.306 2.262 2.228 2.201 2.179 2.160 2.145 2.131
   2.120 2.110 2.101 2.093 2.086 2.080 2.074 2.069 2.064 2.060 2.056 2.052 2.048 2.045 2.042])

(defn- t-ci
  "95% paired t-interval of the mean of the differences `xs` (one per task)."
  [xs]
  (let [n (count xs)]
    (if (< n 2)
      [##-Inf ##Inf]
      (let [m (mean xs)
            sd (Math/sqrt (/ (reduce + (map #(let [d (- % m)] (* d d)) xs)) (dec n)))
            t (if (<= (dec n) 30) (t-975 (dec n)) 2.0)
            h (* t (/ sd (Math/sqrt n)))]
        [(- m h) (+ m h)]))))

(defn- perm-p
  "Two-sided p-value of the observed difference (mean over tasks of the per-task mean
   difference) when the configuration labels are reassigned at random within each task.
   Uses every run, and asks about these tasks only: is there an effect here at all?"
  [ref-runs other-runs tasks m draws]
  (let [by-a (group-by :task ref-runs)
        by-b (group-by :task other-runs)
        strata (vec (for [t tasks] [(mapv m (by-a t)) (mapv m (by-b t))]))
        stat (fn [strata] (mean (map (fn [[a b]] (- (mean b) (mean a))) strata)))
        obs (Math/abs (double (stat strata)))
        rng (java.util.Random. 7)
        draw (fn []
               (stat (map (fn [[a b]]
                            (let [all (java.util.ArrayList. ^java.util.Collection (into a b))]
                              (java.util.Collections/shuffle all rng)
                              (let [v (vec all)] [(subvec v 0 (count a)) (subvec v (count a))])))
                          strata)))
        hits (count (filter (fn [_] (>= (Math/abs (double (draw))) (- obs 1e-12))) (range draws)))]
    (/ (inc hits) (double (inc draws)))))

(def perm-metrics [:pass :turns :out-tok :compute-s :gen-s :tool-s :reader-fix-turns])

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
      (println "\npaired difference vs" (:spec (first loaded)) "(mean over tasks of per-task means; 95% paired t-interval over tasks; * = interval excludes 0)")
      (println (format "%-18s %s" "metric" (str/join " " (map #(format "%34s" (:spec %)) (rest loaded)))))
      (doseq [m metrics]
        (println (format "%-18s %s" (name m)
                         (str/join " "
                                   (for [t (rest tm)
                                         :let [diffs (map #(- (get-in t [% m]) (get-in (first tm) [% m])) tasks)
                                               d (mean diffs)
                                               [lo hi] (t-ci diffs)
                                               base (mean (map #(get-in (first tm) [% m]) tasks))
                                               scale (if (= m :pass) 100.0 1.0)]]
                                     (format "%34s" (str (format "%+.2f" (* scale d))
                                                         (when (and (not= m :pass) (pos? base)) (format " (%+.0f%%)" (* 100.0 (/ d base))))
                                                         (format " [%+.2f,%+.2f]" (* scale lo) (* scale hi))
                                                         (if (or (pos? lo) (neg? hi)) " *" "")))))))))
    (when (> (count loaded) 1)
      (println "\npermutation p vs" (:spec (first loaded)) "(configuration labels shuffled within each task, 5,000 draws, two-sided; uses every run)")
      (println (format "%-18s %s" "metric" (str/join " " (map #(format "%22s" (:spec %)) (rest loaded)))))
      (doseq [m perm-metrics]
        (println (format "%-18s %s" (name m)
                         (str/join " " (for [l (rest loaded)]
                                         (format "%22s" (format "%.3f" (perm-p (:runs (first loaded)) (:runs l) tasks m 5000)))))))))
    ;; means of costs are carried by a few long runs; the medians show the typical run
    (println "\nmedian over runs")
    (println (format "%-18s %s" "metric" (str/join " " (map #(format "%22s" (:spec %)) loaded))))
    (doseq [m [:turns :out-tok :compute-s :gen-s :tool-s]]
      (println (format "%-18s %s" (name m)
                       (str/join " " (for [l loaded] (format "%22s" (fmt m (median (map m (:runs l))))))))))
    (when by-task
      (doseq [m [:pass :turns :out-tok :compute-s :reader-fix-turns]]
        (println (str "\n" (name m) " by task"))
        (doseq [task tasks]
          (println (format "  %-30s %s" task (str/join " " (for [t tm] (format "%12s" (fmt m (get-in t [task m]))))))))))))

(defn -main [& args]
  (require 'clojure.set)
  (let [specs (remove #(str/starts-with? % "--") args)]
    (compare-specs specs {:by-task (some #{"--by-task"} args)})))
