(ns pantry.stock-test
  (:require [clojure.test :refer [deftest is]]
            [pantry.config :as config]
            [pantry.stock :as stock]))

(deftest reorder-quantity
  (is (= 4 (stock/reorder-qty {:stock 0 :min 2})))
  (is (= 0 (stock/reorder-qty {:stock 12 :min 4}))))

(deftest gross-prices
  (reset! config/current {:vat 0.1 :prices-include-vat? false})
  (is (< (abs (- 2.2 (stock/gross 2.0))) 1e-9))
  (reset! config/current {:vat 0.1 :prices-include-vat? true})
  (is (= 2.0 (stock/gross 2.0))))
