(ns shop.audit
  "An auditing decorator for stock stores. An AuditedStore passes every call
  on to the store it wraps and keeps a trail of the reservations and releases
  that went through it."
  (:require [shop.inventory :as inventory])
  (:import (java.time Instant)))

(defn- record!
  "Appends `entry` to the trail, numbered with its position."
  [trail entry]
  (swap! trail (fn [entries]
                 (conj entries (assoc entry :seq (inc (count entries)))))))

(defrecord AuditedStore [inner trail clock]
  inventory/StockStore
  (available [_ sku]
    (inventory/available inner sku))
  (reserve! [_ sku qty]
    (let [ok? (inventory/reserve! inner sku qty)]
      (record! trail {:op :reserve
                      :sku sku
                      :qty qty
                      :ok? ok?
                      :level (inventory/available inner sku)
                      :at (clock)})
      ok?))
  (release! [_ sku qty]
    (let [level (inventory/release! inner sku qty)]
      (record! trail {:op :release
                      :sku sku
                      :qty qty
                      :ok? true
                      :level level
                      :at (clock)})
      level))
  (snapshot [_]
    (inventory/snapshot inner)))

(defn audited-store
  "Wraps the StockStore `inner` in an AuditedStore: a StockStore that behaves
  like `inner` and records every reserve! and release! call (see
  `audit-trail`). `options` may contain :clock, a zero-argument function that
  supplies the :at of an entry; it defaults to the current Instant."
  ([inner]
   (audited-store inner {}))
  ([inner {:keys [clock] :or {clock #(Instant/now)}}]
   (->AuditedStore inner (atom []) clock)))

(defn audit-trail
  "What the audited `store` has recorded so far, as a vector of entries,
  oldest first:

    {:seq   position in the trail, starting at 1
     :op    :reserve or :release
     :sku   the SKU
     :qty   the quantity asked for
     :ok?   the result of reserve!; always true for a release
     :level stock level of the SKU right after the call
     :at    the clock reading}"
  [store]
  @(:trail store))
