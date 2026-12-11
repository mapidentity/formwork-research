(ns shop.report
  "Sales reports over collections of orders (see shop.orders for the shape of
  an order). Only orders that have been paid for count as sales."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [shop.money :as money]
            [shop.util :refer [index-by sum-by]])
  (:import (java.time Instant ZoneId)))

(def ^:private sold-statuses
  #{:paid :shipped :delivered})

(defn- sold?
  [order]
  (contains? sold-statuses (:order/status order)))

(defn- sold-lines
  [orders]
  (->> orders (filter sold?) (mapcat :order/lines)))

(defn sales-by-category
  "Net merchandise revenue in minor units per product category."
  [orders]
  (reduce (fn [totals {:keys [category net-total]}]
            (update totals category (fnil + 0) (:amount net-total)))
          {}
          (sold-lines orders)))

(defn top-products
  "The `n` best-selling products as a vector of {:sku :name :units :revenue},
  most units first. Ties are broken by higher revenue, then by SKU. :revenue
  is net merchandise revenue in minor units."
  [orders n]
  (let [lines (sold-lines orders)
        names (update-vals (index-by :sku lines) :name)]
    (->> (group-by :sku lines)
         (map (fn [[sku sku-lines]]
                {:sku sku
                 :name (names sku)
                 :units (sum-by :qty sku-lines)
                 :revenue (sum-by (comp :amount :net-total) sku-lines)}))
         (sort-by (juxt (comp - :units) (comp - :revenue) :sku))
         (take n)
         vec)))

(defn daily-revenue
  "Order totals in minor units per calendar day, as a sorted map of
  java.time.LocalDate -> amount. The day of an order is the date of its
  :order/created-at in the time zone `zone-id`, e.g. \"Europe/Amsterdam\"."
  [orders zone-id]
  (let [zone (ZoneId/of zone-id)]
    (reduce (fn [days {:order/keys [created-at totals]}]
              (update days
                      (.toLocalDate (.atZone ^Instant created-at zone))
                      (fnil + 0)
                      (get-in totals [:total :amount])))
            (sorted-map)
            (filter sold? orders))))

(def csv-header
  "Column names of the order export."
  ["order-id" "status" "created-at" "customer" "units" "subtotal" "discount"
   "tax" "shipping" "total"])

(defn- csv-field
  "`value` as a CSV field, quoted when it contains `separator`, a double quote
  or a line break."
  [separator value]
  (let [s (str value)]
    (if (or (str/includes? s separator) (re-find #"[\"\r\n]" s))
      (str \" (str/replace s "\"" "\"\"") \")
      s)))

(defn- csv-row
  [separator fields]
  (str/join separator (map #(csv-field separator %) fields)))

(defn- order-fields
  [{:order/keys [id status created-at customer lines totals]}]
  (let [{:keys [subtotal discount tax shipping total]} totals]
    [id
     (name status)
     created-at
     (:email customer)
     (sum-by :qty lines)
     (money/format-money subtotal)
     (money/format-money discount)
     (money/format-money tax)
     (money/format-money shipping)
     (money/format-money total)]))

;; The separator travels with the rows as an argument. The lines are produced
;; while they are consumed, long after `csv-lines` has returned, so nothing
;; here may depend on dynamic scope.
(defn csv-lines
  "A lazy seq of CSV lines for `orders`: the header followed by one line per
  order, whatever its status. `options` may contain :separator, the string
  that is put between the fields (default \",\"). A field is quoted when it
  contains the separator, a double quote or a line break."
  ([orders]
   (csv-lines orders {}))
  ([orders {:keys [separator] :or {separator ","}}]
   (map #(csv-row separator %)
        (cons csv-header (map order-fields orders)))))

(defn write-csv!
  "Writes the CSV export of `orders` to the file at `path`. Returns the number
  of lines written, header included. Takes the same `options` as `csv-lines`."
  ([path orders]
   (write-csv! path orders {}))
  ([path orders options]
   (with-open [writer (io/writer path)]
     (reduce (fn [n line]
               (.write writer (str line "\n"))
               (inc n))
             0
             (csv-lines orders options)))))
