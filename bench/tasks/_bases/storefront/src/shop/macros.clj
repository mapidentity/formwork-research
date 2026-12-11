(ns shop.macros
  "The few macros of the code base.")

(defmacro with-timing
  "Evaluates `body` once and returns {:result <value of body> :elapsed-ms n}.
  `clock` is a zero-argument function returning the current time in
  milliseconds; it is called once before and once after the body."
  [clock & body]
  `(let [clock# ~clock
         start# (clock#)
         result# (do ~@body)]
     {:result result#
      :elapsed-ms (- (clock#) start#)}))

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
