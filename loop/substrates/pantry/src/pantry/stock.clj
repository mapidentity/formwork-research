(ns pantry.stock
  "What the pantry needs: low items, how much to reorder, and what it costs."
  (:require [pantry.config :as config]))

(defn low?
  "An item is low when its stock has fallen to its minimum or below."
  [{:keys [stock min]}]
  (<= stock min))

(defn reorder-qty
  "How much to order to get back to twice the minimum."
  [{:keys [stock min]}]
  (max 0 (- (* 2 min) stock)))

(defn gross
  "A price from pantry.edn with VAT included."
  [price]
  (if (config/setting :prices-include-vat?)
    price
    (* price (+ 1 (config/setting :vat)))))

(defn reorder-line
  "One line of the reorder list: the item, the quantity, and the cost with VAT."
  [item]
  (let [qty (reorder-qty item)]
    {:id (:id item) :name (:name item) :unit (:unit item) :qty qty
     :cost (* qty (gross (:price item)))}))

(defn reorder-list
  "The lines to order, for the low items among `items`."
  [items]
  (->> items (filter low?) (map reorder-line) (filter (comp pos? :qty))))
