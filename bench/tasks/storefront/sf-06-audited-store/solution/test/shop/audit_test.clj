(ns shop.audit-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.audit :as audit]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.test-support :refer [now test-system thrown-type]]))

(defn- audited
  [stock]
  (audit/audited-store (inventory/memory-store stock) {:clock (constantly now)}))

(deftest audited-store-test
  (let [store (audited {"A" 5})]
    (testing "behaves like the store it wraps"
      (is (true? (inventory/reserve! store "A" 2)))
      (is (false? (inventory/reserve! store "A" 4)))
      (is (= 4 (inventory/release! store "A" 1)))
      (is (= 4 (inventory/available store "A")))
      (is (= {"A" 4} (inventory/snapshot store))))
    (testing "records reservations and releases, not reads"
      (is (= [{:seq 1 :op :reserve :sku "A" :qty 2 :ok? true :level 3 :at now}
              {:seq 2 :op :reserve :sku "A" :qty 4 :ok? false :level 3 :at now}
              {:seq 3 :op :release :sku "A" :qty 1 :ok? true :level 4 :at now}]
             (audit/audit-trail store))))))

(deftest rollback-test
  (let [store (audited {"A" 5 "B" 1})]
    (is (false? (inventory/reserve-all! store (array-map "A" 2 "B" 3))))
    (is (= [[:reserve "A" true 3] [:reserve "B" false 1] [:release "A" true 5]]
           (map (juxt :op :sku :ok? :level) (audit/audit-trail store))))))

(deftest system-test
  (let [store (audited {"KEYBOARD" 1})
        system (test-system {:store store})
        request {:cart {:items {"KEYBOARD" 1}}
                 :customer {:name "Ada Lovelace" :email "ada@example.com"}}
        order (orders/place-order system request)]
    (is (= :inventory/insufficient-stock (thrown-type (orders/place-order system request))))
    (orders/cancel! system (:order/id order))
    (is (= [[:reserve true 0] [:reserve false 0] [:release true 1]]
           (map (juxt :op :ok? :level) (audit/audit-trail store))))))
