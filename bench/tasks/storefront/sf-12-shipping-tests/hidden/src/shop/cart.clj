(ns shop.cart
  "Shopping carts as plain maps: {:items {sku quantity}}."
  (:require [shop.catalog :as catalog]
            [shop.money :as money]))

(def empty-cart
  "A cart without items."
  {:items {}})

(defn add-item
  "Adds `qty` units (default 1) of `sku` to `cart`. Throws ex-info of :type
  :cart/invalid-quantity unless `qty` is a positive integer."
  ([cart sku] (add-item cart sku 1))
  ([cart sku qty]
   (when-not (pos-int? qty)
     (throw (ex-info "Quantity must be a positive integer"
                     {:type :cart/invalid-quantity :sku sku :qty qty})))
   (update-in cart [:items sku] (fnil + 0) qty)))

(defn remove-item
  "Removes `sku` from `cart` altogether."
  [cart sku]
  (update cart :items dissoc sku))

(defn set-quantity
  "Sets the quantity of `sku`; a quantity of zero or less removes the item."
  [cart sku qty]
  (if (pos? qty)
    (assoc-in cart [:items sku] qty)
    (remove-item cart sku)))

(defn merge-carts
  "Combines carts by adding up the quantities per SKU."
  [& carts]
  {:items (reduce (partial merge-with +) {} (map :items carts))})

(defn item-count
  "Total number of units in `cart`."
  [cart]
  (reduce + (vals (:items cart))))

(defn empty-cart?
  "True when `cart` holds no items."
  [cart]
  (empty? (:items cart)))

(defn lines
  "Joins `cart` with `catalog`. Returns a vector of lines sorted by SKU:

    {:sku :qty :product :unit-price :line-total}

  Throws ex-info of :type :cart/unknown-sku when the cart holds a SKU that is
  not in the catalog."
  [catalog cart]
  (->> (:items cart)
       (sort-by key)
       (mapv (fn [[sku qty]]
               (let [{:keys [price] :as product}
                     (or (catalog/product catalog sku)
                         (throw (ex-info (str "Unknown SKU: " sku)
                                         {:type :cart/unknown-sku :sku sku})))]
                 {:sku sku
                  :qty qty
                  :product product
                  :unit-price price
                  :line-total (money/multiply price qty)})))))
