(ns shop.tally-hidden-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [shop.events :as events]
            [shop.http :as http]
            [shop.report :as report]
            [shop.system :as system]
            [shop.util :as util])
  (:import (java.io PushbackReader)
           (java.time Instant LocalDate)))

;; The new helper

(deftest tally-by-test
  (testing "sums val-fn per key-fn"
    (is (= {"A" 5 "B" 1}
           (util/tally-by :sku :qty [{:sku "A" :qty 2} {:sku "B" :qty 1} {:sku "A" :qty 3}])))
    (is (= {:x 7} (util/tally-by :k :v [{:k :x :v 7}]))))
  (testing "key-fn and val-fn are arbitrary functions"
    (is (= {true 20 false 25} (util/tally-by even? identity (range 10))))
    (is (= {3 2 5 1} (util/tally-by count (constantly 1) ["abc" "hello" "xyz"])))
    (is (= {:a 3/2 :b -4} (util/tally-by first second [[:a 1/2] [:b -4] [:a 1]])))
    (is (= {"books" 7998 "food" 895}
           (util/tally-by (comp name :category)
                          (fn [{:keys [qty price]}] (* qty price))
                          [{:category :books :qty 2 :price 3999}
                           {:category :food :qty 1 :price 895}]))))
  (testing "any seqable collection will do"
    (is (= {1 2 0 4} (util/tally-by #(mod % 2) (constantly 2) '(1 2 4))))
    (is (= {:odd 9 :even 6} (util/tally-by #(if (odd? %) :odd :even) identity (map inc (range 5)))))
    (is (= {:n 6} (util/tally-by (constantly :n) identity #{1 2 3}))))
  (testing "nil and false are keys like any other"
    (is (= {nil 3 false 4 :a 1}
           (util/tally-by :k :v [{:k nil :v 1} {:v 2} {:k false :v 4} {:k :a :v 1}]))))
  (testing "nothing to tally"
    (is (= {} (util/tally-by :k :v [])))
    (is (= {} (util/tally-by :k :v nil)))
    (is (map? (util/tally-by :k :v [])))
    (is (map? (util/tally-by :k :v nil)))))

(deftest tally-by-init-test
  (testing "the totals are added to init"
    (is (= {:a 11 :b 2 :c 7}
           (util/tally-by {:a 10 :c 7} :k :v [{:k :a :v 1} {:k :b :v 2}])))
    (is (= {"TEA-100" 6 "KETTLE" 1 "MUG-STONE" 4}
           (util/tally-by {"TEA-100" 2 "KETTLE" 1}
                          :sku
                          :qty
                          [{:sku "TEA-100" :qty 3} {:sku "MUG-STONE" :qty 4} {:sku "TEA-100" :qty 1}]))))
  (testing "an empty init behaves like no init"
    (is (= {"A" 5 "B" 1}
           (util/tally-by {} :sku :qty [{:sku "A" :qty 2} {:sku "B" :qty 1} {:sku "A" :qty 3}]))))
  (testing "nothing to tally: init comes back as it is"
    (is (= {:a 10} (util/tally-by {:a 10} :k :v [])))
    (is (= {:a 10} (util/tally-by {:a 10} :k :v nil)))
    (is (= {} (util/tally-by {} :k :v nil))))
  (testing "the result is the same kind of map as init"
    (let [result (util/tally-by (sorted-map 5 1) identity (constantly 1) [9 3 7 3 1 8 2 6 4 0 10 11 5])]
      (is (sorted? result))
      (is (= (range 12) (keys result)))
      (is (= [1 1 1 2 1 2 1 1 1 1 1 1] (vals result))))
    (is (sorted? (util/tally-by (sorted-map) :k :v [])))
    (is (= [3 2 1] (keys (util/tally-by (sorted-map-by >) identity (constantly 1) [2 3 1 3]))))
    (is (not (sorted? (util/tally-by {} :k :v [{:k 1 :v 1}]))))))

(deftest tally-by-var-test
  (let [{:keys [doc private]} (meta #'util/tally-by)]
    (testing "public, with a docstring"
      (is (not private))
      (is (string? doc))
      (is (not (str/blank? doc))))))

;; The three functions behave as before

(defn- eur [amount]
  {:amount amount :currency :EUR})

(defn- order
  "A minimal order made on `created-at` with one line and the total `total`."
  [id status created-at category net-total total]
  {:order/id id
   :order/status status
   :order/created-at (Instant/parse created-at)
   :order/lines [{:sku (str "SKU-" (name category)) :name "Thing" :category category :qty 1
                  :net-total (eur net-total)}]
   :order/totals {:total (eur total)}})

(def days
  "Twelve days in chronological order, across months and a year's end."
  ["2026-01-30" "2026-01-31" "2026-02-01" "2026-02-02" "2026-02-27" "2026-02-28"
   "2026-03-01" "2026-03-02" "2026-03-31" "2026-04-01" "2026-12-31" "2027-01-01"])

(def shuffled-days
  "The same days in the order in which the orders are made."
  (mapv days [6 2 10 0 8 4 11 1 9 3 7 5]))

(deftest daily-revenue-test
  (let [orders (map-indexed (fn [i day]
                              (order (format "ORD-%02d" i)
                                     :paid
                                     (str day "T12:00:00Z")
                                     :books
                                     10
                                     (* 100 (inc i))))
                            (concat shuffled-days ["2026-02-01" "2026-02-01" "2027-01-01"]))
        revenue (report/daily-revenue orders "UTC")]
    (testing "a sorted map, whatever the order of the orders"
      (is (sorted? revenue))
      (is (= (map #(LocalDate/parse %) days) (keys revenue))))
    (testing "with the totals per day"
      (is (= [400 800 2900 1000 600 1200 100 1100 500 900 300 2200] (vals revenue)))))
  (testing "only sales count, and days follow the time zone"
    (let [orders [(order "ORD-1" :paid "2026-03-02T23:30:00Z" :books 10 100)
                  (order "ORD-2" :pending "2026-03-02T10:00:00Z" :books 10 1000)
                  (order "ORD-3" :shipped "2026-03-03T08:00:00Z" :food 10 20)
                  (order "ORD-4" :cancelled "2026-03-03T09:00:00Z" :food 10 5000)
                  (order "ORD-5" :delivered "2026-03-01T23:59:59Z" :home 10 3)]]
      (is (= {(LocalDate/parse "2026-03-02") 3
              (LocalDate/parse "2026-03-03") 120}
             (report/daily-revenue orders "Europe/Amsterdam")))
      (is (= {(LocalDate/parse "2026-03-01") 3
              (LocalDate/parse "2026-03-02") 100
              (LocalDate/parse "2026-03-03") 20}
             (report/daily-revenue orders "UTC")))))
  (testing "no sales: an empty sorted map"
    (is (= {} (report/daily-revenue [] "UTC")))
    (is (sorted? (report/daily-revenue [] "UTC")))
    (is (sorted? (report/daily-revenue [(order "ORD-1" :pending "2026-03-02T10:00:00Z" :books 1 1)]
                                       "UTC")))))

(deftest sales-by-category-test
  (let [orders [(order "ORD-1" :paid "2026-03-02T10:00:00Z" :books 3999 0)
                (order "ORD-2" :shipped "2026-03-02T11:00:00Z" :food 895 0)
                (order "ORD-3" :delivered "2026-03-03T10:00:00Z" :books 4500 0)
                (order "ORD-4" :pending "2026-03-03T11:00:00Z" :books 100000 0)
                (order "ORD-5" :refunded "2026-03-03T12:00:00Z" :home 100000 0)
                (assoc (order "ORD-6" :paid "2026-03-04T10:00:00Z" :home 1450 0)
                       :order/lines [{:sku "MUG-STONE" :name "Stoneware mug" :category :home :qty 2
                                      :net-total (eur 2900)}
                                     {:sku "TEA-100" :name "Sencha green tea 100 g" :category :food :qty 1
                                      :net-total (eur 5)}])]]
    (is (= {:books 8499 :food 900 :home 2900} (report/sales-by-category orders)))
    (is (map? (report/sales-by-category orders))))
  (testing "no sales"
    (is (= {} (report/sales-by-category [])))
    (is (= {} (report/sales-by-category [(order "ORD-1" :pending "2026-03-02T10:00:00Z" :books 1 1)])))))

(deftest order-placed-projection-test
  (let [state {:orders-placed 4
               :open-orders #{"ORD-1"}
               :revenue 1234
               :units-sold {"TEA-100" 2 "KETTLE" 1}}
        event {:event/type :order/placed
               :order/id "ORD-9"
               :order/total (eur 5000)
               :order/lines [{:sku "TEA-100" :qty 3} {:sku "MUG-STONE" :qty 4} {:sku "TEA-100" :qty 1}]}]
    (testing "units are added to what was sold before"
      (is (= {:orders-placed 5
              :open-orders #{"ORD-1" "ORD-9"}
              :revenue 1234
              :units-sold {"TEA-100" 6 "KETTLE" 1 "MUG-STONE" 4}}
             (events/project state event))))
    (testing "from the initial state"
      (is (= {"TEA-100" 4 "MUG-STONE" 4}
             (:units-sold (events/project events/initial-state event)))))
    (testing "an order without lines sells nothing"
      (is (= {"TEA-100" 2 "KETTLE" 1}
             (:units-sold (events/project state (assoc event :order/lines [])))))
      (is (= {"TEA-100" 2 "KETTLE" 1}
             (:units-sold (events/project state (dissoc event :order/lines)))))
      (is (= {} (:units-sold (events/project events/initial-state (assoc event :order/lines []))))))
    (testing "replaying many events"
      (is (= {"A" 30 "B" 20 "C" 10}
             (:units-sold
              (events/replay (for [i (range 10)]
                               {:event/type :order/placed
                                :order/id (str "ORD-" i)
                                :order/lines [{:sku "A" :qty 3} {:sku "B" :qty 2} {:sku "C" :qty 1}]}))))))))

(deftest sales-report-over-http-test
  (testing "GET /reports/sales lists the days in chronological order"
    (let [clock (atom nil)
          system (system/new-system {:clock #(deref clock)})
          app (http/app system)
          post (fn [uri body]
                 (app {:request-method :post :uri uri :body (http/write-json body)}))]
      (doseq [[i day] (map-indexed vector shuffled-days)]
        (reset! clock (Instant/parse (str day "T12:00:00Z")))
        (is (= 201 (:status (post "/orders" {:items [{:sku "TEA-100" :qty 1}]
                                             :customer {:name "Ada Lovelace" :email "ada@example.com"}}))))
        (is (= 200 (:status (post (format "/orders/ORD-%06d/events" (inc i)) {:type "pay"})))))
      (let [response (app {:request-method :get :uri "/reports/sales" :query-params {}})
            listed (map second (re-seq #"\"(\d{4}-\d{2}-\d{2})\":" (:body response)))]
        (is (= 200 (:status response)))
        (is (= days listed))
        (is (= {:food 10740}
               (:sales-by-category (http/read-json (:body response)))))))))

;; The three functions are built on the helper

(defn- source-forms
  "The top-level forms of the source file of the loaded namespace `ns-sym`,
  read as data (so comments, docstrings and layout do not matter)."
  [ns-sym]
  (let [path (-> (name ns-sym)
                 (str/replace "." "/")
                 (str/replace "-" "_")
                 (str ".clj"))
        resource (or (io/resource path)
                     (throw (ex-info (str "No source file for " ns-sym) {:path path})))
        eof (Object.)]
    (binding [*ns* (the-ns ns-sym)]
      (with-open [reader (PushbackReader. (io/reader resource))]
        (doall (take-while #(not (identical? eof %))
                           (repeatedly #(read {:eof eof :read-cond :allow} reader))))))))

(defn- subforms [form]
  (tree-seq coll? seq form))

(defn- symbols-in [form]
  (filter symbol? (subforms form)))

(defn- definitions
  "Top-level definitions of a file: name -> form."
  [forms]
  (into {}
        (keep (fn [form]
                (when (and (seq? form)
                           (symbol? (first form))
                           (symbol? (second form))
                           (str/starts-with? (name (first form)) "def")
                           (not= "defmethod" (name (first form))))
                  [(second form) form])))
        forms))

(defn- reaches-tally-by?
  "True when `form` mentions tally-by, directly or through definitions of the
  same file that it refers to."
  [defs form]
  (loop [todo [form]
         seen #{}]
    (if-let [[form & more] (seq todo)]
      (let [symbols (symbols-in form)]
        (or (boolean (some #(= "tally-by" (name %)) symbols))
            (let [helpers (->> symbols
                               (remove namespace)
                               (filter defs)
                               (remove seen)
                               distinct)]
              (recur (into (vec more) (map defs) helpers)
                     (into seen helpers)))))
      false)))

(defn- calls-tally-by?
  "True when calling `f` calls shop.util/tally-by."
  [f]
  (let [calls (atom 0)
        original util/tally-by]
    (with-redefs [util/tally-by (fn [& args]
                                  (swap! calls inc)
                                  (apply original args))]
      (f))
    (pos? @calls)))

(def ^:private a-sale
  (order "ORD-1" :paid "2026-03-02T10:00:00Z" :books 3999 4854))

(def ^:private a-placement
  {:event/type :order/placed
   :order/id "ORD-1"
   :order/total (eur 4854)
   :order/lines [{:sku "BOOK-CLJ" :qty 1}]})

(deftest functions-use-tally-by-test
  (let [report-forms (source-forms 'shop.report)
        report-defs (definitions report-forms)
        events-forms (source-forms 'shop.events)
        events-defs (definitions events-forms)
        placed-method (first (filter (fn [form]
                                       (and (seq? form)
                                            (= 'defmethod (first form))
                                            (= 'project (second form))
                                            (= :order/placed (nth form 2 nil))))
                                     events-forms))]
    (is (or (some->> (report-defs 'sales-by-category) (reaches-tally-by? report-defs))
            (calls-tally-by? #(report/sales-by-category [a-sale])))
        "shop.report/sales-by-category has to be built on shop.util/tally-by")
    (is (or (some->> (report-defs 'daily-revenue) (reaches-tally-by? report-defs))
            (calls-tally-by? #(report/daily-revenue [a-sale] "UTC")))
        "shop.report/daily-revenue has to be built on shop.util/tally-by")
    (is (or (some->> placed-method (reaches-tally-by? events-defs))
            (calls-tally-by? #(events/project events/initial-state a-placement)))
        "the :order/placed projection has to be built on shop.util/tally-by")))

(defn- add-or-start-at-zero?
  "True for forms like (fnil + 0), the heart of the hand-written tally."
  [form]
  (and (seq? form)
       (symbol? (first form))
       (= "fnil" (name (first form)))
       (symbol? (second form))
       (contains? #{"+" "+'"} (name (second form)))))

(deftest no-hand-written-tally-left-test
  (doseq [ns-sym '[shop.report shop.events]]
    (let [leftovers (->> (source-forms ns-sym)
                         (mapcat subforms)
                         (filter add-or-start-at-zero?))]
      (is (empty? leftovers)
          (str ns-sym " still adds up by hand: " (pr-str (first leftovers)))))))
