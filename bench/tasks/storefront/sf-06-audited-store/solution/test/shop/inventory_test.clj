(ns shop.inventory-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.inventory :as inventory]))

(deftest available-test
  (let [store (inventory/memory-store {"A" 5})]
    (is (= 5 (inventory/available store "A")))
    (is (= 0 (inventory/available store "UNKNOWN")))
    (is (= {} (inventory/snapshot (inventory/memory-store))))))

(deftest reserve-test
  (let [store (inventory/memory-store {"A" 5})]
    (is (true? (inventory/reserve! store "A" 2)))
    (is (= 3 (inventory/available store "A")))
    (testing "the last units can be reserved"
      (is (true? (inventory/reserve! store "A" 3))))
    (testing "insufficient stock leaves the store untouched"
      (is (false? (inventory/reserve! store "A" 1)))
      (is (false? (inventory/reserve! store "UNKNOWN" 1)))
      (is (= {"A" 0} (inventory/snapshot store))))))

(deftest release-test
  (let [store (inventory/memory-store {"A" 1})]
    (is (= 4 (inventory/release! store "A" 3)))
    (is (= 2 (inventory/release! store "B" 2)))
    (is (= {"A" 4 "B" 2} (inventory/snapshot store)))))

(deftest shortages-test
  (let [store (inventory/memory-store {"A" 5 "B" 1})]
    (is (= {} (inventory/shortages store {"A" 5 "B" 1})))
    (is (= {"B" 2 "C" 4} (inventory/shortages store {"A" 1 "B" 3 "C" 4})))))

(deftest low-stock-test
  (let [store (inventory/memory-store {"A" 5 "D" 2 "B" 0 "C" 2})]
    (is (= [["B" 0] ["C" 2] ["D" 2]] (inventory/low-stock store 2)))
    (is (= [["B" 0] ["C" 2] ["D" 2] ["A" 5]] (inventory/low-stock store 5)))
    (is (= [] (inventory/low-stock store -1)))))

(deftest reserve-all-test
  (testing "everything in stock"
    (let [store (inventory/memory-store {"A" 5 "B" 5})]
      (is (true? (inventory/reserve-all! store {"A" 2 "B" 5})))
      (is (= {"A" 3 "B" 0} (inventory/snapshot store)))))
  (testing "one SKU short: nothing stays reserved"
    (let [store (inventory/memory-store {"A" 5 "B" 1 "C" 5})]
      (is (false? (inventory/reserve-all! store {"A" 2 "B" 2 "C" 1})))
      (is (= {"A" 5 "B" 1 "C" 5} (inventory/snapshot store)))))
  (testing "nothing to reserve"
    (is (true? (inventory/reserve-all! (inventory/memory-store) {})))))
