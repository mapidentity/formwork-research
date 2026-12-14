(ns pantry.money
  "Amounts as the kitchen reads them."
  (:require [pantry.config :as config]))

(defn fmt
  "An amount with the currency, two decimals: € 12.40."
  [amount]
  (format "%s %.2f" (config/setting :currency) (double amount)))
