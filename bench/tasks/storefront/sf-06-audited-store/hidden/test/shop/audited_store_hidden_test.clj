(ns shop.audited-store-hidden-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [shop.audit :as audit]
            [shop.inventory :as inventory]
            [shop.orders :as orders]
            [shop.test-support :as support :refer [now thrown-type]])
  (:import (java.time Instant)
           (java.util.concurrent CountDownLatch Executors Future TimeUnit)))

(defn- audited
  "An audited MemoryStore whose clock always shows `now`."
  [stock]
  (audit/audited-store (inventory/memory-store stock) {:clock (constantly now)}))

(defn- entry
  [position op sku qty ok? level]
  {:seq position :op op :sku sku :qty qty :ok? ok? :level level :at now})

(defn- spying-store
  "A StockStore that is neither a record nor a MemoryStore: it passes every
  call on to a MemoryStore of its own and notes the call in the atom `calls`."
  [stock calls]
  (let [backing (inventory/memory-store stock)]
    (reify inventory/StockStore
      (available [_ sku]
        (swap! calls conj [:available sku])
        (inventory/available backing sku))
      (reserve! [_ sku qty]
        (swap! calls conj [:reserve! sku qty])
        (inventory/reserve! backing sku qty))
      (release! [_ sku qty]
        (swap! calls conj [:release! sku qty])
        (inventory/release! backing sku qty))
      (snapshot [_]
        (swap! calls conj [:snapshot])
        (inventory/snapshot backing)))))

(defn- calls-of
  [calls op]
  (filterv #(= op (first %)) @calls))

;; --- the decorator is a StockStore ---------------------------------------------

(deftest audited-store-is-a-stock-store
  (let [inner (inventory/memory-store {"A" 5 "B" 1})
        store (audit/audited-store inner)]
    (is (satisfies? inventory/StockStore store))
    (is (record? store))
    (is (= "shop.audit.AuditedStore" (.getName (class store))))
    (testing "with options, too"
      (let [with-clock (audit/audited-store inner {:clock (constantly now)})]
        (is (satisfies? inventory/StockStore with-clock))
        (is (= "shop.audit.AuditedStore" (.getName (class with-clock))))))
    (testing "every call is passed on and returns what the inner store returns"
      (is (= 5 (inventory/available store "A")))
      (is (= 0 (inventory/available store "UNKNOWN")))
      (is (true? (inventory/reserve! store "A" 2)))
      (is (= 3 (inventory/available store "A")))
      (is (= 3 (inventory/available inner "A")))
      (is (false? (inventory/reserve! store "A" 4)))
      (is (false? (inventory/reserve! store "UNKNOWN" 1)))
      (is (true? (inventory/reserve! store "B" 1)))
      (is (= {"A" 3 "B" 0} (inventory/snapshot store)))
      (is (= 5 (inventory/release! store "A" 2)))
      (is (= 2 (inventory/release! store "NEW" 2)))
      (is (= {"A" 5 "B" 0 "NEW" 2} (inventory/snapshot store) (inventory/snapshot inner))))))

(deftest wraps-any-stock-store
  (let [calls (atom [])
        store (audit/audited-store (spying-store {"A" 5} calls) {:clock (constantly now)})]
    (is (true? (inventory/reserve! store "A" 2)))
    (is (false? (inventory/reserve! store "A" 9)))
    (is (= 4 (inventory/release! store "A" 1)))
    (testing "each reservation and release reaches the inner store exactly once"
      (is (= [[:reserve! "A" 2] [:reserve! "A" 9]] (calls-of calls :reserve!)))
      (is (= [[:release! "A" 1]] (calls-of calls :release!))))
    (is (= [(entry 1 :reserve "A" 2 true 3)
            (entry 2 :reserve "A" 9 false 3)
            (entry 3 :release "A" 1 true 4)]
           (audit/audit-trail store)))
    (testing "reads are passed on as well"
      (reset! calls [])
      (is (= 4 (inventory/available store "A")))
      (is (= {"A" 4} (inventory/snapshot store)))
      (is (= [[:available "A"]] (calls-of calls :available)))
      (is (= [[:snapshot]] (calls-of calls :snapshot)))
      (is (= [] (calls-of calls :reserve!) (calls-of calls :release!))))))

;; --- the trail -----------------------------------------------------------------

(deftest trail-records-reservations-and-releases
  (let [store (audited {"A" 5 "B" 1})]
    (testing "a new store has an empty trail"
      (is (= [] (audit/audit-trail store)))
      (is (vector? (audit/audit-trail store))))
    (inventory/reserve! store "A" 2)
    (is (= [(entry 1 :reserve "A" 2 true 3)] (audit/audit-trail store)))
    (let [earlier (audit/audit-trail store)]
      (inventory/reserve! store "A" 4)
      (inventory/reserve! store "UNKNOWN" 1)
      (inventory/release! store "A" 1)
      (inventory/reserve! store "B" 1)
      (inventory/release! store "NEW" 7)
      (inventory/reserve! store "B" 1)
      (testing "oldest first; a refused reservation shows the unchanged level"
        (is (= [(entry 1 :reserve "A" 2 true 3)
                (entry 2 :reserve "A" 4 false 3)
                (entry 3 :reserve "UNKNOWN" 1 false 0)
                (entry 4 :release "A" 1 true 4)
                (entry 5 :reserve "B" 1 true 0)
                (entry 6 :release "NEW" 7 true 7)
                (entry 7 :reserve "B" 1 false 0)]
               (audit/audit-trail store))))
      (is (vector? (audit/audit-trail store)))
      (testing "a trail that was read earlier does not change"
        (is (= [(entry 1 :reserve "A" 2 true 3)] earlier))))
    (is (= {"A" 4 "B" 0 "NEW" 7} (inventory/snapshot store)))))

(deftest reads-leave-no-trace
  (let [ticks (atom 0)
        store (audit/audited-store (inventory/memory-store {"A" 5 "B" 1})
                                   {:clock #(swap! ticks inc)})]
    (inventory/available store "A")
    (inventory/available store "UNKNOWN")
    (inventory/snapshot store)
    (inventory/shortages store {"A" 9 "B" 1})
    (inventory/low-stock store 3)
    (audit/audit-trail store)
    (is (= [] (audit/audit-trail store)))
    (is (zero? @ticks))))

(deftest entries-are-stamped-by-the-clock
  (testing "the clock is read once per entry"
    (let [ticks (atom 0)
          store (audit/audited-store (inventory/memory-store {"A" 5})
                                     {:clock #(swap! ticks inc)})]
      (inventory/available store "A")
      (inventory/reserve! store "A" 1)
      (inventory/snapshot store)
      (inventory/reserve! store "A" 9)
      (inventory/release! store "A" 1)
      (is (= [1 2 3] (mapv :at (audit/audit-trail store))))
      (audit/audit-trail store)
      (is (= 3 @ticks))
      (is (= [{:seq 1 :op :reserve :sku "A" :qty 1 :ok? true :level 4 :at 1}
              {:seq 2 :op :reserve :sku "A" :qty 9 :ok? false :level 4 :at 2}
              {:seq 3 :op :release :sku "A" :qty 1 :ok? true :level 5 :at 3}]
             (audit/audit-trail store)))))
  (testing "without a clock the entries carry the current Instant"
    (let [before (Instant/now)
          store (audit/audited-store (inventory/memory-store {"A" 5}))
          _ (inventory/reserve! store "A" 1)
          _ (inventory/release! store "A" 1)
          after (Instant/now)
          trail (audit/audit-trail store)]
      (is (= [{:seq 1 :op :reserve :sku "A" :qty 1 :ok? true :level 4}
              {:seq 2 :op :release :sku "A" :qty 1 :ok? true :level 5}]
             (mapv #(dissoc % :at) trail)))
      (is (every? #(instance? Instant (:at %)) trail))
      (is (every? #(and (not (.isBefore ^Instant (:at %) before))
                        (not (.isAfter ^Instant (:at %) after)))
                  (filter #(instance? Instant (:at %)) trail))))))

(deftest every-store-has-its-own-trail
  (testing "two audited stores"
    (let [one (audited {"A" 5})
          other (audited {"A" 5})]
      (inventory/reserve! one "A" 1)
      (inventory/reserve! other "A" 2)
      (inventory/release! one "A" 1)
      (is (= [(entry 1 :reserve "A" 1 true 4) (entry 2 :release "A" 1 true 5)]
             (audit/audit-trail one)))
      (is (= [(entry 1 :reserve "A" 2 true 3)] (audit/audit-trail other)))))
  (testing "two audited stores around the same store"
    (let [inner (inventory/memory-store {"A" 5})
          one (audit/audited-store inner {:clock (constantly now)})
          other (audit/audited-store inner {:clock (constantly now)})]
      (inventory/reserve! one "A" 1)
      (inventory/reserve! other "A" 2)
      (inventory/reserve! one "A" 3)
      (is (= [(entry 1 :reserve "A" 1 true 4) (entry 2 :reserve "A" 3 false 2)]
             (audit/audit-trail one)))
      (is (= [(entry 1 :reserve "A" 2 true 2)] (audit/audit-trail other)))))
  (testing "an audited store around an audited store"
    (let [inside (audited {"A" 5})
          outside (audit/audited-store inside {:clock (constantly now)})]
      (inventory/reserve! inside "A" 1)
      (inventory/reserve! outside "A" 2)
      (inventory/release! outside "A" 3)
      (is (= [(entry 1 :reserve "A" 2 true 2) (entry 2 :release "A" 3 true 5)]
             (audit/audit-trail outside)))
      (is (= [(entry 1 :reserve "A" 1 true 4)
              (entry 2 :reserve "A" 2 true 2)
              (entry 3 :release "A" 3 true 5)]
             (audit/audit-trail inside))))))

;; --- reserve-all! ---------------------------------------------------------------

(deftest reserve-all-through-an-audited-store
  (testing "everything in stock"
    (let [store (audited {"A" 5 "B" 1})]
      (is (true? (inventory/reserve-all! store (array-map "A" 2 "B" 1))))
      (is (= [(entry 1 :reserve "A" 2 true 3) (entry 2 :reserve "B" 1 true 0)]
             (audit/audit-trail store)))))
  (testing "a failed attempt: the reservations, the refusal, then the releases"
    (let [store (audited {"A" 5 "B" 1 "C" 1})]
      (is (false? (inventory/reserve-all! store (array-map "A" 2 "B" 1 "C" 3))))
      (is (= [(entry 1 :reserve "A" 2 true 3)
              (entry 2 :reserve "B" 1 true 0)
              (entry 3 :reserve "C" 3 false 1)
              (entry 4 :release "A" 2 true 5)
              (entry 5 :release "B" 1 true 1)]
             (audit/audit-trail store)))
      (is (= {"A" 5 "B" 1 "C" 1} (inventory/snapshot store)))
      (testing "and the next attempt carries on in the same trail"
        (is (true? (inventory/reserve-all! store (array-map "C" 1))))
        (is (= (entry 6 :reserve "C" 1 true 0) (last (audit/audit-trail store))))
        (is (= 6 (count (audit/audit-trail store)))))))
  (testing "the first SKU is short: only the refusal"
    (let [store (audited {"A" 5 "C" 1})]
      (is (false? (inventory/reserve-all! store (array-map "C" 3 "A" 1))))
      (is (= [(entry 1 :reserve "C" 3 false 1)] (audit/audit-trail store)))))
  (testing "nothing to reserve, and looking for shortages"
    (let [store (audited {"A" 5})]
      (is (true? (inventory/reserve-all! store {})))
      (is (= {"A" 4} (inventory/shortages store {"A" 9})))
      (is (= [] (audit/audit-trail store))))))

;; --- in the system ---------------------------------------------------------------

(def customer
  {:name "Ada Lovelace" :email "ada@example.com"})

(defn- request
  [items]
  {:cart {:items items} :customer customer})

(def ^:private summary
  (juxt :op :sku :qty :ok? :level))

(deftest audited-store-in-the-system
  (let [store (audited {"KEYBOARD" 3 "TEA-100" 10})
        system (support/test-system {:store store})]
    (is (identical? store (:store system)))
    (testing "an order"
      (let [order (orders/place-order system (request {"KEYBOARD" 2}))]
        (is (= :pending (:order/status order)))
        (is (= [(entry 1 :reserve "KEYBOARD" 2 true 1)] (audit/audit-trail store)))
        (testing "an order that cannot be fulfilled"
          (is (= :inventory/insufficient-stock
                 (thrown-type (orders/place-order system (request {"KEYBOARD" 2})))))
          (is (= {"KEYBOARD" 1}
                 (try (orders/place-order system (request {"KEYBOARD" 2}))
                      (catch clojure.lang.ExceptionInfo e (:shortages (ex-data e))))))
          (is (= [(entry 1 :reserve "KEYBOARD" 2 true 1)
                  (entry 2 :reserve "KEYBOARD" 2 false 1)
                  (entry 3 :reserve "KEYBOARD" 2 false 1)]
                 (audit/audit-trail store))))
        (testing "cancelling puts the stock back"
          (orders/cancel! system (:order/id order))
          (is (= (entry 4 :release "KEYBOARD" 2 true 3) (last (audit/audit-trail store))))
          (is (= 4 (count (audit/audit-trail store)))))))
    (testing "an order for two SKUs"
      (let [order (orders/place-order system (request {"KEYBOARD" 1 "TEA-100" 4}))
            trail (audit/audit-trail store)]
        (is (= 6 (count trail)))
        (is (= #{[:reserve "KEYBOARD" 1 true 2] [:reserve "TEA-100" 4 true 6]}
               (set (map summary (drop 4 trail)))))
        (orders/cancel! system (:order/id order))
        (is (= #{[:release "KEYBOARD" 1 true 3] [:release "TEA-100" 4 true 10]}
               (set (map summary (drop 6 (audit/audit-trail store))))))))
    (testing "a two-SKU order that fails leaves the stock alone and the trail consistent"
      (is (= :inventory/insufficient-stock
             (thrown-type (orders/place-order system (request {"TEA-100" 2 "KEYBOARD" 5})))))
      (let [added (drop 8 (audit/audit-trail store))]
        (is (= [[:reserve "KEYBOARD" 5 false 3]]
               (map summary (remove :ok? added))))
        (is (= (count (filter #(= [:reserve "TEA-100"] ((juxt :op :sku) %)) added))
               (count (filter #(= [:release "TEA-100"] ((juxt :op :sku) %)) added))))
        (is (every? #{"TEA-100" "KEYBOARD"} (map :sku added)))))
    (is (= {"KEYBOARD" 3 "TEA-100" 10} (inventory/snapshot store)))
    (let [trail (audit/audit-trail store)]
      (is (= (range 1 (inc (count trail))) (map :seq trail)))
      (is (every? #(= now (:at %)) trail)))))

;; --- many threads ------------------------------------------------------------------

(defn- run-concurrently
  "Runs (task i) for every i below `n`, each on its own thread, released
  together by a start latch."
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

(deftest no-entry-is-lost-under-concurrent-use
  (testing "16 threads reserving and releasing"
    (dotimes [_ 5]
      (let [store (audited {"A" 10000 "B" 10000})]
        (run-concurrently 16 (fn [t]
                               (let [sku (if (even? t) "A" "B")]
                                 (dotimes [_ 250]
                                   (inventory/reserve! store sku 1)
                                   (inventory/release! store sku 1)))))
        (let [trail (audit/audit-trail store)]
          (is (= 8000 (count trail)))
          (is (= (range 1 8001) (map :seq trail)))
          (is (= {[:reserve "A"] 2000 [:release "A"] 2000 [:reserve "B"] 2000 [:release "B"] 2000}
                 (frequencies (map (juxt :op :sku) trail))))
          (is (every? :ok? trail))
          (is (every? #(= #{:seq :op :sku :qty :ok? :level :at} (set (keys %))) trail))
          (is (= {"A" 10000 "B" 10000} (inventory/snapshot store)))))))
  (testing "16 threads after 100 units"
    (dotimes [_ 5]
      (let [store (audited {"A" 100})
            results (run-concurrently 16 (fn [_]
                                           (vec (repeatedly 50 #(inventory/reserve! store "A" 1)))))
            trail (audit/audit-trail store)]
        (is (= 100 (count (filter true? (apply concat results)))))
        (is (= 800 (count trail)))
        (is (= (range 1 801) (map :seq trail)))
        (is (= {true 100 false 700} (frequencies (map :ok? trail))))
        (is (every? #(<= 0 (:level %) 99) trail))
        (is (= {"A" 0} (inventory/snapshot store)))))))

;; --- low stock ----------------------------------------------------------------------

(deftest low-stock-query
  (let [stock {"E" 9 "D" 2 "A" 5 "C" 2 "B" 0 "TSHIRT-M" 3 "TSHIRT-L" 3}
        store (inventory/memory-store stock)]
    (testing "at or below the threshold, lowest level first, equal levels by SKU"
      (is (= [["B" 0] ["C" 2] ["D" 2]] (inventory/low-stock store 2)))
      (is (= [["B" 0] ["C" 2] ["D" 2] ["TSHIRT-L" 3] ["TSHIRT-M" 3]] (inventory/low-stock store 4)))
      (is (= [["B" 0] ["C" 2] ["D" 2] ["TSHIRT-L" 3] ["TSHIRT-M" 3] ["A" 5]] (inventory/low-stock store 5)))
      (is (= [["B" 0] ["C" 2] ["D" 2] ["TSHIRT-L" 3] ["TSHIRT-M" 3] ["A" 5] ["E" 9]]
             (inventory/low-stock store 1000)))
      (is (= [["B" 0]] (inventory/low-stock store 0) (inventory/low-stock store 1)))
      (is (= [] (inventory/low-stock store -1))))
    (testing "a vector of pairs"
      (is (vector? (inventory/low-stock store 2)))
      (is (vector? (inventory/low-stock store -1)))
      (is (every? #(and (sequential? %) (= 2 (count %))) (inventory/low-stock store 1000))))
    (is (= [] (inventory/low-stock (inventory/memory-store) 10)))
    (testing "follows the current levels"
      (inventory/reserve! store "E" 8)
      (inventory/release! store "B" 6)
      (is (= [["E" 1] ["C" 2] ["D" 2]] (inventory/low-stock store 2))))
    (testing "any StockStore"
      (let [calls (atom [])]
        (is (= [["B" 0] ["C" 2] ["D" 2]] (inventory/low-stock (spying-store stock calls) 2)))
        (is (= [] (calls-of calls :reserve!) (calls-of calls :release!))))
      (let [store (audited stock)]
        (is (= [["B" 0] ["C" 2] ["D" 2]] (inventory/low-stock store 2)))
        (inventory/reserve! store "A" 4)
        (is (= [["B" 0] ["A" 1] ["C" 2] ["D" 2]] (inventory/low-stock store 2)))
        (is (= 1 (count (audit/audit-trail store))))))
    (testing "the opening stock of the shop"
      (is (= [["KEYBOARD" 4] ["BOOK-SICP" 5] ["KETTLE" 6]]
             (inventory/low-stock (:store (support/test-system)) 6))))))

;; --- conventions ---------------------------------------------------------------------

(deftest public-functions-have-docstrings
  (doseq [v [#'audit/audited-store #'audit/audit-trail #'inventory/low-stock]]
    (testing (str v)
      (is (string? (:doc (meta v))))
      (is (not (str/blank? (str (:doc (meta v)))))))))
