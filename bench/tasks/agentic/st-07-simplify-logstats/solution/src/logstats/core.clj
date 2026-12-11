(ns logstats.core
  "Statistics over application log entries.

   An entry is a map {:user \"ada\" :action :login :ms 12}; entries without a :user
   are ignored.")

(defn- add-entry
  "Folds one entry into a user's stats (nil for the user's first entry)."
  [stats {:keys [action ms]}]
  (if stats
    (-> stats
        (update :count inc)
        (update :total-ms + ms)
        (update :actions conj action)
        (update :slowest #(if (> ms (:ms %)) {:action action :ms ms} %)))
    {:count 1
     :total-ms ms
     :actions #{action}
     :slowest {:action action :ms ms}}))

(defn summarize
  "Returns a map of user -> {:count     number of entries
                             :total-ms  sum of :ms
                             :actions   set of actions seen
                             :slowest   {:action a :ms n} of the slowest entry
                                        (the earliest one when several are equally slow)}"
  [entries]
  (reduce (fn [summary {:keys [user] :as entry}]
            (if (some? user)
              (update summary user add-entry entry)
              summary))
          {}
          entries))

(defn top-users
  "Given a summary (see `summarize`), returns the names of the `n` users with the highest
   :total-ms, highest first. Users with the same total are ordered alphabetically."
  [summary n]
  (->> summary
       (sort-by (fn [[user stats]] [(- (:total-ms stats)) user]))
       (map key)
       (take n)))
