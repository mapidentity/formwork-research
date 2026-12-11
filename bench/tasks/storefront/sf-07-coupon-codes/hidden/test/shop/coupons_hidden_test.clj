(ns shop.coupons-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.events :as events]
            [shop.http :as http]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.pricing :as pricing]
            [shop.schema :as schema]
            [shop.system :as system])
  (:import (java.time Instant)))

;; Fixtures (kept local so that this file does not depend on test helpers)

(def now
  "Monday 2 March 2026, 10:15:30 UTC."
  (Instant/parse "2026-03-02T10:15:30Z"))

(defn- eur [amount]
  {:amount amount :currency :EUR})

(def extra-coupons
  "Coupons that only exist in these tests; they are merged into the coupon
  table of the configuration file."
  {"EXACT" {:discount {:discount/type :discount/fixed :amount 1000}
            :min-subtotal 7997}
   "ABOVE" {:discount {:discount/type :discount/fixed :amount 1000}
            :min-subtotal 7998}
   "ENDS-NOW" {:discount {:discount/type :discount/percentage :percent 50}
               :expires-at #inst "2026-03-02T10:15:30.000Z"}
   "ENDS-SOON" {:discount {:discount/type :discount/percentage :percent 50}
                :expires-at #inst "2026-03-02T10:15:30.001Z"}
   "GONE-AND-BIG" {:discount {:discount/type :discount/fixed :amount 100}
                   :min-subtotal 1000000
                   :expires-at #inst "2025-12-31T23:59:59Z"}
   "TEA-BULK" {:discount {:discount/type :discount/bulk :sku "TEA-100" :min-qty 3 :percent 50}}})

(def shop-config (config/load-config {:coupons extra-coupons}))
(def shop-catalog (catalog/load-catalog))

(def a-cart
  "Two T-shirts and one book: 39.98 + 39.99 = 79.97."
  {:items {"TSHIRT-M" 2 "BOOK-CLJ" 1}})

(def request
  {:cart a-cart
   :customer {:name "Ada Lovelace" :email "ada@example.com"}})

(def order-body
  {:items [{:sku "TSHIRT-M" :qty 2} {:sku "BOOK-CLJ" :qty 1}]
   :customer {:name "Ada Lovelace" :email "ada@example.com"}})

(defn- new-system
  ([] (new-system now))
  ([at] (system/new-system {:clock (constantly at)
                            :config {:coupons extra-coupons}})))

(defmacro ^:private failure
  "The ex-data of the ex-info thrown by `body`, or nil when it does not throw
  one."
  [& body]
  `(try
     ~@body
     nil
     (catch clojure.lang.ExceptionInfo e#
       (ex-data e#))))

(defn- quote-with
  ([code] (quote-with code now))
  ([code at] (quote-with a-cart code at))
  ([cart code at]
   (pricing/quote-cart shop-config shop-catalog cart {:coupon code :now at})))

(defn- totals [quoted]
  (select-keys quoted [:subtotal :discount :tax :shipping :total]))

;; Configuration

(deftest coupon-table-test
  (testing "the coupons of the configuration file"
    (is (= {"WELCOME10" {:discount {:discount/type :discount/percentage :percent 10}}
            "BOOKWORM" {:discount {:discount/type :discount/percentage :percent 25 :category :books}
                        :min-subtotal 5000}
            "SPRING5" {:discount {:discount/type :discount/fixed :amount 500}
                       :min-subtotal 2000
                       :expires-at #inst "2026-06-01T00:00:00Z"}}
           (:coupons (config/load-config))))))

;; Pricing

(deftest quote-with-coupon-test
  (testing "a coupon takes its discount off"
    (let [quoted (quote-with "WELCOME10")]
      (is (= {:subtotal (eur 7997)
              :discount (eur 800)
              :tax (eur 1080)
              :shipping (eur 495)
              :total (eur 8772)}
             (totals quoted)))
      (is (= "WELCOME10" (:coupon quoted)))
      (is (= [(eur 3599) (eur 3598)] (mapv :net-total (:lines quoted))))))
  (testing "any kind of discount can sit behind a code"
    (let [quoted (quote-with "BOOKWORM")]
      (is (= (eur 1000) (:discount quoted)))
      (is (= (eur 8542) (:total quoted)))
      (is (= "BOOKWORM" (:coupon quoted))))
    (is (= (eur 500) (:discount (quote-with "SPRING5"))))
    (is (= (eur 1343)
           (:discount (quote-with {:items {"TEA-100" 3 "CHOC-BAR" 1}} "TEA-BULK" now)))))
  (testing "the coupon comes on top of the other discounts"
    (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart
                                     {:discounts [{:discount/type :discount/fixed :amount 500}]
                                      :coupon "WELCOME10"
                                      :now now})]
      (is (= (eur 1300) (:discount quoted)))
      (is (= "WELCOME10" (:coupon quoted))))
    (testing "and the total discount is still capped at the subtotal"
      (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart
                                       {:discounts [{:discount/type :discount/percentage :percent 60}]
                                        :coupon "ENDS-SOON"
                                        :now now})]
        (is (= (eur 7997) (:discount quoted))))))
  (testing "region and coupon together"
    (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart
                                     {:region :de :coupon "WELCOME10" :now now})]
      (is (= (eur 9028) (:total quoted))))))

(deftest quote-without-coupon-test
  (testing "no coupon, no :coupon key"
    (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart {:now now})]
      (is (not (contains? quoted :coupon)))
      (is (= #{:lines :subtotal :discount :tax :shipping :total} (set (keys quoted))))
      (is (= (eur 9692) (:total quoted))))
    (is (not (contains? (pricing/quote-cart shop-config shop-catalog a-cart) :coupon)))
    (is (not (contains? (pricing/quote-cart shop-config shop-catalog a-cart
                                            {:discounts [{:discount/type :discount/fixed :amount 500}]})
                        :coupon)))))

(deftest unknown-coupon-test
  (let [data (failure (quote-with "NOPE"))]
    (is (= :coupon/unknown (:type data)))
    (is (= "NOPE" (:coupon data))))
  (testing "also for a cart that would satisfy any coupon"
    (is (= :coupon/unknown
           (:type (failure (quote-with {:items {"KEYBOARD" 2}} "FREE-STUFF" now)))))))

(deftest expired-coupon-test
  (testing "a coupon can be used until its :expires-at"
    (is (= (eur 500) (:discount (quote-with "SPRING5" (Instant/parse "2026-05-31T23:59:59.999Z")))))
    (is (= (eur 3999) (:discount (quote-with "ENDS-SOON")))))
  (testing "but not at that instant or later"
    (let [data (failure (quote-with "SPRING5" (Instant/parse "2026-06-01T00:00:00Z")))]
      (is (= :coupon/expired (:type data)))
      (is (= "SPRING5" (:coupon data))))
    (is (= :coupon/expired (:type (failure (quote-with "ENDS-NOW")))))
    (is (= :coupon/expired (:type (failure (quote-with "SPRING5" (Instant/parse "2027-01-01T12:00:00Z")))))))
  (testing "coupons without :expires-at never expire"
    (is (= (eur 800) (:discount (quote-with "WELCOME10" (Instant/parse "2099-01-01T00:00:00Z")))))))

(deftest minimum-subtotal-test
  (testing "the subtotal has to reach the minimum"
    (is (= (eur 1000) (:discount (quote-with "EXACT"))))
    (let [data (failure (quote-with "ABOVE"))]
      (is (= :coupon/not-applicable (:type data)))
      (is (= "ABOVE" (:coupon data)))
      (is (= 7998 (:min-subtotal data)))))
  (testing "coupons of the configuration file"
    (let [data (failure (quote-with {:items {"BOOK-CLJ" 1}} "BOOKWORM" now))]
      (is (= {:type :coupon/not-applicable :coupon "BOOKWORM" :min-subtotal 5000}
             (select-keys data [:type :coupon :min-subtotal]))))
    (is (= (eur 1000) (:discount (quote-with {:items {"BOOK-CLJ" 1 "TSHIRT-M" 1}} "BOOKWORM" now))))
    (is (= :coupon/not-applicable
           (:type (failure (quote-with {:items {"TSHIRT-M" 1}} "SPRING5" now))))))
  (testing "it is the subtotal before discounts that counts"
    (is (= (eur 4999)
           (:discount (pricing/quote-cart shop-config shop-catalog a-cart
                                          {:discounts [{:discount/type :discount/percentage :percent 50}]
                                           :coupon "EXACT"
                                           :now now}))))))

(deftest order-of-checks-test
  (testing "an expired coupon is reported as expired, whatever the subtotal"
    (is (= :coupon/expired (:type (failure (quote-with "GONE-AND-BIG"))))))
  (testing "an unknown code is unknown at any time"
    (is (= :coupon/unknown
           (:type (failure (quote-with "NOPE" (Instant/parse "2099-01-01T00:00:00Z"))))))))

;; Schema

(deftest coupon-schema-test
  (testing "an optional, non-empty string in all three request shapes"
    (is (nil? (schema/validate schema/OrderRequest request)))
    (is (nil? (schema/validate schema/OrderRequest (assoc request :coupon "WELCOME10"))))
    (is (nil? (schema/validate schema/OrderBody (assoc order-body :coupon "WELCOME10"))))
    (is (nil? (schema/validate schema/QuoteBody {:items (:items order-body) :coupon "WELCOME10"})))
    (is (= {:items (:items order-body) :coupon "WELCOME10"}
           (schema/coerce schema/QuoteBody {:items (:items order-body) :coupon "WELCOME10"}))))
  (testing "anything else is invalid"
    (doseq [bad [42 "" ["WELCOME10"]]]
      (is (contains? (schema/validate schema/OrderRequest (assoc request :coupon bad)) :coupon)
          (pr-str bad))
      (is (contains? (schema/validate schema/OrderBody (assoc order-body :coupon bad)) :coupon)
          (pr-str bad))
      (is (contains? (schema/validate schema/QuoteBody {:items (:items order-body) :coupon bad}) :coupon)
          (pr-str bad)))))

;; Orders

(deftest place-order-with-coupon-test
  (let [system (new-system)
        order (orders/place-order system (assoc request :coupon "WELCOME10"))]
    (testing "the order records the code"
      (is (= "WELCOME10" (:order/coupon order)))
      (is (= :pending (:order/status order))))
    (testing "the totals carry the discount and nothing but the five amounts"
      (is (= {:subtotal (eur 7997)
              :discount (eur 800)
              :tax (eur 1080)
              :shipping (eur 495)
              :total (eur 8772)}
             (:order/totals order)))
      (is (= [(eur 3599) (eur 3598)] (mapv :net-total (:order/lines order)))))
    (testing "the stored order is the returned one"
      (is (= order (orders/fetch system (:order/id order))))
      (is (= "WELCOME10" (:order/coupon (orders/fetch system (:order/id order))))))
    (testing "stock is reserved and the order is announced as usual"
      (is (= 38 (inventory/available (:store system) "TSHIRT-M")))
      (is (= [:order/placed] (mapv :event/type (events/events (:log system)))))
      (is (= (eur 8772) (:order/total (first (events/events (:log system))))))))
  (testing "coupon, region and discounts together"
    (let [order (orders/place-order (new-system)
                                    (assoc request
                                           :region :de
                                           :discounts [{:discount/type :discount/fixed :amount 500}]
                                           :coupon "SPRING5"))]
      (is (= "SPRING5" (:order/coupon order)))
      (is (= (eur 1000) (get-in order [:order/totals :discount]))))))

(deftest place-order-without-coupon-test
  (let [order (orders/place-order (new-system) request)]
    (is (not (contains? order :order/coupon)))
    (is (= {:subtotal (eur 7997)
            :discount (eur 0)
            :tax (eur 1200)
            :shipping (eur 495)
            :total (eur 9692)}
           (:order/totals order)))))

(deftest place-order-coupon-failures-test
  (let [system (new-system)
        stock-before (inventory/snapshot (:store system))]
    (testing "unknown, expired and not applicable"
      (is (= {:type :coupon/unknown :coupon "NOPE"}
             (select-keys (failure (orders/place-order system (assoc request :coupon "NOPE")))
                          [:type :coupon])))
      (is (= {:type :coupon/expired :coupon "ENDS-NOW"}
             (select-keys (failure (orders/place-order system (assoc request :coupon "ENDS-NOW")))
                          [:type :coupon])))
      (is (= {:type :coupon/not-applicable :coupon "ABOVE" :min-subtotal 7998}
             (select-keys (failure (orders/place-order system (assoc request :coupon "ABOVE")))
                          [:type :coupon :min-subtotal]))))
    (testing "a coupon that is not a non-empty string is a schema error"
      (is (= :schema/invalid (:type (failure (orders/place-order system (assoc request :coupon 42))))))
      (is (= :schema/invalid (:type (failure (orders/place-order system (assoc request :coupon "")))))))
    (testing "a failed order leaves no trace"
      (is (= stock-before (inventory/snapshot (:store system))))
      (is (= [] (orders/all-orders system)))
      (is (= [] (events/events (:log system)))))))

(deftest place-order-uses-the-system-clock-test
  (testing "just before the coupon expires"
    (let [order (orders/place-order (new-system (Instant/parse "2026-05-31T23:59:59Z"))
                                    (assoc request :coupon "SPRING5"))]
      (is (= "SPRING5" (:order/coupon order)))
      (is (= (eur 500) (get-in order [:order/totals :discount])))))
  (testing "from the moment it expires"
    (is (= :coupon/expired
           (:type (failure (orders/place-order (new-system (Instant/parse "2026-06-01T00:00:00Z"))
                                               (assoc request :coupon "SPRING5"))))))
    (is (= :coupon/expired
           (:type (failure (orders/place-order (new-system (Instant/parse "2026-12-24T18:00:00Z"))
                                               (assoc request :coupon "SPRING5"))))))))

;; HTTP

(defn- call [app request]
  (update (app request) :body http/read-json))

(defn- GET [app uri]
  (call app {:request-method :get :uri uri :query-params {}}))

(defn- POST [app uri body]
  (call app {:request-method :post :uri uri :body (http/write-json body)}))

(def status-and-type
  (juxt :status (comp :type :body)))

(deftest http-quote-with-coupon-test
  (let [system (new-system)
        app (http/app system)]
    (testing "the coupon is applied and named in the quote"
      (let [{:keys [status body]} (POST app "/cart/quote" {:items (:items order-body)
                                                           :coupon "WELCOME10"})]
        (is (= 200 status))
        (is (= {:subtotal {:amount 7997 :currency "EUR"}
                :discount {:amount 800 :currency "EUR"}
                :tax {:amount 1080 :currency "EUR"}
                :shipping {:amount 495 :currency "EUR"}
                :total {:amount 8772 :currency "EUR"}
                :coupon "WELCOME10"}
               (dissoc body :lines)))))
    (testing "together with region and discounts"
      (let [{:keys [status body]}
            (POST app "/cart/quote" {:items (:items order-body)
                                     :region "de"
                                     :discounts [{:discount/type "discount/fixed" :amount 500}]
                                     :coupon "SPRING5"})]
        (is (= 200 status))
        (is (= 1000 (get-in body [:discount :amount])))
        (is (= "SPRING5" (:coupon body)))))
    (testing "without a coupon the quote has no coupon"
      (let [{:keys [status body]} (POST app "/cart/quote" {:items (:items order-body)})]
        (is (= 200 status))
        (is (not (contains? body :coupon)))))
    (testing "coupons that cannot be used"
      (let [response (POST app "/cart/quote" {:items (:items order-body) :coupon "NOPE"})]
        (is (= [422 "coupon/unknown"] (status-and-type response)))
        (is (= "NOPE" (get-in response [:body :details :coupon])))
        (is (string? (get-in response [:body :error]))))
      (let [response (POST app "/cart/quote" {:items (:items order-body) :coupon "ENDS-NOW"})]
        (is (= [410 "coupon/expired"] (status-and-type response)))
        (is (= "ENDS-NOW" (get-in response [:body :details :coupon]))))
      (let [response (POST app "/cart/quote" {:items [{:sku "BOOK-CLJ" :qty 1}] :coupon "BOOKWORM"})]
        (is (= [422 "coupon/not-applicable"] (status-and-type response)))
        (is (= {:coupon "BOOKWORM" :min-subtotal 5000}
               (select-keys (get-in response [:body :details]) [:coupon :min-subtotal])))))
    (testing "a coupon that is not a non-empty string"
      (doseq [bad [42 ""]]
        (let [response (POST app "/cart/quote" {:items (:items order-body) :coupon bad})]
          (is (= [422 "schema/invalid"] (status-and-type response)) (pr-str bad))
          (is (contains? (get-in response [:body :details :errors]) :coupon) (pr-str bad)))))))

(deftest http-quote-uses-the-system-clock-test
  (let [body {:items (:items order-body) :coupon "SPRING5"}]
    (is (= 200 (:status (POST (http/app (new-system (Instant/parse "2026-05-31T23:59:59Z")))
                              "/cart/quote" body))))
    (is (= [410 "coupon/expired"]
           (status-and-type (POST (http/app (new-system (Instant/parse "2026-06-01T00:00:00Z")))
                                  "/cart/quote" body))))))

(deftest http-order-with-coupon-test
  (let [system (new-system)
        app (http/app system)
        placed (POST app "/orders" (assoc order-body :coupon "WELCOME10"))]
    (testing "placing an order with a coupon"
      (is (= 201 (:status placed)))
      (is (= "WELCOME10" (get-in placed [:body :order/coupon])))
      (is (= {:subtotal {:amount 7997 :currency "EUR"}
              :discount {:amount 800 :currency "EUR"}
              :tax {:amount 1080 :currency "EUR"}
              :shipping {:amount 495 :currency "EUR"}
              :total {:amount 8772 :currency "EUR"}}
             (get-in placed [:body :order/totals]))))
    (testing "fetching it shows the coupon too"
      (let [fetched (GET app (get-in placed [:headers "location"]))]
        (is (= 200 (:status fetched)))
        (is (= (:body placed) (:body fetched)))
        (is (= "WELCOME10" (get-in fetched [:body :order/coupon])))))
    (testing "an order without a coupon has none"
      (let [plain (POST app "/orders" order-body)]
        (is (= 201 (:status plain)))
        (is (not (contains? (:body plain) :order/coupon)))
        (is (= 9692 (get-in plain [:body :order/totals :total :amount])))))))

(deftest http-order-coupon-failures-test
  (let [system (new-system)
        app (http/app system)]
    (let [response (POST app "/orders" (assoc order-body :coupon "NOPE"))]
      (is (= [422 "coupon/unknown"] (status-and-type response)))
      (is (= "NOPE" (get-in response [:body :details :coupon]))))
    (let [response (POST app "/orders" (assoc order-body :coupon "ENDS-NOW"))]
      (is (= [410 "coupon/expired"] (status-and-type response)))
      (is (= "ENDS-NOW" (get-in response [:body :details :coupon]))))
    (let [response (POST app "/orders" (assoc order-body :coupon "ABOVE"))]
      (is (= [422 "coupon/not-applicable"] (status-and-type response)))
      (is (= {:coupon "ABOVE" :min-subtotal 7998}
             (select-keys (get-in response [:body :details]) [:coupon :min-subtotal]))))
    (doseq [bad [42 ""]]
      (let [response (POST app "/orders" (assoc order-body :coupon bad))]
        (is (= [422 "schema/invalid"] (status-and-type response)) (pr-str bad))
        (is (contains? (get-in response [:body :details :errors]) :coupon) (pr-str bad))))
    (testing "nothing was ordered or reserved"
      (is (= [] (orders/all-orders system)))
      (is (= 40 (inventory/available (:store system) "TSHIRT-M")))
      (is (= 8 (inventory/available (:store system) "BOOK-CLJ"))))))
