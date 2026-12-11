(ns sales.parse
  "Turns raw rows (vectors of strings, as read from a spreadsheet export) into sale maps."
  (:require [clojure.string :as str])
  (:import (java.time LocalDate)))

(def columns
  "Column order of a raw row."
  [:date :country :product :quantity :unit-price])

(defn- parse-number
  "Parses a whole number, e.g. \"12\". Cells may carry surrounding whitespace."
  [s]
  (try
    (Long/parseLong s)
    (catch NumberFormatException _
      s)))

(defn- parse-decimal
  "Parses a decimal number, e.g. \"19.99\", into a BigDecimal. Cells may carry
   surrounding whitespace."
  [s]
  (try
    (bigdec s)
    (catch NumberFormatException _
      s)))

(defn parse-row
  "Parses one raw row into a sale:
     {:date LocalDate, :country \"NL\", :product \"Widget\", :quantity 3, :unit-price 19.99M}
   Country codes are upper-cased; text cells are trimmed."
  [row]
  (-> (zipmap columns row)
      (update :date #(LocalDate/parse (str/trim %)))
      (update :country (comp str/upper-case str/trim))
      (update :product str/trim)
      (update :quantity parse-number)
      (update :unit-price parse-decimal)))

(defn parse-rows
  "Parses all rows, skipping rows whose cells are all blank."
  [rows]
  (->> rows
       (remove #(every? str/blank? %))
       (map parse-row)))
