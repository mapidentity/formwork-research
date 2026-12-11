(ns shop.macros-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.macros :refer [when-let* with-timing]]))

(defn- stepping-clock
  "A clock that returns the given times one after the other."
  [& times]
  (let [remaining (atom times)]
    (fn []
      (let [[t] @remaining]
        (swap! remaining rest)
        t))))

(deftest with-timing-test
  (testing "returns the result and the time the clock says has passed"
    (let [clock (stepping-clock 1000 1250)]
      (is (= {:result 3 :elapsed-ms 250} (with-timing clock (+ 1 2))))))
  (testing "the body is evaluated exactly once"
    (let [clock (constantly 5)
          calls (atom 0)]
      (is (= {:result :done :elapsed-ms 0}
             (with-timing clock (swap! calls inc) :done)))
      (is (= 1 @calls)))))

(deftest when-let*-test
  (is (= 3 (when-let* [a 1 b 2] (+ a b))))
  (testing "later bindings see earlier ones"
    (is (= 4 (when-let* [a 2 b (* a a)] b))))
  (testing "nil or false anywhere short-circuits"
    (is (nil? (when-let* [a nil b 2] (+ a b))))
    (is (nil? (when-let* [a 1 b false] [a b]))))
  (testing "without bindings the body is simply evaluated"
    (is (= :body (when-let* [] :body)))))
