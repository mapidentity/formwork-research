(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def opening {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 12 "salt" 3})

(defn live [{:keys [http]}]
  (let [page (fn [p] (:body (s/http :get (str http p))))]
    [(guarded :live/index-marks-flour-low
       (let [tag (s/tag-with (page "/") "tr" "data-id" "flour")]
         (check :live/index-marks-flour-low (some-> tag (str/includes? "class=\"low\"")) tag)))
     (guarded :live/index-leaves-rice-alone
       (let [tag (s/tag-with (page "/") "tr" "data-id" "rice")]
         (check :live/index-leaves-rice-alone (and tag (not (str/includes? tag "low"))) tag)))
     (guarded :live/order-lists-flour
       (check :live/order-lists-flour (s/tag-with (page "/order") "tr" "data-id" "flour")))
     (guarded :live/digest-lists-flour
       (check :live/digest-lists-flour (s/tag-with (page "/digest") "li" "data-id" "flour")))
     (guarded :live/kitchen-state-untouched
       (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
         (check :live/kitchen-state-untouched (= opening now) now)))]))

(defn fresh []
  (let [low? (s/f 'pantry.stock/low?)]
    [(check :fresh/low-at-minimum (low? {:stock 5 :min 5}))
     (check :fresh/low-below-minimum (low? {:stock 4 :min 5}))
     (check :fresh/not-low-above-minimum (not (low? {:stock 6 :min 5})))
     (guarded :fresh/order-page-lists-flour
       ((s/f 'pantry.config/init!)) ((s/f 'pantry.store/seed!))
       (let [b (:body ((s/f 'pantry.web/handler) {:request-method :get :uri "/order"}))]
         (check :fresh/order-page-lists-flour (s/tag-with b "tr" "data-id" "flour"))))]))
