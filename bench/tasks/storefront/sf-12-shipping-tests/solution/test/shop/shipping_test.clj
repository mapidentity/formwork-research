(ns shop.shipping-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.config :as config]
            [shop.shipping :as shipping]
            [shop.test-support :refer [eur thrown-type]])
  (:import (java.time Instant LocalDate)))

(def shop-config (config/load-config))

(defn- line
  "A cart line of `qty` units that weigh `weight-g` grams each."
  [sku qty weight-g]
  {:sku sku :qty qty :product {:sku sku :weight-g weight-g}})

(defmacro ^:private thrown-data
  "The ex-data of the ex-info that `body` throws, or nil when it does not
  throw one."
  [& body]
  `(try
     ~@body
     nil
     (catch clojure.lang.ExceptionInfo e#
       (ex-data e#))))

(defn- date [s]
  (LocalDate/parse s))

;; parcel-weight

(deftest parcel-weight-test
  (testing "unit weight times quantity, summed over the lines"
    (is (= 180 (shipping/parcel-weight [(line "TSHIRT-M" 1 180)])))
    (is (= 540 (shipping/parcel-weight [(line "TSHIRT-M" 3 180)])))
    (is (= 1210 (shipping/parcel-weight [(line "TSHIRT-M" 2 180) (line "BOOK-CLJ" 1 850)]))))
  (testing "nothing weighs nothing"
    (is (= 0 (shipping/parcel-weight [])))
    (is (= 0 (shipping/parcel-weight [(line "GIFT-CARD" 5 0)])))
    (is (= 850 (shipping/parcel-weight [(line "GIFT-CARD" 5 0) (line "BOOK-CLJ" 1 850)])))))

;; rate

(deftest rate-tiers-test
  (testing "the first tier whose maximum weight is not exceeded"
    (is (= (eur 495) (shipping/rate shop-config :domestic 0)))
    (is (= (eur 495) (shipping/rate shop-config :domestic 1)))
    (is (= (eur 495) (shipping/rate shop-config :domestic 1999)))
    (is (= (eur 495) (shipping/rate shop-config :domestic 2000)))
    (is (= (eur 695) (shipping/rate shop-config :domestic 2001)))
    (is (= (eur 695) (shipping/rate shop-config :domestic 10000)))
    (is (= (eur 1295) (shipping/rate shop-config :domestic 10001)))
    (is (= (eur 1295) (shipping/rate shop-config :domestic 20000))))
  (testing "every zone has its own prices"
    (is (= [(eur 895) (eur 895) (eur 1495) (eur 1495) (eur 2495) (eur 2495)]
           (mapv #(shipping/rate shop-config :eu %) [500 2000 2001 10000 10001 20000])))
    (is (= [(eur 1695) (eur 1695) (eur 3495) (eur 3495) (eur 5995) (eur 5995)]
           (mapv #(shipping/rate shop-config :world %) [500 2000 2001 10000 10001 20000]))))
  (testing "tiers and currency come from the configuration"
    (let [config {:currency :USD
                  :shipping {:zones {:local {:rates [{:max-weight-g 100 :price 1}
                                                     {:max-weight-g 200 :price 2}]}}}}]
      (is (= {:amount 1 :currency :USD} (shipping/rate config :local 100)))
      (is (= {:amount 2 :currency :USD} (shipping/rate config :local 101)))
      (is (= {:amount 2 :currency :USD} (shipping/rate config :local 200)))
      (is (= :shipping/too-heavy (thrown-type (shipping/rate config :local 201)))))))

(deftest rate-errors-test
  (testing "heavier than the largest tier"
    (is (= :shipping/too-heavy (thrown-type (shipping/rate shop-config :domestic 20001))))
    (is (= :shipping/too-heavy (thrown-type (shipping/rate shop-config :world 1000000))))
    (is (= {:type :shipping/too-heavy :zone :eu :weight-g 20001}
           (thrown-data (shipping/rate shop-config :eu 20001)))))
  (testing "a zone that is not configured"
    (is (= :shipping/unknown-zone (thrown-type (shipping/rate shop-config :moon 500))))
    (is (= {:type :shipping/unknown-zone :zone :moon}
           (thrown-data (shipping/rate shop-config :moon 500))))
    (testing "whatever the weight"
      (is (= :shipping/unknown-zone (thrown-type (shipping/rate shop-config :moon 0))))
      (is (= :shipping/unknown-zone (thrown-type (shipping/rate shop-config :moon 1000000)))))
    (testing "regions are not zones"
      (is (= :shipping/unknown-zone (thrown-type (shipping/rate shop-config :nl 500)))))))

;; batches

(deftest batches-packing-test
  (testing "one parcel when everything fits"
    (is (= [{:items {"A" 2} :weight-g 800}]
           (shipping/batches [(line "A" 2 400)] 1000))))
  (testing "units are packed greedily in line order; a line may be spread over parcels"
    (is (= [{:items {"A" 2} :weight-g 800}
            {:items {"A" 1} :weight-g 400}
            {:items {"B" 1} :weight-g 700}
            {:items {"B" 1} :weight-g 700}]
           (shipping/batches [(line "A" 3 400) (line "B" 2 700)] 1000))))
  (testing "a parcel continues with the next line"
    (is (= [{:items {"A" 2} :weight-g 800}
            {:items {"A" 1 "B" 2} :weight-g 1000}
            {:items {"B" 1} :weight-g 300}]
           (shipping/batches [(line "A" 3 400) (line "B" 3 300)] 1000))))
  (testing "the order of the lines is kept, light before heavy if need be"
    (is (= [{:items {"LIGHT" 1} :weight-g 100}
            {:items {"HEAVY" 1} :weight-g 950}
            {:items {"MEDIUM" 1} :weight-g 500}]
           (shipping/batches [(line "LIGHT" 1 100) (line "HEAVY" 1 950) (line "MEDIUM" 1 500)] 1000))))
  (testing "a closed parcel is not reopened for a later unit that would have fitted"
    (is (= [{:items {"A" 1} :weight-g 600}
            {:items {"B" 1 "C" 1} :weight-g 900}]
           (shipping/batches [(line "A" 1 600) (line "B" 1 600) (line "C" 1 300)] 1000))))
  (testing "nothing to pack"
    (is (= [] (shipping/batches [] 1000)))
    (is (empty? (shipping/batches [] 1000)))))

(deftest batches-weight-limit-test
  (testing "a parcel may weigh exactly the limit"
    (is (= [{:items {"A" 1 "B" 2} :weight-g 1000}]
           (shipping/batches [(line "A" 1 400) (line "B" 2 300)] 1000)))
    (is (= [{:items {"A" 2} :weight-g 1000} {:items {"A" 1} :weight-g 500}]
           (shipping/batches [(line "A" 3 500)] 1000))))
  (testing "one gram more goes into the next parcel"
    (is (= [{:items {"A" 1 "B" 1} :weight-g 700} {:items {"B" 1} :weight-g 301}]
           (shipping/batches [(line "A" 1 400) (line "B" 1 300) (line "B" 1 301)] 1000))))
  (testing "a single unit of exactly the limit fills a parcel"
    (is (= [{:items {"BRICK" 1} :weight-g 1000} {:items {"BRICK" 1} :weight-g 1000}]
           (shipping/batches [(line "BRICK" 2 1000)] 1000))))
  (testing "weightless units ride along"
    (is (= [{:items {"CARD" 3} :weight-g 0}]
           (shipping/batches [(line "CARD" 3 0)] 1000)))
    (is (= [{:items {"BRICK" 1 "CARD" 2} :weight-g 1000}]
           (shipping/batches [(line "BRICK" 1 1000) (line "CARD" 2 0)] 1000)))))

(deftest batches-too-heavy-test
  (testing "a unit above the limit cannot be shipped"
    (is (= :shipping/too-heavy
           (thrown-type (doall (shipping/batches [(line "ANVIL" 1 1001)] 1000)))))
    (is (= {:type :shipping/too-heavy :sku "ANVIL" :weight-g 5000}
           (thrown-data (doall (shipping/batches [(line "A" 1 400) (line "ANVIL" 2 5000)] 1000))))))
  (testing "the parcels are packed lazily: what comes before the heavy unit is there"
    (is (= {:items {"A" 1} :weight-g 400}
           (first (shipping/batches [(line "A" 1 400) (line "ANVIL" 1 5000)] 1000))))))

;; cost

(def tshirts-and-book
  "1210 g in all."
  [(line "TSHIRT-M" 2 180) (line "BOOK-CLJ" 1 850)])

(deftest cost-by-zone-test
  (testing "one parcel at the rate of the zone that serves the region"
    (is (= (eur 495) (shipping/cost shop-config :nl tshirts-and-book (eur 7997))))
    (is (= (eur 895) (shipping/cost shop-config :de tshirts-and-book (eur 7997))))
    (is (= (eur 895) (shipping/cost shop-config :be tshirts-and-book (eur 7997))))
    (is (= (eur 1695) (shipping/cost shop-config :uk tshirts-and-book (eur 7997))))
    (is (= (eur 1695) (shipping/cost shop-config :us tshirts-and-book (eur 7997)))))
  (testing "the weight of the parcel decides the tier"
    (is (= (eur 495) (shipping/cost shop-config :nl [(line "A" 2 1000)] (eur 100))))
    (is (= (eur 695) (shipping/cost shop-config :nl [(line "A" 2 1000) (line "B" 1 1)] (eur 100))))
    (is (= (eur 1295) (shipping/cost shop-config :nl [(line "A" 20 1000)] (eur 100)))))
  (testing "a region that no zone serves"
    (is (= :shipping/unknown-region
           (thrown-type (shipping/cost shop-config :mars tshirts-and-book (eur 7997)))))
    (is (= {:type :shipping/unknown-region :region :mars}
           (thrown-data (shipping/cost shop-config :mars tshirts-and-book (eur 7997)))))
    (testing "not even when shipping would be free"
      (is (= :shipping/unknown-region
             (thrown-type (shipping/cost shop-config :mars tshirts-and-book (eur 20000))))))
    (testing "zones are not regions"
      (is (= :shipping/unknown-region
             (thrown-type (shipping/cost shop-config :domestic tshirts-and-book (eur 7997))))))))

(deftest cost-free-shipping-test
  (testing "free from the threshold on"
    (is (= (eur 495) (shipping/cost shop-config :nl tshirts-and-book (eur 14999))))
    (is (= (eur 0) (shipping/cost shop-config :nl tshirts-and-book (eur 15000))))
    (is (= (eur 0) (shipping/cost shop-config :nl tshirts-and-book (eur 15001))))
    (is (= (eur 0) (shipping/cost shop-config :us tshirts-and-book (eur 15000))))
    (is (= (eur 1695) (shipping/cost shop-config :us tshirts-and-book (eur 14999)))))
  (testing "free shipping does not look at the weight"
    (is (= (eur 0) (shipping/cost shop-config :nl [(line "ANVIL" 1 50000)] (eur 15000)))))
  (testing "the threshold comes from the configuration"
    (let [config (assoc-in shop-config [:shipping :free-shipping-threshold] 5000)]
      (is (= (eur 495) (shipping/cost config :nl tshirts-and-book (eur 4999))))
      (is (= (eur 0) (shipping/cost config :nl tshirts-and-book (eur 5000)))))
    (testing "and without one nothing ships for free"
      (let [config (update shop-config :shipping dissoc :free-shipping-threshold)]
        (is (= (eur 495) (shipping/cost config :nl tshirts-and-book (eur 1000000))))))))

(deftest cost-parcels-test
  (testing "every parcel is charged for its own weight"
    (is (= (eur 1990) (shipping/cost shop-config :nl [(line "CRATE" 3 9000)] (eur 100))))
    (is (= (eur 3990) (shipping/cost shop-config :de [(line "CRATE" 3 9000)] (eur 100))))
    (is (= (eur 3885) (shipping/cost shop-config :nl [(line "CRATE" 3 15000)] (eur 100)))))
  (testing "a parcel is filled up to the configured maximum weight"
    (is (= (eur 1295) (shipping/cost shop-config :nl [(line "CRATE" 2 10000)] (eur 100))))
    (is (= (eur 1790) (shipping/cost shop-config :nl [(line "CRATE" 2 10000) (line "SOCK" 1 1)] (eur 100))))
    (let [config (assoc-in shop-config [:shipping :max-parcel-weight-g] 1000)]
      (is (= (eur 990) (shipping/cost config :nl tshirts-and-book (eur 100))))))
  (testing "weightless goods ship for free"
    (is (= (eur 0) (shipping/cost shop-config :nl [(line "GIFT-CARD" 2 0)] (eur 5000))))
    (is (= (eur 0) (shipping/cost shop-config :us [(line "GIFT-CARD" 1 0)] (eur 2500)))))
  (testing "but do not make other goods free"
    (is (= (eur 495) (shipping/cost shop-config :nl [(line "GIFT-CARD" 2 0) (line "BOOK-CLJ" 1 850)]
                                    (eur 9000))))
    (is (= (eur 1295) (shipping/cost shop-config :nl [(line "CRATE" 1 20000) (line "GIFT-CARD" 3 0)]
                                     (eur 100)))))
  (testing "nothing to ship"
    (is (= (eur 0) (shipping/cost shop-config :nl [] (eur 0)))))
  (testing "a unit that is too heavy for a parcel"
    (is (= :shipping/too-heavy
           (thrown-type (shipping/cost shop-config :nl [(line "ANVIL" 1 20001)] (eur 100)))))))

;; add-business-days

(deftest add-business-days-test
  (let [monday (date "2026-03-02")
        thursday (date "2026-03-05")
        friday (date "2026-03-06")
        saturday (date "2026-03-07")
        sunday (date "2026-03-08")]
    (testing "zero days: the date itself, also on a weekend"
      (is (= monday (shipping/add-business-days monday 0)))
      (is (= friday (shipping/add-business-days friday 0)))
      (is (= saturday (shipping/add-business-days saturday 0)))
      (is (= sunday (shipping/add-business-days sunday 0))))
    (testing "within a week"
      (is (= (date "2026-03-03") (shipping/add-business-days monday 1)))
      (is (= thursday (shipping/add-business-days monday 3)))
      (is (= friday (shipping/add-business-days monday 4)))
      (is (= friday (shipping/add-business-days thursday 1))))
    (testing "weekends are skipped"
      (is (= (date "2026-03-09") (shipping/add-business-days friday 1)))
      (is (= (date "2026-03-09") (shipping/add-business-days thursday 2)))
      (is (= (date "2026-03-09") (shipping/add-business-days monday 5)))
      (is (= (date "2026-03-11") (shipping/add-business-days friday 3)))
      (is (= (date "2026-03-16") (shipping/add-business-days monday 10)))
      (is (= (date "2026-03-23") (shipping/add-business-days friday 11))))
    (testing "starting on a weekend, the first business day is the Monday"
      (is (= (date "2026-03-09") (shipping/add-business-days saturday 1)))
      (is (= (date "2026-03-09") (shipping/add-business-days sunday 1)))
      (is (= (date "2026-03-10") (shipping/add-business-days saturday 2)))
      (is (= (date "2026-03-13") (shipping/add-business-days sunday 5))))
    (testing "across the end of a month and of a year"
      (is (= (date "2026-04-01") (shipping/add-business-days (date "2026-03-31") 1)))
      (is (= (date "2027-01-01") (shipping/add-business-days (date "2026-12-31") 1)))
      (is (= (date "2027-01-04") (shipping/add-business-days (date "2026-12-31") 2))))))

;; estimate-delivery

(deftest estimate-delivery-test
  (let [monday-morning (Instant/parse "2026-03-02T10:15:30Z")]
    (testing "the transit time of the zone, in business days"
      (is (= (date "2026-03-03") (shipping/estimate-delivery shop-config :domestic monday-morning)))
      (is (= (date "2026-03-05") (shipping/estimate-delivery shop-config :eu monday-morning)))
      (is (= (date "2026-03-11") (shipping/estimate-delivery shop-config :world monday-morning))))
    (testing "a java.time.LocalDate"
      (is (instance? LocalDate (shipping/estimate-delivery shop-config :domestic monday-morning))))
    (testing "weekends do not count"
      (is (= (date "2026-03-09")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-03-06T10:00:00Z"))))
      (is (= (date "2026-03-10")
             (shipping/estimate-delivery shop-config :eu (Instant/parse "2026-03-05T10:00:00Z"))))
      (is (= (date "2026-03-09")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-03-07T10:00:00Z")))))
    (testing "transit times come from the configuration"
      (let [config (assoc-in shop-config [:shipping :zones :domestic :transit-days] 2)]
        (is (= (date "2026-03-04") (shipping/estimate-delivery config :domestic monday-morning))))
      (let [config (assoc-in shop-config [:shipping :zones :domestic :transit-days] 0)]
        (is (= (date "2026-03-02") (shipping/estimate-delivery config :domestic monday-morning)))))
    (testing "an unknown zone"
      (is (= :shipping/unknown-zone
             (thrown-type (shipping/estimate-delivery shop-config :moon monday-morning))))
      (is (= {:type :shipping/unknown-zone :zone :moon}
             (thrown-data (shipping/estimate-delivery shop-config :moon monday-morning)))))))

(deftest estimate-delivery-time-zone-test
  (testing "the shipping date is the date in the shop's time zone (Amsterdam)"
    (testing "winter time, UTC+1: 23:30 UTC on Monday is already Tuesday"
      (is (= (date "2026-03-04")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-03-02T23:30:00Z"))))
      (is (= (date "2026-03-03")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-03-02T22:59:59Z"))))
      (is (= (date "2026-03-04")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-03-02T23:00:00Z")))))
    (testing "summer time, UTC+2"
      (is (= (date "2026-07-02")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-07-01T21:59:59Z"))))
      (is (= (date "2026-07-03")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-07-01T22:00:00Z")))))
    (testing "late on Friday evening UTC is Saturday in Amsterdam; delivery is on Monday either way"
      (is (= (date "2026-03-09")
             (shipping/estimate-delivery shop-config :domestic (Instant/parse "2026-03-06T23:30:00Z"))))))
  (testing "another shop, another time zone"
    (let [new-york (assoc shop-config :time-zone "America/New_York")
          tokyo (assoc shop-config :time-zone "Asia/Tokyo")
          monday-3am-utc (Instant/parse "2026-03-02T03:00:00Z")
          monday-4pm-utc (Instant/parse "2026-03-02T16:00:00Z")]
      (testing "still Sunday in New York: the first business day is Monday"
        (is (= (date "2026-03-02") (shipping/estimate-delivery new-york :domestic monday-3am-utc))))
      (is (= (date "2026-03-03") (shipping/estimate-delivery shop-config :domestic monday-3am-utc)))
      (testing "already Tuesday in Tokyo"
        (is (= (date "2026-03-04") (shipping/estimate-delivery tokyo :domestic monday-4pm-utc))))
      (is (= (date "2026-03-03") (shipping/estimate-delivery shop-config :domestic monday-4pm-utc))))))
