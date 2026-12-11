(ns shop.pricing-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.cart :as cart]
            [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.pricing :as pricing]
            [shop.test-support :refer [eur thrown-type]]))

(def shop-config (config/load-config))
(def shop-catalog (catalog/load-catalog))

(def a-cart
  "Two T-shirts (standard tax) and one book (reduced tax): 39.98 + 39.99."
  {:items {"TSHIRT-M" 2 "BOOK-CLJ" 1}})

(def lines (cart/lines shop-catalog a-cart))

(deftest subtotal-test
  (is (= (eur 7997) (pricing/subtotal :EUR lines)))
  (is (= (eur 0) (pricing/subtotal :EUR []))))

(deftest apply-discount-test
  (testing "percentage, of everything or of one category"
    (is (= (eur 800)
           (pricing/apply-discount {:discount/type :discount/percentage :percent 10} :EUR lines)))
    (is (= (eur 400)
           (pricing/apply-discount {:discount/type :discount/percentage :percent 10 :category :books}
                                   :EUR lines))))
  (testing "fixed, but never more than the subtotal"
    (is (= (eur 500) (pricing/apply-discount {:discount/type :discount/fixed :amount 500} :EUR lines)))
    (is (= (eur 7997)
           (pricing/apply-discount {:discount/type :discount/fixed :amount 10000} :EUR lines))))
  (testing "bulk: from a minimum quantity of one SKU"
    (let [discount {:discount/type :discount/bulk :sku "TSHIRT-M" :min-qty 2 :percent 25}]
      (is (= (eur 1000) (pricing/apply-discount discount :EUR lines)))
      (is (= (eur 0) (pricing/apply-discount (assoc discount :min-qty 3) :EUR lines)))
      (is (= (eur 0) (pricing/apply-discount (assoc discount :sku "KETTLE") :EUR lines)))))
  (testing "unknown types"
    (is (= :pricing/unknown-discount
           (thrown-type (pricing/apply-discount {:discount/type :discount/mystery} :EUR lines))))))

(deftest discount-total-test
  (is (= (eur 0) (pricing/discount-total [] :EUR lines)))
  (is (= (eur 1300)
         (pricing/discount-total [{:discount/type :discount/percentage :percent 10}
                                  {:discount/type :discount/fixed :amount 500}]
                                 :EUR lines)))
  (testing "capped at the subtotal"
    (is (= (eur 7997)
           (pricing/discount-total [{:discount/type :discount/percentage :percent 60}
                                    {:discount/type :discount/percentage :percent 60}]
                                   :EUR lines)))))

(deftest tax-test
  (testing "each line is taxed at the rate of its tax class"
    (is (= (eur 1200) (pricing/tax shop-config :nl lines)))
    (is (= (eur 1040) (pricing/tax shop-config :de lines))))
  (is (= (eur 0) (pricing/tax shop-config :nl [])))
  (is (= :config/unknown-tax-rate (thrown-type (pricing/tax shop-config :mars lines)))))

(deftest quote-cart-test
  (testing "without discounts"
    (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart)]
      (is (= {:subtotal (eur 7997)
              :discount (eur 0)
              :tax (eur 1200)
              :shipping (eur 495)
              :total (eur 9692)}
             (dissoc quoted :lines)))
      (is (= ["BOOK-CLJ" "TSHIRT-M"] (mapv :sku (:lines quoted))))
      (is (= [(eur 3999) (eur 3998)] (mapv :net-total (:lines quoted))))))
  (testing "a discount is spread over the lines before tax"
    (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart
                                     {:discounts [{:discount/type :discount/percentage :percent 10}]})]
      (is (= [(eur 3599) (eur 3598)] (mapv :net-total (:lines quoted))))
      (is (= {:subtotal (eur 7997)
              :discount (eur 800)
              :tax (eur 1080)
              :shipping (eur 495)
              :total (eur 8772)}
             (dissoc quoted :lines)))))
  (testing "region decides tax rates and shipping zone"
    (let [quoted (pricing/quote-cart shop-config shop-catalog a-cart {:region :de})]
      (is (= (eur 1040) (:tax quoted)))
      (is (= (eur 895) (:shipping quoted)))
      (is (= (eur 9932) (:total quoted)))))
  (testing "large orders ship for free"
    (is (= (eur 0) (:shipping (pricing/quote-cart shop-config shop-catalog {:items {"KEYBOARD" 2}})))))
  (testing "an empty cart costs nothing"
    (is (= (eur 0) (:total (pricing/quote-cart shop-config shop-catalog cart/empty-cart)))))
  (is (= :cart/unknown-sku
         (thrown-type (pricing/quote-cart shop-config shop-catalog {:items {"NOPE" 1}})))))
