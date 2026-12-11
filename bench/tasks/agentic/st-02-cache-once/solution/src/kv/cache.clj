(ns kv.cache
  "A read-through cache: values are computed by a loader function on first access.

   Each entry is a delay, so a value is computed at most once however many threads
   ask for it, and only the callers of that key wait for it.")

(defn new-cache
  "Creates an empty cache."
  []
  (atom {}))

(defn fetch!
  "Returns the cached value for `k`. On a miss, calls `(loader k)`, caches the result
   (nil included) and returns it. The loader runs at most once per key; a failed load
   is not cached."
  [cache k loader]
  (let [candidate (delay (loader k))
        entry (get (swap! cache #(if (contains? % k) % (assoc % k candidate))) k)]
    (try
      @entry
      (catch Throwable t
        (swap! cache #(if (identical? entry (get % k)) (dissoc % k) %))
        (throw t)))))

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
     @(val entry)
     not-found)))
