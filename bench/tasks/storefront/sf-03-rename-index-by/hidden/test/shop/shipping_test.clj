(ns shop.shipping-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.config :as config]
            [shop.shipping :as shipping]
            [shop.test-support :refer [eur thrown-type]])
  (:import (java.time Instant LocalDate)))

(def shop-config (config/load-config))

(defn- line [sku qty weight-g]
  {:sku sku :qty qty :product {:sku sku :weight-g weight-g}})

(deftest parcel-weight-test
  (is (= 1210 (shipping/parcel-weight [(line "TSHIRT-M" 2 180) (line "BOOK-CLJ" 1 850)])))
  (is (= 0 (shipping/parcel-weight []))))

(deftest rate-test
  (testing "the first tier that is large enough applies"
    (is (= (eur 495) (shipping/rate shop-config :domestic 2000)))
    (is (= (eur 695) (shipping/rate shop-config :domestic 2001)))
    (is (= (eur 1695) (shipping/rate shop-config :world 500))))
  (is (= :shipping/too-heavy (thrown-type (shipping/rate shop-config :domestic 20001))))
  (is (= :shipping/unknown-zone (thrown-type (shipping/rate shop-config :moon 500)))))

(deftest batches-test
  (testing "units are packed greedily, in line order"
    (is (= [{:items {"A" 2} :weight-g 800}
            {:items {"A" 1} :weight-g 400}
            {:items {"B" 1} :weight-g 700}
            {:items {"B" 1} :weight-g 700}]
           (shipping/batches [(line "A" 3 400) (line "B" 2 700)] 1000))))
  (testing "different SKUs share a parcel when they fit"
    (is (= [{:items {"A" 1 "B" 2} :weight-g 1000}]
           (shipping/batches [(line "A" 1 400) (line "B" 2 300)] 1000))))
  (is (= [] (shipping/batches [] 1000)))
  (testing "a unit that can never fit"
    (is (= :shipping/too-heavy
           (thrown-type (doall (shipping/batches [(line "ANVIL" 1 5000)] 1000)))))))

(deftest cost-test
  (let [lines [(line "TSHIRT-M" 2 180) (line "BOOK-CLJ" 1 850)]]
    (is (= (eur 495) (shipping/cost shop-config :nl lines (eur 7997))))
    (is (= (eur 895) (shipping/cost shop-config :de lines (eur 7997))))
    (testing "free from the threshold on"
      (is (= (eur 0) (shipping/cost shop-config :nl lines (eur 15000)))))
    (is (= :shipping/unknown-region (thrown-type (shipping/cost shop-config :mars lines (eur 7997))))))
  (testing "weightless goods ship for free"
    (is (= (eur 0) (shipping/cost shop-config :nl [(line "GIFT-CARD" 2 0)] (eur 5000))))))

(deftest add-business-days-test
  (let [monday (LocalDate/parse "2026-03-02")
        friday (LocalDate/parse "2026-03-06")]
    (is (= monday (shipping/add-business-days monday 0)))
    (is (= friday (shipping/add-business-days monday 4)))
    (testing "weekends are skipped"
      (is (= (LocalDate/parse "2026-03-09") (shipping/add-business-days monday 5)))
      (is (= (LocalDate/parse "2026-03-11") (shipping/add-business-days friday 3))))))

(deftest estimate-delivery-test
  (let [monday-morning (Instant/parse "2026-03-02T10:15:30Z")]
    (is (= (LocalDate/parse "2026-03-03") (shipping/estimate-delivery shop-config :domestic monday-morning)))
    (is (= (LocalDate/parse "2026-03-11") (shipping/estimate-delivery shop-config :world monday-morning)))
    (is (= :shipping/unknown-zone
           (thrown-type (shipping/estimate-delivery shop-config :moon monday-morning))))))
