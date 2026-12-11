(ns shop.util-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.util :as util]))

(deftest keyed-by-test
  (is (= {1 {:id 1 :name "a"} 2 {:id 2 :name "b"}}
         (util/keyed-by :id [{:id 1 :name "a"} {:id 2 :name "b"}])))
  (is (= {} (util/keyed-by :id [])))
  (testing "the last item wins when keys collide"
    (is (= {1 {:id 1 :name "z"}}
           (util/keyed-by :id [{:id 1 :name "a"} {:id 1 :name "z"}])))))

(deftest sum-by-test
  (is (= 6 (util/sum-by :n [{:n 1} {:n 2} {:n 3}])))
  (is (= 0 (util/sum-by :n []))))

(deftest deep-merge-test
  (is (= {:a {:b 1 :c 3 :d 4}} (util/deep-merge {:a {:b 1 :c 2}} {:a {:c 3 :d 4}})))
  (testing "non-map values are replaced, not merged"
    (is (= {:a [3]} (util/deep-merge {:a [1 2]} {:a [3]}))))
  (is (= {} (util/deep-merge))))

(deftest parse-long-safe-test
  (is (= 42 (util/parse-long-safe "42")))
  (is (= -7 (util/parse-long-safe " -7 ")))
  (is (nil? (util/parse-long-safe nil)))
  (is (nil? (util/parse-long-safe "12.5")))
  (is (nil? (util/parse-long-safe "abc"))))
