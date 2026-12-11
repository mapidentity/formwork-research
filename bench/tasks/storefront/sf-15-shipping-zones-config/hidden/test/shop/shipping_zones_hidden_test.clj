(ns shop.shipping-zones-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.http :as http]
            [shop.orders :as orders]
            [shop.pricing :as pricing]
            [shop.shipping :as shipping]
            [shop.test-support :as support :refer [eur thrown-type]])
  (:import (java.time Instant LocalDate)))

(def shop-config (config/load-config))
(def shop-catalog (catalog/load-catalog))

(defn- line [sku qty weight-g]
  {:sku sku :qty qty :product {:sku sku :weight-g weight-g}})

(def light
  "Lines that make one parcel of 1210 g."
  [(line "TSHIRT-M" 2 180) (line "BOOK-CLJ" 1 850)])

(defn- cost
  "Shipping cost in minor units."
  ([region merchandise] (cost shop-config region light merchandise))
  ([config region lines merchandise]
   (:amount (shipping/cost config region lines (eur merchandise)))))

;; resources/config.edn

(deftest configured-zones
  (let [{:keys [domestic eu nordic world]} (get-in shop-config [:shipping :zones])]
    (testing "the global threshold is still there"
      (is (= 15000 (get-in shop-config [:shipping :free-shipping-threshold]))))
    (testing "thresholds per zone"
      (is (= 10000 (:free-shipping-threshold domestic)))
      (is (not (contains? eu :free-shipping-threshold)))
      (is (contains? world :free-shipping-threshold))
      (is (nil? (:free-shipping-threshold world)))
      (is (= 20000 (:free-shipping-threshold nordic))))
    (testing "surcharge"
      (is (= 8 (:surcharge-percent world))))
    (testing "the new zone"
      (is (= #{:se :dk} (:regions nordic)))
      (is (= 4 (:transit-days nordic)))
      (is (= [{:max-weight-g 2000 :price 1095}
              {:max-weight-g 10000 :price 1895}
              {:max-weight-g 20000 :price 2995}]
             (:rates nordic))))
    (testing "the existing zones keep their regions, transit days and rates"
      (is (= [#{:nl} #{:de :be} #{:uk :us}] (mapv :regions [domestic eu world])))
      (is (= [1 3 7] (mapv :transit-days [domestic eu world])))
      (is (= [[495 695 1295] [895 1495 2495] [1695 3495 5995]]
             (mapv #(mapv :price (:rates %)) [domestic eu world]))))))

(deftest configured-regions
  (is (= :nordic (config/zone-for-region shop-config :se)))
  (is (= :nordic (config/zone-for-region shop-config :dk)))
  (is (= [:domestic :eu :eu :world :world]
         (mapv #(config/zone-for-region shop-config %) [:nl :de :be :uk :us])))
  (testing "tax rates of the new regions"
    (is (= [25 12 0] (mapv #(config/tax-rate shop-config :se %) [:standard :reduced :zero])))
    (is (= [25 25 0] (mapv #(config/tax-rate shop-config :dk %) [:standard :reduced :zero]))))
  (testing "the others are untouched"
    (is (= {:nl {:standard 21 :reduced 9 :zero 0}
            :de {:standard 19 :reduced 7 :zero 0}
            :be {:standard 21 :reduced 6 :zero 0}
            :uk {:standard 20 :reduced 0 :zero 0}
            :us {:standard 0 :reduced 0 :zero 0}}
           (select-keys (:tax-rates shop-config) [:nl :de :be :uk :us])))
    (is (= 16 (count (:inventory shop-config))))
    (is (= 20000 (get-in shop-config [:shipping :max-parcel-weight-g])))))

;; shop.shipping with the configuration file

(deftest nordic-rates-and-transit
  (is (= [1095 1095 1895 1895 2995 2995]
         (mapv #(:amount (shipping/rate shop-config :nordic %)) [1 2000 2001 10000 10001 20000])))
  (is (= :shipping/too-heavy (thrown-type (shipping/rate shop-config :nordic 20001))))
  (testing "four business days from Monday 2 March 2026"
    (is (= (LocalDate/parse "2026-03-06")
           (shipping/estimate-delivery shop-config :nordic (Instant/parse "2026-03-02T10:15:30Z"))))))

(deftest free-shipping-threshold-per-zone
  (testing "domestic has its own threshold"
    (is (= 495 (cost :nl 7997)))
    (is (= 495 (cost :nl 9999)))
    (is (= 0 (cost :nl 10000)))
    (is (= 0 (cost :nl 12900))))
  (testing "eu falls back to the global threshold"
    (is (= 895 (cost :de 10000)))
    (is (= 895 (cost :be 14999)))
    (is (= 0 (cost :de 15000)))
    (is (= 0 (cost :be 20000))))
  (testing "nordic has its own, higher threshold"
    (is (= 1095 (cost :se 7997)))
    (is (= 1095 (cost :se 15000)))
    (is (= 1095 (cost :dk 19999)))
    (is (= 0 (cost :dk 20000)))
    (is (= 0 (cost :se 25800))))
  (testing "world never ships for free"
    (is (= 1831 (cost :us 15000)))
    (is (= 1831 (cost :uk 20000)))
    (is (= 1831 (cost :us 100000000))))
  (is (= :shipping/unknown-region
         (thrown-type (shipping/cost shop-config :mars light (eur 7997))))))

(deftest surcharge-on-the-summed-parcel-rates
  (testing "one parcel"
    (is (= 1831 (cost shop-config :us [(line "PARCEL" 1 500)] 1000)))
    (is (= 1831 (cost :uk 7997)))
    (is (= 3775 (cost shop-config :uk [(line "PARCEL" 1 2300)] 1000)))
    (is (= 6475 (cost shop-config :us [(line "PARCEL" 1 15000)] 1000))))
  (testing "several parcels: the percentage is taken once, of the sum"
    (is (= [{:items {"CRATE" 2} :weight-g 18000} {:items {"CRATE" 1} :weight-g 9000}]
           (shipping/batches [(line "CRATE" 3 9000)] 20000)))
    (is (= 10249 (cost shop-config :us [(line "CRATE" 3 9000)] 1000)))
    (is (= 19424 (cost shop-config :uk [(line "ANVIL" 3 15000)] 1000))))
  (testing "weightless goods still ship for free"
    (is (= 0 (cost shop-config :us [(line "GIFT-CARD" 2 0)] 5000))))
  (testing "rate itself is the bare tier price"
    (is (= [1695 3495 5995] (mapv #(:amount (shipping/rate shop-config :world %)) [500 2300 15000]))))
  (testing "zones without a surcharge"
    (is (= 1990 (cost shop-config :nl [(line "CRATE" 3 9000)] 1000)))
    (is (= 3990 (cost shop-config :de [(line "CRATE" 3 9000)] 1000)))
    (is (= 4890 (cost shop-config :se [(line "CRATE" 3 9000)] 1000)))))

;; shop.shipping with configuration overridden in code

(deftest overridden-thresholds
  (testing "a zone can be given its own threshold"
    (let [config (config/load-config {:shipping {:zones {:eu {:free-shipping-threshold 5000}}}})]
      (is (= 895 (cost config :de light 4999)))
      (is (= 0 (cost config :de light 5000)))
      (is (= 495 (cost config :nl light 5000)))))
  (testing "the global threshold is the fallback, and only the fallback"
    (let [config (config/load-config {:shipping {:free-shipping-threshold 9000}})]
      (is (= 895 (cost config :de light 8999)))
      (is (= 0 (cost config :de light 9000)))
      (is (= 495 (cost config :nl light 9500)))
      (is (= 0 (cost config :nl light 10000)))
      (is (= 1095 (cost config :se light 9000)))
      (is (= 1831 (cost config :us light 9000)))))
  (testing "a nil threshold on a zone switches free shipping off for that zone"
    (let [config (config/load-config {:shipping {:zones {:eu {:free-shipping-threshold nil}}}})]
      (is (= 895 (cost config :de light 15000)))
      (is (= 895 (cost config :be light 100000000)))
      (is (= 0 (cost config :nl light 10000)))))
  (testing "without a global threshold only zones with their own ship for free"
    (let [config (config/load-config {:shipping {:free-shipping-threshold nil}})]
      (is (= 895 (cost config :de light 100000000)))
      (is (= 0 (cost config :nl light 10000)))
      (is (= 0 (cost config :se light 20000)))))
  (testing "world can get a threshold again"
    (let [config (config/load-config {:shipping {:zones {:world {:free-shipping-threshold 30000}}}})]
      (is (= 1831 (cost config :us light 29999)))
      (is (= 0 (cost config :us light 30000))))))

(deftest overridden-surcharges
  (testing "any zone can have a surcharge; it is rounded like money/percentage"
    (let [config (config/load-config {:shipping {:zones {:domestic {:surcharge-percent 10}}}})]
      (is (= 545 (cost config :nl light 7997)))
      (is (= 765 (cost config :nl [(line "PARCEL" 1 2300)] 1000)))
      (is (= 0 (cost config :nl light 10000)) "free shipping stays free")
      (is (= 895 (cost config :de light 7997))))
    (let [config (config/load-config {:shipping {:zones {:domestic {:surcharge-percent 30}}}})]
      (is (= 644 (cost config :nl light 7997)))))
  (testing "a zone that exists only in the overrides"
    (let [config (config/load-config
                  {:shipping {:zones {:moon {:regions #{:luna}
                                             :transit-days 30
                                             :surcharge-percent 50
                                             :rates [{:max-weight-g 20000 :price 99900}]}}}})]
      (is (= 149850 (cost config :luna light 7997)))
      (is (= 0 (cost config :luna light 15000)) "the global threshold applies")
      (is (= 495 (cost config :nl light 7997))))))

;; End to end

(defn- quoted
  ([items region] (quoted items region []))
  ([items region discounts]
   (-> (pricing/quote-cart shop-config shop-catalog {:items items} {:region region :discounts discounts})
       (dissoc :lines)
       (update-vals :amount))))

(def basket {"TSHIRT-M" 2 "BOOK-CLJ" 1})

(deftest quotes
  (testing "domestic"
    (is (= {:subtotal 7997 :discount 0 :tax 1200 :shipping 495 :total 9692} (quoted basket :nl)))
    (is (= {:subtotal 12900 :discount 0 :tax 2709 :shipping 0 :total 15609} (quoted {"KEYBOARD" 1} :nl)))
    (is (= {:subtotal 9745 :discount 0 :tax 1646 :shipping 695 :total 12086}
           (quoted {"KETTLE" 1 "BOOK-GEB" 1 "TEA-100" 1} :nl)))
    (testing "the threshold looks at the value after discounts"
      (is (= {:subtotal 12900 :discount 3225 :tax 2032 :shipping 495 :total 12202}
             (quoted {"KEYBOARD" 1} :nl [{:discount/type :discount/percentage :percent 25}])))))
  (testing "eu"
    (is (= {:subtotal 12900 :discount 0 :tax 2451 :shipping 895 :total 16246} (quoted {"KEYBOARD" 1} :de)))
    (is (= {:subtotal 25800 :discount 0 :tax 4902 :shipping 0 :total 30702} (quoted {"KEYBOARD" 2} :de))))
  (testing "nordic"
    (is (= {:subtotal 7997 :discount 0 :tax 1480 :shipping 1095 :total 10572} (quoted basket :se)))
    (is (= {:subtotal 7997 :discount 0 :tax 2000 :shipping 1095 :total 11092} (quoted basket :dk)))
    (is (= {:subtotal 19300 :discount 0 :tax 4825 :shipping 1895 :total 26020}
           (quoted {"KEYBOARD" 1 "KETTLE" 1} :se)))
    (is (= {:subtotal 25800 :discount 0 :tax 6450 :shipping 0 :total 32250} (quoted {"KEYBOARD" 2} :se))))
  (testing "world"
    (is (= {:subtotal 7997 :discount 0 :tax 800 :shipping 1831 :total 10628} (quoted basket :uk)))
    (is (= {:subtotal 25800 :discount 0 :tax 0 :shipping 3775 :total 29575} (quoted {"KEYBOARD" 2} :us)))))

(deftest orders-to-the-new-regions
  (let [system (support/test-system)
        order (orders/place-order system {:cart {:items basket}
                                          :customer {:name "Ada Lovelace" :email "ada@example.com"}
                                          :region :dk})
        id (:order/id order)]
    (is (= :dk (:order/region order)))
    (is (= {:subtotal (eur 7997) :discount (eur 0) :tax (eur 2000) :shipping (eur 1095) :total (eur 11092)}
           (:order/totals order)))
    (orders/apply-event! system id {:event/type :pay})
    (let [shipped (orders/apply-event! system id {:event/type :ship})]
      (is (= (LocalDate/parse "2026-03-06") (orders/expected-delivery (:config system) shipped))))))

(deftest quotes-over-http
  (let [app (http/app (support/test-system))
        quote-for (fn [items region]
                    (-> (app {:request-method :post
                              :uri "/cart/quote"
                              :body (http/write-json {:items items :region region})})
                        (update :body http/read-json)))]
    (let [{:keys [status body]} (quote-for [{:sku "KEYBOARD" :qty 2}] "us")]
      (is (= 200 status))
      (is (= [3775 29575] (mapv #(get-in body [% :amount]) [:shipping :total]))))
    (let [{:keys [status body]} (quote-for [{:sku "TSHIRT-M" :qty 2} {:sku "BOOK-CLJ" :qty 1}] "se")]
      (is (= 200 status))
      (is (= [1480 1095 10572] (mapv #(get-in body [% :amount]) [:tax :shipping :total]))))
    (let [{:keys [status body]} (quote-for [{:sku "KEYBOARD" :qty 1}] "nl")]
      (is (= 200 status))
      (is (= [0 15609] (mapv #(get-in body [% :amount]) [:shipping :total]))))))
