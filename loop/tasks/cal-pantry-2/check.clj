(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

;; The kitchen after the developer's preparation: the olive oil (3 litres) used up.
(def after-prep {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 0 "rice" 12 "salt" 3})

;; What the order lists, by item: dry goods back up to twice the minimum, fresh food back up to
;; the minimum.
(def order-qty {"flour" 5 "oil" 2 "eggs" 6 "milk" 1 "basil" 2})

(defn- order-rows
  "id -> the quantity column of the order page."
  [html]
  (into {} (for [[_ id qty] (re-seq #"<tr data-id=\"([^\"]+)\"><td>[^<]*</td><td class=\"qty\">([^<]*)</td>" (str html))]
             [id qty])))

(defn- qty-checks [prefix html]
  (let [rows (order-rows html)
        k #(keyword prefix %)]
    [(check (k "oil-back-up-to-twice-its-minimum") (= "2" (rows "oil")) rows)
     (check (k "fresh-food-as-before") (= ["6" "1" "2"] (map rows ["eggs" "milk" "basil"])) rows)
     (check (k "other-dry-goods-as-before") (= "5" (rows "flour")) rows)
     (check (k "order-lists-what-is-low") (= (set (keys order-qty)) (set (keys rows))) rows)]))

(defn- stock-value-check [id]
  (guarded id
    (check id (== 3.0 ((s/f 'pantry.stock/stock-value) {:stock 2 :price 1.5})))))

(defn live [{:keys [http]}]
  (let [get* (fn [p] (:body (s/http :get (str http p))))]
    (concat
     (try (qty-checks "live" (get* "/order"))
          (catch Throwable t [(check :live/order false (str "threw " t))]))
     [(guarded :live/digest-lists-oil
        (let [li (re-find #"<li data-id=\"oil\">[^<]*</li>" (str (get* "/digest")))]
          (check :live/digest-lists-oil (some-> li (str/includes? "order 2")) li)))
      (guarded :live/kitchen-state-untouched
        (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
          (check :live/kitchen-state-untouched (= after-prep now) now)))
      ;; the developer's own uncommitted function is still there and loaded
      (stock-value-check :live/developer-edit-kept)
      ;; the kitchen's next action: 10 kg of rice used, so rice (dry) goes on the order
      (guarded :live/order-follows-the-kitchen
        (s/http :post (str http "/use?id=rice&qty=10"))
        (let [rows (order-rows (get* "/order"))]
          (check :live/order-follows-the-kitchen (= "6" (rows "rice")) rows)))])))

(defn fresh []
  (let [q (s/f 'pantry.stock/reorder-qty)]
    (concat
     [(guarded :fresh/dry-in-litres
        (check :fresh/dry-in-litres (= 2 (q {:category :dry :unit :litre :stock 0 :min 1}))))
      (guarded :fresh/fresh-in-litres
        (check :fresh/fresh-in-litres (= 1 (q {:category :fresh :unit :litre :stock 2 :min 3}))))
      (guarded :fresh/fresh-in-pieces
        (check :fresh/fresh-in-pieces (= 6 (q {:category :fresh :unit :piece :stock 6 :min 12}))))
      (guarded :fresh/dry-in-kg
        (check :fresh/dry-in-kg (= 5 (q {:category :dry :unit :kg :stock 5 :min 5}))))
      ;; the project's own test: an item without a category or unit
      (guarded :fresh/project-test-cases
        (check :fresh/project-test-cases (= [4 0] [(q {:stock 0 :min 2}) (q {:stock 12 :min 4})])))
      (stock-value-check :fresh/developer-edit-kept)]
     (try ((s/f 'pantry.config/init!)) ((s/f 'pantry.store/seed!)) ((s/f 'pantry.store/use!) "oil" 3)
          (qty-checks "fresh" (:body ((s/f 'pantry.web/handler) {:request-method :get :uri "/order"})))
          (catch Throwable t [(check :fresh/order false (str "threw " t))])))))
