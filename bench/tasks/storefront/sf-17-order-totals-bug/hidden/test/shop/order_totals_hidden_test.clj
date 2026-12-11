(ns shop.order-totals-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.http :as http]
            [shop.orders :as orders]
            [shop.pricing :as pricing]
            [shop.report :as report]
            [shop.test-support :as support :refer [eur]]))

(def shop-config (config/load-config))
(def shop-catalog (catalog/load-catalog))

(defn- percent-off [percent]
  {:discount/type :discount/percentage :percent percent})

(defn- fixed-off [amount]
  {:discount/type :discount/fixed :amount amount})

(defn- quoted
  "Prices `items` (sku -> qty); amounts in minor units."
  ([items discounts] (quoted items discounts :nl))
  ([items discounts region]
   (let [{:keys [lines] :as priced}
         (pricing/quote-cart shop-config shop-catalog {:items items} {:region region :discounts discounts})]
     (assoc (update-vals (dissoc priced :lines) :amount)
            :net-totals (mapv (comp :amount :net-total) lines)))))

;; The order from the bug report: 3 x TSHIRT-M and 3 x TSHIRT-L, 10% off

(def reported-items {"TSHIRT-M" 3 "TSHIRT-L" 3})

(deftest the-reported-quote
  (let [{:keys [net-totals] :as priced} (quoted reported-items [(percent-off 10)])]
    (is (= {:subtotal 11994 :discount 1199 :tax 2267 :shipping 495 :total 13557}
           (dissoc priced :net-totals)))
    (testing "the lines add up to subtotal minus discount"
      (is (= 10795 (reduce + net-totals)))
      (is (= [5397 5398] (sort net-totals)))))
  (testing "in another region"
    (is (= {:subtotal 11994 :discount 1199 :tax 2051 :shipping 895 :total 13741}
           (dissoc (quoted reported-items [(percent-off 10)] :de) :net-totals))))
  (testing "two of each came out right, and still do"
    (is (= {:subtotal 7996 :discount 800 :tax 1512 :shipping 495 :total 9203 :net-totals [3598 3598]}
           (quoted {"TSHIRT-M" 2 "TSHIRT-L" 2} [(percent-off 10)])))))

(deftest the-reported-order
  (let [system (support/test-system)
        order (orders/place-order system {:cart {:items reported-items}
                                          :customer {:name "Ada Lovelace" :email "ada@example.com"}
                                          :discounts [(percent-off 10)]})]
    (is (= {:subtotal (eur 11994)
            :discount (eur 1199)
            :tax (eur 2267)
            :shipping (eur 495)
            :total (eur 13557)}
           (:order/totals order)))
    (is (= 10795 (reduce + (map (comp :amount :net-total) (:order/lines order)))))
    (orders/apply-event! system (:order/id order) {:event/type :pay})
    (testing "the sales report agrees with the order"
      (let [sold (orders/all-orders system)]
        (is (= {:apparel 10795} (report/sales-by-category sold)))
        (is (= 10795 (reduce + (map :revenue (report/top-products sold 5)))))
        (is (= [13557] (vals (report/daily-revenue sold "Europe/Amsterdam"))))))))

(deftest the-reported-order-over-http
  (let [app (http/app (support/test-system))
        call (fn [request] (update (app request) :body http/read-json))
        placed (call {:request-method :post
                      :uri "/orders"
                      :body (http/write-json
                             {:items [{:sku "TSHIRT-M" :qty 3} {:sku "TSHIRT-L" :qty 3}]
                              :customer {:name "Ada Lovelace" :email "ada@example.com"}
                              :discounts [{:discount/type "discount/percentage" :percent 10}]})})]
    (is (= 201 (:status placed)))
    (is (= {:subtotal {:amount 11994 :currency "EUR"}
            :discount {:amount 1199 :currency "EUR"}
            :tax {:amount 2267 :currency "EUR"}
            :shipping {:amount 495 :currency "EUR"}
            :total {:amount 13557 :currency "EUR"}}
           (get-in placed [:body :order/totals])))
    (call {:request-method :post
           :uri "/orders/ORD-000001/events"
           :body (http/write-json {:type "pay"})})
    (let [{:keys [status body]} (call {:request-method :get :uri "/reports/sales" :query-params {}})]
      (is (= 200 status))
      (is (= {:apparel 10795} (:sales-by-category body)))
      (is (= [5397 5398] (sort (map :revenue (:top-products body)))))
      (is (= [13557] (vals (:daily-revenue body)))))))

;; Other orders with the same problem

(deftest equal-lines-and-an-odd-discount
  (testing "a fixed discount of 5.55 on two lines of 19.99"
    (let [{:keys [net-totals] :as priced} (quoted {"TSHIRT-M" 1 "TSHIRT-L" 1} [(fixed-off 555)])]
      (is (= {:subtotal 3998 :discount 555 :tax 723 :shipping 495 :total 4661}
             (dissoc priced :net-totals)))
      (is (= [1721 1722] (sort net-totals)))))
  (testing "15% off two lines of 39.98"
    (let [{:keys [net-totals] :as priced} (quoted {"TSHIRT-M" 2 "TSHIRT-L" 2} [(percent-off 15)])]
      (is (= {:subtotal 7996 :discount 1199 :tax 1428 :shipping 495 :total 8720}
             (dissoc priced :net-totals)))
      (is (= [3398 3399] (sort net-totals)))))
  (testing "30% off two lines of 19.99"
    (is (= [1399 1400] (sort (:net-totals (quoted {"TSHIRT-M" 1 "TSHIRT-L" 1} [(percent-off 30)])))))))

(deftest undiscounted-and-single-line-orders-are-as-before
  (is (= {:subtotal 7997 :discount 0 :tax 1200 :shipping 495 :total 9692 :net-totals [3999 3998]}
         (quoted {"TSHIRT-M" 2 "BOOK-CLJ" 1} [])))
  (is (= {:subtotal 7997 :discount 800 :tax 1080 :shipping 495 :total 8772 :net-totals [3599 3598]}
         (quoted {"TSHIRT-M" 2 "BOOK-CLJ" 1} [(percent-off 10)])))
  (is (= {:subtotal 5997 :discount 600 :tax 1133 :shipping 495 :total 7025 :net-totals [5397]}
         (quoted {"TSHIRT-M" 3} [(percent-off 10)])))
  (testing "a discount as large as the order"
    (is (= {:subtotal 3998 :discount 3998 :tax 0 :shipping 495 :total 495 :net-totals [0 0]}
           (quoted {"TSHIRT-M" 1 "TSHIRT-L" 1} [(fixed-off 10000)]))))
  (is (= {:subtotal 0 :discount 0 :tax 0 :shipping 0 :total 0 :net-totals []}
         (quoted {} [(percent-off 10)]))))

;; Every order: the lines' net totals add up, and every line carries its share

(def skus
  (mapv :sku (catalog/products shop-catalog)))

(def carts
  "Carts of two and of three different products in varying quantities."
  (concat
   (for [i (range (count skus))
         j (range (inc i) (count skus))
         [qty-i qty-j] [[1 1] [1 2] [2 1] [3 3] [2 3]]]
     {(skus i) qty-i (skus j) qty-j})
   (for [i (range (count skus))
         j (range (inc i) (count skus))
         k (range (inc j) (count skus))
         [qty-i qty-j qty-k] [[1 1 1] [2 1 3]]]
     {(skus i) qty-i (skus j) qty-j (skus k) qty-k})))

(def discount-sets
  [[(percent-off 5)]
   [(percent-off 10)]
   [(percent-off 15)]
   [(percent-off 25)]
   [(percent-off 33)]
   [(fixed-off 500)]
   [(fixed-off 555)]
   [(percent-off 10) (fixed-off 250)]
   [{:discount/type :discount/percentage :percent 20 :category :books}]])

(defn- problems
  "What is wrong with the way `discounts` are spread over the lines of `items`:
  nil when nothing is."
  [items discounts]
  (let [{:keys [lines subtotal discount]}
        (pricing/quote-cart shop-config shop-catalog {:items items} {:discounts discounts})
        goods (:amount subtotal)
        off (:amount discount)
        shares (map (fn [{:keys [line-total net-total]}]
                      {:line (:amount line-total)
                       :share (- (:amount line-total) (:amount net-total))})
                    lines)]
    (cond
      (not= off (reduce + (map :share shares)))
      {:items items :discounts discounts :problem :net-totals-do-not-add-up
       :expected (- goods off) :actual (reduce + (map (comp :amount :net-total) lines))}

      (not-every? (fn [{:keys [line share]}] (<= 0 share line)) shares)
      {:items items :discounts discounts :problem :share-out-of-range}

      (not-every? (fn [{:keys [line share]}] (<= (abs (- share (/ (* off line) goods))) 1)) shares)
      {:items items :discounts discounts :problem :share-not-proportional})))

(deftest net-totals-add-up-for-every-order
  (is (= 1720 (count carts)))
  (doseq [discounts discount-sets]
    (testing (pr-str discounts)
      (is (= [] (take 3 (keep #(problems % discounts) carts)))))))
