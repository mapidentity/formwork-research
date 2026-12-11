(ns shop.schema
  "Malli schemas for the data that crosses the system boundary, and helpers to
  validate and coerce against them.

  What a request may contain depends on the configuration (the regions the
  shop sells to, the largest quantity per line), so the request schemas are
  functions of the configuration map: `order-request`, `quote-body` and
  `order-body`."
  (:require [malli.core :as m]
            [malli.error :as me]
            [malli.transform :as mt]))

(def Currency
  "The currencies the shop can price in."
  [:enum :EUR :USD :GBP])

(def Money
  "A monetary amount in minor units; see shop.money."
  [:map {:closed true}
   [:amount :int]
   [:currency Currency]])

(def Sku
  "A stock keeping unit: the identifier of a product."
  [:string {:min 1}])

(defn quantity
  "Schema of a number of units on one line: at least one and at most the
  :max-line-quantity of `config`."
  [config]
  (let [limit (:max-line-quantity config)]
    ;; Not [:int {:min 1 :max limit}]: malli words a violation of such a schema
    ;; as "should be 1" when the limit is 1, for too few and too many alike.
    [:and
     [:int {:min 1}]
     [:fn {:error/message (str "should be at most " limit)}
      (fn [qty] (or (not (int? qty)) (<= qty limit)))]]))

(defn region
  "Schema of a region the shop sells to: one of the regions that `config` has
  tax rates for."
  [config]
  (into [:enum {:error/message "unknown region"}] (keys (:tax-rates config))))

(def Product
  "A catalog entry."
  [:map
   [:sku Sku]
   [:name [:string {:min 1}]]
   [:price Money]
   [:category :keyword]
   [:tags [:set :keyword]]
   [:weight-g [:int {:min 0}]]
   [:tax-class [:enum :standard :reduced :zero]]])

(defn cart
  "Schema of a cart; see shop.cart."
  [config]
  [:map
   [:items [:map-of Sku (quantity config)]]])

(defn- keywordize-discount-type
  [discount]
  (cond-> discount
    (and (map? discount) (string? (:discount/type discount)))
    (update :discount/type keyword)))

(def Discount
  "A discount, one shape per :discount/type; see shop.pricing/apply-discount."
  [:multi {:dispatch :discount/type
           :decode/json keywordize-discount-type}
   [:discount/percentage
    [:map
     [:discount/type [:= :discount/percentage]]
     [:percent [:int {:min 1 :max 100}]]
     [:category {:optional true} :keyword]]]
   [:discount/fixed
    [:map
     [:discount/type [:= :discount/fixed]]
     [:amount [:int {:min 1}]]]]
   [:discount/bulk
    [:map
     [:discount/type [:= :discount/bulk]]
     [:sku Sku]
     [:min-qty [:int {:min 2}]]
     [:percent [:int {:min 1 :max 100}]]]]])

(def Customer
  "The person an order is for."
  [:map
   [:name [:string {:min 1}]]
   [:email [:re #"^[^@\s]+@[^@\s]+\.[^@\s]+$"]]])

(defn order-request
  "Schema of what `shop.orders/place-order` accepts under `config`."
  [config]
  [:map
   [:cart (cart config)]
   [:customer Customer]
   [:region {:optional true} (region config)]
   [:discounts {:optional true} [:sequential Discount]]])

(defn line-item
  "Schema of a SKU and its quantity, the way JSON clients send cart items."
  [config]
  [:map
   [:sku Sku]
   [:qty (quantity config)]])

(defn quote-body
  "Schema of the JSON body of POST /cart/quote under `config`."
  [config]
  [:map
   [:items [:vector (line-item config)]]
   [:region {:optional true} (region config)]
   [:discounts {:optional true} [:vector Discount]]])

(defn order-body
  "Schema of the JSON body of POST /orders under `config`."
  [config]
  [:map
   [:items [:vector {:min 1} (line-item config)]]
   [:customer Customer]
   [:region {:optional true} (region config)]
   [:discounts {:optional true} [:vector Discount]]])

(def OrderEventBody
  "JSON body of POST /orders/:id/events."
  [:map
   [:type [:enum :pay :ship :deliver :cancel :return]]
   [:reference {:optional true} [:string {:min 1}]]
   [:tracking-code {:optional true} [:string {:min 1}]]])

(defn validate
  "Returns nil when `value` conforms to `schema`, otherwise the humanized
  errors: a structure shaped like the value, with vectors of messages at the
  offending positions."
  [schema value]
  (some-> (m/explain schema value) me/humanize))

(defn assert-valid!
  "Returns `value` when it conforms to `schema`. Otherwise throws ex-info of
  :type :schema/invalid carrying the humanized :errors."
  [schema value]
  (if-let [errors (validate schema value)]
    (throw (ex-info "Invalid data" {:type :schema/invalid :errors errors}))
    value))

(defn coerce
  "Decodes JSON-shaped `value` against `schema` (strings become keywords where
  the schema asks for keywords or keyword enums) and validates the result.
  Returns the decoded value or throws like `assert-valid!`."
  [schema value]
  (assert-valid! schema (m/decode schema value mt/json-transformer)))
