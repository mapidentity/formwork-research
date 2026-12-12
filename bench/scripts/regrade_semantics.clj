;; Re-grades stored semantics answers with the current grader (no model calls).
;; Usage: bb scripts/regrade_semantics.clj <exp> <variant>...
(require '[bench.oneshot :as oneshot] '[bench.paths :as paths] '[cheshire.core :as json]
         '[clojure.java.io :as io] '[clojure.string :as str])
(let [[exp & variants] *command-line-args*]
  (doseq [v variants
          :let [f (paths/path "results" exp "clj-semantics" v "items.jsonl")
                rows (with-open [r (io/reader f)] (mapv #(json/parse-string % true) (line-seq r)))
                regraded (mapv (fn [row] (if (:answer row)
                                           (merge row (select-keys (oneshot/grade-semantics row (:answer row)) [:pass :stage]))
                                           row))
                               rows)]]
    (spit f (str (str/join "\n" (map json/generate-string regraded)) "\n"))
    (println v "pass" (count (filter :pass regraded)) "/" (count regraded)
             (pr-str (frequencies (map (comp name :stage) regraded))))))
