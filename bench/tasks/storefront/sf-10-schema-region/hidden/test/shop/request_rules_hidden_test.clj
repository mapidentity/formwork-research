(ns shop.request-rules-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.config :as config]
            [shop.events :as events]
            [shop.http :as http]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.schema :as schema]
            [shop.system :as system])
  (:import (java.time Instant)))

;; Fixtures (kept local so that this file does not depend on test helpers)

(def now
  "Monday 2 March 2026, 10:15:30 UTC."
  (Instant/parse "2026-03-02T10:15:30Z"))

(def shop-config (config/load-config))

(def other-overrides
  "Another shop: it also sells to France and allows only three units per line."
  {:tax-rates {:fr {:standard 20 :reduced 5 :zero 0}}
   :shipping {:zones {:eu {:regions #{:de :be :fr}}}}
   :max-line-quantity 3})

(def other-config (config/load-config other-overrides))

(defn- new-system
  ([] (new-system {}))
  ([config-overrides]
   (system/new-system {:clock (constantly now) :config config-overrides})))

(def customer
  {:name "Ada Lovelace" :email "ada@example.com"})

(def request
  {:cart {:items {"TEA-100" 2}}
   :customer customer})

(def quote-body
  {:items [{:sku "TEA-100" :qty 2} {:sku "CHOC-BAR" :qty 5}]})

(def order-body
  (assoc quote-body :customer customer))

(def small-quote-body
  "Fits the limit of the other shop as well."
  {:items [{:sku "TEA-100" :qty 2}]})

(def small-order-body
  (assoc small-quote-body :customer customer))

(defmacro ^:private failure
  "The :type and :errors in the ex-data of the ex-info thrown by `body`, or nil
  when it does not throw one."
  [& body]
  `(try
     ~@body
     nil
     (catch clojure.lang.ExceptionInfo e#
       (select-keys (ex-data e#) [:type :errors]))))

;; Configuration

(deftest max-line-quantity-is-configured-test
  (is (= 50 (:max-line-quantity (config/load-config)))))

;; The schemas are functions of the configuration

(deftest region-rule-test
  (testing "every region with tax rates is accepted"
    (doseq [region [:nl :de :be :uk :us]]
      (is (nil? (schema/validate (schema/order-request shop-config) (assoc request :region region)))
          (str region))
      (is (nil? (schema/validate (schema/quote-body shop-config) (assoc quote-body :region region)))
          (str region))
      (is (nil? (schema/validate (schema/order-body shop-config) (assoc order-body :region region)))
          (str region))))
  (testing "the region stays optional"
    (is (nil? (schema/validate (schema/order-request shop-config) request)))
    (is (nil? (schema/validate (schema/quote-body shop-config) quote-body)))
    (is (nil? (schema/validate (schema/order-body shop-config) order-body))))
  (testing "any other region is unknown"
    (doseq [region [:mars :fr :NL :domestic :eu]]
      (is (= {:region ["unknown region"]}
             (schema/validate (schema/order-request shop-config) (assoc request :region region)))
          (str region))
      (is (= {:region ["unknown region"]}
             (schema/validate (schema/quote-body shop-config) (assoc quote-body :region region)))
          (str region))
      (is (= {:region ["unknown region"]}
             (schema/validate (schema/order-body shop-config) (assoc order-body :region region)))
          (str region)))))

(deftest region-follows-the-configuration-test
  (testing "a configuration with one more region"
    (is (nil? (schema/validate (schema/order-request other-config) (assoc request :region :fr))))
    (is (nil? (schema/validate (schema/quote-body other-config) (assoc small-quote-body :region :fr))))
    (is (nil? (schema/validate (schema/order-body other-config) (assoc small-order-body :region :fr))))
    (is (nil? (schema/validate (schema/order-request other-config) (assoc request :region :nl))))
    (is (= {:region ["unknown region"]}
           (schema/validate (schema/order-request other-config) (assoc request :region :mars)))))
  (testing "what counts is having tax rates, not being served by a shipping zone"
    (let [taxed-only (config/load-config {:tax-rates {:ch {:standard 8 :reduced 3 :zero 0}}})
          zoned-only (config/load-config {:shipping {:zones {:world {:regions #{:uk :us :no}}}}})]
      (is (nil? (schema/validate (schema/order-request taxed-only) (assoc request :region :ch))))
      (is (= {:region ["unknown region"]}
             (schema/validate (schema/order-request zoned-only) (assoc request :region :no)))))))

(deftest region-coercion-test
  (testing "JSON bodies send the region as a string"
    (is (= (assoc quote-body :region :de)
           (schema/coerce (schema/quote-body shop-config) (assoc quote-body :region "de"))))
    (is (= (assoc order-body :region :us)
           (schema/coerce (schema/order-body shop-config) (assoc order-body :region "us"))))
    (is (= (assoc small-quote-body :region :fr)
           (schema/coerce (schema/quote-body other-config) (assoc small-quote-body :region "fr")))))
  (testing "an unknown one is rejected with the same message"
    (is (= {:type :schema/invalid :errors {:region ["unknown region"]}}
           (failure (schema/coerce (schema/quote-body shop-config) (assoc quote-body :region "mars")))))
    (is (= {:type :schema/invalid :errors {:region ["unknown region"]}}
           (failure (schema/coerce (schema/order-body shop-config) (assoc order-body :region "fr")))))))

(deftest quantity-rule-test
  (testing "up to the limit"
    (doseq [qty [1 2 49 50]]
      (is (nil? (schema/validate (schema/order-request shop-config)
                                 (assoc-in request [:cart :items "TEA-100"] qty)))
          (str qty))
      (is (nil? (schema/validate (schema/quote-body shop-config) {:items [{:sku "TEA-100" :qty qty}]}))
          (str qty))
      (is (nil? (schema/validate (schema/order-body shop-config)
                                 (assoc order-body :items [{:sku "TEA-100" :qty qty}])))
          (str qty))))
  (testing "above the limit, reported at the offending position"
    (doseq [qty [51 52 1000]]
      (is (= {:cart {:items {"TEA-100" ["should be at most 50"]}}}
             (schema/validate (schema/order-request shop-config)
                              (assoc-in request [:cart :items "TEA-100"] qty)))
          (str qty)))
    (is (= {:cart {:items {"CHOC-BAR" ["should be at most 50"]}}}
           (schema/validate (schema/order-request shop-config)
                            (assoc request :cart {:items {"TEA-100" 50 "CHOC-BAR" 51}}))))
    (is (= {:items [{:qty ["should be at most 50"]}]}
           (schema/validate (schema/quote-body shop-config) {:items [{:sku "TEA-100" :qty 51}]})))
    (is (= {:items [nil {:qty ["should be at most 50"]}]}
           (schema/validate (schema/quote-body shop-config)
                            {:items [{:sku "TEA-100" :qty 50} {:sku "CHOC-BAR" :qty 51}]})))
    (is (= {:items [nil nil {:qty ["should be at most 50"]}]}
           (schema/validate (schema/order-body shop-config)
                            (assoc order-body :items [{:sku "TEA-100" :qty 1}
                                                      {:sku "KETTLE" :qty 1}
                                                      {:sku "CHOC-BAR" :qty 99}])))))
  (testing "below one, as before"
    (is (= {:cart {:items {"TEA-100" ["should be at least 1"]}}}
           (schema/validate (schema/order-request shop-config)
                            (assoc-in request [:cart :items "TEA-100"] 0))))
    (is (= {:items [{:qty ["should be at least 1"]}]}
           (schema/validate (schema/quote-body shop-config) {:items [{:sku "TEA-100" :qty 0}]})))
    (is (= {:items [nil {:qty ["should be at least 1"]}]}
           (schema/validate (schema/order-body shop-config)
                            (assoc order-body :items [{:sku "TEA-100" :qty 1} {:sku "KETTLE" :qty -3}]))))))

(deftest quantity-follows-the-configuration-test
  (is (nil? (schema/validate (schema/order-request other-config)
                             (assoc-in request [:cart :items "TEA-100"] 3))))
  (is (= {:cart {:items {"TEA-100" ["should be at most 3"]}}}
         (schema/validate (schema/order-request other-config)
                          (assoc-in request [:cart :items "TEA-100"] 4))))
  (is (= {:items [nil {:qty ["should be at most 3"]}]}
         (schema/validate (schema/quote-body other-config) quote-body)))
  (is (= {:items [nil {:qty ["should be at most 3"]}]}
         (schema/validate (schema/order-body other-config) order-body)))
  (testing "another limit again"
    (let [generous (config/load-config {:max-line-quantity 1000})]
      (is (nil? (schema/validate (schema/order-request generous)
                                 (assoc-in request [:cart :items "TEA-100"] 1000))))
      (is (= {:cart {:items {"TEA-100" ["should be at most 1000"]}}}
             (schema/validate (schema/order-request generous)
                              (assoc-in request [:cart :items "TEA-100"] 1001)))))))

(deftest all-problems-are-reported-together-test
  (is (= {:region ["unknown region"]
          :items [nil {:qty ["should be at most 50"]}]}
         (schema/validate (schema/quote-body shop-config)
                          {:items [{:sku "TEA-100" :qty 2} {:sku "CHOC-BAR" :qty 51}]
                           :region :mars})))
  (let [errors (schema/validate (schema/order-request shop-config)
                                {:cart {:items {"TEA-100" 51 "KETTLE" 0 "MUG-STONE" 1}}
                                 :customer {:name "Ada Lovelace" :email "ada.example.com"}
                                 :region :mars})]
    (is (= #{:region :cart :customer} (set (keys errors))))
    (is (= ["unknown region"] (:region errors)))
    (is (= {:items {"TEA-100" ["should be at most 50"]
                    "KETTLE" ["should be at least 1"]}}
           (:cart errors)))
    (is (= #{:email} (set (keys (:customer errors)))))))

;; Orders

(deftest place-order-validates-against-the-system-configuration-test
  (testing "the configuration file"
    (let [system (new-system)
          stock-before (inventory/snapshot (:store system))]
      (is (= {:type :schema/invalid :errors {:region ["unknown region"]}}
             (failure (orders/place-order system (assoc request :region :mars)))))
      (is (= {:type :schema/invalid :errors {:region ["unknown region"]}}
             (failure (orders/place-order system (assoc request :region :fr)))))
      (is (= {:type :schema/invalid
              :errors {:cart {:items {"CHOC-BAR" ["should be at most 50"]}}}}
             (failure (orders/place-order system (assoc request :cart {:items {"CHOC-BAR" 51}})))))
      (testing "nothing was reserved, stored or logged"
        (is (= stock-before (inventory/snapshot (:store system))))
        (is (= [] (orders/all-orders system)))
        (is (= [] (events/events (:log system)))))
      (testing "the limit itself and every configured region are fine"
        (is (= 50 (get-in (orders/place-order system (assoc request :cart {:items {"CHOC-BAR" 50}}))
                          [:order/lines 0 :qty])))
        (doseq [region [:nl :de :be :uk :us]]
          (is (= region (:order/region (orders/place-order system (assoc request :region region))))
              (str region)))
        (is (= :nl (:order/region (orders/place-order system request)))))))
  (testing "a system with another configuration"
    (let [system (new-system other-overrides)]
      (let [order (orders/place-order system (assoc request :region :fr))]
        (is (= :fr (:order/region order)))
        (is (= {:amount 1790 :currency :EUR} (get-in order [:order/totals :subtotal])))
        (is (= {:amount 90 :currency :EUR} (get-in order [:order/totals :tax])))
        (is (= {:amount 895 :currency :EUR} (get-in order [:order/totals :shipping]))))
      (is (= :pending (:order/status (orders/place-order system (assoc request :cart {:items {"TEA-100" 3}})))))
      (is (= {:type :schema/invalid
              :errors {:cart {:items {"TEA-100" ["should be at most 3"]}}}}
             (failure (orders/place-order system (assoc request :cart {:items {"TEA-100" 4}})))))
      (is (= {:type :schema/invalid :errors {:region ["unknown region"]}}
             (failure (orders/place-order system (assoc request :region :mars))))))))

;; HTTP

(defn- call [app request]
  (update (app request) :body http/read-json))

(defn- POST [app uri body]
  (call app {:request-method :post :uri uri :body (http/write-json body)}))

(def status-and-type
  (juxt :status (comp :type :body)))

(defn- errors [response]
  (get-in response [:body :details :errors]))

(deftest http-quote-test
  (let [system (new-system)
        app (http/app system)]
    (testing "the example: an unknown region and too many units in the second item"
      (let [response (POST app "/cart/quote" {:items [{:sku "TEA-100" :qty 2} {:sku "CHOC-BAR" :qty 51}]
                                              :region "mars"})]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:region ["unknown region"]
                :items [nil {:qty ["should be at most 50"]}]}
               (errors response)))))
    (testing "each rule on its own"
      (let [response (POST app "/cart/quote" (assoc quote-body :region "mars"))]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:region ["unknown region"]} (errors response))))
      (let [response (POST app "/cart/quote" {:items [{:sku "CHOC-BAR" :qty 51}]})]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:items [{:qty ["should be at most 50"]}]} (errors response))))
      (let [response (POST app "/cart/quote" {:items [{:sku "TEA-100" :qty 0}]})]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:items [{:qty ["should be at least 1"]}]} (errors response)))))
    (testing "valid requests are priced as before"
      (let [response (POST app "/cart/quote" {:items [{:sku "CHOC-BAR" :qty 50}] :region "de"})]
        (is (= 200 (:status response)))
        (is (= 17450 (get-in response [:body :subtotal :amount]))))
      (doseq [region ["nl" "de" "be" "uk" "us"]]
        (is (= 200 (:status (POST app "/cart/quote" (assoc quote-body :region region)))) region))
      (is (= 200 (:status (POST app "/cart/quote" quote-body)))))))

(deftest http-order-test
  (let [system (new-system)
        app (http/app system)]
    (testing "invalid orders"
      (let [response (POST app "/orders" (assoc order-body :region "mars"))]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:region ["unknown region"]} (errors response))))
      (let [response (POST app "/orders" (assoc order-body :items [{:sku "TEA-100" :qty 1}
                                                                  {:sku "CHOC-BAR" :qty 51}]))]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:items [nil {:qty ["should be at most 50"]}]} (errors response))))
      (let [response (POST app "/orders" (assoc order-body
                                                :region "atlantis"
                                                :items [{:sku "CHOC-BAR" :qty 51}]))]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:region ["unknown region"] :items [{:qty ["should be at most 50"]}]}
               (errors response)))))
    (testing "leave no trace"
      (is (= [] (orders/all-orders system)))
      (is (= 120 (inventory/available (:store system) "CHOC-BAR"))))
    (testing "valid orders are placed as before"
      (let [response (POST app "/orders" (assoc order-body
                                                :region "be"
                                                :items [{:sku "CHOC-BAR" :qty 50}]))]
        (is (= 201 (:status response)))
        (is (= "be" (get-in response [:body :order/region])))
        (is (= 70 (inventory/available (:store system) "CHOC-BAR"))))
      (is (= 201 (:status (POST app "/orders" order-body)))))))

(deftest http-follows-the-system-configuration-test
  (let [app (http/app (new-system other-overrides))]
    (testing "the extra region is known"
      (let [response (POST app "/cart/quote" {:items [{:sku "TEA-100" :qty 2}] :region "fr"})]
        (is (= 200 (:status response)))
        (is (= 90 (get-in response [:body :tax :amount]))))
      (let [response (POST app "/orders" {:items [{:sku "TEA-100" :qty 2}]
                                          :customer customer
                                          :region "fr"})]
        (is (= 201 (:status response)))
        (is (= "fr" (get-in response [:body :order/region])))))
    (testing "and the lower limit applies"
      (let [response (POST app "/cart/quote" {:items [{:sku "TEA-100" :qty 3} {:sku "CHOC-BAR" :qty 4}]})]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:items [nil {:qty ["should be at most 3"]}]} (errors response))))
      (let [response (POST app "/orders" {:items [{:sku "TEA-100" :qty 4}]
                                          :customer customer
                                          :region "mars"})]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:region ["unknown region"] :items [{:qty ["should be at most 3"]}]}
               (errors response))))
      (is (= 200 (:status (POST app "/cart/quote" {:items [{:sku "TEA-100" :qty 3}]})))))))
