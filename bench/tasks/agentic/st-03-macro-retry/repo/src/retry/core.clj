(ns retry.core
  "Retrying flaky operations.")

(defmacro with-retry
  "Evaluates `body` and returns its value, evaluating it again when it throws.

   `opts` is a map:
     :max-attempts  total number of attempts, default 3
     :retry-on      exception class to retry on, default Exception;
                    other exceptions are rethrown immediately

   When the last attempt fails its exception is rethrown."
  [opts & body]
  `(loop [~'attempt 1]
     (let [~'result (try
                      {:value (do ~@body)}
                      (catch Exception ~'e
                        (if (and (< ~'attempt (:max-attempts ~opts 3))
                                 (instance? (:retry-on ~opts Exception) ~'e))
                          ::retry
                          (throw ~'e))))]
       (if (= ::retry ~'result)
         (recur (inc ~'attempt))
         (:value ~'result)))))
