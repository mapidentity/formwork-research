(ns pantry.digest
  "The morning digest: what is low, and what reordering it costs."
  (:require [hiccup2.core :as h]
            [pantry.money :as money]
            [pantry.stock :as stock]
            [pantry.store :as store]))

(defn build
  "The digest of `items`: the low ones, and the reorder total with VAT."
  [items]
  (let [lines (stock/reorder-list items)]
    {:low (mapv :id lines)
     :lines lines
     :total (reduce + 0 (map :cost lines))}))

(defn page
  "GET /digest: the items to order, the most expensive first, and the total."
  [_req]
  (let [{:keys [lines total]} (build (store/all))]
    {:status 200
     :headers {"Content-Type" "text/html; charset=utf-8"}
     :body (str (h/html [:html [:head [:title "Digest"]]
                         [:body
                          [:h1 "Morning digest"]
                          [:ul#low (for [l (sort-by :cost > lines)]
                                     [:li {:data-id (:id l)} (:name l) ": order " (:qty l)])]
                          [:p "Reorder total: " [:span#total (money/fmt total)]]]]))}))
