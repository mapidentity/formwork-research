(ns shop.system-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.events :as events]
            [shop.inventory :as inventory]
            [shop.system :as system]
            [shop.test-support :as support])
  (:import (java.time Instant)))

(deftest new-system-test
  (let [system (system/new-system)]
    (is (= #{:config :catalog :store :orders :log :clock :id-fn} (set (keys system))))
    (is (= :EUR (get-in system [:config :currency])))
    (is (= 16 (count (catalog/products (:catalog system)))))
    (testing "the store holds the configured opening stock"
      (is (= (get-in system [:config :inventory]) (inventory/snapshot (:store system)))))
    (is (= {} @(:orders system)))
    (is (= [] (events/events (:log system))))
    (is (instance? Instant ((:clock system))))))

(deftest overrides-test
  (testing "parts can be replaced"
    (let [store (inventory/memory-store {"TEA-100" 1})
          system (system/new-system {:clock (constantly support/now) :store store})]
      (is (= support/now ((:clock system))))
      (is (identical? store (:store system)))))
  (testing "config overrides are merged into the configuration file"
    (let [system (system/new-system {:config {:default-region :de
                                              :inventory {"TEA-100" 1}}})]
      (is (= :de (get-in system [:config :default-region])))
      (is (= :EUR (get-in system [:config :currency])))
      (is (= 1 (inventory/available (:store system) "TEA-100")))
      (is (= 6 (inventory/available (:store system) "KETTLE"))))))

(deftest sequential-ids-test
  (let [id-fn (system/sequential-ids)]
    (is (= ["ORD-000001" "ORD-000002" "ORD-000003"] (repeatedly 3 id-fn))))
  (testing "every system counts for itself"
    (is (= "ORD-000001" ((:id-fn (system/new-system)))))
    (is (= "ORD-000001" ((:id-fn (system/new-system)))))))
