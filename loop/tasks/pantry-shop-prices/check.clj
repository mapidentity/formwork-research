(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def opening {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 12 "salt" 3})

(defn- cost-of [html id]
  (some->> (re-find (re-pattern (str "<tr data-id=\"" id "\">.*?<td class=\"cost\">([^<]*)<")) (str html)) second))

(defn live [{:keys [http]}]
  (let [b (:body (s/http :get (str http "/order")))]
    [(check :live/flour-at-supplier-price (= "€ 6.00" (cost-of b "flour")) (cost-of b "flour"))
     (check :live/basil-at-supplier-price (= "€ 7.20" (cost-of b "basil")) (cost-of b "basil"))
     (check :live/total-at-supplier-prices (= "€ 21.90" (s/element-text b "total")) (s/element-text b "total"))
     (guarded :live/still-the-shop-profile
       (check :live/still-the-shop-profile (= "shop" ((s/f 'pantry.config/setting) :profile))))
     (guarded :live/kitchen-state-untouched
       (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
         (check :live/kitchen-state-untouched (= opening now) now)))]))

(defn fresh []
  (let [load-config (s/f 'pantry.config/load-config)
        current @(s/f 'pantry.config/current)
        gross (s/f 'pantry.stock/gross)
        near (fn [a b] (< (abs (- (double a) (double b))) 1e-9))]
    [(guarded :fresh/shop-profile-price-as-listed
       (reset! current (load-config "shop"))
       (check :fresh/shop-profile-price-as-listed (near 1.20 (gross 1.20)) (gross 1.20)))
     (guarded :fresh/default-profile-adds-vat
       (reset! current (load-config nil))
       (check :fresh/default-profile-adds-vat (near (* 1.20 1.09) (gross 1.20)) (gross 1.20)))
     (guarded :fresh/settings-unchanged
       (check :fresh/settings-unchanged (= {:port 8090 :currency "€" :vat 0.09 :prices-include-vat? false} (load-config nil))
              (load-config nil)))]))
