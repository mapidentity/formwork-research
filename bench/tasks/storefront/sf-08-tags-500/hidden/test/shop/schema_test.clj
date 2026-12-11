(ns shop.schema-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.schema :as schema]
            [shop.test-support :refer [thrown-type]]))

(def request
  {:cart {:items {"TEA-100" 2}}
   :customer {:name "Ada Lovelace" :email "ada@example.com"}})

(deftest product-test
  (testing "every product in the catalog is a valid Product"
    (doseq [product (catalog/products (catalog/load-catalog))]
      (is (nil? (schema/validate schema/Product product)) (:sku product)))))

(deftest money-test
  (is (nil? (schema/validate schema/Money {:amount 1999 :currency :EUR})))
  (is (= {:amount ["should be an integer"]}
         (schema/validate schema/Money {:amount 19.99 :currency :EUR})))
  (testing "no extra keys"
    (is (= {:unit ["disallowed key"]}
           (schema/validate schema/Money {:amount 1999 :currency :EUR :unit :cents})))))

(deftest discount-test
  (testing "each discount type has its own shape"
    (is (nil? (schema/validate schema/Discount {:discount/type :discount/percentage :percent 10 :category :books})))
    (is (nil? (schema/validate schema/Discount {:discount/type :discount/fixed :amount 500})))
    (is (nil? (schema/validate schema/Discount {:discount/type :discount/bulk :sku "CHOC-BAR" :min-qty 10 :percent 20}))))
  (testing "invalid discounts"
    (is (some? (schema/validate schema/Discount {:discount/type :discount/percentage :percent 101})))
    (is (some? (schema/validate schema/Discount {:discount/type :discount/fixed :percent 10})))
    (is (= {:discount/type ["invalid dispatch value"]}
           (schema/validate schema/Discount {:discount/type :discount/mystery})))))

(deftest order-request-test
  (is (nil? (schema/validate schema/OrderRequest request)))
  (is (nil? (schema/validate schema/OrderRequest
                             (assoc request
                                    :region :de
                                    :discounts [{:discount/type :discount/fixed :amount 500}]))))
  (testing "the customer needs a name and a plausible e-mail address"
    (is (some? (schema/validate schema/OrderRequest (assoc-in request [:customer :email] "ada.example.com"))))
    (is (= {:customer ["missing required key"]}
           (schema/validate schema/OrderRequest (dissoc request :customer)))))
  (testing "errors point at the offending position"
    (is (= {:cart {:items {"TEA-100" ["should be at least 1"]}}}
           (schema/validate schema/OrderRequest (assoc-in request [:cart :items "TEA-100"] 0))))))

(deftest assert-valid-test
  (is (= request (schema/assert-valid! schema/OrderRequest request)))
  (is (= :schema/invalid (thrown-type (schema/assert-valid! schema/OrderRequest {})))))

(deftest coerce-test
  (testing "strings become keywords where the schema wants keywords"
    (is (= {:items [{:sku "TEA-100" :qty 2}]
            :region :de
            :discounts [{:discount/type :discount/percentage :percent 10 :category :books}]}
           (schema/coerce schema/QuoteBody
                          {:items [{:sku "TEA-100" :qty 2}]
                           :region "de"
                           :discounts [{:discount/type "discount/percentage"
                                        :percent 10
                                        :category "books"}]})))
    (is (= {:type :pay :reference "PSP-1"}
           (schema/coerce schema/OrderEventBody {:type "pay" :reference "PSP-1"}))))
  (testing "what cannot be coerced is rejected"
    (is (= :schema/invalid (thrown-type (schema/coerce schema/OrderEventBody {:type "teleport"}))))
    (is (= :schema/invalid (thrown-type (schema/coerce schema/QuoteBody {:items [{:sku "TEA-100" :qty "2"}]}))))))
