(ns shop.inventory-concurrency-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.events :as events]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.test-support :as support])
  (:import (java.util.concurrent CountDownLatch Executors Future TimeUnit)))

(defn- run-concurrently
  "Runs (task i) for every i below `n`, each on its own thread. The threads
  are released together by a start latch. Returns the results in thread
  order; an exception thrown by a task is rethrown."
  [n task]
  (let [pool (Executors/newFixedThreadPool n)
        ready (CountDownLatch. n)
        start (CountDownLatch. 1)]
    (try
      (let [futures (mapv (fn [i]
                            (.submit pool ^Callable (fn []
                                                      (.countDown ready)
                                                      (.await start)
                                                      (task i))))
                          (range n))]
        (when-not (.await ready 60 TimeUnit/SECONDS)
          (throw (ex-info "The worker threads did not start in time" {:threads n})))
        (.countDown start)
        (mapv #(.get ^Future % 120 TimeUnit/SECONDS) futures))
      (finally
        (.shutdownNow pool)))))

(defn- sku-names
  [n]
  (mapv #(format "SKU-%05d" %) (range n)))

;; [threads number-of-skus rounds]: many short rounds, and a few long ones in
;; which the threads keep overtaking each other.
(def plans
  [[16 400 20]
   [4 2000 5]
   [8 20000 5]])

(def short-plans
  [[16 400 10]
   [8 5000 3]])

(defn- delegating-store
  "A StockStore that is not a MemoryStore: it hands every call on to a
  MemoryStore of its own."
  [stock]
  (let [inner (inventory/memory-store stock)]
    (reify inventory/StockStore
      (available [_ sku] (inventory/available inner sku))
      (reserve! [_ sku qty] (inventory/reserve! inner sku qty))
      (release! [_ sku qty] (inventory/release! inner sku qty))
      (snapshot [_] (inventory/snapshot inner)))))

(defn- scramble
  "Every thread reserves `qty` units of every SKU, each of which starts with
  `stock` units, through (reserve-fn store sku qty). Returns what went wrong:
  a map of problem -> SKUs, empty when the store behaved."
  [make-store threads skus stock qty reserve-fn]
  (let [store (make-store (zipmap skus (repeat stock)))
        wins (run-concurrently threads
                               (fn [_]
                                 (reduce (fn [won sku]
                                           (if (reserve-fn store sku qty)
                                             (conj won sku)
                                             won))
                                         []
                                         skus)))
        times-won (frequencies (apply concat wins))
        possible (min threads (quot stock qty))
        levels (inventory/snapshot store)
        problems {:reserved-too-often (filterv #(> (get times-won % 0) possible) skus)
                  :reserved-too-rarely (filterv #(< (get times-won % 0) possible) skus)
                  :negative-level (filterv #(neg? (get levels %)) skus)
                  :wrong-level (filterv #(not= (- stock (* qty (get times-won % 0))) (get levels %)) skus)}]
    (into {} (remove (comp empty? val)) problems)))

(defn- summarize
  "Problem -> number of SKUs affected (and a few examples), over all rounds."
  [problem-maps]
  (apply merge-with
         (fn [a b] {:skus (+ (:skus a) (:skus b)) :examples (:examples a)})
         {}
         (for [problems problem-maps]
           (update-vals problems (fn [skus] {:skus (count skus) :examples (vec (take 3 skus))})))))

(defn- scramble-rounds
  ([plans stock qty reserve-fn]
   (scramble-rounds inventory/memory-store plans stock qty reserve-fn))
  ([make-store plans stock qty reserve-fn]
   (summarize
    (for [[threads n rounds] plans
          :let [skus (sku-names n)]
          _ (range rounds)]
      (scramble make-store threads skus stock qty reserve-fn)))))

(defn- reserve-all-of-one
  [store sku qty]
  (inventory/reserve-all! store {sku qty}))

(deftest reserve-is-atomic
  (testing "one unit per SKU, many threads after it: exactly one of them gets it"
    (is (= {} (scramble-rounds plans 1 1 inventory/reserve!))))
  (testing "three units per SKU, taken two at a time: one reservation fits, the stock ends at one"
    (is (= {} (scramble-rounds short-plans 3 2 inventory/reserve!))))
  (testing "five units per SKU, taken one at a time: exactly five reservations succeed"
    (is (= {} (scramble-rounds short-plans 5 1 inventory/reserve!)))))

(deftest reserve-all-never-oversells
  (testing "one unit per SKU, many single-SKU reservations after it"
    (is (= {} (scramble-rounds plans 1 1 reserve-all-of-one))))
  (testing "three units per SKU, taken two at a time"
    (is (= {} (scramble-rounds short-plans 3 2 reserve-all-of-one)))))

(deftest reserve-all-works-with-any-stock-store
  (testing "single-threaded, through a store that only implements the protocol"
    (let [store (delegating-store {"A" 5 "B" 1 "C" 5})]
      (is (false? (inventory/reserve-all! store {"A" 2 "B" 2 "C" 1})))
      (is (= {"A" 5 "B" 1 "C" 5} (inventory/snapshot store)))
      (is (true? (inventory/reserve-all! store {"A" 2 "B" 1})))
      (is (= {"A" 3 "B" 0 "C" 5} (inventory/snapshot store)))
      (is (= {"B" 1} (inventory/shortages store {"A" 3 "B" 1})))))
  (testing "and from many threads"
    (is (= {} (scramble-rounds delegating-store short-plans 1 1 reserve-all-of-one)))))

(defn- pairs-round
  "Every thread tries to reserve pairs of neighbouring SKUs, half of the
  threads in the opposite order. Returns the SKUs whose final level is not
  the opening stock minus what the successful reservations took, and the SKUs
  that ended below zero."
  [threads skus stock]
  (let [n (count skus)
        initial (zipmap skus (repeat stock))
        store (inventory/memory-store initial)
        wins (run-concurrently threads
                               (fn [t]
                                 (reduce (fn [won j]
                                           (let [a (skus j)
                                                 b (skus (mod (+ j 1 (mod t 3)) n))
                                                 items (if (even? t)
                                                         (array-map a 1 b 1)
                                                         (array-map b 1 a 1))]
                                             (if (inventory/reserve-all! store items)
                                               (conj won items)
                                               won)))
                                         []
                                         (range n))))
        taken (apply merge-with + {} (apply concat wins))
        levels (inventory/snapshot store)
        problems {:negative-level (filterv #(neg? (get levels %)) skus)
                  :wrong-level (filterv #(not= (- stock (get taken % 0)) (get levels %)) skus)}]
    (into {} (remove (comp empty? val)) problems)))

(deftest reserve-all-is-all-or-nothing-under-contention
  (testing "what is gone from the stock is exactly what the successful reservations asked for"
    (is (= {}
           (summarize
            (for [[threads n rounds] plans
                  :let [skus (sku-names n)]
                  _ (range rounds)]
              (pairs-round threads skus 2)))))))

(deftest stock-is-conserved-when-reservations-are-given-back
  (dotimes [_ 10]
    (let [initial {"A" 3 "B" 1 "C" 40}
          store (inventory/memory-store initial)]
      (run-concurrently 12
                        (fn [t]
                          (dotimes [i 2000]
                            (case (mod (+ t i) 3)
                              0 (when (inventory/reserve! store "A" 2)
                                  (inventory/release! store "A" 2))
                              1 (when (inventory/reserve-all! store {"B" 1 "A" 1})
                                  (inventory/release! store "A" 1)
                                  (inventory/release! store "B" 1))
                              2 (do (inventory/release! store "C" 1)
                                    (when-not (inventory/reserve! store "C" 1)
                                      (throw (ex-info "A unit that was just put back must be available" {}))))))))
      (is (= initial (inventory/snapshot store))))))

(def customer
  {:name "Ada Lovelace" :email "ada@example.com"})

(defn- place
  "Places an order; returns the order, or the :type of the ex-info thrown."
  [system items]
  (try
    (orders/place-order system {:cart {:items items} :customer customer})
    (catch clojure.lang.ExceptionInfo e
      (:type (ex-data e)))))

(deftest concurrent-orders-for-the-last-units
  (testing "24 orders at once for 3 keyboards: 3 are accepted, 21 are refused"
    (dotimes [_ 30]
      (let [system (support/test-system {:store (inventory/memory-store {"KEYBOARD" 3 "TEA-100" 1000})})
            results (run-concurrently 24 (fn [_] (place system {"TEA-100" 2 "KEYBOARD" 1})))
            accepted (filter map? results)
            refused (remove map? results)]
        (is (= 3 (count accepted)))
        (is (= #{:inventory/insufficient-stock} (set refused)))
        (is (= {"KEYBOARD" 0 "TEA-100" 994} (inventory/snapshot (:store system))))
        (is (= (sort (map :order/id accepted)) (map :order/id (orders/all-orders system))))
        (is (= 3 (count (distinct (map :order/id accepted)))))
        (is (= 3 (count (events/events (:log system))))))))
  (testing "single-item orders for 5 units, with a store that only implements the protocol"
    (dotimes [_ 30]
      (let [system (support/test-system {:store (delegating-store {"MUG-STONE" 5})})
            results (run-concurrently 16 (fn [_] (place system {"MUG-STONE" 1})))]
        (is (= 5 (count (filter map? results))))
        (is (= #{:inventory/insufficient-stock} (set (remove map? results))))
        (is (= {"MUG-STONE" 0} (inventory/snapshot (:store system))))
        (is (= 5 (count (orders/all-orders system))))))))

(deftest single-threaded-behaviour-is-unchanged
  (let [store (inventory/memory-store {"A" 5 "B" 1 "C" 5})]
    (is (true? (inventory/reserve! store "A" 2)))
    (is (false? (inventory/reserve! store "A" 4)))
    (is (false? (inventory/reserve! store "UNKNOWN" 1)))
    (is (= 3 (inventory/available store "A")))
    (is (false? (inventory/reserve-all! store {"A" 2 "B" 2 "C" 1})))
    (is (= {"A" 3 "B" 1 "C" 5} (inventory/snapshot store)))
    (is (true? (inventory/reserve-all! store {"A" 3 "B" 1 "C" 1})))
    (is (= {"A" 0 "B" 0 "C" 4} (inventory/snapshot store)))
    (is (= 2 (inventory/release! store "A" 2)))
    (is (true? (inventory/reserve-all! store {})))
    (is (= {"A" 2 "B" 0 "C" 4} (inventory/snapshot store)))))
