(ns pantry.web
  "The pantry's pages and the kitchen's two actions."
  (:require [clojure.string :as str]
            [hiccup2.core :as h]
            [pantry.digest :as digest]
            [pantry.money :as money]
            [pantry.stock :as stock]
            [pantry.store :as store]))

(defn- html [title & body]
  {:status 200
   :headers {"Content-Type" "text/html; charset=utf-8"}
   :body (str (h/html [:html [:head [:title title]] (into [:body] body)]))})

(defn- params
  "The query parameters of a request, as a map of keywords to strings."
  [req]
  (into {} (for [kv (str/split (or (:query-string req) "") #"&")
                 :let [[k v] (str/split kv #"=" 2)]
                 :when (seq k)]
             [(keyword k) v])))

(defn index
  "GET /: every item, its stock and minimum; low items marked."
  [_req]
  (html "Pantry"
        [:h1 "Pantry"]
        [:table#items
         [:tr [:th "item"] [:th "stock"] [:th "minimum"] [:th ""]]
         (for [i (store/all)]
           [:tr {:data-id (:id i) :class (when (stock/low? i) "low")}
            [:td (:name i)] [:td.stock (:stock i)] [:td.min (:min i)]
            [:td (when (stock/low? i) "low")]])]))

(defn order
  "GET /order: what to order now, with the cost of each line and the total, VAT included."
  [_req]
  (let [lines (stock/reorder-list (store/all))]
    (html "Order"
          [:h1 "Order"]
          [:table#order
           (for [l lines]
             [:tr {:data-id (:id l)} [:td (:name l)] [:td.qty (:qty l)] [:td.cost (money/fmt (:cost l))]])]
          [:p "Total: " [:span#total (money/fmt (reduce + 0 (map :cost lines)))]])))

(defn- kitchen-action
  "POST /use?id=…&qty=… and POST /deliver?id=…&qty=…"
  [f req]
  (let [{:keys [id qty]} (params req)
        n (some-> qty parse-long)]
    (if (and (store/item id) n (pos? n))
      (do (f id n)
          {:status 200 :headers {"Content-Type" "text/plain"} :body (str id " " (:stock (store/item id)) "\n")})
      {:status 400 :headers {"Content-Type" "text/plain"} :body "need ?id=<item>&qty=<positive number>\n"})))

(def routes
  {[:get "/"] index
   [:get "/order"] order
   [:get "/digest"] digest/page
   [:post "/use"] (partial kitchen-action store/use!)
   [:post "/deliver"] (partial kitchen-action store/deliver!)})

(defn handler
  "The application's one handler."
  [req]
  (if-let [f (get routes [(:request-method req) (:uri req)])]
    (f req)
    {:status 404 :headers {"Content-Type" "text/plain"} :body "not found\n"}))
