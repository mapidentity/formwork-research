(ns shop.placed-event-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.events :as events]
            [shop.orders :as orders]
            [shop.test-support :as support :refer [eur]]))

(def customer {:name "Ada Lovelace" :email "ada@example.com"})

(defn- place!
  "Places an order for `items` (sku -> qty) and returns it."
  ([system items] (place! system items {}))
  ([system items options]
   (orders/place-order system (merge {:cart {:items items} :customer customer} options))))

(def ten-percent {:discount/type :discount/percentage :percent 10})

;; The :order/placed event written by shop.orders/place-order

(deftest placed-event-without-discount
  (let [system (support/test-system)]
    (place! system {"TSHIRT-M" 2 "BOOK-CLJ" 1})
    (is (= [{:event/type :order/placed
             :event/seq 1
             :event/at support/now
             :order/id "ORD-000001"
             :order/total (eur 9692)
             :order/lines [{:sku "BOOK-CLJ" :qty 1 :category :books
                            :net-total (eur 3999) :discount (eur 0)}
                           {:sku "TSHIRT-M" :qty 2 :category :apparel
                            :net-total (eur 3998) :discount (eur 0)}]
             :order/summary {:units 3 :categories [:apparel :books] :discount (eur 0)}}]
           (events/events (:log system))))))

(deftest placed-event-with-discount
  (let [system (support/test-system)]
    (place! system {"TSHIRT-M" 2 "BOOK-CLJ" 1} {:region :de :discounts [ten-percent]})
    (let [[event :as logged] (events/events (:log system))]
      (is (= 1 (count logged)))
      (testing "what was there before is still there"
        (is (= {:event/type :order/placed
                :event/seq 1
                :event/at support/now
                :order/id "ORD-000001"
                :order/total (eur 9028)}
               (select-keys event [:event/type :event/seq :event/at :order/id :order/total]))))
      (testing "lines carry category, net total and their share of the discount"
        (is (= [{:sku "BOOK-CLJ" :qty 1 :category :books :net-total (eur 3599) :discount (eur 400)}
                {:sku "TSHIRT-M" :qty 2 :category :apparel :net-total (eur 3598) :discount (eur 400)}]
               (:order/lines event))))
      (testing "summary"
        (is (= {:units 3 :categories [:apparel :books] :discount (eur 800)}
               (:order/summary event)))
        (is (vector? (get-in event [:order/summary :categories]))))
      (testing "nothing else was added"
        (is (= #{:event/type :event/seq :event/at :order/id :order/total :order/lines :order/summary}
               (set (keys event))))))))

(deftest placed-event-with-several-lines-per-category
  (let [system (support/test-system)]
    (place! system {"TEA-100" 3 "COFFEE-1KG" 1 "MUG-STONE" 2}
            {:discounts [{:discount/type :discount/fixed :amount 500}]})
    (let [event (first (events/events (:log system)))]
      (is (= (eur 8578) (:order/total event)))
      (is (= [{:sku "COFFEE-1KG" :qty 1 :category :food :net-total (eur 1726) :discount (eur 124)}
              {:sku "MUG-STONE" :qty 2 :category :home :net-total (eur 2705) :discount (eur 195)}
              {:sku "TEA-100" :qty 3 :category :food :net-total (eur 2504) :discount (eur 181)}]
             (:order/lines event)))
      (testing "categories are distinct and sorted"
        (is (= {:units 6 :categories [:food :home] :discount (eur 500)}
               (:order/summary event)))))))

(deftest placed-event-categories-are-sorted
  (let [system (support/test-system)]
    (place! system {"SOCKS-3PK" 1 "KETTLE" 1 "LAMP-DESK" 2 "GIFT-CARD" 1 "CHOC-BAR" 4 "BOOK-GEB" 1})
    (let [event (first (events/events (:log system)))]
      (is (= ["BOOK-GEB" "CHOC-BAR" "GIFT-CARD" "KETTLE" "LAMP-DESK" "SOCKS-3PK"]
             (mapv :sku (:order/lines event))))
      (is (= [:books :food :gift-cards :home :electronics :apparel]
             (mapv :category (:order/lines event))))
      (is (= {:units 10
              :categories [:apparel :books :electronics :food :gift-cards :home]
              :discount (eur 0)}
             (:order/summary event))))))

(deftest a-single-line-order
  (let [system (support/test-system)]
    (place! system {"GIFT-CARD" 2})
    (let [event (first (events/events (:log system)))]
      (is (= [{:sku "GIFT-CARD" :qty 2 :category :gift-cards :net-total (eur 5000) :discount (eur 0)}]
             (:order/lines event)))
      (is (= {:units 2 :categories [:gift-cards] :discount (eur 0)} (:order/summary event))))))

(deftest the-order-itself-and-the-other-events-are-unchanged
  (let [system (support/test-system)
        order (place! system {"TSHIRT-M" 2 "BOOK-CLJ" 1} {:discounts [ten-percent]})
        id (:order/id order)]
    (is (= {:sku "TSHIRT-M"
            :name "Organic cotton T-shirt (M)"
            :category :apparel
            :qty 2
            :unit-price (eur 1999)
            :line-total (eur 3998)
            :net-total (eur 3598)}
           (second (:order/lines order))))
    (is (not (contains? order :order/summary)))
    (orders/apply-event! system id {:event/type :pay})
    (is (= {:event/type :order/paid
            :event/seq 2
            :event/at support/now
            :order/id id
            :order/total (eur 8772)}
           (second (events/events (:log system)))))))

;; The read model in shop.events

(defn- placed
  "A new-style :order/placed event. `lines` are [sku qty category net-total discount]."
  [id total lines]
  {:event/type :order/placed
   :order/id id
   :order/total (eur total)
   :order/lines (mapv (fn [[sku qty category net-total discount]]
                        {:sku sku :qty qty :category category
                         :net-total (eur net-total) :discount (eur discount)})
                      lines)
   :order/summary {:units (reduce + (map second lines))
                   :categories (vec (sort (distinct (map #(nth % 2) lines))))
                   :discount (eur (reduce + (map #(nth % 4) lines)))}})

(defn- old-placed
  "An :order/placed event as it was logged before lines carried details. `lines` are [sku qty]."
  [id total lines]
  {:event/type :order/placed
   :order/id id
   :order/total (eur total)
   :order/lines (mapv (fn [[sku qty]] {:sku sku :qty qty}) lines)})

(def new-history
  [(placed "ORD-1" 9028 [["BOOK-CLJ" 1 :books 3599 400] ["TSHIRT-M" 2 :apparel 3598 400]])
   (placed "ORD-2" 8578 [["COFFEE-1KG" 1 :food 1726 124] ["MUG-STONE" 2 :home 2705 195] ["TEA-100" 3 :food 2504 181]])
   {:event/type :order/paid :order/id "ORD-1" :order/total (eur 9028)}
   (placed "ORD-3" 4854 [["BOOK-CLJ" 1 :books 3999 0]])])

(def old-history
  [(old-placed "ORD-1" 5000 [["TEA-100" 2] ["KETTLE" 1]])
   (old-placed "ORD-2" 3000 [["TEA-100" 1]])
   {:event/type :order/paid :order/id "ORD-1" :order/total (eur 5000)}
   {:event/type :order/paid :order/id "ORD-2" :order/total (eur 3000)}
   {:event/type :order/refunded :order/id "ORD-2" :order/total (eur 3000)}])

(deftest initial-state-has-the-new-keys
  (is (= {:orders-placed 0
          :open-orders #{}
          :revenue 0
          :units-sold {}
          :category-sales {}
          :discounts 0}
         events/initial-state))
  (is (= events/initial-state (events/replay [])))
  (is (= events/initial-state (events/replay [{:event/type :newsletter/sent}]))))

(deftest replay-of-detailed-events
  (is (= {:orders-placed 3
          :open-orders #{"ORD-1" "ORD-2" "ORD-3"}
          :revenue 9028
          :units-sold {"BOOK-CLJ" 2 "TSHIRT-M" 2 "COFFEE-1KG" 1 "MUG-STONE" 2 "TEA-100" 3}
          :category-sales {:books 7598 :apparel 3598 :food 4230 :home 2705}
          :discounts 1300}
         (events/replay new-history)))
  (testing "one event at a time"
    (is (= {:books 3599 :apparel 3598}
           (:category-sales (events/project events/initial-state (first new-history)))))
    (is (= 800 (:discounts (events/project events/initial-state (first new-history)))))
    (is (= {:books 3999} (:category-sales (events/replay [(last new-history)]))))
    (is (= 0 (:discounts (events/replay [(last new-history)])))))
  (testing "replaying can continue from an earlier state"
    (doseq [n (range (inc (count new-history)))]
      (is (= (events/replay new-history)
             (events/replay (events/replay (take n new-history)) (drop n new-history)))))))

(deftest replay-of-events-logged-before-the-change
  (is (= {:orders-placed 2
          :open-orders #{"ORD-1"}
          :revenue 5000
          :units-sold {"TEA-100" 3 "KETTLE" 1}
          :category-sales {}
          :discounts 0}
         (events/replay old-history)))
  (testing "a single old event"
    (is (= {:orders-placed 1
            :open-orders #{"ORD-9"}
            :revenue 0
            :units-sold {"CHOC-BAR" 12}
            :category-sales {}
            :discounts 0}
           (events/replay [(old-placed "ORD-9" 4000 [["CHOC-BAR" 12]])])))))

(deftest replay-of-a-mixed-log
  (let [mixed [(old-placed "ORD-1" 5000 [["TEA-100" 2] ["KETTLE" 1]])
               (placed "ORD-2" 8578 [["COFFEE-1KG" 1 :food 1726 124]
                                     ["MUG-STONE" 2 :home 2705 195]
                                     ["TEA-100" 3 :food 2504 181]])
               {:event/type :order/paid :order/id "ORD-1" :order/total (eur 5000)}
               (old-placed "ORD-3" 3000 [["TEA-100" 1]])
               (placed "ORD-4" 9028 [["BOOK-CLJ" 1 :books 3599 400] ["TSHIRT-M" 2 :apparel 3598 400]])
               {:event/type :order/cancelled :order/id "ORD-3"}]
        state (events/replay mixed)]
    (is (= {:orders-placed 4
            :open-orders #{"ORD-1" "ORD-2" "ORD-4"}
            :revenue 5000
            :units-sold {"TEA-100" 6 "KETTLE" 1 "COFFEE-1KG" 1 "MUG-STONE" 2 "BOOK-CLJ" 1 "TSHIRT-M" 2}
            :category-sales {:food 4230 :home 2705 :books 3599 :apparel 3598}
            :discounts 1300}
           state))
    (testing "old events add no nil category"
      (is (not (contains? (:category-sales state) nil))))
    (testing "whichever kind of event comes first"
      (is (= (select-keys state [:orders-placed :units-sold :category-sales :discounts])
             (select-keys (events/replay (reverse mixed))
                          [:orders-placed :units-sold :category-sales :discounts]))))))

(deftest later-events-leave-the-new-keys-alone
  (let [placed-only (events/replay (take 2 new-history))
        later [{:event/type :order/paid :order/id "ORD-1" :order/total (eur 9028)}
               {:event/type :order/shipped :order/id "ORD-1" :order/total (eur 9028)}
               {:event/type :order/delivered :order/id "ORD-1" :order/total (eur 9028)}
               {:event/type :order/returned :order/id "ORD-1" :order/total (eur 9028)}
               {:event/type :order/cancelled :order/id "ORD-2" :order/total (eur 8578)}]
        final (events/replay placed-only later)]
    (is (= {:books 3599 :apparel 3598 :food 4230 :home 2705} (:category-sales placed-only)))
    (is (= 1300 (:discounts placed-only)))
    (is (= (:category-sales placed-only) (:category-sales final)))
    (is (= (:discounts placed-only) (:discounts final)))
    (is (= 0 (:revenue final)))
    (is (= #{} (:open-orders final)))))

;; Both together

(deftest orders-to-read-model
  (let [system (support/test-system)
        a (place! system {"TSHIRT-M" 2 "BOOK-CLJ" 1})
        b (place! system {"TSHIRT-M" 2 "BOOK-CLJ" 1} {:region :de :discounts [ten-percent]})
        c (place! system {"TEA-100" 3 "COFFEE-1KG" 1 "MUG-STONE" 2}
                  {:discounts [{:discount/type :discount/fixed :amount 500}]})
        after-placing (events/replay (events/events (:log system)))]
    (is (= {:orders-placed 3
            :open-orders #{"ORD-000001" "ORD-000002" "ORD-000003"}
            :revenue 0
            :units-sold {"TSHIRT-M" 4 "BOOK-CLJ" 2 "TEA-100" 3 "COFFEE-1KG" 1 "MUG-STONE" 2}
            :category-sales {:apparel 7596 :books 7598 :food 4230 :home 2705}
            :discounts 1300}
           after-placing))
    (orders/cancel! system (:order/id a))
    (orders/apply-event! system (:order/id b) {:event/type :pay})
    (orders/apply-event! system (:order/id c) {:event/type :pay})
    (orders/cancel! system (:order/id c))
    (is (= (assoc after-placing :open-orders #{"ORD-000002"} :revenue 9028)
           (events/replay (events/events (:log system)))))
    (testing "the read model can be brought up to date from where it was"
      (is (= (events/replay (events/events (:log system)))
             (events/replay after-placing (events/events-since (:log system) 3)))))))
