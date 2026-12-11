(ns shop.multi-buy-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.cart :as cart]
            [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.http :as http]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.pricing :as pricing]
            [shop.schema :as schema]
            [shop.test-support :as support :refer [eur thrown-type]]))

(def shop-config (config/load-config))
(def shop-catalog (catalog/load-catalog))

(defn- multi-buy
  ([category group-size]
   {:discount/type :discount/multi-buy :category category :group-size group-size})
  ([category group-size percent]
   (assoc (multi-buy category group-size) :percent percent)))

(defn- value
  "What `discount` takes off a cart with `items`."
  [items discount]
  (pricing/apply-discount discount :EUR (cart/lines shop-catalog {:items items})))

(def five-books
  "Units at 45.00, 45.00, 39.99, 24.50 and 24.50."
  {"BOOK-SICP" 2 "BOOK-CLJ" 1 "BOOK-GEB" 2})

(def four-books
  "Units at 45.00, 39.99, 24.50 and 24.50."
  {"BOOK-SICP" 1 "BOOK-CLJ" 1 "BOOK-GEB" 2})

(def mixed
  {"BOOK-SICP" 1 "BOOK-CLJ" 1 "CHOC-BAR" 4 "TSHIRT-M" 2})

(deftest cheapest-unit-of-every-complete-group
  (testing "the example: groups (45.00 45.00) (39.99 24.50), one 24.50 left over"
    (is (= (eur 6950) (value five-books (multi-buy :books 2)))))
  (testing "groups are cut from the most expensive unit down"
    (is (= (eur 6449) (value four-books (multi-buy :books 2))))
    (is (= (eur 3999) (value five-books (multi-buy :books 3))))
    (is (= (eur 2450) (value four-books (multi-buy :books 3))))
    (is (= (eur 2450) (value five-books (multi-buy :books 4))))
    (is (= (eur 2450) (value five-books (multi-buy :books 5))))
    (is (= (eur 1593) (value {"CHOC-BAR" 3 "TEA-100" 2 "COFFEE-1KG" 1} (multi-buy :food 2))))
    (is (= (eur 1244) (value {"CHOC-BAR" 3 "TEA-100" 2 "COFFEE-1KG" 1} (multi-buy :food 3)))))
  (testing "units of different lines form a group together"
    (is (= (eur 3999) (value {"BOOK-SICP" 1 "BOOK-CLJ" 1} (multi-buy :books 2))))
    (is (= (eur 1999) (value {"TSHIRT-L" 1 "TSHIRT-M" 1} (multi-buy :apparel 2))))
    (is (= (eur 1295) (value {"HOODIE-M" 1 "TSHIRT-L" 1 "SOCKS-3PK" 1} (multi-buy :apparel 3)))))
  (testing "every unit of a line counts"
    (is (= (eur 698) (value {"CHOC-BAR" 4} (multi-buy :food 2))))
    (is (= (eur 698) (value {"CHOC-BAR" 5} (multi-buy :food 2))))
    (is (= (eur 698) (value {"CHOC-BAR" 7} (multi-buy :food 3))))
    (is (= (eur 1047) (value {"CHOC-BAR" 9} (multi-buy :food 3))))
    (is (= (eur 1999) (value {"TSHIRT-M" 3} (multi-buy :apparel 2))))))

(deftest only-the-category-takes-part
  (is (= (eur 3999) (value mixed (multi-buy :books 2))))
  (is (= (eur 698) (value mixed (multi-buy :food 2))))
  (is (= (eur 349) (value mixed (multi-buy :food 3))))
  (is (= (eur 1999) (value mixed (multi-buy :apparel 2))))
  (testing "cheaper units of other categories do not join a group"
    (is (= (eur 0) (value {"BOOK-SICP" 1 "CHOC-BAR" 5} (multi-buy :books 2))))
    (is (= (eur 4500) (value {"BOOK-SICP" 2 "CHOC-BAR" 5} (multi-buy :books 2))))))

(deftest no-complete-group-no-discount
  (is (= (eur 0) (value five-books (multi-buy :books 6))))
  (is (= (eur 0) (value {"CHOC-BAR" 1} (multi-buy :food 2))))
  (is (= (eur 0) (value {"BOOK-CLJ" 2} (multi-buy :books 3))))
  (is (= (eur 0) (value mixed (multi-buy :home 2))))
  (is (= (eur 0) (value mixed (multi-buy :toys 2))))
  (is (= (eur 0) (pricing/apply-discount (multi-buy :books 2) :EUR []))))

(deftest percent-of-the-reduced-units
  (testing "100 is the default"
    (is (= (eur 6950) (value five-books (multi-buy :books 2 100))))
    (is (= (value five-books (multi-buy :books 3)) (value five-books (multi-buy :books 3 100)))))
  (is (= (eur 3475) (value five-books (multi-buy :books 2 50))))
  (is (= (eur 224) (value {"TEA-100" 2} (multi-buy :food 2 25))))
  (is (= (eur 70) (value five-books (multi-buy :books 2 1))))
  (testing "half a cent is rounded up"
    (is (= (eur 175) (value {"CHOC-BAR" 2} (multi-buy :food 2 50))))
    (is (= (eur 2294) (value five-books (multi-buy :books 2 33))))
    (is (= (eur 1000) (value {"TSHIRT-M" 2} (multi-buy :apparel 2 50)))))
  (testing "rounded once, on the sum of the reduced units"
    (is (= (eur 349) (value {"CHOC-BAR" 4} (multi-buy :food 2 50))))
    (is (= (eur 797) (value {"CHOC-BAR" 3 "TEA-100" 2 "COFFEE-1KG" 1} (multi-buy :food 2 50)))))
  (testing "nothing to reduce"
    (is (= (eur 0) (value {"CHOC-BAR" 1} (multi-buy :food 2 50))))))

(defn- quote-for
  [items options]
  (pricing/quote-cart shop-config shop-catalog {:items items} options))

(deftest quote-cart-test
  (testing "three books for the price of two"
    (let [quoted (quote-for five-books {:discounts [(multi-buy :books 3)]})]
      (is (= ["BOOK-CLJ" "BOOK-GEB" "BOOK-SICP"] (mapv :sku (:lines quoted))))
      (is (= [(eur 3106) (eur 3805) (eur 6989)] (mapv :net-total (:lines quoted))))
      (is (= {:subtotal (eur 17899)
              :discount (eur 3999)
              :tax (eur 1251)
              :shipping (eur 695)
              :total (eur 15846)}
             (dissoc quoted :lines)))))
  (testing "in another region"
    (let [quoted (quote-for five-books {:discounts [(multi-buy :books 3)] :region :de})]
      (is (= {:subtotal (eur 17899)
              :discount (eur 3999)
              :tax (eur 972)
              :shipping (eur 1495)
              :total (eur 16367)}
             (dissoc quoted :lines)))))
  (testing "the second T-shirt at half price; the discount is spread over all lines"
    (let [quoted (quote-for {"TSHIRT-M" 2 "BOOK-CLJ" 1} {:discounts [(multi-buy :apparel 2 50)]})]
      (is (= [(eur 3499) (eur 3498)] (mapv :net-total (:lines quoted))))
      (is (= {:subtotal (eur 7997)
              :discount (eur 1000)
              :tax (eur 1050)
              :shipping (eur 495)
              :total (eur 8542)}
             (dissoc quoted :lines)))))
  (testing "nothing eligible in the cart"
    (is (= {:subtotal (eur 7997)
            :discount (eur 0)
            :tax (eur 1200)
            :shipping (eur 495)
            :total (eur 9692)}
           (dissoc (quote-for {"TSHIRT-M" 2 "BOOK-CLJ" 1} {:discounts [(multi-buy :books 2)]}) :lines)))))

(deftest combined-with-other-discounts
  (testing "the values add up"
    (is (= (eur 4087)
           (pricing/discount-total [(multi-buy :books 2 50)
                                    (multi-buy :food 2)
                                    {:discount/type :discount/percentage :percent 10}]
                                   :EUR
                                   (cart/lines shop-catalog {:items mixed}))))
    (let [quoted (quote-for mixed {:discounts [(multi-buy :books 2 50)
                                               (multi-buy :food 2)
                                               {:discount/type :discount/percentage :percent 10}]})]
      (is (= [(eur 2823) (eur 3176) (eur 985) (eur 2822)] (mapv :net-total (:lines quoted))))
      (is (= {:subtotal (eur 13893)
              :discount (eur 4087)
              :tax (eur 1222)
              :shipping (eur 695)
              :total (eur 11723)}
             (dissoc quoted :lines)))))
  (testing "together they are still capped at the subtotal"
    (let [quoted (quote-for {"BOOK-GEB" 2} {:discounts [(multi-buy :books 2)
                                                        {:discount/type :discount/fixed :amount 5000}]})]
      (is (= (eur 4900) (:discount quoted)))
      (is (= (eur 695) (:total quoted))))))

(deftest schema-test
  (testing "valid shapes"
    (is (nil? (schema/validate schema/Discount (multi-buy :books 3))))
    (is (nil? (schema/validate schema/Discount (multi-buy :books 2))))
    (is (nil? (schema/validate schema/Discount (multi-buy :apparel 2 50))))
    (is (nil? (schema/validate schema/Discount (multi-buy :food 12 1))))
    (is (nil? (schema/validate schema/Discount (multi-buy :food 2 100)))))
  (testing "required keys"
    (is (some? (schema/validate schema/Discount (dissoc (multi-buy :books 3) :category))))
    (is (some? (schema/validate schema/Discount (dissoc (multi-buy :books 3) :group-size))))
    (is (some? (schema/validate schema/Discount {:discount/type :discount/multi-buy}))))
  (testing "a group has at least two units"
    (is (some? (schema/validate schema/Discount (multi-buy :books 1))))
    (is (some? (schema/validate schema/Discount (multi-buy :books 0))))
    (is (some? (schema/validate schema/Discount (multi-buy :books -3)))))
  (testing "types"
    (is (some? (schema/validate schema/Discount (multi-buy :books 2.5))))
    (is (some? (schema/validate schema/Discount (multi-buy :books "3"))))
    (is (some? (schema/validate schema/Discount (multi-buy "books" 3))))
    (is (some? (schema/validate schema/Discount (multi-buy :books 3 12.5)))))
  (testing "percent from 1 to 100"
    (is (some? (schema/validate schema/Discount (multi-buy :books 3 0))))
    (is (some? (schema/validate schema/Discount (multi-buy :books 3 101)))))
  (testing "as part of the requests"
    (is (nil? (schema/validate schema/OrderRequest
                               {:cart {:items {"BOOK-CLJ" 3}}
                                :customer {:name "Ada Lovelace" :email "ada@example.com"}
                                :discounts [(multi-buy :books 3) (multi-buy :food 2 50)]})))
    (is (= {:items [{:sku "BOOK-CLJ" :qty 3}]
            :discounts [{:discount/type :discount/multi-buy :category :books :group-size 3 :percent 50}
                        {:discount/type :discount/multi-buy :category :food :group-size 2}]}
           (schema/coerce schema/QuoteBody
                          {:items [{:sku "BOOK-CLJ" :qty 3}]
                           :discounts [{:discount/type "discount/multi-buy"
                                        :category "books"
                                        :group-size 3
                                        :percent 50}
                                       {:discount/type "discount/multi-buy"
                                        :category "food"
                                        :group-size 2}]})))
    (is (= :schema/invalid
           (thrown-type (schema/coerce schema/QuoteBody
                                       {:items [{:sku "BOOK-CLJ" :qty 3}]
                                        :discounts [{:discount/type "discount/multi-buy"
                                                     :category "books"
                                                     :group-size 1}]}))))))

(def customer
  {:name "Ada Lovelace" :email "ada@example.com"})

(deftest place-order-test
  (let [system (support/test-system)
        order (orders/place-order system {:cart {:items five-books}
                                          :customer customer
                                          :discounts [(multi-buy :books 3)]})]
    (is (= {:subtotal (eur 17899)
            :discount (eur 3999)
            :tax (eur 1251)
            :shipping (eur 695)
            :total (eur 15846)}
           (:order/totals order)))
    (is (= [(eur 3106) (eur 3805) (eur 6989)] (mapv :net-total (:order/lines order))))
    (testing "every unit is taken out of stock, reduced or not"
      (is (= 7 (inventory/available (:store system) "BOOK-CLJ")))
      (is (= 5 (inventory/available (:store system) "BOOK-GEB")))
      (is (= 3 (inventory/available (:store system) "BOOK-SICP")))))
  (testing "a malformed multi-buy discount is an invalid request"
    (let [system (support/test-system)]
      (doseq [discount [(multi-buy :books 1)
                        (dissoc (multi-buy :books 3) :category)
                        (multi-buy :books 3 0)
                        (multi-buy :books 3 101)]]
        (is (= :schema/invalid
               (thrown-type (orders/place-order system {:cart {:items five-books}
                                                        :customer customer
                                                        :discounts [discount]})))
            (pr-str discount)))
      (is (= [] (orders/all-orders system))))))

(defn- POST
  [app uri body]
  (update (app {:request-method :post :uri uri :body (http/write-json body)})
          :body http/read-json))

(def json-items
  [{:sku "BOOK-SICP" :qty 2} {:sku "BOOK-CLJ" :qty 1} {:sku "BOOK-GEB" :qty 2}])

(deftest http-test
  (let [system (support/test-system)
        app (http/app system)]
    (testing "quoting"
      (let [{:keys [status body]}
            (POST app "/cart/quote" {:items json-items
                                     :discounts [{:discount/type "discount/multi-buy"
                                                  :category "books"
                                                  :group-size 3}]})]
        (is (= 200 status))
        (is (= {:subtotal {:amount 17899 :currency "EUR"}
                :discount {:amount 3999 :currency "EUR"}
                :tax {:amount 1251 :currency "EUR"}
                :shipping {:amount 695 :currency "EUR"}
                :total {:amount 15846 :currency "EUR"}}
               (dissoc body :lines)))))
    (testing "with a percentage, next to another discount"
      (let [{:keys [status body]}
            (POST app "/cart/quote" {:items [{:sku "TSHIRT-M" :qty 2} {:sku "BOOK-CLJ" :qty 1}]
                                     :region "de"
                                     :discounts [{:discount/type "discount/multi-buy"
                                                  :category "apparel"
                                                  :group-size 2
                                                  :percent 50}
                                                 {:discount/type "discount/fixed" :amount 500}]})]
        (is (= 200 status))
        (is (= 1500 (get-in body [:discount :amount])))))
    (testing "ordering"
      (let [{:keys [status body]}
            (POST app "/orders" {:items json-items
                                 :customer customer
                                 :discounts [{:discount/type "discount/multi-buy"
                                              :category "books"
                                              :group-size 2
                                              :percent 50}]})]
        (is (= 201 status))
        (is (= {:amount 3475 :currency "EUR"} (get-in body [:order/totals :discount])))
        (is (= 5 (inventory/available (:store system) "BOOK-GEB")))))
    (testing "malformed multi-buy discounts are unprocessable"
      (doseq [discount [{:discount/type "discount/multi-buy" :category "books" :group-size 1}
                        {:discount/type "discount/multi-buy" :category "books"}
                        {:discount/type "discount/multi-buy" :group-size 3}
                        {:discount/type "discount/multi-buy" :category "books" :group-size 3 :percent 0}
                        {:discount/type "discount/multi-buy" :category "books" :group-size 3 :percent 101}
                        {:discount/type "discount/multi-buy" :category "books" :group-size "3"}]]
        (let [quote-response (POST app "/cart/quote" {:items json-items :discounts [discount]})
              order-response (POST app "/orders" {:items json-items :customer customer :discounts [discount]})]
          (is (= [422 "schema/invalid"] [(:status quote-response) (get-in quote-response [:body :type])])
              (pr-str discount))
          (is (= [422 "schema/invalid"] [(:status order-response) (get-in order-response [:body :type])])
              (pr-str discount))))
      (is (= 5 (inventory/available (:store system) "BOOK-GEB"))))))

(deftest existing-discount-types-are-untouched
  (let [lines (cart/lines shop-catalog {:items {"TSHIRT-M" 2 "BOOK-CLJ" 1}})]
    (is (= (eur 800) (pricing/apply-discount {:discount/type :discount/percentage :percent 10} :EUR lines)))
    (is (= (eur 500) (pricing/apply-discount {:discount/type :discount/fixed :amount 500} :EUR lines)))
    (is (= (eur 1000)
           (pricing/apply-discount {:discount/type :discount/bulk :sku "TSHIRT-M" :min-qty 2 :percent 25}
                                   :EUR lines)))
    (is (= :pricing/unknown-discount
           (thrown-type (pricing/apply-discount {:discount/type :discount/mystery} :EUR lines))))
    (is (= {:discount/type ["invalid dispatch value"]}
           (schema/validate schema/Discount {:discount/type :discount/mystery})))))
