(ns streams.core-test
  (:require [clojure.test :refer [deftest is]]
            [streams.core :as s]))

(deftest docstring-examples
  (is (= [3 1 -2] (s/take-until neg? [3 1 -2 5])))
  (is (= [{:id 1 :v :a} {:id 2 :v :c} {:id 1 :v :d}]
         (s/dedupe-by :id [{:id 1 :v :a} {:id 1 :v :b} {:id 2 :v :c} {:id 1 :v :d}])))
  (is (= [2 3 4] (s/moving-average 3 [1 2 3 4 5])))
  (is (= [[4 4] [4] [11] [1 2]] (s/batch-by-weight 10 identity [4 4 4 11 1 2]))))
