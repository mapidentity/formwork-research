(ns shop.catalog
  "The product catalog: loading, lookup and search.

  A catalog is a map {:products [product ...] :by-sku {sku product}}; build
  one with `catalog` or `load-catalog` rather than by hand."
  (:require [clojure.set :as set]
            [clojure.string :as str]
            [shop.config :as config]
            [shop.util :as util]))

(defn catalog
  "Builds a catalog from a collection of product maps."
  [products]
  {:products (vec products)
   :by-sku (util/index-by :sku products)})

(defn load-catalog
  "Loads a catalog from an EDN classpath resource shaped {:products [...]}.
  Defaults to catalog.edn."
  ([] (load-catalog "catalog.edn"))
  ([resource-name]
   (catalog (:products (config/read-edn-resource resource-name)))))

(defn products
  "All products, in catalog order."
  [catalog]
  (:products catalog))

(defn product
  "The product with `sku`, or nil."
  [catalog sku]
  (get-in catalog [:by-sku sku]))

(defn categories
  "The distinct product categories, sorted."
  [catalog]
  (->> (products catalog) (map :category) distinct sort vec))

(defn in-category
  "Products of `category`, in catalog order."
  [catalog category]
  (filterv #(= category (:category %)) (products catalog)))

(defn- matches-text?
  [text {:keys [sku name]}]
  (let [needle (str/lower-case text)]
    (or (str/includes? (str/lower-case name) needle)
        (str/includes? (str/lower-case sku) needle))))

(defn- tags-filter
  "A transducer that keeps the products carrying `tags` (a non-empty set):
  any one of them in mode :any, every one of them in mode :all."
  [tags-mode tags]
  (filter (case tags-mode
            :any #(seq (set/intersection tags (:tags %)))
            :all #(set/subset? tags (:tags %)))))

(defn search
  "Products that satisfy every given criterion, sorted by name:

    :text          case-insensitive substring of the product name or SKU
    :category      category keyword
    :tags          collection of tags to look for
    :tags-mode     :any (the default) when carrying one of the :tags is
                   enough, :all when the product must carry every one of them
    :exclude-tags  collection of tags, none of which the product may carry
    :max-price     highest acceptable price in minor units (inclusive)

  Criteria that are absent, nil or (for the two tag collections) empty do not
  restrict the result. Throws ex-info of :type :catalog/invalid-criteria when
  :tags-mode is anything other than :any or :all."
  [catalog {:keys [text category tags tags-mode exclude-tags max-price]}]
  (let [tags-mode (or tags-mode :any)
        tags (set tags)
        exclude-tags (set exclude-tags)]
    (when-not (contains? #{:any :all} tags-mode)
      (throw (ex-info (str "Unknown tags mode: " (pr-str tags-mode))
                      {:type :catalog/invalid-criteria :tags-mode tags-mode})))
    (let [xform (cond-> (map identity)
                  (not (str/blank? text))
                  (comp (filter #(matches-text? text %)))

                  category
                  (comp (filter #(= category (:category %))))

                  (seq tags)
                  (comp (tags-filter tags-mode tags))

                  (seq exclude-tags)
                  (comp (filter #(empty? (set/intersection exclude-tags (:tags %)))))

                  max-price
                  (comp (filter #(<= (get-in % [:price :amount]) max-price))))]
      (->> (products catalog)
           (into [] xform)
           (sort-by :name)
           vec))))
