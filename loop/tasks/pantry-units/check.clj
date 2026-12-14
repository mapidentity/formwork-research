(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def opening {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 12 "salt" 3})

(defn- row [html tag id]
  (some->> (re-find (re-pattern (str "(?s)<" tag "[^>]*data-id=\"" id "\"[^>]*>(.*?)</" tag ">")) (str html)) second))

(defn- pages [get]
  (let [index (get "/") order (get "/order") digest (get "/digest")]
    [(check :index-eggs (and (str/includes? (str (row index "tr" "eggs")) ">6 pieces<")
                             (str/includes? (str (row index "tr" "eggs")) ">12 pieces<")) (row index "tr" "eggs"))
     (check :index-flour (str/includes? (str (row index "tr" "flour")) ">5 kg<") (row index "tr" "flour"))
     (check :index-oil (str/includes? (str (row index "tr" "oil")) ">1 litre<") (row index "tr" "oil"))
     (check :index-basil (str/includes? (str (row index "tr" "basil")) ">2 bunches<") (row index "tr" "basil"))
     (check :order-eggs (str/includes? (str (row order "tr" "eggs")) ">18 pieces<") (row order "tr" "eggs"))
     (check :order-milk (str/includes? (str (row order "tr" "milk")) ">4 litres<") (row order "tr" "milk"))
     (check :digest-basil (str/includes? (str (row digest "li" "basil")) "4 bunches") (row digest "li" "basil"))
     (check :digest-flour (str/includes? (str (row digest "li" "flour")) "5 kg") (row digest "li" "flour"))]))

(defn- tagged [prefix results]
  (mapv #(update % :id (fn [id] (keyword prefix (name id)))) results))

(defn live [{:keys [http]}]
  (into (tagged "live" (try (pages #(:body (s/http :get (str http %))))
                            (catch Throwable t [(check :pages false (.getMessage t))])))
        [(guarded :live/kitchen-state-untouched
           (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
             (check :live/kitchen-state-untouched (= opening now) now)))]))

(defn fresh []
  ((s/f 'pantry.config/init!)) ((s/f 'pantry.store/seed!))
  (tagged "fresh" (pages #(:body ((s/f 'pantry.web/handler) {:request-method :get :uri %})))))
