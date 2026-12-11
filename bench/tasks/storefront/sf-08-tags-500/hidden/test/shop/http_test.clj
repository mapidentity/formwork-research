(ns shop.http-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.http :as http]
            [shop.inventory :as inventory]
            [shop.test-support :as support :refer [thrown-type]]))

(defn- call
  "Sends `request` to `app` and parses the JSON body of the response."
  [app request]
  (update (app request) :body http/read-json))

(defn- GET
  ([app uri] (GET app uri {}))
  ([app uri query-params]
   (call app {:request-method :get :uri uri :query-params query-params})))

(defn- POST
  [app uri body]
  (call app {:request-method :post :uri uri :body (http/write-json body)}))

(def status-and-type
  "The status and the error type of an error response."
  (juxt :status (comp :type :body)))

(def order-body
  {:items [{:sku "TSHIRT-M" :qty 2} {:sku "BOOK-CLJ" :qty 1}]
   :customer {:name "Ada Lovelace" :email "ada@example.com"}})

(deftest match-route-test
  (is (= {:handler :products/list :path-params {}}
         (http/match-route http/routes :get "/products")))
  (is (= {:handler :orders/event :path-params {:id "ORD-000001"}}
         (http/match-route http/routes :post "/orders/ORD-000001/events")))
  (testing "the method has to match as well"
    (is (= :orders/place (:handler (http/match-route http/routes :post "/orders"))))
    (is (nil? (http/match-route http/routes :get "/orders"))))
  (testing "unknown paths"
    (is (nil? (http/match-route http/routes :get "/products/TEA-100/reviews"))))
  (testing "any route table will do"
    (is (= {:handler :demo :path-params {:x "1" :y "2"}}
           (http/match-route [[:get "/a/:x/b/:y" :demo]] :get "/a/1/b/2")))))

(deftest path-for-test
  (is (= "/products" (http/path-for :products/list)))
  (is (= "/orders/ORD-000001/events" (http/path-for :orders/event {:id "ORD-000001"}))))

(deftest json-test
  (is (= "{\"order/id\":\"ORD-1\",\"order/status\":\"paid\",\"at\":\"2026-03-02T10:15:30Z\"}"
         (http/write-json (array-map :order/id "ORD-1" :order/status :paid :at support/now))))
  (is (= {:a [1 2 {:b nil}]} (http/read-json "{\"a\":[1,2,{\"b\":null}]}")))
  (is (= :http/malformed-json (thrown-type (http/read-json "{\"a\":")))))

(deftest products-test
  (let [app (http/app (support/test-system))]
    (testing "listing"
      (let [response (GET app "/products")]
        (is (= 200 (:status response)))
        (is (= "application/json" (get-in response [:headers "content-type"])))
        (is (= 16 (count (get-in response [:body :products]))))))
    (testing "searching"
      (is (= ["BOOK-GEB" "BOOK-CLJ"]
             (mapv :sku (get-in (GET app "/products" {"category" "books" "max-price" "4000"})
                                [:body :products]))))
      (is (= ["MUG-STONE"]
             (mapv :sku (get-in (GET app "/products" {"q" "mug"}) [:body :products])))))
    (testing "a max-price that is not a number"
      (is (= [400 "http/bad-request"] (status-and-type (GET app "/products" {"max-price" "cheap"})))))
    (testing "a single product"
      (is (= {:sku "TEA-100"
              :name "Sencha green tea 100 g"
              :price {:amount 895 :currency "EUR"}
              :category "food"
              :tags ["organic"]
              :weight-g 120
              :tax-class "reduced"}
             (:body (GET app "/products/TEA-100"))))
      (is (= [404 "catalog/not-found"] (status-and-type (GET app "/products/NOPE")))))))

(deftest quote-test
  (let [system (support/test-system)
        app (http/app system)]
    (testing "pricing a cart"
      (let [{:keys [status body]} (POST app "/cart/quote" {:items (:items order-body)})]
        (is (= 200 status))
        (is (= {:subtotal {:amount 7997 :currency "EUR"}
                :discount {:amount 0 :currency "EUR"}
                :tax {:amount 1200 :currency "EUR"}
                :shipping {:amount 495 :currency "EUR"}
                :total {:amount 9692 :currency "EUR"}}
               (dissoc body :lines)))
        (is (= ["BOOK-CLJ" "TSHIRT-M"] (mapv :sku (:lines body))))))
    (testing "region and discounts arrive as JSON strings"
      (let [{:keys [body]}
            (POST app "/cart/quote" {:items (:items order-body)
                                     :region "de"
                                     :discounts [{:discount/type "discount/percentage" :percent 10}]})]
        (is (= 800 (get-in body [:discount :amount])))
        (is (= 9028 (get-in body [:total :amount])))))
    (testing "quoting reserves nothing"
      (is (= 40 (inventory/available (:store system) "TSHIRT-M"))))
    (testing "what cannot be priced is unprocessable"
      (is (= [422 "cart/unknown-sku"]
             (status-and-type (POST app "/cart/quote" {:items [{:sku "NOPE" :qty 1}]}))))
      (let [response (POST app "/cart/quote" {:items [{:sku "TEA-100" :qty 0}]})]
        (is (= [422 "schema/invalid"] (status-and-type response)))
        (is (= {:items [{:qty ["should be at least 1"]}]}
               (get-in response [:body :details :errors])))))))

(deftest orders-test
  (let [system (support/test-system)
        app (http/app system)
        placed (POST app "/orders" order-body)]
    (testing "placing an order"
      (is (= 201 (:status placed)))
      (is (= "/orders/ORD-000001" (get-in placed [:headers "location"])))
      (is (= "pending" (get-in placed [:body :order/status])))
      (is (= (:customer order-body) (get-in placed [:body :order/customer])))
      (is (= {:amount 9692 :currency "EUR"} (get-in placed [:body :order/totals :total])))
      (is (= "2026-03-02T10:15:30Z" (get-in placed [:body :order/created-at])))
      (is (= 38 (inventory/available (:store system) "TSHIRT-M"))))
    (testing "fetching it"
      (is (= (:body placed) (:body (GET app "/orders/ORD-000001"))))
      (is (= [404 "order/not-found"] (status-and-type (GET app "/orders/ORD-999999")))))
    (testing "moving it along"
      (let [paid (POST app "/orders/ORD-000001/events" {:type "pay" :reference "PSP-1"})
            shipped (POST app "/orders/ORD-000001/events" {:type "ship" :tracking-code "TT-42"})]
        (is (= [200 "paid"] ((juxt :status (comp :order/status :body)) paid)))
        (is (= {:reference "PSP-1" :paid-at "2026-03-02T10:15:30Z"}
               (get-in paid [:body :order/payment])))
        (is (= "shipped" (get-in shipped [:body :order/status])))
        (is (= "TT-42" (get-in shipped [:body :order/shipment :tracking-code])))
        (testing "shipped orders show when they are expected"
          (is (nil? (get-in paid [:body :order/expected-delivery])))
          (is (= "2026-03-03" (get-in shipped [:body :order/expected-delivery]))))))
    (testing "events the order cannot take"
      (is (= {:error "Cannot cancel an order that is shipped"
              :type "order/invalid-transition"
              :details {:order/id "ORD-000001" :status "shipped" :event "cancel"}}
             (:body (POST app "/orders/ORD-000001/events" {:type "cancel"}))))
      (is (= [409 "order/invalid-transition"]
             (status-and-type (POST app "/orders/ORD-000001/events" {:type "pay"}))))
      (is (= [422 "schema/invalid"]
             (status-and-type (POST app "/orders/ORD-000001/events" {:type "teleport"})))))))

(deftest order-failures-test
  (let [app (http/app (support/test-system))]
    (testing "not enough stock"
      (let [response (POST app "/orders" (assoc order-body :items [{:sku "KEYBOARD" :qty 5}]))]
        (is (= [409 "inventory/insufficient-stock"] (status-and-type response)))
        (is (= {:shortages {:KEYBOARD 1}} (get-in response [:body :details])))))
    (testing "invalid bodies"
      (is (= 422 (:status (POST app "/orders" (dissoc order-body :customer)))))
      (is (= 422 (:status (POST app "/orders" (assoc order-body :items []))))))
    (testing "a body that is not JSON"
      (is (= [400 "http/malformed-json"]
             (status-and-type (call app {:request-method :post :uri "/orders" :body "{not json"})))))
    (testing "no such route"
      (is (= {:error "No route for GET /nope" :type "http/not-found" :details {:uri "/nope"}}
             (:body (GET app "/nope")))))))

(deftest sales-report-test
  (let [app (http/app (support/test-system))]
    (POST app "/orders" order-body)
    (POST app "/orders" (assoc order-body :items [{:sku "TEA-100" :qty 3}]))
    (POST app "/orders/ORD-000001/events" {:type "pay"})
    (testing "only orders that have been paid for are sales"
      (is (= {:sales-by-category {:apparel 3998 :books 3999}
              :top-products [{:sku "TSHIRT-M" :name "Organic cotton T-shirt (M)" :units 2 :revenue 3998}
                             {:sku "BOOK-CLJ" :name "The Joy of Clojure" :units 1 :revenue 3999}]
              :daily-revenue {(keyword "2026-03-02") 9692}}
             (:body (GET app "/reports/sales")))))
    (testing "the number of top products can be limited"
      (is (= ["TSHIRT-M"]
             (mapv :sku (get-in (GET app "/reports/sales" {"top" "1"}) [:body :top-products]))))
      (is (= [400 "http/bad-request"] (status-and-type (GET app "/reports/sales" {"top" "many"})))))))

(deftest wrap-errors-test
  (let [failing (fn [e] (http/wrap-errors (fn [_request] (throw e))))]
    (testing "known ex-info types map to their status"
      (is (= {:status 404
              :body {:error "gone" :type :order/not-found :details {:order/id "ORD-1"}}}
             ((failing (ex-info "gone" {:type :order/not-found :order/id "ORD-1"})) {}))))
    (testing "anything else is an internal error that gives nothing away"
      (is (= {:status 500 :body {:error "Internal server error"}}
             ((failing (ex-info "secret" {:type :something/unexpected :password "hunter2"})) {})))
      (is (= {:status 500 :body {:error "Internal server error"}}
             ((failing (RuntimeException. "boom")) {}))))))

(deftest wrap-timing-test
  (let [times (atom [100 142])
        now-ms (fn []
                 (let [[t] @times]
                   (swap! times rest)
                   t))
        handler (http/wrap-timing (constantly {:status 200 :headers {"x" "y"}}) now-ms)]
    (is (= {:status 200 :headers {"x" "y" "x-elapsed-ms" "42"}} (handler {})))))
