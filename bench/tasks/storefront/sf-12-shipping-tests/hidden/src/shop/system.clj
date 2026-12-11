(ns shop.system
  "Wires the application together. The system is a plain map; every other
  namespace receives it, or the parts it needs, as an argument."
  (:require [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.events :as events]
            [shop.inventory :as inventory])
  (:import (java.time Instant)))

(defn sequential-ids
  "A zero-argument function that returns ORD-000001, ORD-000002, … on
  successive calls."
  []
  (let [counter (atom 0)]
    #(format "ORD-%06d" (swap! counter inc))))

(defn new-system
  "Builds the system map:

    :config   the configuration (see shop.config)
    :catalog  the product catalog
    :store    a StockStore holding the configured opening stock
    :orders   an atom of order id -> order
    :log      the event log
    :clock    zero-argument function returning the current java.time.Instant
    :id-fn    zero-argument function returning a fresh order id

  `overrides` may supply any of these keys, which is how tests inject a fixed
  :clock or their own :store. An overriding :config is not used as is but
  deep-merged into the configuration file."
  ([] (new-system {}))
  ([overrides]
   (let [config (config/load-config (:config overrides {}))]
     (merge {:catalog (catalog/load-catalog)
             :store (inventory/memory-store (:inventory config))
             :orders (atom {})
             :log (events/new-log)
             :clock #(Instant/now)
             :id-fn (sequential-ids)}
            overrides
            {:config config}))))
