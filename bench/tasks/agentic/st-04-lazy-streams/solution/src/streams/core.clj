(ns streams.core
  "Lazy sequence helpers.

   Every function here returns a lazy sequence, works on infinite input, and does not
   realize more of its input than the consumer asks for (at most one element of
   look-ahead is acceptable).")

(defn take-until
  "Returns a lazy sequence of the items of `coll` up to and including the first item
   for which `(pred item)` is truthy. When no item matches, all items are returned.

     (take-until neg? [3 1 -2 5]) ;=> (3 1 -2)"
  [pred coll]
  (lazy-seq
   (when-let [[x & more] (seq coll)]
     (cons x (when-not (pred x) (take-until pred more))))))

(defn dedupe-by
  "Returns a lazy sequence of the items of `coll` without consecutive duplicates.
   Two items are duplicates when `(f a)` equals `(f b)`; the first item of each run is kept.

     (dedupe-by :id [{:id 1 :v :a} {:id 1 :v :b} {:id 2 :v :c} {:id 1 :v :d}])
     ;=> ({:id 1 :v :a} {:id 2 :v :c} {:id 1 :v :d})"
  [f coll]
  (letfn [(step [prev-key xs]
            (lazy-seq
             (when-let [[x & more] (seq xs)]
               (let [k (f x)]
                 (if (= k prev-key)
                   (step prev-key more)
                   (cons x (step k more)))))))]
    (step ::none coll)))

(defn moving-average
  "Returns a lazy sequence of the averages of every window of `n` consecutive numbers
   in `coll`; windows slide by one item. Yields nothing when `coll` has fewer than `n` items.

     (moving-average 3 [1 2 3 4 5]) ;=> (2 3 4)"
  [n coll]
  (map #(/ (reduce + %) n) (partition n 1 coll)))

(defn batch-by-weight
  "Greedily groups consecutive items of `coll` into vectors whose total weight, the sum
   of `(weight-fn item)`, does not exceed `max-weight`. An item that is heavier than
   `max-weight` on its own forms a batch of one. Returns a lazy sequence of vectors.

     (batch-by-weight 10 identity [4 4 4 11 1 2]) ;=> ([4 4] [4] [11] [1 2])"
  [max-weight weight-fn coll]
  (lazy-seq
   (when-let [[x & more] (seq coll)]
     (loop [batch [x]
            weight (weight-fn x)
            xs more]
       (if-let [[y & ys] (seq xs)]
         (let [w (+ weight (weight-fn y))]
           (if (<= w max-weight)
             (recur (conj batch y) w ys)
             (cons batch (batch-by-weight max-weight weight-fn xs))))
         (list batch))))))
