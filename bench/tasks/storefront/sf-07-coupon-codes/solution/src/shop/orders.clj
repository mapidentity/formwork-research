(ns shop.orders
  "Orders and their life cycle.

  An order is a map of :order/* keys:

    :order/id          string
    :order/status      :pending, :paid, :shipped, :delivered, :cancelled,
                       :refunded or :returned
    :order/customer    {:name :email}
    :order/region      region keyword
    :order/lines       [{:sku :name :category :qty :unit-price :line-total
                         :net-total}]
    :order/totals      {:subtotal :discount :tax :shipping :total}
    :order/coupon      the coupon code used, only on orders placed with one
    :order/created-at  java.time.Instant
    :order/history     [{:from :to :event :at}], oldest first

  Functions that take a `system` use its :config, :catalog, :store, :orders,
  :log, :clock and :id-fn (see shop.system)."
  (:require [shop.cart :as cart]
            [shop.config :as config]
            [shop.events :as events]
            [shop.inventory :as inventory]
            [shop.macros :refer [when-let*]]
            [shop.pricing :as pricing]
            [shop.schema :as schema]
            [shop.shipping :as shipping]
            [shop.util :as util]))

(def transitions
  "The order state machine: [status event-type] -> next status."
  {[:pending :pay] :paid
   [:pending :cancel] :cancelled
   [:paid :ship] :shipped
   [:paid :cancel] :refunded
   [:shipped :deliver] :delivered
   [:delivered :return] :returned})

(defn- refund
  [order at]
  {:order/refund {:amount (get-in order [:order/totals :total])
                  :refunded-at at}})

(defmulti on-transition
  "Extra order data produced when `event` moves `order` out of its current
  status, as a map to merge into the order. Dispatches on
  [status event-type]; transitions without a method add nothing."
  (fn [order event] [(:order/status order) (:event/type event)]))

(defmethod on-transition :default
  [_order _event]
  {})

(defmethod on-transition [:pending :pay]
  [_order {:event/keys [at] :payment/keys [reference]}]
  {:order/payment {:reference reference :paid-at at}})

(defmethod on-transition [:paid :ship]
  [_order {:event/keys [at] :shipment/keys [tracking-code]}]
  {:order/shipment {:tracking-code tracking-code :shipped-at at}})

(defmethod on-transition [:paid :cancel]
  [order {:event/keys [at]}]
  (refund order at))

(defmethod on-transition [:delivered :return]
  [order {:event/keys [at]}]
  (refund order at))

(defn transition
  "Applies `event`, a map {:event/type … :event/at <Instant> …}, to `order`.
  Returns the order in its new status, with the data from `on-transition`
  merged in and the step appended to :order/history. Throws ex-info of :type
  :order/invalid-transition when the state machine does not allow the event."
  [order event]
  (let [status (:order/status order)
        event-type (:event/type event)]
    (if-let [next-status (get transitions [status event-type])]
      (-> order
          (merge (on-transition order event))
          (assoc :order/status next-status)
          (update :order/history conj {:from status
                                       :to next-status
                                       :event event-type
                                       :at (:event/at event)}))
      (throw (ex-info (str "Cannot " (name event-type) " an order that is " (name status))
                      {:type :order/invalid-transition
                       :order/id (:order/id order)
                       :status status
                       :event event-type})))))

(defn fetch
  "The stored order `order-id`. Throws ex-info of :type :order/not-found."
  [{:keys [orders]} order-id]
  (or (get @orders order-id)
      (throw (ex-info (str "No order with id " order-id)
                      {:type :order/not-found :order/id order-id}))))

(defn all-orders
  "Every stored order, sorted by id."
  [{:keys [orders]}]
  (sort-by :order/id (vals @orders)))

(defn restore!
  "Replaces the stored orders of the system with `saved-orders`, e.g. orders
  read back from a backup. Returns the number of orders now stored."
  [{:keys [orders]} saved-orders]
  (count (reset! orders (util/index-by :order/id saved-orders))))

(defn- order-line
  "The part of a quote line that is kept on the order."
  [{:keys [sku qty product unit-price line-total net-total]}]
  {:sku sku
   :name (:name product)
   :category (:category product)
   :qty qty
   :unit-price unit-price
   :line-total line-total
   :net-total net-total})

(defn place-order
  "Places an order for `request`:

    {:cart      {:items {sku qty}}
     :customer  {:name … :email …}
     :region    region keyword, optional
     :discounts discount maps, optional
     :coupon    coupon code, optional}

  The request is validated, the cart is priced (a coupon is checked against
  the system clock) and the stock for all of its items is reserved (all or
  nothing). The new :pending order is stored in the system, an :order/placed
  event is logged and the order is returned.

  Throws ex-info of :type :schema/invalid, :cart/empty, :cart/unknown-sku,
  :coupon/unknown, :coupon/expired, :coupon/not-applicable or
  :inventory/insufficient-stock (with the :shortages per SKU). Nothing is
  reserved or stored when placing the order fails."
  [{:keys [config catalog store orders log clock id-fn]} request]
  (let [{:keys [cart customer region discounts coupon]}
        (schema/assert-valid! schema/OrderRequest request)
        region (or region (:default-region config))]
    (when (cart/empty-cart? cart)
      (throw (ex-info "Cannot place an order for an empty cart"
                      {:type :cart/empty})))
    (let [placed-at (clock)
          {:keys [lines] :as priced}
          (pricing/quote-cart config catalog cart {:region region
                                                   :discounts discounts
                                                   :coupon coupon
                                                   :now placed-at})]
      (if (inventory/reserve-all! store (:items cart))
        (let [order (cond-> {:order/id (id-fn)
                             :order/status :pending
                             :order/customer customer
                             :order/region region
                             :order/lines (mapv order-line lines)
                             :order/totals (dissoc priced :lines :coupon)
                             :order/created-at placed-at
                             :order/history []}
                      coupon (assoc :order/coupon coupon))]
          (swap! orders assoc (:order/id order) order)
          (events/append! log {:event/type :order/placed
                               :event/at (:order/created-at order)
                               :order/id (:order/id order)
                               :order/total (get-in order [:order/totals :total])
                               :order/lines (mapv #(select-keys % [:sku :qty])
                                                  (:order/lines order))})
          order)
        (throw (ex-info "Not enough stock to fulfil the order"
                        {:type :inventory/insufficient-stock
                         :shortages (inventory/shortages store (:items cart))}))))))

(def ^:private restocking-events
  "Event types that put the stock of an order back on the shelf."
  #{:cancel :return})

(defn apply-event!
  "Applies `event` (see `transition`; :event/at is taken from the system
  clock) to the stored order `order-id` and returns the updated order. The
  matching :order/<status> event is logged. Cancelling or returning an order
  puts its stock back. Throws ex-info of :type :order/not-found or
  :order/invalid-transition."
  [{:keys [orders store log clock] :as system} order-id event]
  (fetch system order-id)
  (let [event (assoc event :event/at (clock))
        {:order/keys [status lines totals] :as order}
        (get (swap! orders update order-id transition event) order-id)]
    (when (restocking-events (:event/type event))
      (doseq [{:keys [sku qty]} lines]
        (inventory/release! store sku qty)))
    (events/append! log {:event/type (keyword "order" (name status))
                         :event/at (:event/at event)
                         :order/id order-id
                         :order/total (:total totals)})
    order))

(defn cancel!
  "Cancels the stored order `order-id`; see `apply-event!`."
  [system order-id]
  (apply-event! system order-id {:event/type :cancel}))

(defn expected-delivery
  "The expected delivery date (a java.time.LocalDate) of `order`, or nil while
  it has not been shipped or when no shipping zone serves its region."
  [config order]
  (when-let* [shipped-at (get-in order [:order/shipment :shipped-at])
              zone (config/zone-for-region config (:order/region order))]
    (shipping/estimate-delivery config zone shipped-at)))
