(ns shop.inventory
  "Stock keeping. Stock lives behind the StockStore protocol so that the
  storage can be swapped; MemoryStore keeps it in an atom.")

(defprotocol StockStore
  "Storage of the stock level per SKU."
  (available [store sku]
    "Units of `sku` in stock; 0 for a SKU the store has never seen.")
  (reserve! [store sku qty]
    "Takes `qty` units of `sku` out of stock. Returns true on success. When
    fewer than `qty` units are available the stock is left untouched and the
    result is false.")
  (release! [store sku qty]
    "Puts `qty` units of `sku` back into stock. Returns the new stock level.")
  (snapshot [store]
    "The current stock levels as a map of sku -> quantity."))

(defn- sufficient?
  [stock sku qty]
  (>= (get stock sku 0) qty))

(defn- take-stock
  "`stock` after taking `qty` units of `sku`, or `stock` itself when there are
  not enough units."
  [stock sku qty]
  (if (sufficient? stock sku qty)
    (update stock sku (fnil - 0) qty)
    stock))

(defrecord MemoryStore [state]
  StockStore
  (available [_ sku]
    (get @state sku 0))
  (reserve! [_ sku qty]
    (let [[before _after] (swap-vals! state take-stock sku qty)]
      (sufficient? before sku qty)))
  (release! [_ sku qty]
    (get (swap! state update sku (fnil + 0) qty) sku))
  (snapshot [_]
    @state))

(defn memory-store
  "A StockStore that keeps `stock`, a map of sku -> quantity, in memory."
  ([] (memory-store {}))
  ([stock] (->MemoryStore (atom stock))))

(defn shortages
  "The units missing to fulfil `items` (a map of sku -> quantity) from
  `store`, as a map of sku -> missing quantity. Empty when everything is in
  stock."
  [store items]
  (reduce-kv (fn [missing sku qty]
               (let [short (- qty (available store sku))]
                 (cond-> missing
                   (pos? short) (assoc sku short))))
             {}
             items))

(defn low-stock
  "The SKUs of `store` whose stock level is at or below `threshold`, as a
  vector of [sku level] pairs: lowest level first, equal levels by SKU."
  [store threshold]
  (->> (snapshot store)
       (filter (fn [[_sku level]] (<= level threshold)))
       (sort-by (juxt val key))
       (mapv (juxt key val))))

(defn reserve-all!
  "Reserves every entry of `items` (a map of sku -> quantity), or nothing at
  all. Returns true on success. When a SKU is short, the reservations made so
  far are released again and the result is false."
  [store items]
  (loop [[[sku qty :as item] & more] (seq items)
         reserved []]
    (cond
      (nil? item)
      true

      (reserve! store sku qty)
      (recur more (conj reserved item))

      :else
      (do (doseq [[sku qty] reserved]
            (release! store sku qty))
          false))))
