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
