(ns kv.cache
  "A read-through cache: values are computed by a loader function on first access.")

(defn new-cache
  "Creates an empty cache."
  []
  (atom {}))

(defn fetch!
  "Returns the cached value for `k`. On a miss, calls `(loader k)`, caches the result
   (nil included) and returns it."
  [cache k loader]
  (if-let [entry (find @cache k)]
    (val entry)
    (let [v (loader k)]
      (swap! cache assoc k v)
      v)))

(defn invalidate!
  "Removes `k` from the cache. Returns nil."
  [cache k]
  (swap! cache dissoc k)
  nil)

(defn cached-keys
  "Returns the set of keys that have a cached value."
  [cache]
  (set (keys @cache)))

(defn cached-value
  "Returns the cached value for `k` without calling any loader, or `not-found`
   (default nil) when `k` is not cached."
  ([cache k] (cached-value cache k nil))
  ([cache k not-found]
   (if-let [entry (find @cache k)]
     (val entry)
     not-found)))
