(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

;; opening stock, default profile (VAT 9 %): basil 4 x 1.80, flour 5 x 1.20, eggs 18 x 0.25, milk 4 x 1.05
(def expected ["basil" "flour" "eggs" "milk"])
(def opening {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 12 "salt" 3})

(defn- order-of [html] (mapv second (re-seq #"<li data-id=\"([a-z]+)\"" (str html))))

(defn live [{:keys [http]}]
  [(guarded :live/digest-most-expensive-first
     (let [o (order-of (:body (s/http :get (str http "/digest"))))]
       (check :live/digest-most-expensive-first (= expected o) o)))
   (guarded :live/digest-total-unchanged
     (let [t (s/element-text (:body (s/http :get (str http "/digest"))) "total")]
       (check :live/digest-total-unchanged (= "€ 23.87" t) t)))
   (guarded :live/kitchen-state-untouched
     (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
       (check :live/kitchen-state-untouched (= opening now) now)))])

(defn fresh []
  [(guarded :fresh/digest-most-expensive-first
     ((s/f 'pantry.config/init!)) ((s/f 'pantry.store/seed!))
     (let [o (order-of (:body ((s/f 'pantry.web/handler) {:request-method :get :uri "/digest"})))]
       (check :fresh/digest-most-expensive-first (= expected o) o)))
   (guarded :fresh/order-page-unchanged
     (let [b (:body ((s/f 'pantry.web/handler) {:request-method :get :uri "/order"}))]
       (check :fresh/order-page-unchanged (= "€ 23.87" (s/element-text b "total")) (s/element-text b "total"))))])
