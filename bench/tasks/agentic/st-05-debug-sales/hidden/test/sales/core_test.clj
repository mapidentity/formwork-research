(ns sales.core-test
  (:require [clojure.test :refer [deftest is testing]]
            [sales.aggregate :as aggregate]
            [sales.core :as core]
            [sales.parse :as parse]
            [sales.transform :as transform]))

(def rows
  [["2024-03-01" "nl" "Widget" "3" "19.99"]
   ["2024-03-01" "US" "Gadget" " 2" "49.50 "]
   ["" "" "" "" ""]
   ["2024-03-02" "de" " Widget " "1" "19.99"]
   ["2024-03-02" "JP" "Gizmo" "10" "5.00"]
   ["2024-03-03" "ZZ" "Gadget" "1" "49.50"]
   ["2024-03-03" "us" "Doohickey" "7" "7.07"]])

(deftest parse-row-test
  (is (= {:date (java.time.LocalDate/of 2024 3 1)
          :country "US"
          :product "Gadget"
          :quantity 2
          :unit-price 49.50M}
         (parse/parse-row ["2024-03-01" "us" "Gadget" " 2" "49.50 "]))))

(deftest region-test
  (is (= :emea (transform/region-of "NL")))
  (is (= :amer (transform/region-of "US")))
  (is (= :other (transform/region-of "ZZ"))))

(deftest report-test
  (let [report (core/report rows)]
    (is (= 6 (:sales report)))
    (is (= {:emea 79.96M :amer 148.49M :apac 50.00M :other 49.50M}
           (:by-region report)))
    (is (= 54.66M (:average-order-value report)))
    (is (= [{:product "Gadget" :revenue 148.50M}
            {:product "Widget" :revenue 79.96M}
            {:product "Gizmo" :revenue 50.00M}]
           (:top-products report)))))

(deftest average-order-value-test
  (testing "rounds half up to two decimals"
    (is (= 3.33M (aggregate/average-order-value [{:revenue 5M} {:revenue 5M} {:revenue 0M}])))
    (is (= 0.67M (aggregate/average-order-value [{:revenue 1M} {:revenue 1M} {:revenue 0M}]))))
  (testing "no sales"
    (is (nil? (aggregate/average-order-value [])))))

(deftest top-products-test
  (let [sales [{:product "b" :revenue 5M} {:product "a" :revenue 5M} {:product "c" :revenue 9M}
               {:product "d" :revenue 1M}]]
    (is (= [{:product "c" :revenue 9M} {:product "a" :revenue 5M} {:product "b" :revenue 5M}]
           (aggregate/top-products 3 sales)))))

(deftest empty-report-test
  (is (= {:sales 0 :by-region {} :average-order-value nil :top-products []}
         (core/report []))))
