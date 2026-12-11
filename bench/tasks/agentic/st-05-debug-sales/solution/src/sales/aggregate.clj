(ns sales.aggregate
  "Aggregations over enriched sales (see `sales.transform/enrich`)."
  (:import (java.math RoundingMode)))

(defn- total-revenue [sales]
  (transduce (map :revenue) + 0M sales))

(defn revenue-by-region
  "Returns a map of region -> total revenue."
  [sales]
  (update-vals (group-by :region sales) total-revenue))

(defn average-order-value
  "Returns the average revenue per sale as a BigDecimal rounded half-up to two
   decimals, or nil when there are no sales."
  [sales]
  (when (seq sales)
    (.divide ^BigDecimal (total-revenue sales) (bigdec (count sales)) 2 RoundingMode/HALF_UP)))

(defn top-products
  "Returns the `n` products with the highest total revenue as a sequence of
   {:product name :revenue total}, highest revenue first. Products with equal revenue
   are ordered alphabetically."
  [n sales]
  (->> (group-by :product sales)
       (map (fn [[product product-sales]]
              {:product product :revenue (total-revenue product-sales)}))
       (sort-by (juxt (comp - :revenue) :product))
       (take n)))
