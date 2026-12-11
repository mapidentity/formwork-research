(ns logstats.core
  "Statistics over application log entries.

   An entry is a map {:user \"ada\" :action :login :ms 12}; entries without a :user
   are ignored.")

(defn summarize
  "Returns a map of user -> {:count     number of entries
                             :total-ms  sum of :ms
                             :actions   set of actions seen
                             :slowest   {:action a :ms n} of the slowest entry
                                        (the earliest one when several are equally slow)}"
  [entries]
  (let [result (atom {})
        i (atom 0)
        v (vec entries)
        n (count v)]
    (while (< @i n)
      (let [entry (nth v @i)
            user (get entry :user)]
        (if (not (nil? user))
          (do
            (if (contains? @result user)
              (do
                (swap! result assoc-in [user :count] (+ 1 (get-in @result [user :count])))
                (swap! result assoc-in [user :total-ms] (+ (get entry :ms) (get-in @result [user :total-ms])))
                (swap! result assoc-in [user :actions] (conj (get-in @result [user :actions]) (get entry :action)))
                (if (> (get entry :ms) (get-in @result [user :slowest :ms]))
                  (swap! result assoc-in [user :slowest] {:action (get entry :action) :ms (get entry :ms)})
                  nil))
              (swap! result assoc user {:count 1
                                        :total-ms (get entry :ms)
                                        :actions #{(get entry :action)}
                                        :slowest {:action (get entry :action) :ms (get entry :ms)}})))
          nil))
      (swap! i inc))
    @result))

(defn top-users
  "Given a summary (see `summarize`), returns the names of the `n` users with the highest
   :total-ms, highest first. Users with the same total are ordered alphabetically."
  [summary n]
  (let [users (atom [])
        ks (vec (keys summary))]
    (loop [i 0]
      (if (< i (count ks))
        (do
          (swap! users conj [(nth ks i) (get-in summary [(nth ks i) :total-ms])])
          (recur (+ i 1)))
        nil))
    (let [sorted (atom @users)
          swapped (atom true)]
      (while @swapped
        (reset! swapped false)
        (loop [j 0]
          (if (< j (- (count @sorted) 1))
            (do
              (let [a (nth @sorted j)
                    b (nth @sorted (+ j 1))]
                (if (or (< (second a) (second b))
                        (and (= (second a) (second b))
                             (pos? (compare (first a) (first b)))))
                  (do
                    (reset! sorted (assoc (assoc @sorted j b) (+ j 1) a))
                    (reset! swapped true))
                  nil))
              (recur (+ j 1)))
            nil)))
      (let [out (atom [])]
        (loop [k 0]
          (if (and (< k n) (< k (count @sorted)))
            (do
              (swap! out conj (first (nth @sorted k)))
              (recur (+ k 1)))
            nil))
        @out))))
