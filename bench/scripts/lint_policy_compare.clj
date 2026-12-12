;; Do two formwork versions push the same clj-kondo findings? Lints every stored model
;; solution (results/*/*/*/items.jsonl, field :code) without project context and writes, per
;; solution, the findings formwork's default report would push: type, row, col, message, label.
;;
;; The research-era formwork against the current one (2026-12-11: 1,622 solutions, 440
;; findings, all identical; with {:report #{:error :warning}} 466, the 26 extra all style):
;;
;;   mkdir -p /tmp/fw-old && git archive 8c68099 formwork/src | tar -x -C /tmp/fw-old
;;   bb -cp /tmp/fw-old/formwork/src            bench/scripts/lint_policy_compare.clj old.edn
;;   bb -cp formwork/src:formwork/resources     bench/scripts/lint_policy_compare.clj new.edn
;;   bb -cp formwork/src:formwork/resources     bench/scripts/lint_policy_compare.clj levels.edn error,warning
;;   diff old.edn new.edn
(require '[babashka.fs :as fs]
         '[bench.paths :as paths]
         '[cheshire.core :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[formwork.lint :as lint])

(let [[out report] *command-line-args*
      opts (when report {:report (set (map keyword (str/split report #",")))})
      label (or (resolve 'formwork.lint/label) (fn [x] (if (= :broken (:tier x)) "error" "warning")))]
  (with-open [w (io/writer out)]
    (doseq [f (sort (map str (fs/glob (paths/path "results") "*/*/*/items.jsonl")))
            [i line] (map-indexed vector (line-seq (io/reader f)))
            :let [row (json/parse-string line true)]
            :when (string? (:code row))]
      (let [found (if opts
                    (lint/actionable (lint/lint-text (:code row) "src/solution.clj") opts)
                    (lint/actionable (lint/lint-text (:code row) "src/solution.clj")))]
        (.write w (pr-str [f i (mapv (fn [x] [(:type x) (:row x) (:col x) (:message x) (label x)]) found)]))
        (.write w "\n")))))
