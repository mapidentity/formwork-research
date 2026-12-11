(ns shop.macros
  "The few macros of the code base.")

(defn timed-call
  "The function behind `with-timing`: calls the zero-argument function `f`
  and returns {:result <value of (f)> :elapsed-ms n}.

  `clock-or-opts` is either a clock (a zero-argument function returning the
  current time in milliseconds) or a map {:clock <clock> :on-done <fn>}. The
  clock is called once before and once after `f`. An :on-done function is then
  called with the returned map; its own result is ignored. When `f` throws,
  the exception propagates and :on-done is not called."
  [clock-or-opts f]
  (let [{:keys [clock on-done]} (if (map? clock-or-opts)
                                  clock-or-opts
                                  {:clock clock-or-opts})
        start (clock)
        result (f)
        timing {:result result
                :elapsed-ms (- (clock) start)}]
    (when on-done
      (on-done timing))
    timing))

(defmacro with-timing
  "Evaluates `body` once and returns {:result <value of body> :elapsed-ms n}.
  `clock` is a zero-argument function returning the current time in
  milliseconds; it is called once before and once after the body.

  Instead of a clock, the first argument may evaluate to a map of options
  {:clock <clock> :on-done <fn>}. :on-done is optional: a function that is
  called once with the returned map after the body has finished (not when
  the body throws); what it returns is ignored.

  The first argument is evaluated exactly once, and no local of the calling
  code is shadowed."
  [clock & body]
  `(timed-call ~clock (fn [] ~@body)))

(defmacro when-let*
  "Like when-let, but for any number of bindings: `body` is evaluated only
  when every bound value is truthy, and evaluation stops at the first one that
  is not. Later bindings can refer to earlier ones."
  [bindings & body]
  (assert (vector? bindings) "when-let* requires a vector for its bindings")
  (assert (even? (count bindings)) "when-let* requires an even number of binding forms")
  (if (seq bindings)
    `(when-let [~(first bindings) ~(second bindings)]
       (when-let* ~(subvec bindings 2) ~@body))
    `(do ~@body)))
