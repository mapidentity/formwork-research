(ns shop.cart-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.cart :as cart]
            [shop.catalog :as catalog]
            [shop.test-support :refer [eur thrown-type]]))

(def shop-catalog (catalog/load-catalog))

(deftest add-item-test
  (is (= {:items {"TEA-100" 1}} (cart/add-item cart/empty-cart "TEA-100")))
  (testing "adding a SKU again adds to its quantity"
    (is (= {:items {"TEA-100" 5 "KETTLE" 1}}
           (-> cart/empty-cart
               (cart/add-item "TEA-100" 2)
               (cart/add-item "KETTLE")
               (cart/add-item "TEA-100" 3)))))
  (testing "quantities must be positive integers"
    (is (= :cart/invalid-quantity (thrown-type (cart/add-item cart/empty-cart "TEA-100" 0))))
    (is (= :cart/invalid-quantity (thrown-type (cart/add-item cart/empty-cart "TEA-100" 1.5))))))

(deftest change-items-test
  (let [cart {:items {"TEA-100" 2 "KETTLE" 1}}]
    (is (= {:items {"KETTLE" 1}} (cart/remove-item cart "TEA-100")))
    (is (= cart (cart/remove-item cart "NOPE")))
    (is (= {:items {"TEA-100" 7 "KETTLE" 1}} (cart/set-quantity cart "TEA-100" 7)))
    (testing "a quantity of zero removes the item"
      (is (= {:items {"KETTLE" 1}} (cart/set-quantity cart "TEA-100" 0))))))

(deftest merge-carts-test
  (is (= {:items {"TEA-100" 3 "KETTLE" 1 "MUG-STONE" 4}}
         (cart/merge-carts {:items {"TEA-100" 1 "KETTLE" 1}}
                           {:items {"TEA-100" 2}}
                           {:items {"MUG-STONE" 4}})))
  (is (= cart/empty-cart (cart/merge-carts))))

(deftest counting-test
  (is (= 0 (cart/item-count cart/empty-cart)))
  (is (= 5 (cart/item-count {:items {"TEA-100" 2 "KETTLE" 3}})))
  (is (cart/empty-cart? cart/empty-cart))
  (is (not (cart/empty-cart? {:items {"TEA-100" 1}}))))

(deftest lines-test
  (let [lines (cart/lines shop-catalog {:items {"TSHIRT-M" 2 "BOOK-CLJ" 1}})]
    (testing "one line per SKU, sorted by SKU"
      (is (= ["BOOK-CLJ" "TSHIRT-M"] (mapv :sku lines))))
    (testing "a line carries the product and its totals"
      (is (= {:sku "TSHIRT-M"
              :qty 2
              :product (catalog/product shop-catalog "TSHIRT-M")
              :unit-price (eur 1999)
              :line-total (eur 3998)}
             (second lines)))))
  (is (= [] (cart/lines shop-catalog cart/empty-cart)))
  (is (= :cart/unknown-sku
         (thrown-type (cart/lines shop-catalog {:items {"TEA-100" 1 "NOPE" 1}})))))
