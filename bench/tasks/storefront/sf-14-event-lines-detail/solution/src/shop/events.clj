(ns shop.events
  "An append-only event log and projections over it.

  Events are maps with an :event/type; the log stamps each with a 1-based
  :event/seq. Read models are derived by folding events with `project`."
  (:require [shop.util :as util]))

(defn new-log
  "An empty event log."
  []
  (atom []))

(defn append!
  "Appends `event` to `log` with the next :event/seq. Returns the stored
  event."
  [log event]
  (peek (swap! log (fn [events]
                     (conj events (assoc event :event/seq (inc (count events))))))))

(defn events
  "All events in `log`, oldest first."
  [log]
  @log)

(defn events-since
  "The events in `log` with an :event/seq greater than `seq-no`."
  [log seq-no]
  (let [events @log]
    (subvec events (-> seq-no (max 0) (min (count events))))))

(defn latest-per-order
  "The most recent event of every order among `events` (oldest first), as a
  map of order id -> event."
  [events]
  (util/index-by :order/id (filter :order/id events)))

(def initial-state
  "The read model before any event."
  {:orders-placed 0
   :open-orders #{}
   :revenue 0
   :units-sold {}
   :category-sales {}
   :discounts 0})

(defmulti project
  "Folds `event` into the read model `state`. Dispatches on :event/type;
  events without a projection leave the state as it is."
  (fn [_state event] (:event/type event)))

(defmethod project :default
  [state _event]
  state)

(defn- add-category-sales
  "Adds the net totals of `lines` to `sales`, a map of category -> minor
  units. Lines of events written before lines carried a :category and a
  :net-total are skipped."
  [sales lines]
  (reduce (fn [sales {:keys [category net-total]}]
            (cond-> sales
              (and category net-total)
              (update category (fnil + 0) (:amount net-total))))
          sales
          lines))

(defmethod project :order/placed
  [state {:order/keys [id lines summary]}]
  (-> state
      (update :orders-placed inc)
      (update :open-orders conj id)
      (update :units-sold
              (fn [units]
                (reduce (fn [units {:keys [sku qty]}]
                          (update units sku (fnil + 0) qty))
                        units
                        lines)))
      (update :category-sales add-category-sales lines)
      (update :discounts + (get-in summary [:discount :amount] 0))))

(defmethod project :order/paid
  [state {:order/keys [total]}]
  (update state :revenue + (:amount total)))

(defn- close-order
  [state id]
  (update state :open-orders disj id))

(defn- refund
  [state {:order/keys [id total]}]
  (-> state
      (close-order id)
      (update :revenue - (:amount total))))

(defmethod project :order/delivered
  [state {:order/keys [id]}]
  (close-order state id))

(defmethod project :order/cancelled
  [state {:order/keys [id]}]
  (close-order state id))

(defmethod project :order/refunded
  [state event]
  (refund state event))

(defmethod project :order/returned
  [state event]
  (refund state event))

(defn replay
  "The read model obtained by folding `events`, oldest first, into `state`
  (default `initial-state`)."
  ([events] (replay initial-state events))
  ([state events] (reduce project state events)))
