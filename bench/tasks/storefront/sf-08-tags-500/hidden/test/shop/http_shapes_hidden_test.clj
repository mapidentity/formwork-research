(ns shop.http-shapes-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.http :as http]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.system :as system])
  (:import (java.time Instant)))

;; Fixtures (kept local so that this file does not depend on test helpers)

(def now
  "Monday 2 March 2026, 10:15:30 UTC."
  (Instant/parse "2026-03-02T10:15:30Z"))

(defn- new-system []
  (system/new-system {:clock (constantly now)}))

(defn- call [app request]
  (update (app request) :body http/read-json))

(defn- GET
  ([app uri] (GET app uri {}))
  ([app uri query-params]
   (call app {:request-method :get :uri uri :query-params query-params})))

(defn- POST [app uri body]
  (call app {:request-method :post :uri uri :body (http/write-json body)}))

(defn- skus [response]
  (mapv :sku (get-in response [:body :products])))

(def items
  [{:sku "TSHIRT-M" :qty 2} {:sku "BOOK-CLJ" :qty 1}])

(def order-body
  {:items items
   :customer {:name "Ada Lovelace" :email "ada@example.com"}})

(defn- money [amount]
  {:amount amount :currency "EUR"})

;; 1. GET /products?tags=…

(deftest tags-filter-test
  (let [app (http/app (new-system))]
    (testing "the request from the bug report"
      (let [response (GET app "/products" {"tags" "winter,ceramic"})]
        (is (= 200 (:status response)))
        (is (= "application/json" (get-in response [:headers "content-type"])))
        (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (skus response)))))
    (testing "a single tag"
      (let [response (GET app "/products" {"tags" "organic"})]
        (is (= 200 (:status response)))
        (is (= ["COFFEE-1KG" "TSHIRT-L" "TSHIRT-M" "TEA-100"] (skus response))))
      (is (= ["GIFT-CARD"] (skus (GET app "/products" {"tags" "digital"})))))
    (testing "any of the tags is enough, and a product is listed once"
      (is (= ["CHOC-BAR" "COFFEE-1KG" "TSHIRT-L" "TSHIRT-M" "TEA-100"]
             (skus (GET app "/products" {"tags" "organic,fairtrade,vegan"}))))
      (is (= ["HOODIE-M" "SOCKS-3PK"]
             (skus (GET app "/products" {"tags" "winter,no-such-tag"})))))
    (testing "the products come back whole"
      (is (= {:sku "MUG-STONE"
              :name "Stoneware mug"
              :price {:amount 1450 :currency "EUR"}
              :category "home"
              :weight-g 340
              :tax-class "standard"}
             (-> (GET app "/products" {"tags" "ceramic"})
                 (get-in [:body :products 0])
                 (dissoc :tags))))
      (is (= #{"kitchen" "ceramic"}
             (set (get-in (GET app "/products" {"tags" "ceramic"}) [:body :products 0 :tags])))))
    (testing "a tag that no product carries"
      (let [response (GET app "/products" {"tags" "no-such-tag"})]
        (is (= 200 (:status response)))
        (is (= [] (get-in response [:body :products])))))))

(deftest tags-with-other-filters-test
  (let [app (http/app (new-system))]
    (is (= ["TSHIRT-L" "TSHIRT-M"]
           (skus (GET app "/products" {"category" "apparel" "tags" "organic" "max-price" "2000"}))))
    (is (= ["HOODIE-M" "SOCKS-3PK"]
           (skus (GET app "/products" {"category" "apparel" "tags" "winter,ceramic"}))))
    (is (= ["BOOK-SICP" "BOOK-CLJ"]
           (skus (GET app "/products" {"q" "book" "tags" "programming"}))))
    (is (= ["CHOC-BAR" "TEA-100"]
           (skus (GET app "/products" {"tags" "organic,vegan" "max-price" "1000"}))))
    (is (= []
           (skus (GET app "/products" {"category" "books" "tags" "winter"}))))
    (testing "the other filters still work on their own"
      (is (= 16 (count (skus (GET app "/products")))))
      (is (= ["BOOK-GEB" "BOOK-CLJ"]
             (skus (GET app "/products" {"category" "books" "max-price" "4000"}))))
      (is (= [400 "http/bad-request"]
             ((juxt :status (comp :type :body))
              (GET app "/products" {"tags" "organic" "max-price" "cheap"})))))))

(deftest catalog-search-contract-test
  (testing "searching the catalog directly with a set of tags works as before"
    (let [shop-catalog (catalog/load-catalog)]
      (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"]
             (mapv :sku (catalog/search shop-catalog {:tags #{:winter :ceramic}}))))
      (is (= ["TSHIRT-L" "TSHIRT-M"]
             (mapv :sku (catalog/search shop-catalog {:category :apparel
                                                     :tags #{:organic}
                                                     :max-price 2000})))))))

;; 2. POST /orders with a region and/or discounts

(deftest order-for-another-region-test
  (let [system (new-system)
        app (http/app system)
        placed (POST app "/orders" (assoc order-body :region "de"))]
    (testing "the request from the bug report"
      (is (= 201 (:status placed)))
      (is (= "/orders/ORD-000001" (get-in placed [:headers "location"])))
      (is (= "de" (get-in placed [:body :order/region])))
      (is (= "pending" (get-in placed [:body :order/status])))
      (is (= {:subtotal (money 7997)
              :discount (money 0)
              :tax (money 1040)
              :shipping (money 895)
              :total (money 9932)}
             (get-in placed [:body :order/totals]))))
    (testing "the stored order has a proper region"
      (is (= :de (:order/region (orders/fetch system "ORD-000001"))))
      (is (= (:body placed) (:body (GET app "/orders/ORD-000001")))))
    (testing "stock is reserved"
      (is (= 38 (inventory/available (:store system) "TSHIRT-M")))
      (is (= 7 (inventory/available (:store system) "BOOK-CLJ"))))
    (testing "delivery is estimated for the zone of that region"
      (POST app "/orders/ORD-000001/events" {:type "pay" :reference "PSP-1"})
      (let [shipped (POST app "/orders/ORD-000001/events" {:type "ship" :tracking-code "TT-42"})]
        (is (= 200 (:status shipped)))
        (is (= "2026-03-05" (get-in shipped [:body :order/expected-delivery])))))
    (testing "other regions"
      (doseq [[region total] [["nl" 9692] ["be" 9972] ["us" 9692] ["uk" 10492]]]
        (let [response (POST app "/orders" (assoc order-body :region region))]
          (is (= 201 (:status response)) region)
          (is (= region (get-in response [:body :order/region])) region)
          (is (= total (get-in response [:body :order/totals :total :amount])) region))))))

(deftest order-with-discounts-test
  (let [app (http/app (new-system))]
    (testing "the discount from the bug report"
      (let [placed (POST app "/orders" (assoc order-body
                                              :discounts [{:discount/type "discount/percentage"
                                                           :percent 10}]))]
        (is (= 201 (:status placed)))
        (is (= "nl" (get-in placed [:body :order/region])))
        (is (= {:subtotal (money 7997)
                :discount (money 800)
                :tax (money 1080)
                :shipping (money 495)
                :total (money 8772)}
               (get-in placed [:body :order/totals])))
        (is (= [3599 3598] (mapv (comp :amount :net-total) (get-in placed [:body :order/lines]))))))
    (testing "region and discounts together"
      (let [placed (POST app "/orders" (assoc order-body
                                              :region "de"
                                              :discounts [{:discount/type "discount/percentage"
                                                           :percent 10}]))]
        (is (= 201 (:status placed)))
        (is (= "de" (get-in placed [:body :order/region])))
        (is (= (money 9028) (get-in placed [:body :order/totals :total])))))))

(deftest orders-and-quotes-agree-test
  (testing "POST /orders prices a body exactly as POST /cart/quote does"
    (doseq [extra [{}
                   {:region "de"}
                   {:region "be"}
                   {:discounts [{:discount/type "discount/percentage" :percent 10}]}
                   {:discounts [{:discount/type "discount/percentage" :percent 50 :category "books"}]}
                   {:discounts [{:discount/type "discount/fixed" :amount 500}]}
                   {:discounts [{:discount/type "discount/bulk" :sku "TSHIRT-M" :min-qty 2 :percent 25}]}
                   {:region "de"
                    :discounts [{:discount/type "discount/percentage" :percent 20 :category "apparel"}
                                {:discount/type "discount/fixed" :amount 250}]}]]
      (let [app (http/app (new-system))
            quoted (POST app "/cart/quote" (merge {:items items} extra))
            placed (POST app "/orders" (merge order-body extra))]
        (is (= 200 (:status quoted)) (pr-str extra))
        (is (= 201 (:status placed)) (pr-str extra))
        (is (= (dissoc (:body quoted) :lines)
               (get-in placed [:body :order/totals]))
            (pr-str extra))
        (is (= (mapv :net-total (get-in quoted [:body :lines]))
               (mapv :net-total (get-in placed [:body :order/lines])))
            (pr-str extra)))))
  (testing "a category discount really takes something off"
    (let [placed (POST (http/app (new-system)) "/orders"
                       (assoc order-body
                              :discounts [{:discount/type "discount/percentage"
                                           :percent 50
                                           :category "books"}]))]
      (is (= (money 2000) (get-in placed [:body :order/totals :discount]))))))

(deftest invalid-order-bodies-test
  (let [system (new-system)
        app (http/app system)
        status-and-type (juxt :status (comp :type :body))]
    (testing "what was invalid is still rejected"
      (is (= [422 "schema/invalid"]
             (status-and-type (POST app "/orders" (assoc order-body
                                                         :discounts [{:discount/type "discount/mystery"}])))))
      (is (= [422 "schema/invalid"]
             (status-and-type (POST app "/orders" (assoc order-body
                                                         :discounts [{:discount/type "discount/percentage"
                                                                      :percent 101}])))))
      (is (= [422 "schema/invalid"] (status-and-type (POST app "/orders" (dissoc order-body :customer)))))
      (is (= [422 "schema/invalid"] (status-and-type (POST app "/orders" (assoc order-body :items []))))))
    (testing "and leaves no trace"
      (is (= [] (orders/all-orders system)))
      (is (= 40 (inventory/available (:store system) "TSHIRT-M"))))))
