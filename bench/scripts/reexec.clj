;; Re-executes stored single-shot candidates (no model calls) and prints the distribution of
;; runtime problems. Usage: bb scripts/reexec.clj <exp> <dataset> <variant>...
(require '[babashka.fs :as fs] '[bench.oneshot :as oneshot] '[bench.sandbox :as sb]
         '[cheshire.core :as json] '[clojure.java.io :as io] '[clojure.string :as str])
(let [[exp dataset & variants] *command-line-args*
      tests (into {} (map (juxt :name :tests)) (oneshot/load-dataset dataset))
      w 120]
  (sb/ensure-user! w)
  (fs/copy "/workspace/bench/resources/oneshot_runner.clj" oneshot/runner {:replace-existing true})
  (doseq [v variants]
    (let [rows (with-open [r (io/reader (str "/workspace/results/" exp "/" dataset "/" v "/items.jsonl"))]
                 (mapv #(json/parse-string % true) (line-seq r)))
          failed (filter #(#{"test-error" "test-fail" "compile" "load" "timeout"} (:stage %)) rows)
          res (mapv (fn [row] (assoc (oneshot/execute! w (:code row) (get tests (:name row))) :name (:name row) :old-stage (:stage row))) failed)
          out (str "/workspace/results/" exp "/" dataset "/" v "/reexec.jsonl")]
      (spit out (str/join "\n" (map json/generate-string res)))
      (println "==" v ":" (count failed) "failed candidates re-executed; stage agreement"
               (count (filter #(= (name (:stage %)) (:old-stage %)) res)) "/" (count res))
      (println "   first problem per failing item:")
      (doseq [[k n] (sort-by (comp - val)
                             (frequencies (map (fn [r] (let [p (or (first (filter #(= "error" (name (:type %))) (:problems r))) (first (:problems r)))]
                                                         (cond (#{:compile :load :read} (:stage r)) (str (name (:stage r)) ": " (get-in r [:error :class]))
                                                               (= :timeout (:stage r)) "timeout"
                                                               (:class p) (str "runtime: " (:class p))
                                                               p "wrong value"
                                                               :else "other")))
                                               res)))]
        (println (format "   %3d  %s" n k))))))
