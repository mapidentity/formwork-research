(ns shop.util
  "Small general-purpose helpers shared across the code base."
  (:require [clojure.string :as str]))

(defn index-by
  "Returns a map from (f x) to x for every x in coll. When several items share
  a key, the last one wins."
  [f coll]
  (into {} (map (juxt f identity)) coll))

(defn sum-by
  "Sums (f x) over the items of coll; 0 for an empty coll."
  [f coll]
  (transduce (map f) + 0 coll))

(defn tally-by
  "Adds up (val-fn x) per (key-fn x) over the items of coll and returns the
  totals as a map from key to sum. With `init`, a map of totals to start from,
  the sums are added to it: its entries are kept, keys it already holds count
  on from their value, and the result is the same kind of map (a sorted map
  stays sorted). Without `init` the totals start from {}; an empty or nil coll
  yields the starting map."
  ([key-fn val-fn coll]
   (tally-by {} key-fn val-fn coll))
  ([init key-fn val-fn coll]
   (reduce (fn [totals x]
             (update totals (key-fn x) (fnil + 0) (val-fn x)))
           init
           coll)))

(defn deep-merge
  "Merges maps recursively: where both sides hold a map the two are merged, in
  every other case the rightmost value wins."
  [& maps]
  (letfn [(merge-values [a b]
            (if (and (map? a) (map? b))
              (merge-with merge-values a b)
              b))]
    (reduce merge-values {} maps)))

(defn parse-long-safe
  "Parses s as a long. Returns nil for nil, blank or non-numeric input."
  [s]
  (some-> s str str/trim parse-long))
