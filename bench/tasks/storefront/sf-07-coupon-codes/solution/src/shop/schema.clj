(ns shop.schema
  "Malli schemas for the data that crosses the system boundary, and helpers to
  validate and coerce against them."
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

(def Quantity
  "A number of units: at least one."
  [:int {:min 1}])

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

(def Cart
  "A cart; see shop.cart."
  [:map
   [:items [:map-of Sku Quantity]]])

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

(def CouponCode
  "A coupon code as customers type it; see the :coupons table of the
  configuration."
  [:string {:min 1}])

(def OrderRequest
  "What `shop.orders/place-order` accepts."
  [:map
   [:cart Cart]
   [:customer Customer]
   [:region {:optional true} :keyword]
   [:discounts {:optional true} [:sequential Discount]]
   [:coupon {:optional true} CouponCode]])

(def LineItem
  "A SKU and its quantity, the way JSON clients send cart items."
  [:map
   [:sku Sku]
   [:qty Quantity]])

(def QuoteBody
  "JSON body of POST /cart/quote."
  [:map
   [:items [:vector LineItem]]
   [:region {:optional true} :keyword]
   [:discounts {:optional true} [:vector Discount]]
   [:coupon {:optional true} CouponCode]])

(def OrderBody
  "JSON body of POST /orders."
  [:map
   [:items [:vector {:min 1} LineItem]]
   [:customer Customer]
   [:region {:optional true} :keyword]
   [:discounts {:optional true} [:vector Discount]]
   [:coupon {:optional true} CouponCode]])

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
