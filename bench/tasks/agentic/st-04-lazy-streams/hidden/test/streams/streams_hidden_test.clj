(ns streams.streams-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [streams.core :as s]))

(defn- tripwire
  "An infinite, unchunked sequence 0, 1, 2, ... that throws when an element beyond `limit` is realized."
  [limit]
  (map (fn [i]
         (when (> i limit)
           (throw (ex-info "input realized too far" {:index i :limit limit})))
         i)
       (iterate inc 0)))

(defn- nums= [expected actual]
  (and (= (count expected) (count actual))
       (every? true? (map == expected actual))))

(deftest take-until-test
  (is (= [] (s/take-until neg? [])))
  (is (= [] (s/take-until neg? nil)))
  (is (= [1 2 3] (s/take-until neg? [1 2 3])) "no match returns everything")
  (is (= [-1] (s/take-until neg? [-1 2 3])))
  (is (= [1 nil] (s/take-until nil? [1 nil 2])) "nil items are items")
  (is (= [false true] (s/take-until true? [false true false])))
  (testing "infinite input"
    (is (= [0 1 2 3 4 5] (s/take-until #(= 5 %) (range))))
    (is (= [0 1 2] (take 3 (s/take-until (constantly false) (range))))))
  (testing "laziness"
    (is (= [0 1 2 3 4 5] (s/take-until #(= 5 %) (tripwire 6))))
    (is (seq? (s/take-until neg? (tripwire 0))))))

(deftest dedupe-by-test
  (is (= [] (s/dedupe-by identity [])))
  (is (= [1 2 1 3] (s/dedupe-by identity [1 1 2 2 2 1 3 3])))
  (is (= ["a" "bb" "c"] (s/dedupe-by count ["a" "b" "bb" "cc" "c"])))
  (is (= [nil 1 nil] (s/dedupe-by identity [nil nil 1 nil])) "nil items and nil keys work")
  (is (= [{:k nil :n 1} {:k 1 :n 3}] (s/dedupe-by :k [{:k nil :n 1} {:k nil :n 2} {:k 1 :n 3}])))
  (testing "infinite input"
    (is (= [0 3 6 9] (take 4 (s/dedupe-by #(quot % 3) (range))))))
  (testing "laziness"
    (is (= [0 3 6] (take 3 (s/dedupe-by #(quot % 3) (tripwire 7)))))))

(deftest moving-average-test
  (is (nums= [] (s/moving-average 3 [1 2])))
  (is (nums= [] (s/moving-average 3 [])))
  (is (nums= [2] (s/moving-average 3 [1 2 3])))
  (is (nums= [1 2 3] (s/moving-average 1 [1 2 3])))
  (is (nums= [1.5 2.5 3.5] (s/moving-average 2 [1 2 3 4])))
  (is (nums= [2.0 4.0] (s/moving-average 2 [1.0 3.0 5.0])))
  (testing "infinite input"
    (is (nums= [1 2 3 4] (take 4 (s/moving-average 3 (range))))))
  (testing "laziness"
    (is (nums= [1 2 3 4] (take 4 (s/moving-average 3 (tripwire 7)))))))

(deftest batch-by-weight-test
  (is (= [] (s/batch-by-weight 10 identity [])))
  (is (= [[1 2 3 4]] (s/batch-by-weight 10 identity [1 2 3 4])) "a batch may weigh exactly max-weight")
  (is (= [[5 5] [5]] (s/batch-by-weight 10 identity [5 5 5])))
  (is (= [[11] [12] [1]] (s/batch-by-weight 10 identity [11 12 1])) "oversized items stand alone")
  (is (= [["aa" "bbb"] ["cccc" "d"]] (s/batch-by-weight 5 count ["aa" "bbb" "cccc" "d"])))
  (is (= [["aa" "bbb"] ["cccc"] ["dd"]] (s/batch-by-weight 5 count ["aa" "bbb" "cccc" "dd"])))
  (is (every? vector? (s/batch-by-weight 3 identity [1 1 1 1 1])))
  (is (= [[0 0 0]] (s/batch-by-weight 0 identity [0 0 0])))
  (testing "infinite input"
    (is (= [[0 1 2 3 4] [5] [6] [7]] (take 4 (s/batch-by-weight 10 identity (range))))))
  (testing "laziness"
    (is (= [[0 1 2 3 4] [5]] (take 2 (s/batch-by-weight 10 identity (tripwire 7)))))))
