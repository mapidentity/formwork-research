(ns shop.test-support
  "Fixtures shared by the tests."
  (:require [shop.money :as money]
            [shop.system :as system])
  (:import (java.time Instant)))

(def now
  "A fixed instant: Monday 2 March 2026, 10:15:30 UTC."
  (Instant/parse "2026-03-02T10:15:30Z"))

(defn test-system
  "A fresh system with a fixed clock. `overrides` are passed on to
  shop.system/new-system."
  ([] (test-system {}))
  ([overrides]
   (system/new-system (merge {:clock (constantly now)} overrides))))

(defn eur
  "Money in EUR."
  [amount]
  (money/money amount :EUR))

(defmacro thrown-type
  "The :type in the ex-data of the ex-info that `body` throws, or nil when
  `body` does not throw one."
  [& body]
  `(try
     ~@body
     nil
     (catch clojure.lang.ExceptionInfo e#
       (:type (ex-data e#)))))
