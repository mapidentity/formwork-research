(ns shop.search-tags-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.catalog :as catalog]
            [shop.http :as http]
            [shop.test-support :as support :refer [thrown-type]]))

(def shop-catalog (catalog/load-catalog))

(defn- skus [products]
  (mapv :sku products))

(defn- search [criteria]
  (skus (catalog/search shop-catalog criteria)))

(def all-skus
  "Every SKU of the catalog, in name order."
  ["CHOC-BAR" "COFFEE-1KG" "HOODIE-M" "GIFT-CARD" "BOOK-GEB" "KETTLE" "LAMP-DESK" "KEYBOARD"
   "TSHIRT-L" "TSHIRT-M" "TEA-100" "MUG-STONE" "BOOK-SICP" "BOOK-CLJ" "CABLE-USBC" "SOCKS-3PK"])

;; shop.catalog/search

(deftest any-mode-is-the-default
  (is (= all-skus (search {})))
  (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (search {:tags #{:winter :ceramic}})))
  (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (search {:tags #{:winter :ceramic} :tags-mode :any})))
  (is (= ["CHOC-BAR" "COFFEE-1KG" "TSHIRT-L" "TSHIRT-M" "TEA-100"]
         (search {:tags #{:organic :fairtrade}})))
  (testing "a nil :tags-mode is the default as well"
    (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (search {:tags #{:winter :ceramic} :tags-mode nil})))
    (is (= all-skus (search {:tags-mode nil})))))

(deftest all-mode-requires-every-tag
  (is (= ["TSHIRT-L" "TSHIRT-M"] (search {:tags #{:organic :cotton} :tags-mode :all})))
  (is (= ["COFFEE-1KG"] (search {:tags #{:organic :fairtrade} :tags-mode :all})))
  (is (= ["HOODIE-M"] (search {:tags #{:cotton :winter} :tags-mode :all})))
  (is (= [] (search {:tags #{:cotton :wool} :tags-mode :all})))
  (testing "a single tag means the same in both modes"
    (is (= ["LAMP-DESK" "KEYBOARD" "CABLE-USBC"] (search {:tags #{:office} :tags-mode :all})))
    (is (= ["LAMP-DESK" "KEYBOARD" "CABLE-USBC"] (search {:tags #{:office} :tags-mode :any}))))
  (testing "a tag that no product carries"
    (is (= [] (search {:tags #{:office :unobtainium} :tags-mode :all})))
    (is (= ["LAMP-DESK" "KEYBOARD" "CABLE-USBC"] (search {:tags #{:office :unobtainium}})))))

(deftest tags-may-be-any-collection
  (testing "vectors"
    (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (search {:tags [:winter :ceramic]})))
    (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (search {:tags [:winter :ceramic] :tags-mode :any})))
    (is (= ["TSHIRT-L" "TSHIRT-M"] (search {:tags [:organic :cotton] :tags-mode :all})))
    (is (= ["COFFEE-1KG"] (search {:tags [:organic :fairtrade :organic] :tags-mode :all}))))
  (testing "lists and other seqs"
    (is (= ["KETTLE"] (search {:tags '(:kitchen :steel) :tags-mode :all})))
    (is (= ["KETTLE" "MUG-STONE"] (search {:tags '(:steel :ceramic)})))
    (is (= ["KETTLE" "MUG-STONE"] (search {:tags (map keyword ["steel" "ceramic"])}))))
  (testing "for :exclude-tags too"
    (is (= ["TSHIRT-L" "TSHIRT-M"] (search {:category :apparel :exclude-tags [:winter]})))
    (is (= ["HOODIE-M" "SOCKS-3PK"] (search {:category :apparel :exclude-tags '(:summer)})))))

(deftest empty-tag-collections-do-not-restrict
  (doseq [criteria [{:tags #{}}
                    {:tags []}
                    {:tags nil}
                    {:tags #{} :tags-mode :all}
                    {:tags [] :tags-mode :all}
                    {:tags nil :tags-mode :all}
                    {:tags-mode :all}
                    {:tags-mode :any}
                    {:exclude-tags #{}}
                    {:exclude-tags []}
                    {:exclude-tags nil}
                    {:tags [] :tags-mode :all :exclude-tags []}]]
    (is (= all-skus (search criteria)) (pr-str criteria)))
  (is (= ["CHOC-BAR" "COFFEE-1KG" "TEA-100"] (search {:category :food :tags [] :tags-mode :all})))
  (is (= ["CHOC-BAR" "COFFEE-1KG" "TEA-100"] (search {:category :food :exclude-tags #{}}))))

(deftest exclude-tags-drops-products
  (testing "on its own"
    (is (= ["CHOC-BAR" "COFFEE-1KG" "GIFT-CARD" "BOOK-GEB" "KETTLE" "LAMP-DESK" "KEYBOARD"
            "TEA-100" "MUG-STONE" "BOOK-SICP" "BOOK-CLJ" "CABLE-USBC" "SOCKS-3PK"]
           (search {:exclude-tags #{:cotton}})))
    (is (= ["CHOC-BAR" "COFFEE-1KG" "HOODIE-M" "BOOK-GEB" "TSHIRT-L" "TSHIRT-M" "TEA-100"
            "BOOK-SICP" "BOOK-CLJ" "SOCKS-3PK"]
           (search {:exclude-tags #{:office :kitchen :digital}})))
    (is (= all-skus (search {:exclude-tags #{:unobtainium}}))))
  (testing "together with :tags a product has to pass both"
    (is (= ["COFFEE-1KG" "TEA-100"] (search {:tags #{:organic} :exclude-tags #{:cotton}})))
    (is (= ["COFFEE-1KG" "TEA-100" "SOCKS-3PK"]
           (search {:tags #{:organic :winter} :exclude-tags #{:cotton}})))
    (is (= ["KETTLE" "MUG-STONE"] (search {:tags #{:organic :kitchen} :exclude-tags #{:organic}})))
    (is (= [] (search {:tags #{:organic} :exclude-tags #{:organic}}))))
  (testing "together with :tags-mode :all"
    (is (= ["CHOC-BAR"] (search {:tags #{:fairtrade} :tags-mode :all :exclude-tags #{:organic}})))
    (is (= ["BOOK-CLJ"] (search {:tags [:programming] :tags-mode :all :exclude-tags [:hardcover]})))
    (is (= [] (search {:tags #{:organic :fairtrade} :tags-mode :all :exclude-tags #{:fairtrade}})))
    (testing "the mode is about :tags only: one excluded tag is still enough to drop a product"
      (is (= ["TEA-100"]
             (search {:tags #{:organic} :tags-mode :all :exclude-tags #{:cotton :fairtrade}})))
      (is (= ["TEA-100"]
             (search {:tags #{:organic} :tags-mode :any :exclude-tags #{:cotton :fairtrade}}))))))

(deftest tag-criteria-combine-with-the-others
  (is (= ["HOODIE-M"] (search {:category :apparel :tags #{:cotton :winter} :tags-mode :all})))
  (is (= ["TSHIRT-L" "TSHIRT-M"]
         (search {:category :apparel :tags #{:organic :summer} :tags-mode :all :max-price 2000})))
  (is (= ["TEA-100"] (search {:category :food :exclude-tags #{:vegan} :max-price 1000})))
  (is (= ["BOOK-SICP"] (search {:text "book-" :exclude-tags #{:paperback}})))
  (is (= ["TEA-100" "CABLE-USBC"]
         (search {:tags #{:organic :office} :exclude-tags #{:fairtrade} :max-price 1000})))
  (is (= ["TSHIRT-L"] (search {:text "(l)" :tags [:cotton :organic] :tags-mode :all :exclude-tags [:winter]}))))

(deftest invalid-tags-mode
  (is (= :catalog/invalid-criteria (thrown-type (search {:tags #{:organic} :tags-mode :most}))))
  (is (= :catalog/invalid-criteria (thrown-type (search {:tags [:organic :cotton] :tags-mode :every}))))
  (testing "also when there are no tags to apply it to"
    (is (= :catalog/invalid-criteria (thrown-type (search {:tags-mode :none}))))
    (is (= :catalog/invalid-criteria (thrown-type (search {:tags [] :tags-mode :most}))))
    (is (= :catalog/invalid-criteria (thrown-type (search {:category :food :tags-mode :most}))))))

(deftest any-catalog-will-do
  (let [fruit (catalog/catalog [{:sku "C" :name "Cherry" :tags #{:red :fruit}}
                                {:sku "A" :name "Apple crate" :tags #{}}
                                {:sku "B" :name "Banana" :tags #{:yellow :fruit}}])
        pick (fn [criteria] (skus (catalog/search fruit criteria)))]
    (is (= ["A" "B" "C"] (pick {})))
    (is (= ["B" "C"] (pick {:tags #{:fruit}})))
    (is (= ["B"] (pick {:tags [:fruit :yellow] :tags-mode :all})))
    (is (= ["B" "C"] (pick {:tags [:red :yellow]})))
    (is (= [] (pick {:tags [:red :yellow] :tags-mode :all})))
    (testing "a product without tags is never excluded"
      (is (= ["A"] (pick {:exclude-tags [:fruit]})))
      (is (= ["A" "B"] (pick {:exclude-tags #{:red}}))))
    (is (= ["B"] (pick {:tags #{:fruit} :tags-mode :all :exclude-tags #{:red}})))))

;; GET /products

(defn- GET
  [app query-params]
  (update (app {:request-method :get :uri "/products" :query-params query-params})
          :body http/read-json))

(defn- found
  "The SKUs that GET /products returns for `query-params`."
  [app query-params]
  (let [{:keys [status body]} (GET app query-params)]
    (when (= 200 status)
      (mapv :sku (:products body)))))

(def status-and-type
  (juxt :status (comp :type :body)))

(deftest products-by-tags-over-http
  (let [app (http/app (support/test-system))]
    (testing "tags-mode"
      (is (= ["COFFEE-1KG"] (found app {"tags" "organic,fairtrade" "tags-mode" "all"})))
      (is (= ["CHOC-BAR" "COFFEE-1KG" "TSHIRT-L" "TSHIRT-M" "TEA-100"]
             (found app {"tags" "organic,fairtrade" "tags-mode" "any"})))
      (is (= ["CHOC-BAR" "COFFEE-1KG" "TSHIRT-L" "TSHIRT-M" "TEA-100"]
             (found app {"tags" "organic,fairtrade"})))
      (is (= ["HOODIE-M"] (found app {"category" "apparel" "tags" "cotton,winter" "tags-mode" "all"})))
      (is (= [] (found app {"tags" "cotton,wool" "tags-mode" "all"})))
      (is (= all-skus (found app {"tags-mode" "all"}))))
    (testing "exclude-tags"
      (is (= ["CHOC-BAR" "COFFEE-1KG" "GIFT-CARD" "BOOK-GEB" "KETTLE" "LAMP-DESK" "KEYBOARD"
              "TEA-100" "MUG-STONE" "BOOK-SICP" "BOOK-CLJ" "CABLE-USBC" "SOCKS-3PK"]
             (found app {"exclude-tags" "cotton"})))
      (is (= ["TEA-100"] (found app {"tags" "organic" "exclude-tags" "cotton,fairtrade"})))
      (is (= ["COFFEE-1KG"]
             (found app {"tags" "organic,fairtrade" "tags-mode" "all" "exclude-tags" "vegan"})))
      (is (= ["BOOK-GEB"] (found app {"category" "books" "max-price" "4000" "exclude-tags" "programming"}))))
    (testing "the other parameters still work"
      (is (= ["BOOK-GEB" "BOOK-CLJ"] (found app {"category" "books" "max-price" "4000"})))
      (is (= ["MUG-STONE"] (found app {"q" "mug"})))
      (is (= [400 "http/bad-request"] (status-and-type (GET app {"max-price" "cheap"})))))))

(deftest tag-lists-are-trimmed-and-blank-entries-ignored
  (let [app (http/app (support/test-system))]
    (is (= ["TSHIRT-L" "TSHIRT-M"] (found app {"tags" "organic,, cotton," "tags-mode" "all"})))
    (is (= ["COFFEE-1KG" "TSHIRT-L" "TSHIRT-M" "TEA-100"] (found app {"tags" ",organic" "tags-mode" "all"})))
    (is (= ["HOODIE-M" "MUG-STONE" "SOCKS-3PK"] (found app {"tags" " winter , ceramic "})))
    (is (= ["CHOC-BAR" "COFFEE-1KG" "GIFT-CARD" "BOOK-GEB" "KETTLE" "LAMP-DESK" "KEYBOARD"
            "TEA-100" "MUG-STONE" "BOOK-SICP" "BOOK-CLJ" "CABLE-USBC"]
           (found app {"exclude-tags" " cotton , wool ,"})))
    (testing "a list without any tag restricts nothing"
      (is (= all-skus (found app {"tags" ""})))
      (is (= all-skus (found app {"tags" " , " "tags-mode" "all"})))
      (is (= all-skus (found app {"exclude-tags" ""})))
      (is (= all-skus (found app {"exclude-tags" ",,"})))
      (is (= ["CHOC-BAR" "COFFEE-1KG" "TEA-100"] (found app {"category" "food" "tags" "," "exclude-tags" " "}))))))

(deftest an-invalid-tags-mode-is-a-client-error
  (let [app (http/app (support/test-system))]
    (is (= [400 "catalog/invalid-criteria"]
           (status-and-type (GET app {"tags" "organic" "tags-mode" "most"}))))
    (is (= [400 "catalog/invalid-criteria"]
           (status-and-type (GET app {"tags-mode" "most"}))))
    (is (= [400 "catalog/invalid-criteria"]
           (status-and-type (GET app {"category" "food" "exclude-tags" "vegan" "tags-mode" "none"}))))))
