(ns shop.orders-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.events :as events]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.test-support :as support :refer [eur thrown-type]])
  (:import (java.time Instant LocalDate)))

(def request
  {:cart {:items {"TSHIRT-M" 2 "BOOK-CLJ" 1}}
   :customer {:name "Ada Lovelace" :email "ada@example.com"}})

(deftest place-order-test
  (let [system (support/test-system)
        order (orders/place-order system request)]
    (testing "the order"
      (is (= "ORD-000001" (:order/id order)))
      (is (= :pending (:order/status order)))
      (is (= (:customer request) (:order/customer order)))
      (is (= :nl (:order/region order)))
      (is (= support/now (:order/created-at order)))
      (is (= [] (:order/history order)))
      (is (= {:subtotal (eur 7997)
              :discount (eur 0)
              :tax (eur 1200)
              :shipping (eur 495)
              :total (eur 9692)}
             (:order/totals order)))
      (is (= {:sku "TSHIRT-M"
              :name "Organic cotton T-shirt (M)"
              :category :apparel
              :qty 2
              :unit-price (eur 1999)
              :line-total (eur 3998)
              :net-total (eur 3998)}
             (second (:order/lines order)))))
    (testing "is stored"
      (is (= order (orders/fetch system "ORD-000001")))
      (is (= [order] (orders/all-orders system))))
    (testing "has its stock reserved"
      (is (= 38 (inventory/available (:store system) "TSHIRT-M")))
      (is (= 7 (inventory/available (:store system) "BOOK-CLJ"))))
    (testing "is announced in the event log"
      (is (= [{:event/type :order/placed
               :event/seq 1
               :event/at support/now
               :order/id "ORD-000001"
               :order/total (eur 9692)
               :order/lines [{:sku "BOOK-CLJ"
                              :qty 1
                              :category :books
                              :net-total (eur 3999)
                              :discount (eur 0)}
                             {:sku "TSHIRT-M"
                              :qty 2
                              :category :apparel
                              :net-total (eur 3998)
                              :discount (eur 0)}]
               :order/summary {:units 3
                               :categories [:apparel :books]
                               :discount (eur 0)}}]
             (events/events (:log system)))))))

(deftest place-order-options-test
  (let [order (orders/place-order (support/test-system)
                                  (assoc request
                                         :region :de
                                         :discounts [{:discount/type :discount/percentage :percent 10}]))]
    (is (= :de (:order/region order)))
    (is (= (eur 800) (get-in order [:order/totals :discount])))
    (is (= (eur 9028) (get-in order [:order/totals :total])))
    (is (= [(eur 3599) (eur 3598)] (mapv :net-total (:order/lines order))))))

(deftest place-order-failures-test
  (let [system (support/test-system)
        stock-before (inventory/snapshot (:store system))]
    (testing "invalid request"
      (is (= :schema/invalid (thrown-type (orders/place-order system (dissoc request :customer))))))
    (testing "empty cart"
      (is (= :cart/empty (thrown-type (orders/place-order system (assoc request :cart {:items {}}))))))
    (testing "unknown SKU"
      (is (= :cart/unknown-sku
             (thrown-type (orders/place-order system (assoc-in request [:cart :items "NOPE"] 1))))))
    (testing "insufficient stock is reported per SKU"
      (is (= {:type :inventory/insufficient-stock :shortages {"KEYBOARD" 1}}
             (try
               (orders/place-order system (assoc request :cart {:items {"TSHIRT-M" 2 "KEYBOARD" 5}}))
               (catch clojure.lang.ExceptionInfo e
                 (ex-data e))))))
    (testing "a failed order leaves no trace"
      (is (= stock-before (inventory/snapshot (:store system))))
      (is (= [] (orders/all-orders system)))
      (is (= [] (events/events (:log system)))))))

(def pending-order
  {:order/id "ORD-1"
   :order/status :pending
   :order/totals {:total (eur 9692)}
   :order/history []})

(deftest transition-test
  (let [at (Instant/parse "2026-03-02T12:00:00Z")
        paid (orders/transition pending-order {:event/type :pay
                                               :event/at at
                                               :payment/reference "PSP-1"})]
    (testing "paying"
      (is (= :paid (:order/status paid)))
      (is (= {:reference "PSP-1" :paid-at at} (:order/payment paid)))
      (is (= [{:from :pending :to :paid :event :pay :at at}] (:order/history paid))))
    (testing "shipping, delivering and returning"
      (let [shipped (orders/transition paid {:event/type :ship
                                             :event/at at
                                             :shipment/tracking-code "TT-42"})
            delivered (orders/transition shipped {:event/type :deliver :event/at at})
            returned (orders/transition delivered {:event/type :return :event/at at})]
        (is (= {:tracking-code "TT-42" :shipped-at at} (:order/shipment shipped)))
        (is (= :delivered (:order/status delivered)))
        (is (= :returned (:order/status returned)))
        (is (= [:pay :ship :deliver :return] (mapv :event (:order/history returned))))))
    (testing "cancelling a paid order refunds it"
      (let [refunded (orders/transition paid {:event/type :cancel :event/at at})]
        (is (= :refunded (:order/status refunded)))
        (is (= {:amount (eur 9692) :refunded-at at} (:order/refund refunded)))))
    (testing "cancelling a pending order involves no refund"
      (let [cancelled (orders/transition pending-order {:event/type :cancel :event/at at})]
        (is (= :cancelled (:order/status cancelled)))
        (is (not (contains? cancelled :order/refund)))))
    (testing "the state machine rejects everything else"
      (is (= :order/invalid-transition
             (thrown-type (orders/transition pending-order {:event/type :ship :event/at at}))))
      (is (= :order/invalid-transition
             (thrown-type (orders/transition paid {:event/type :pay :event/at at})))))))

(deftest apply-event-test
  (let [system (support/test-system)
        {:order/keys [id]} (orders/place-order system request)]
    (testing "the stored order moves through its life cycle"
      (is (= :paid (:order/status (orders/apply-event! system id {:event/type :pay
                                                                  :payment/reference "PSP-1"}))))
      (is (= :shipped (:order/status (orders/apply-event! system id {:event/type :ship}))))
      (is (= :shipped (:order/status (orders/fetch system id))))
      (is (= support/now (get-in (orders/fetch system id) [:order/shipment :shipped-at]))))
    (testing "every step is logged"
      (is (= [:order/placed :order/paid :order/shipped]
             (mapv :event/type (events/events (:log system)))))
      (is (= {:event/type :order/paid
              :event/seq 2
              :event/at support/now
              :order/id id
              :order/total (eur 9692)}
             (second (events/events (:log system))))))
    (testing "an event the state machine rejects changes nothing"
      (is (= :order/invalid-transition (thrown-type (orders/apply-event! system id {:event/type :pay}))))
      (is (= :shipped (:order/status (orders/fetch system id))))
      (is (= 3 (count (events/events (:log system))))))
    (is (= :order/not-found
           (thrown-type (orders/apply-event! system "ORD-999999" {:event/type :pay}))))))

(deftest cancel-test
  (let [system (support/test-system)
        stock-before (inventory/snapshot (:store system))
        {:order/keys [id]} (orders/place-order system request)]
    (testing "cancelling puts the stock back"
      (is (= :cancelled (:order/status (orders/cancel! system id))))
      (is (= stock-before (inventory/snapshot (:store system))))
      (is (= [:order/placed :order/cancelled]
             (mapv :event/type (events/events (:log system))))))
    (testing "an order cannot be cancelled twice"
      (is (= :order/invalid-transition (thrown-type (orders/cancel! system id))))
      (is (= stock-before (inventory/snapshot (:store system)))))))

(deftest expected-delivery-test
  (let [system (support/test-system)
        config (:config system)
        {:order/keys [id] :as order} (orders/place-order system request)]
    (testing "unknown until the order ships"
      (is (nil? (orders/expected-delivery config order))))
    (orders/apply-event! system id {:event/type :pay})
    (let [shipped (orders/apply-event! system id {:event/type :ship})]
      (is (= (LocalDate/parse "2026-03-03") (orders/expected-delivery config shipped)))
      (is (= (LocalDate/parse "2026-03-05")
             (orders/expected-delivery config (assoc shipped :order/region :de)))))))

(deftest restore-test
  (let [system (support/test-system)]
    (orders/place-order system request)
    (is (= 2 (orders/restore! system [{:order/id "ORD-B" :order/status :paid}
                                      {:order/id "ORD-A" :order/status :pending}])))
    (is (= ["ORD-A" "ORD-B"] (mapv :order/id (orders/all-orders system))))
    (testing "what was stored before is gone"
      (is (= :order/not-found (thrown-type (orders/fetch system "ORD-000001")))))))
