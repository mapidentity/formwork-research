(require '[cheshire.core :as json] '[clojure.java.io :as io] '[clojure.string :as str] '[edamame.core :as e])
(defn valid-defn? [prompt]
  (try (let [forms (e/parse-string-all (str prompt "\n nil)") {:all true})
             f (first forms)]
         (and (= 1 (count forms)) (seq? f) (= 'defn (first f)) (symbol? (second f))
              (let [more (drop 2 f)
                    more (if (string? (first more)) (rest more) more)]
                (and (vector? (first more)) (= 2 (count more))))))
       (catch Exception _ false)))
(defn fix-prompt
  "Escape unescaped double quotes inside the docstring: the docstring spans from the first quote
   after the function name to the last quote before the parameter vector line."
  [prompt]
  (let [i (str/index-of prompt "\"")
        m (re-find #"(?s)^(.*)\"(\s*\n\s*\[[^\n]*\]\s*)$" prompt)]
    (if (and i m)
      (let [head (subs prompt 0 (inc i))
            body (subs (nth m 1) (inc i))
            tail (str "\"" (nth m 2))
            ;; unescape already-escaped quotes first, then escape all
            body (-> body (str/replace "\\\"" "\"") (str/replace "\\" "\\\\") (str/replace "\"" "\\\""))]
        (str head body tail))
      prompt)))
(doseq [ds ["humaneval-clj" "mbpp-clj"]]
  (let [rows (with-open [r (io/reader (str "datasets/" ds ".jsonl"))] (mapv #(json/parse-string % true) (line-seq r)))
        bad (remove #(valid-defn? (:prompt %)) rows)
        fixed (mapv (fn [r] (if (valid-defn? (:prompt r)) r (assoc r :prompt (fix-prompt (:prompt r)) :prompt-fixed true))) rows)
        still-bad (remove #(valid-defn? (:prompt %)) fixed)]
    (println ds "total" (count rows) "malformed-prompts" (count bad) "still-bad-after-fix" (count still-bad))
    (doseq [r (take 3 still-bad)] (println "  STILL BAD:" (:name r)) (println (:prompt r)))
    (with-open [w (io/writer (str "datasets/" ds "-fixed.jsonl"))]
      (doseq [r fixed] (.write w (str (json/generate-string r) "\n"))))))
