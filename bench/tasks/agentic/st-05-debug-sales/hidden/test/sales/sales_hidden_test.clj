(ns sales.sales-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [sales.aggregate :as aggregate]
            [sales.core :as core]
            [sales.parse :as parse]
            [sales.transform :as transform]))

(deftest numbers-with-whitespace
  (let [sale (parse/parse-row [" 2024-12-31 " " gb " "  Thing " "\t12 " " 0.10\t"])]
    (is (= 12 (:quantity sale)))
    (is (= 0.10M (:unit-price sale)))
    (is (instance? Long (:quantity sale)))
    (is (instance? java.math.BigDecimal (:unit-price sale)))
    (is (= "GB" (:country sale)))
    (is (= "Thing" (:product sale)))
    (is (= 1.20M (:revenue (transform/enrich sale))))))

(deftest every-listed-country-has-its-region
  (is (= {:emea ["DE" "FR" "GB" "NL"] :amer ["BR" "CA" "US"] :apac ["AU" "JP"]}
         (-> (group-by transform/region-of ["NL" "DE" "FR" "GB" "US" "CA" "BR" "JP" "AU"])
             (update-vals sort))))
  (is (= :other (transform/region-of "XX")))
  (is (= :other (transform/region-of ""))))

(deftest enrich-test
  (is (= {:country "FR" :quantity 4 :unit-price 2.50M :region :emea :revenue 10.00M}
         (transform/enrich {:country "FR" :quantity 4 :unit-price 2.50M}))))

(deftest average-order-value-cases
  (is (= 10.00M (aggregate/average-order-value [{:revenue 10M}])))
  (is (= 0.33M (aggregate/average-order-value [{:revenue 1M} {:revenue 0M} {:revenue 0M}])))
  (is (= 2.50M (aggregate/average-order-value [{:revenue 2.495M} {:revenue 2.495M}])) "half-up rounding")
  (is (= 2 (.scale ^java.math.BigDecimal (aggregate/average-order-value [{:revenue 7M} {:revenue 3M}]))))
  (is (nil? (aggregate/average-order-value nil))))

(deftest top-products-cases
  (let [sales [{:product "pear" :revenue 3M} {:product "apple" :revenue 1M} {:product "apple" :revenue 2M}
               {:product "fig" :revenue 10M} {:product "kiwi" :revenue 0.5M}]]
    (is (= [{:product "fig" :revenue 10M} {:product "apple" :revenue 3M} {:product "pear" :revenue 3M}
            {:product "kiwi" :revenue 0.5M}]
           (aggregate/top-products 10 sales)))
    (is (= [{:product "fig" :revenue 10M}] (aggregate/top-products 1 sales)))
    (is (= [] (aggregate/top-products 0 sales)))
    (is (= [] (aggregate/top-products 3 [])))))

(deftest revenue-by-region-test
  (is (= {:emea 3M :amer 5M}
         (aggregate/revenue-by-region [{:region :emea :revenue 1M} {:region :amer :revenue 5M}
                                       {:region :emea :revenue 2M}]))))

(deftest end-to-end
  (let [report (core/report [[" 2025-01-10" "br" "Lamp " " 3 " " 33.33 "]
                             ["2025-01-10 " " CA" "Lamp" "1" "33.33"]
                             ["   " "" " " "" ""]
                             ["2025-01-11" "au" "Desk" "1" "100"]
                             ["2025-01-12" "se" "Chair" "2" "25.005"]])]
    (is (= 4 (:sales report)))
    (is (= {:amer 133.32M :apac 100M :other 50.010M} (:by-region report)))
    (is (= 70.83M (:average-order-value report)))
    (is (= [{:product "Lamp" :revenue 133.32M} {:product "Desk" :revenue 100M} {:product "Chair" :revenue 50.010M}]
           (:top-products report)))))
