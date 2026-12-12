;; What does the representation of a tool result cost in tokens?  (no generation; the server's
;; own token counter)
;;
;;   bb scripts/format_tokens.clj
;;
;; Three payloads a Clojure tool returns, each from real material of this repository, each in
;; the compact text the prototype emits and as JSON and EDN of the same data:
;;   1. the outline of a source file (formwork.forms/index of the storefront's http.clj)
;;   2. linter findings (clj-kondo on a damaged copy of a standalone task's source)
;;   3. a failing test run: the runner's raw output against the condensed report
(require '[babashka.fs :as fs] '[cheshire.core :as json] '[clojure.pprint :as pp] '[clojure.string :as str]
         '[bench.llm :as llm] '[bench.paths :as paths] '[formwork.forms :as forms] '[formwork.lint :as lint]
         '[formwork.testout :as testout])

(def dry? (some #{"--dry"} *command-line-args*))

(defn tokens
  "Server-side count; the server refuses to count while it generates, so try a few times."
  [text]
  (when-not dry?
    (loop [n 0]
      (or (llm/text-tokens text)
          (when (< n 40) (Thread/sleep 250) (recur (inc n)))))))

(defn row [label text]
  (let [text (str text)]
    {:label label :chars (count text) :tokens (tokens text)}))

(defn table [title rows]
  (println (str "\n" title))
  (let [base (:tokens (first rows))]
    (doseq [{:keys [label chars tokens]} rows]
      (if tokens
        (println (format "  %-44s %6d chars %6d tokens  %.2f chars/token  %3.0f%%"
                         label chars tokens (/ (double chars) tokens) (* 100.0 (/ tokens (double base)))))
        (println (format "  %-44s %6d chars    (no token count)" label chars))))))

(defn pretty [x] (with-out-str (pp/pprint x)))

;; 1. outline
(let [path "tasks/_bases/storefront/src/shop/http.clj"
      path (if (fs/exists? path) path (str (first (fs/glob "tasks" "**/src/shop/http.clj"))))
      text (slurp path)
      idx (mapv #(select-keys % [:kind :name :start-line :end-line :arglists :private?]) (forms/index text))]
  (table (str "1. Outline of " path " (" (count idx) " top-level forms)")
         [(row "compact text (one line per form)" (forms/outline text {:path "src/shop/http.clj"}))
          (row "JSON, compact" (json/generate-string idx))
          (row "JSON, pretty-printed" (json/generate-string idx {:pretty true}))
          (row "EDN, one line" (pr-str idx))
          (row "EDN, pretty-printed" (pretty idx))]))

;; 2. linter findings
(let [src (slurp "tasks/agentic/st-08-rules-operators/repo/src/rules/engine.clj")
      broken (-> src
                 (str/replace-first "(defn " "(defn- unused-helper [a b] (undefined-fn a))\n\n(defn ")
                 (str "\n(defn caller [] (evaluate 1 2 3 4 5))\n(defn other [x] (let [y 1] (str/blank? x)))\n"))
      found (lint/lint-text broken "src/rules/engine.clj")
      found (vec (take 8 (sort-by (juxt :row :col) (:findings found found))))
      data (mapv #(select-keys % [:row :col :level :type :message]) found)]
  (table (str "2. Linter findings (" (count data) ")")
         [(row "compact text (row:col level: message)" (lint/format-findings (map #(assoc % :tier (lint/tier %)) found)))
          (row "JSON, compact" (json/generate-string data))
          (row "JSON, pretty-printed" (json/generate-string data {:pretty true}))
          (row "EDN, one line" (pr-str data))
          (row "EDN, pretty-printed" (pretty data))]))

;; 3. a failing test run, raw and condensed: the longest raw runner output with failures in the baseline traces
(let [raws (for [f (fs/glob (paths/path "results") "{e02-baseline,e08-st}/conv/*/r*/trace.jsonl")
                 line (str/split-lines (slurp (str f)))
                 :when (and (str/includes? line "\"type\":\"tool\"") (str/includes? line "Ran ") (str/includes? line "FAIL in"))
                 :let [e (json/parse-string line true)
                       out (str (:result e))]
                 :when (and (re-find #"Ran \d+ tests containing" out)
                            (not (re-find #"\|\s*(tail|head)" (str (get-in e [:args :command])))))]
             out)
      raw (first (sort-by #(Math/abs (- (count %) 6000)) raws))
      c (testout/compact raw)]
  (table (str "3. A failing test run from the baseline traces (" (count raws) " unpiped failing runs; the one nearest 6,000 characters)")
         [(row "raw output of the test runner" raw)
          (row "condensed report" (:text c))]))
