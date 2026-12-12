(ns bench.report
  "Aggregate experiment results.

   Usage:
     bb -m bench.report summary  --exp NAME [--by task|category]
     bb -m bench.report failures --exp NAME [--config C]      ; failed tool calls, grouped
     bb -m bench.report runs     --exp NAME [--config C]      ; one line per run"
  (:require [babashka.fs :as fs]
            [bench.paths :as paths]
            [cheshire.core :as json]
            [clojure.java.io :as io]
            [clojure.pprint :as pp]
            [clojure.string :as str]))

(def results-root (or (System/getenv "BENCH_RESULTS") (paths/path "results")))

(defn load-runs [exp]
  (let [f (str (fs/path results-root exp "runs.jsonl"))]
    (when (fs/exists? f)
      (with-open [r (io/reader f)]
        (->> (line-seq r)
             (map #(json/parse-string % true))
             ;; keep the latest record per (config, task, rep)
             (reduce (fn [m r] (assoc m [(:config r) (:task r) (:rep r)] r)) {})
             vals
             (sort-by (juxt :config :task :rep))
             vec)))))

(defn mean [xs] (if (seq xs) (/ (reduce + 0.0 xs) (count xs)) 0.0))
(defn median [xs]
  (if (seq xs)
    (let [s (vec (sort xs)) n (count s)]
      (if (odd? n) (double (s (quot n 2))) (/ (+ (s (quot n 2)) (s (dec (quot n 2)))) 2.0)))
    0.0))
(defn r1 [x] (/ (Math/round (* 10.0 (double x))) 10.0))

(defn wilson
  "95% Wilson score interval for k successes out of n, as [lo hi] percentages."
  [k n]
  (if (zero? n)
    [0.0 0.0]
    (let [z 1.96 p (/ (double k) n)
          d (+ 1 (/ (* z z) n))
          c (/ (+ p (/ (* z z) (* 2 n))) d)
          h (/ (* z (Math/sqrt (+ (/ (* p (- 1 p)) n) (/ (* z z) (* 4.0 n n))))) d)]
      [(r1 (* 100 (max 0.0 (- c h)))) (r1 (* 100 (min 1.0 (+ c h))))])))

(defn aggregate [runs]
  (let [n (count runs)
        passed (filter :pass runs)
        k (count passed)
        t (fn [f] (keep #(f (:totals %)) runs))
        sum (fn [f] (reduce + 0 (t f)))
        out-tok (sum :completion-tokens)
        in-tok (sum :prompt-tokens)
        secs (/ (reduce + 0 (keep :agent-ms runs)) 1000.0)]
    (array-map
     :n n
     :pass k
     :pass% (r1 (* 100.0 (/ k (max 1 n))))
     :ci95 (wilson k n)
     :turns (r1 (mean (t :turns)))
     :tool-calls (r1 (mean (t :tool-calls)))
     :failed-calls (r1 (mean (t :failed-tool-calls)))
     :edits (r1 (mean (t :edit-calls)))
     :failed-edits (r1 (mean (t :failed-edits)))
     :out-tok (Math/round (mean (t :completion-tokens)))
     :think-tok (Math/round (mean (t :reasoning-tokens)))
     :in-tok (Math/round (mean (t :prompt-tokens)))
     :max-ctx (Math/round (mean (t :max-prompt-tokens)))
     :secs (r1 (/ secs (max 1 n)))
     :lint-err (r1 (mean (map #(- (get-in % [:lint :after :error] 0) (get-in % [:lint :before :error] 0)) runs)))
     :lint-warn (r1 (mean (map #(- (get-in % [:lint :after :warning] 0) (get-in % [:lint :before :warning] 0)) runs)))
     :diff-lines (r1 (mean (map #(+ (get-in % [:diff :lines-added] 0) (get-in % [:diff :lines-removed] 0)) runs)))
     ;; cost-normalised: failed runs are included in the cost
     :out-tok/pass (when (pos? k) (Math/round (/ (double out-tok) k)))
     :in-tok/pass (when (pos? k) (Math/round (/ (double in-tok) k)))
     :secs/pass (when (pos? k) (r1 (/ secs k)))
     :outcomes (frequencies (map :outcome runs)))))

(defn print-table [rows]
  (when (seq rows)
    (pp/print-table (keys (first rows)) rows)))

(defn summary [exp by]
  (let [runs (load-runs exp)
        keyfn (case by
                "task" (juxt :config :task)
                "category" (juxt :config :category)
                (juxt :config))]
    (print-table
     (for [[k rs] (sort-by key (group-by keyfn runs))]
       (merge (array-map :group (str/join "/" (map #(if (keyword? %) (name %) (str %)) k)))
              (dissoc (aggregate rs) :outcomes)
              {:outcomes (str/join " " (map (fn [[o c]] (str (name (or o "?")) ":" c)) (:outcomes (aggregate rs))))})))))

(defn load-trace [exp config task rep]
  (let [f (str (fs/path results-root exp config task (str "r" rep) "trace.jsonl"))]
    (when (fs/exists? f)
      (with-open [r (io/reader f)]
        (mapv #(json/parse-string % true) (line-seq r))))))

(defn failures [exp config]
  (doseq [r (load-runs exp)
          :when (or (nil? config) (= config (:config r)))
          e (load-trace exp (:config r) (:task r) (:rep r))
          :when (and (= "tool" (:type e)) (:error? e))]
    (println (format "%s %s r%s turn %s  %s  %s" (:config r) (:task r) (:rep r) (:turn e) (:name e)
                     (pr-str (or (get-in e [:meta :edit-failed]) (get-in e [:meta :failure]) (get-in e [:meta :exit])))))
    (println "   args:" (let [s (pr-str (:args e))] (subs s 0 (min 300 (count s)))))
    (println "   result:" (let [s (str/replace (str (:result e)) "\n" "⏎")] (subs s 0 (min 300 (count s)))))))

(defn runs [exp config]
  (print-table
   (for [r (load-runs exp) :when (or (nil? config) (= config (:config r)))]
     (array-map :config (:config r) :task (:task r) :rep (:rep r) :outcome (name (or (:outcome r) "?")) :pass (:pass r)
                :turns (get-in r [:totals :turns]) :calls (get-in r [:totals :tool-calls])
                :failed (get-in r [:totals :failed-tool-calls])
                :edits (get-in r [:totals :edit-calls]) :f-edits (get-in r [:totals :failed-edits])
                :out (get-in r [:totals :completion-tokens]) :think (get-in r [:totals :reasoning-tokens])
                :in (get-in r [:totals :prompt-tokens]) :ctx (get-in r [:totals :max-prompt-tokens])
                :secs (r1 (/ (or (:agent-ms r) 0) 1000.0))
                :tests (str (get-in r [:eval :summary :failures]) "f/" (get-in r [:eval :summary :errors]) "e/" (get-in r [:eval :summary :tests]) "t")
                :lint (str (get-in r [:lint :after :error]) "e/" (get-in r [:lint :after :warning]) "w")
                :diff (str "+" (get-in r [:diff :lines-added]) "/-" (get-in r [:diff :lines-removed]))))))

(defn -main [& args]
  (let [[cmd & more] args
        opts (loop [m {} [a & r] more] (if a (recur (assoc m (keyword (subs a 2)) (first r)) (rest r)) m))]
    (case cmd
      "summary" (summary (:exp opts) (:by opts))
      "failures" (failures (:exp opts) (:config opts))
      "runs" (runs (:exp opts) (:config opts))
      (println "commands: summary | failures | runs"))))
