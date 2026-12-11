(ns retry.core
  "Retrying flaky operations.")

(defn sleep
  "Blocks the current thread for `ms` milliseconds. Returns nil."
  [ms]
  (when (pos? ms)
    (Thread/sleep (long ms)))
  nil)

(defn retry-call
  "Calls the zero-argument function `f` until it succeeds, as described in `with-retry`."
  [{:keys [max-attempts retry-on on-retry delay-ms]
    :or {max-attempts 3 retry-on Exception delay-ms 0}}
   f]
  (loop [attempt 1]
    (let [outcome (try
                    {:value (f)}
                    (catch Exception e
                      (if (and (< attempt max-attempts) (instance? retry-on e))
                        {:failure e}
                        (throw e))))]
      (if-let [failure (:failure outcome)]
        (do (when on-retry (on-retry attempt failure))
            (sleep delay-ms)
            (recur (inc attempt)))
        (:value outcome)))))

(defmacro with-retry
  "Evaluates `body` and returns its value, evaluating it again when it throws.

   `opts` is a map (evaluated once):
     :max-attempts  total number of attempts, default 3
     :retry-on      exception class to retry on, default Exception;
                    other exceptions are rethrown immediately
     :on-retry      (fn [attempt exception]) called before each retry with the
                    number of the attempt that just failed
     :delay-ms      milliseconds to `sleep` before each retry, default 0

   When the last attempt fails its exception is rethrown."
  [opts & body]
  `(retry-call ~opts (fn [] ~@body)))
