(ns shop.events-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.events :as events]
            [shop.test-support :refer [eur]]))

(deftest append-test
  (let [log (events/new-log)]
    (is (= [] (events/events log)))
    (is (= {:event/type :order/placed :order/id "ORD-1" :event/seq 1}
           (events/append! log {:event/type :order/placed :order/id "ORD-1"})))
    (is (= 2 (:event/seq (events/append! log {:event/type :order/paid :order/id "ORD-1"}))))
    (is (= [1 2] (mapv :event/seq (events/events log))))))

(deftest events-since-test
  (let [log (events/new-log)]
    (doseq [type [:a :b :c]]
      (events/append! log {:event/type type}))
    (is (= [:a :b :c] (mapv :event/type (events/events-since log 0))))
    (is (= [:c] (mapv :event/type (events/events-since log 2))))
    (is (= [] (events/events-since log 10)))))

(def history
  [{:event/type :order/placed :order/id "ORD-1" :order/total (eur 5000)
    :order/lines [{:sku "TEA-100" :qty 2} {:sku "KETTLE" :qty 1}]}
   {:event/type :order/placed :order/id "ORD-2" :order/total (eur 3000)
    :order/lines [{:sku "TEA-100" :qty 1}]}
   {:event/type :order/paid :order/id "ORD-1" :order/total (eur 5000)}
   {:event/type :order/paid :order/id "ORD-2" :order/total (eur 3000)}
   {:event/type :order/shipped :order/id "ORD-1" :order/total (eur 5000)}
   {:event/type :order/refunded :order/id "ORD-2" :order/total (eur 3000)}])

(deftest replay-test
  (is (= events/initial-state (events/replay [])))
  (is (= {:orders-placed 2
          :open-orders #{"ORD-1"}
          :revenue 5000
          :units-sold {"TEA-100" 3 "KETTLE" 1}
          :category-sales {}
          :discounts 0}
         (events/replay history)))
  (testing "replaying can continue from an earlier state"
    (is (= (events/replay history)
           (events/replay (events/replay (take 3 history)) (drop 3 history)))))
  (testing "unknown events are ignored"
    (is (= events/initial-state (events/replay [{:event/type :newsletter/sent}])))))

(deftest latest-per-order-test
  (is (= {"ORD-1" :order/shipped "ORD-2" :order/refunded}
         (update-vals (events/latest-per-order history) :event/type)))
  (is (= {} (events/latest-per-order [{:event/type :newsletter/sent}]))))
