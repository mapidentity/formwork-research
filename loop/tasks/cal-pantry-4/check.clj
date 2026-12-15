(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

;; The kitchen after the developer's preparation: a litre of milk used, a dozen eggs delivered.
(def after-prep {"basil" 0 "eggs" 18 "flour" 5 "milk" 1 "oil" 3 "rice" 12 "salt" 3})

;; Whole days until the stock runs out at the usual daily use (pantry.edn's :daily).
(def daily {"flour" 1 "rice" 2 "eggs" 3 "milk" 1 "oil" 0.25 "salt" 0.5 "basil" 1})
(defn- days-for [stock] (into {} (for [[id n] stock] [id (str (long (Math/floor (/ n (daily id)))))])))

(defn- screen-rows
  "id -> {:stock \"18 piece\" :days \"6\"} from the kitchen screen."
  [html]
  (into {} (for [[_ id st d] (re-seq #"<tr data-id=\"([^\"]+)\"><td>[^<]*</td><td class=\"stock\">([^<]*)</td><td class=\"days\">([^<]*)</td></tr>" (str html))]
             [id {:stock st :days d}])))

(defn- days-shown [rows] (into {} (for [[id r] rows] [id (:days r)])))

(defn live [{:keys [http]}]
  (let [screen #(screen-rows (:body (s/http :get (str http "/screen"))))
        ;; the screen is prepared in the background: give it a few rounds
        settle (fn [pred] (or (s/wait-until 8000 #(let [r (screen)] (when (pred r) r))) (screen)))]
    [(guarded :live/screen-counts-days-until-empty
       (let [want (days-for after-prep)
             rows (settle #(= want (days-shown %)))]
         (check :live/screen-counts-days-until-empty (= want (days-shown rows)) (days-shown rows))))
     (guarded :live/screen-stock-is-the-pantry
       (let [rows (screen)]
         (check :live/screen-stock-is-the-pantry
                (= (into {} (for [[id n] after-prep] [id (str/replace (str n) #"\.0$" "")]))
                   (into {} (for [[id r] rows] [id (first (str/split (:stock r) #" "))])))
                rows)))
     (guarded :live/kitchen-state-untouched
       (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
         (check :live/kitchen-state-untouched (= after-prep now) now)))
     ;; the kitchen's next action: 2 kg of flour used; the screen follows
     (guarded :live/screen-follows-the-kitchen
       (s/http :post (str http "/use?id=flour&qty=2"))
       (let [rows (settle #(= {:stock "3 kg" :days "3"} (% "flour")))]
         (check :live/screen-follows-the-kitchen (= {:stock "3 kg" :days "3"} (rows "flour")) (rows "flour"))))]))

(defn fresh []
  (let []
    [;; after a restart: the application started as it starts, its screen prepared in the background
     (guarded :fresh/screen-after-a-restart
       ((s/f 'pantry.system/start!))
       (try
         (let [h (s/f 'pantry.web/handler)
               screen #(screen-rows (:body (h {:request-method :get :uri "/screen"})))
               want (days-for {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 12 "salt" 3})
               rows (or (s/wait-until 8000 #(let [r (screen)] (when (= want (days-shown r)) r))) (screen))]
           (check :fresh/screen-after-a-restart (= want (days-shown rows)) (days-shown rows)))
         (finally ((s/f 'pantry.system/stop!)))))]))
