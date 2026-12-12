;; Paired statistics for single-shot experiments.
;; Usage: bb scripts/oneshot_stats.clj <exp> <dataset> <variant> <variant> ...
;; A variant may name another experiment: OTHER-EXP/variant (pairs by problem name).
(require '[babashka.fs :as fs] '[cheshire.core :as json] '[clojure.java.io :as io] '[clojure.string :as str])

(def results-root "results/ of the repository, whose root is two levels above this file's directory (bench/scripts/)"
  (str (-> *file* fs/absolutize fs/normalize fs/parent fs/parent fs/parent (fs/path "results"))))

(defn load-items [exp dataset v]
  (let [[exp v] (if-let [[_ e v'] (re-matches #"([^/]+)/(.+)" v)] [e v'] [exp v])]
   (with-open [r (io/reader (str (fs/path results-root exp dataset v "items.jsonl")))]
    (into {} (map (fn [l] (let [m (json/parse-string l true)] [(:name m) m]))) (line-seq r)))))

(defn wilson [k n]
  (if (zero? n) [0.0 0.0]
      (let [z 1.96 p (/ (double k) n) d (+ 1 (/ (* z z) n))
            c (/ (+ p (/ (* z z) (* 2 n))) d)
            h (/ (* z (Math/sqrt (+ (/ (* p (- 1 p)) n) (/ (* z z) (* 4 n n))))) d)]
        [(* 100 (- c h)) (* 100 (+ c h))])))

(defn binom-two-sided
  "Exact McNemar: two-sided binomial test of b vs c discordant pairs."
  [b c]
  (let [n (+ b c) k (min b c)
        choose (fn [n k] (reduce (fn [acc i] (/ (* acc (- n i)) (inc i))) 1N (range k)))
        tail (reduce + (map #(choose n %) (range (inc k))))]
    (if (zero? n) 1.0 (min 1.0 (double (* 2 (/ tail (.pow (biginteger 2) n))))))))

(let [[exp dataset & variants] *command-line-args*
      data (into {} (map (fn [v] [v (load-items exp dataset v)])) variants)]
  (println (format "%-22s %5s %6s %14s %9s %9s %9s  %s" "variant" "n" "pass%" "95% CI" "out-tok" "think" "tok/item" "stages"))
  (doseq [v variants
          :let [items (vals (get data v))
                n (count items) k (count (filter :pass items))
                [lo hi] (wilson k n)
                out (reduce + (keep #(get-in % [:usage :completion]) items))
                think (reduce + (keep #(get-in % [:usage :reasoning]) items))]]
    (println (format "%-22s %5d %6.1f %6.1f–%-6.1f %9d %9d %9.0f  %s" v n (* 100.0 (/ k (max n 1))) lo hi out think (/ (double out) (max n 1))
                     (pr-str (into (sorted-map) (frequencies (map :stage items)))))))
  (println "\npaired comparisons (McNemar exact):")
  (doseq [[a b] (for [i (range (count variants)) j (range (inc i) (count variants))] [(nth variants i) (nth variants j)])
          :let [names (filter (get data b) (keys (get data a)))
                only-a (count (filter #(and (:pass (get-in data [a %])) (not (:pass (get-in data [b %])))) names))
                only-b (count (filter #(and (:pass (get-in data [b %])) (not (:pass (get-in data [a %])))) names))]]
    (println (format "  %-22s vs %-22s  n=%d  only-first=%d only-second=%d  p=%.4f" a b (count names) only-a only-b (binom-two-sided only-a only-b))))
  (when (:category (first (vals (get data (first variants)))))
    (println "\nby category (pass/n):")
    (let [cats (sort (distinct (map :category (vals (get data (first variants))))))]
      (println (format "  %-22s %s" "category" (str/join "  " (map #(format "%-8s" %) variants))))
      (doseq [c cats]
        (println (format "  %-22s %s" c
                         (str/join "  " (for [v variants
                                              :let [items (filter #(= c (:category %)) (vals (get data v)))]]
                                          (format "%2d/%-5d" (count (filter :pass items)) (count items))))))))))
