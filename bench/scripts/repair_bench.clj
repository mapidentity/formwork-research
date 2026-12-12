;; Offline accuracy benchmark for formwork's delimiter repair (no model calls).
;;
;; Typical delimiter errors are injected into real, readable Clojure source files; the repair
;; is run on the damaged file and its result compared with the original, token by token
;; (whitespace and comments ignored):
;;
;;   exact    repaired text has exactly the original structure
;;   wrong    repaired text reads but differs from the original   <- the dangerous outcome
;;   refused  no repair offered (the caller reports the error to the model instead)
;;
;; Strategies compared:
;;   trail    formwork.repair/repair: unreadable top-level blocks are re-inferred with
;;            formwork.infer (only closers at line ends change), at most 2 changed lines per block
;;   trail-n  the same without the line limit (how much does the limit buy?)
;;   legacy   the first implementation: parinferish indent mode per unreadable block
;;   whole    parinferish indent mode over the whole file, accepted if the result reads
;;   trailing closers appended/removed at the end of the file only
;;
;; Usage: bb scripts/repair_bench.clj [n-files] [seed]
(ns repair-bench
  (:require [babashka.fs :as fs]
            [cheshire.core :as json]
            [clojure.string :as str]
            [formwork.forms :as forms]
            [formwork.infer :as infer]
            [bench.legacy.parinferish-repair :as legacy]
            [bench.paths :as paths]
            [formwork.repair :as repair]
            [parinferish.core :as par]))

(def tokens @#'forms/tokens)
(def leaves @#'legacy/leaves)

(defn infer-stable?
  "Would formwork.infer leave every block of this healthy file alone?"
  [text]
  (every? (fn [b] (let [r (infer/infer (:text b))] (or (:error r) (not (:changed? r))))) (infer/blocks text)))

(def repos ["clj-kondo" "clojure-lsp" "eca" "clojure-mcp" "cider-nrepl" "orchard" "nrepl" "portal" "zprint"
            "cljfmt" "splint" "kibit" "eastwood" "clerk" "rewrite-clj" "babashka.nrepl" "lsp4clj" "psi" "noj" "clay"])

(defn corpus-files []
  (->> repos
       (mapcat (fn [r] (let [d (paths/path "vendor" r)]
                         (when (fs/exists? d)
                           (fs/glob d "**/src/**.{clj,cljc}")))))
       (map str)
       (remove #(re-find #"/test/|/resources/|/target/|/node_modules/|\.cljs$" %))
       sort
       vec))

(defn whole-file-parinfer [text]
  (try (let [parsed (par/parse text {:mode :indent})]
         (apply str (map first (remove #(= :remove (second %)) (mapcat leaves parsed)))))
       (catch Exception _ nil)))

(defn token-texts [text] (some->> (tokens text) (mapv :text)))

(def open->close {"(" ")" "[" "]" "{" "}" "#{" "}" "#(" ")" "#?(" ")" "#?@(" ")"})

(defn trailing-repair
  "The conservative policy several recent tools converged on: never move or re-infer anything
   inside the text. Only (a) append the closers that are missing at the very end, or (b) trim
   surplus closers at the very end. Accept gate: the result reads and every line that starts
   a definition at column 0 is still a top-level form (nothing was swallowed)."
  [text file]
  (when-let [toks (tokens text)]
    (let [stack (reduce (fn [st t]
                          (cond (= ::bad st) st
                                (open->close (:text t)) (conj st (:text t))
                                (#{")" "]" "}"} (:text t)) (if (and (seq st) (= (:text t) (open->close (peek st)))) (pop st) ::bad)
                                :else st))
                        [] toks)
          candidate (cond
                      ;; clean truncation: everything matches, some forms are still open
                      (and (vector? stack) (seq stack))
                      (str (str/trimr text) (apply str (map open->close (reverse stack))) "\n")
                      ;; surplus closers at the very end
                      (= ::bad stack)
                      (loop [t (str/trimr text) n 0]
                        (cond (> n 6) nil
                              (nil? (repair/check t file)) (str t "\n")
                              (#{\) \] \}} (last t)) (recur (str/trimr (subs t 0 (dec (count t)))) (inc n))
                              :else nil)))]
      (when (and candidate (nil? (repair/check candidate file)))
        (let [def-lines (count (re-seq #"(?m)^\((?:def|ns\b)" candidate))
              top-defs (count (filter #(re-find #"^(def|ns$)" (str (:kind %))) (forms/index candidate)))]
          (when (<= def-lines top-defs) candidate))))))

(def openers #{"(" "[" "{" "#{" "#(" "#?(" "#?@("})
(def closers #{")" "]" "}"})

(defn line-end-closer?
  "Is token i a closer that is followed on its line only by closers/whitespace?"
  [text toks i]
  (let [t (nth toks i)]
    (and (closers (:text t))
         (let [eol (let [j (.indexOf ^String text "\n" (int (:end t)))] (if (neg? j) (count text) j))]
           (every? #(or (Character/isWhitespace ^char %) (#{\) \] \}} %)) (subs text (:end t) eol))))))

(defn cut [text start end] (str (subs text 0 start) (subs text end)))
(defn ins [text at s] (str (subs text 0 at) s (subs text at)))

(defn form-spans
  "Top-level forms with ≥4 lines: [{:start :end}] (character offsets)."
  [text]
  (->> (forms/index text)
       (filter #(>= (- (:end-line %) (:start-line %)) 3))
       (remove #(#{"ns" "comment"} (:kind %)))))

(defn inject
  "Returns the damaged text or nil when the error type cannot be applied to this form."
  [^java.util.Random rng kind text {:keys [start end]}]
  (let [toks (vec (filter #(and (>= (:start %) start) (<= (:end %) end)) (tokens text)))
        idx-where (fn [pred] (vec (keep-indexed (fn [i t] (when (pred i t) i)) toks)))
        pick (fn [v] (when (seq v) (nth v (.nextInt rng (count v)))))
        last-closer (dec (count toks))
        ;; closers at the end of a line that is not the last line of the form
        inner-eol-closers (idx-where (fn [i t] (and (< (:end t) (- end 1)) (line-end-closer? text toks i)
                                                    (str/includes? (subs text (:end t) end) "\n"))))
        inner-openers (idx-where (fn [i t] (and (pos? i) (openers (:text t)))))]
    (case kind
      :drop-last-closer (let [t (nth toks last-closer)] (cut text (:start t) (:end t)))
      :drop-two-last (when (and (> (count toks) 3) (closers (:text (nth toks (dec last-closer)))))
                       (let [a (nth toks (dec last-closer)) b (nth toks last-closer)]
                         (-> text (cut (:start b) (:end b)) (cut (:start a) (:end a)))))
      :drop-inner-closer (when-let [i (pick inner-eol-closers)]
                           (let [t (nth toks i)] (cut text (:start t) (:end t))))
      :extra-last-closer (let [t (nth toks last-closer)] (ins text (:end t) (:text t)))
      :extra-inner-closer (when-let [i (pick inner-eol-closers)]
                            (let [t (nth toks i)] (ins text (:end t) (:text t))))
      :wrong-closer (when-let [i (pick (conj inner-eol-closers last-closer))]
                      (let [t (nth toks i)
                            other (first (remove #{(:text t)} (if (.nextBoolean rng) [")" "]" "}"] ["]" ")" "}"])))]
                        (str (subs text 0 (:start t)) other (subs text (:end t)))))
      ;; one closer too few on an inner line, one too many at the end: the totals balance,
      ;; so the reader may or may not complain - the structure is wrong either way
      :shift-closer (when-let [i (pick inner-eol-closers)]
                      (let [t (nth toks i) l (nth toks last-closer)]
                        (when (< (:end t) (:start l))
                          (-> text (ins (:end l) (:text t)) (cut (:start t) (:end t))))))
      :drop-opener (when-let [i (pick inner-openers)]
                     (let [t (nth toks i)] (cut text (:start t) (:end t)))))))

(def kinds [:drop-last-closer :drop-two-last :drop-inner-closer :extra-last-closer :extra-inner-closer
            :wrong-closer :shift-closer :drop-opener])

(defn outcome [original-tokens result-text]
  (cond (nil? result-text) :refused
        (= original-tokens (token-texts result-text)) :exact
        :else :wrong))

(defn -main [& [n seed]]
  (let [n (parse-long (or n "300"))
        rng (java.util.Random. (parse-long (or seed "7")))
        files (corpus-files)
        shuffled (let [al (java.util.ArrayList. ^java.util.Collection files)] (java.util.Collections/shuffle al rng) (vec al))
        eligible (->> shuffled
                      (keep (fn [f]
                              (let [text (slurp f)
                                    lines (count (str/split-lines text))]
                                (when (and (<= 30 lines 600) (nil? (repair/check text f)))
                                  (let [stable? (= text (whole-file-parinfer text))
                                        spans (try (vec (form-spans text)) (catch Exception _ nil))]
                                    (when (seq spans) {:file f :text text :stable? stable? :infer-stable? (infer-stable? text)
                                                       :spans spans :lines lines}))))))
                      (take n)
                      vec)
        results (atom [])]
    (println "corpus:" (count files) "candidate files;" (count eligible) "sampled;"
             (count (filter :stable? eligible)) "parinferish-stable," (count (remove :stable? eligible)) "not stable (parinferish would change a healthy file);"
             (count (filter :infer-stable? eligible)) "stable under formwork.infer")
    (doseq [{:keys [file text stable? spans]} eligible
            :let [orig-tokens (token-texts text)]
            kind kinds
            :let [span (nth spans (.nextInt rng (count spans)))
                  damaged (try (inject rng kind text span) (catch Exception _ nil))]
            :when (and damaged (not= damaged text))]
      (let [err (repair/check damaged file)
            t0 (System/nanoTime)
            block (when err (repair/repair damaged file))
            ms (/ (- (System/nanoTime) t0) 1e6)
            unlimited (when err (repair/repair damaged file {:max-lines-per-block 1000}))
            old (when err (legacy/repair damaged file))
            whole (when err (let [w (whole-file-parinfer damaged)] (when (and w (nil? (repair/check w file))) w)))
            trailing (when err (trailing-repair damaged file))
            mism (when-not err (seq (repair/indentation-mismatches damaged file)))]
        (swap! results conj
               {:file (str/replace file (str (paths/path "vendor") "/") "") :kind kind :stable? stable?
                :detected (cond err :reader mism :indentation :else :undetected)
                :err-kind (:kind err)
                :block (when err (outcome orig-tokens (when (= :repaired (:status block)) (:text block))))
                :why (when err (:why block))
                :trail-n (when err (outcome orig-tokens (when (= :repaired (:status unlimited)) (:text unlimited))))
                :lines-changed (when (= :repaired (:status unlimited)) (count (:changes unlimited)))
                :legacy (when err (outcome orig-tokens (when (= :repaired (:status old)) (:text old))))
                :whole (when err (outcome orig-tokens whole))
                :trailing (when err (outcome orig-tokens trailing))
                :ms ms})))
    (let [rs @results
          table (fn [title rows]
                  (println (str "\n" title))
                  (println (format "%-20s %5s %9s | %-22s | %-22s | %-22s | %-22s | %s" "injected error" "n" "detected" "trail: exact/wrong/ref" "legacy: exact/wrong/ref" "whole: exact/wrong/ref" "trailing: ex/wrong/ref" "balanced: flagged by indentation"))
                  (doseq [k kinds :let [x (filter #(= k (:kind %)) rows) e (filter #(= :reader (:detected %)) x)
                                        f (fn [strategy] (let [fr (frequencies (map strategy e))]
                                                           (format "%5d /%4d /%4d" (:exact fr 0) (:wrong fr 0) (:refused fr 0))))
                                        silent (remove #(= :reader (:detected %)) x)]
                          :when (seq x)]
                    (println (format "%-20s %5d %9d | %-22s | %-22s | %-22s | %-22s | %d of %d" (name k) (count x) (count e) (f :block) (f :legacy) (f :whole) (f :trailing)
                                     (count (filter #(= :indentation (:detected %)) silent)) (count silent))))
                  (let [e (filter #(= :reader (:detected %)) rows)]
                    (doseq [s [:block :trail-n :legacy :whole :trailing] :let [fr (frequencies (map s e))]]
                      (println (format "  %-6s exact %.1f%%  wrong %.1f%%  refused %.1f%%  (n=%d reader-detected)" (name s)
                                       (* 100.0 (/ (:exact fr 0) (max 1 (count e)))) (* 100.0 (/ (:wrong fr 0) (max 1 (count e))))
                                       (* 100.0 (/ (:refused fr 0) (max 1 (count e)))) (count e))))))]
      (table "ALL FILES" rs)
      (println "\nchanged lines per repair without the line limit (trail-n), by outcome:")
      (doseq [[o xs] (sort-by key (group-by :trail-n (filter :lines-changed rs)))]
        (println " " o (into (sorted-map) (frequencies (map #(min 6 (:lines-changed %)) xs)))))
      (println "reasons for refusing (trail):" (into (sorted-map) (frequencies (keep :why rs))))
      (table "PARINFER-STABLE FILES" (filter :stable? rs))
      (table "FILES PARINFER WOULD CHANGE EVEN WHEN HEALTHY" (remove :stable? rs))
      (println "\nrepair time ms: median" (let [v (sort (keep #(when (:block %) (:ms %)) rs))] (when (seq v) (nth v (quot (count v) 2))))
               "p95" (let [v (sort (keep #(when (:block %) (:ms %)) rs))] (when (seq v) (nth v (int (* 0.95 (count v)))))))
      (fs/create-dirs (paths/path "results/repair-bench"))
      (spit (paths/path "results/repair-bench/cases.jsonl") (str/join "\n" (map json/generate-string rs))))))

(apply -main *command-line-args*)
