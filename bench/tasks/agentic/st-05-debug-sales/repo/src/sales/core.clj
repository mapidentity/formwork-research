(ns sales.core
  "Entry point: raw rows in, report out."
  (:require [sales.aggregate :as aggregate]
            [sales.parse :as parse]
            [sales.transform :as transform]))

(defn report
  "Builds the sales report for raw `rows`:
     {:sales n
      :by-region {region revenue}
      :average-order-value BigDecimal-or-nil
      :top-products [{:product name :revenue total} ...]}   ; top three"
  [rows]
  (let [sales (map transform/enrich (parse/parse-rows rows))]
    {:sales (count sales)
     :by-region (aggregate/revenue-by-region sales)
     :average-order-value (aggregate/average-order-value sales)
     :top-products (aggregate/top-products 3 sales)}))
