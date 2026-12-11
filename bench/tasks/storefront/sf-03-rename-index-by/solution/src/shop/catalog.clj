(ns shop.catalog
  "The product catalog: loading, lookup and search.

  A catalog is a map {:products [product ...] :by-sku {sku product}}; build
  one with `catalog` or `load-catalog` rather than by hand."
  (:require [clojure.string :as str]
            [shop.config :as config]
            [shop.util :as util]))

(defn catalog
  "Builds a catalog from a collection of product maps."
  [products]
  {:products (vec products)
   :by-sku (util/keyed-by :sku products)})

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

(defn search
  "Products that satisfy every given criterion, sorted by name:

    :text       case-insensitive substring of the product name or SKU
    :category   category keyword
    :tags       set of tags, of which the product must carry at least one
    :max-price  highest acceptable price in minor units (inclusive)

  Criteria that are absent (or nil) do not restrict the result."
  [catalog {:keys [text category tags max-price]}]
  (let [xform (cond-> (map identity)
                (not (str/blank? text))
                (comp (filter #(matches-text? text %)))

                category
                (comp (filter #(= category (:category %))))

                (seq tags)
                (comp (filter #(some tags (:tags %))))

                max-price
                (comp (filter #(<= (get-in % [:price :amount]) max-price))))]
    (->> (products catalog)
         (into [] xform)
         (sort-by :name)
         vec)))
