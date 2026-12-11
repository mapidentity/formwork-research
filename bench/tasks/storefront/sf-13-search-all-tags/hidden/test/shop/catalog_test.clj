(ns shop.catalog-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.test-support :refer [eur]]))

(def shop-catalog (catalog/load-catalog))

(defn- skus [products]
  (mapv :sku products))

(deftest load-catalog-test
  (is (= 16 (count (catalog/products shop-catalog))))
  (is (= "TSHIRT-M" (:sku (first (catalog/products shop-catalog))))))

(deftest product-test
  (let [book (catalog/product shop-catalog "BOOK-CLJ")]
    (is (= "The Joy of Clojure" (:name book)))
    (is (= (eur 3999) (:price book)))
    (is (= :reduced (:tax-class book))))
  (is (nil? (catalog/product shop-catalog "NOPE")))
  (testing "a catalog can be built from any collection of products"
    (let [small (catalog/catalog [{:sku "A" :name "Apple"} {:sku "B" :name "Banana"}])]
      (is (= ["A" "B"] (skus (catalog/products small))))
      (is (= "Banana" (:name (catalog/product small "B")))))))

(deftest categories-test
  (is (= [:apparel :books :electronics :food :gift-cards :home]
         (catalog/categories shop-catalog)))
  (is (= ["BOOK-CLJ" "BOOK-SICP" "BOOK-GEB"] (skus (catalog/in-category shop-catalog :books))))
  (is (= [] (catalog/in-category shop-catalog :toys))))

(deftest search-test
  (testing "without criteria everything is returned, sorted by name"
    (let [result (catalog/search shop-catalog {})]
      (is (= 16 (count result)))
      (is (= (sort (map :name result)) (map :name result)))))
  (testing "text matches name or SKU, ignoring case"
    (is (= ["TSHIRT-L" "TSHIRT-M"] (skus (catalog/search shop-catalog {:text "t-shirt"}))))
    (is (= ["BOOK-GEB" "BOOK-SICP" "BOOK-CLJ"] (skus (catalog/search shop-catalog {:text "book-"})))))
  (testing "category"
    (is (= ["CHOC-BAR" "COFFEE-1KG" "TEA-100"] (skus (catalog/search shop-catalog {:category :food})))))
  (testing "tags: any of the given tags is enough"
    (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"]
           (skus (catalog/search shop-catalog {:tags #{:winter :ceramic}})))))
  (testing "max-price is inclusive"
    (is (= ["CHOC-BAR" "TEA-100"] (skus (catalog/search shop-catalog {:max-price 895})))))
  (testing "criteria are combined"
    (is (= ["TSHIRT-L" "TSHIRT-M"]
           (skus (catalog/search shop-catalog {:category :apparel :tags #{:organic} :max-price 2000}))))))
