(ns shop.http
  "A ring-style HTTP layer. Requests and responses are plain maps and routing
  is data; no server is started here. `app` turns a system into a handler
  function that accepts

    {:request-method :get|:post, :uri \"/…\", :query-params {\"name\" \"value\"},
     :body \"<JSON text>\"}

  and returns {:status n :headers {…} :body \"<JSON text>\"}."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [shop.cart :as cart]
            [shop.catalog :as catalog]
            [shop.macros :refer [when-let* with-timing]]
            [shop.orders :as orders]
            [shop.pricing :as pricing]
            [shop.report :as report]
            [shop.schema :as schema]
            [shop.util :as util])
  (:import (java.time.temporal Temporal)))

;; Routing

(def routes
  "The route table: [method path-pattern handler]. Path segments that start
  with a colon are parameters."
  [[:get "/products" :products/list]
   [:get "/products/:sku" :products/get]
   [:post "/cart/quote" :cart/quote]
   [:post "/orders" :orders/place]
   [:get "/orders/:id" :orders/get]
   [:post "/orders/:id/events" :orders/event]
   [:get "/reports/sales" :reports/sales]])

(def ^:private routes-by-handler
  (util/index-by peek routes))

(defn- segments
  [path]
  (remove str/blank? (str/split path #"/")))

(defn- match-path
  "The path parameters when `path` matches `pattern`, otherwise nil."
  [pattern path]
  (let [pattern-segments (segments pattern)
        path-segments (segments path)]
    (when (= (count pattern-segments) (count path-segments))
      (reduce (fn [params [pattern-segment segment]]
                (cond
                  (str/starts-with? pattern-segment ":")
                  (assoc params (keyword (subs pattern-segment 1)) segment)

                  (= pattern-segment segment)
                  params

                  :else
                  (reduced nil)))
              {}
              (map vector pattern-segments path-segments)))))

(defn match-route
  "Finds the first of `routes` that serves `method` and `uri`. Returns
  {:handler <handler> :path-params {…}}, or nil when there is none."
  [routes method uri]
  (some (fn [[route-method pattern handler]]
          (when-let* [_ (= method route-method)
                      path-params (match-path pattern uri)]
            {:handler handler :path-params path-params}))
        routes))

(defn path-for
  "The path of the route to `handler`, with its parameters taken from
  `params`: (path-for :orders/get {:id \"ORD-000001\"}) ;=> \"/orders/ORD-000001\""
  ([handler] (path-for handler {}))
  ([handler params]
   (let [[_method pattern] (routes-by-handler handler)]
     (str/replace pattern #":([^/]+)" (fn [[_ param]] (str (get params (keyword param))))))))

;; Handlers

(defmulti handle
  "Handles a routed request. Dispatches on the :handler that `match-route`
  found; receives the system and the request (with :path-params and a parsed
  :body) and returns a response map with a data :body."
  (fn [_system request] (:handler request)))

(defn- ok
  [body]
  {:status 200 :body body})

(defn- long-param
  "The query parameter `param` as a long, or nil when the request does not
  have it. Throws ex-info of :type :http/bad-request when the value is not a
  whole number."
  [query-params param]
  (when-let [value (get query-params param)]
    (or (util/parse-long-safe value)
        (throw (ex-info (str param " must be a whole number")
                        {:type :http/bad-request :param param :value value})))))

(defn- tag-set
  "The tags in the comma-separated query parameter `value` as a set of
  keywords. Entries are trimmed and blank ones are skipped."
  [value]
  (into #{}
        (comp (map str/trim) (remove str/blank?) (map keyword))
        (str/split value #",")))

(defn- search-criteria
  "Translates the query parameters of GET /products into search criteria."
  [{:strs [q category tags tags-mode exclude-tags] :as query-params}]
  (let [max-price (long-param query-params "max-price")]
    (cond-> {}
      q (assoc :text q)
      category (assoc :category (keyword category))
      tags (assoc :tags (tag-set tags))
      tags-mode (assoc :tags-mode (keyword tags-mode))
      exclude-tags (assoc :exclude-tags (tag-set exclude-tags))
      max-price (assoc :max-price max-price))))

(defn- items->cart
  [items]
  (reduce (fn [cart {:keys [sku qty]}] (cart/add-item cart sku qty))
          cart/empty-cart
          items))

(defn- event-body->event
  [{:keys [type reference tracking-code]}]
  (cond-> {:event/type type}
    reference (assoc :payment/reference reference)
    tracking-code (assoc :shipment/tracking-code tracking-code)))

(defn- present-order
  "The order as it is shown to clients: shipped orders also carry their
  expected delivery date."
  [{:keys [config]} order]
  (let [expected (orders/expected-delivery config order)]
    (cond-> order
      expected (assoc :order/expected-delivery expected))))

(defmethod handle :products/list
  [{:keys [catalog]} {:keys [query-params]}]
  (ok {:products (catalog/search catalog (search-criteria query-params))}))

(defmethod handle :products/get
  [{:keys [catalog]} {{:keys [sku]} :path-params}]
  (if-let [product (catalog/product catalog sku)]
    (ok product)
    (throw (ex-info (str "No product with SKU " sku)
                    {:type :catalog/not-found :sku sku}))))

(defmethod handle :cart/quote
  [{:keys [config catalog]} {:keys [body]}]
  (let [{:keys [items region discounts]} (schema/coerce schema/QuoteBody body)]
    (ok (pricing/quote-cart config catalog (items->cart items)
                            {:region region :discounts discounts}))))

(defmethod handle :orders/place
  [system {:keys [body]}]
  (let [{:keys [items] :as order-body} (schema/coerce schema/OrderBody body)
        order (orders/place-order system (-> order-body
                                             (dissoc :items)
                                             (assoc :cart (items->cart items))))]
    {:status 201
     :headers {"location" (path-for :orders/get {:id (:order/id order)})}
     :body (present-order system order)}))

(defmethod handle :orders/get
  [system {{:keys [id]} :path-params}]
  (ok (present-order system (orders/fetch system id))))

(defmethod handle :orders/event
  [system {{:keys [id]} :path-params :keys [body]}]
  (let [event (event-body->event (schema/coerce schema/OrderEventBody body))]
    (ok (present-order system (orders/apply-event! system id event)))))

(defmethod handle :reports/sales
  [{:keys [config] :as system} {:keys [query-params]}]
  (let [all-orders (orders/all-orders system)
        top (or (long-param query-params "top") 5)]
    (ok {:sales-by-category (report/sales-by-category all-orders)
         :top-products (report/top-products all-orders top)
         :daily-revenue (report/daily-revenue all-orders (:time-zone config))})))

;; JSON

(defn- json-key
  [k]
  (if (keyword? k) (subs (str k) 1) (str k)))

(defn- json-value
  [_key value]
  (cond
    (keyword? value) (subs (str value) 1)
    (instance? Temporal value) (str value)
    :else value))

(defn write-json
  "Serialises `data` to JSON text. Keywords keep their namespace
  (:order/id becomes \"order/id\"); java.time values are written as ISO-8601
  strings."
  [data]
  (json/write-str data :key-fn json-key :value-fn json-value :escape-slash false))

(defn read-json
  "Parses JSON text into data with keyword keys. Throws ex-info of :type
  :http/malformed-json when `text` is not valid JSON."
  [text]
  (try
    (json/read-str text :key-fn keyword)
    (catch Exception e
      (throw (ex-info "Malformed JSON body" {:type :http/malformed-json} e)))))

;; Middleware

(def error-statuses
  "HTTP status per ex-info :type. Types that are not listed are answered with
  a 500."
  {:http/bad-request 400
   :http/malformed-json 400
   :http/not-found 404
   :catalog/invalid-criteria 400
   :catalog/not-found 404
   :order/not-found 404
   :inventory/insufficient-stock 409
   :order/invalid-transition 409
   :schema/invalid 422
   :cart/empty 422
   :cart/invalid-quantity 422
   :cart/unknown-sku 422
   :config/unknown-tax-rate 422
   :pricing/unknown-discount 422
   :shipping/unknown-region 422})

(def ^:private internal-error
  {:status 500 :body {:error "Internal server error"}})

(defn wrap-errors
  "Middleware that turns exceptions into error responses. An ex-info whose
  :type is listed in `error-statuses` becomes a response with that status and
  the body {:error <message> :type <type> :details <rest of the ex-data>}.
  Any other exception becomes a 500 that reveals no details."
  [handler]
  (fn [request]
    (try
      (handler request)
      (catch clojure.lang.ExceptionInfo e
        (let [{:keys [type] :as data} (ex-data e)]
          (if-let [status (error-statuses type)]
            {:status status
             :body {:error (ex-message e)
                    :type type
                    :details (dissoc data :type)}}
            internal-error)))
      (catch Exception _
        internal-error))))

(defn wrap-json-body
  "Middleware that parses a JSON request :body (a string) into data."
  [handler]
  (fn [request]
    (handler (cond-> request
               (string? (:body request)) (update :body read-json)))))

(defn wrap-json-response
  "Middleware that serialises the response :body to JSON and sets the content
  type."
  [handler]
  (fn [request]
    (-> (handler request)
        (update :body write-json)
        (assoc-in [:headers "content-type"] "application/json"))))

(defn wrap-timing
  "Middleware that reports the time spent on the request in the x-elapsed-ms
  response header. `now-ms` is a zero-argument function returning the current
  time in milliseconds."
  [handler now-ms]
  (fn [request]
    (let [{:keys [result elapsed-ms]} (with-timing now-ms (handler request))]
      (assoc-in result [:headers "x-elapsed-ms"] (str elapsed-ms)))))

(defn- router
  [system]
  (fn [{:keys [request-method uri] :as request}]
    (if-let [route (match-route routes request-method uri)]
      (handle system (merge request route))
      (throw (ex-info (str "No route for " (str/upper-case (name request-method)) " " uri)
                      {:type :http/not-found :uri uri})))))

(defn app
  "The request handler of `system`."
  [{:keys [clock] :as system}]
  (-> (router system)
      wrap-json-body
      wrap-errors
      (wrap-timing #(inst-ms (clock)))
      wrap-json-response))
