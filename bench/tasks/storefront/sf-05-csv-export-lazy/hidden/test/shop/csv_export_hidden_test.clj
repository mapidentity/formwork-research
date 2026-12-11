(ns shop.csv-export-hidden-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [shop.report :as report]
            [shop.test-support :refer [eur]])
  (:import (java.io File)
           (java.time Instant)))

(defn- order
  "Order number `n`: three units of tea, 34.22 in total."
  ([n]
   (order n (str "c" n "@example.com")))
  ([n email]
   {:order/id (str "ORD-" n)
    :order/status :paid
    :order/created-at (Instant/parse "2026-03-02T10:00:00Z")
    :order/customer {:name "Ada Lovelace" :email email}
    :order/lines [{:sku "TEA-100" :name "Sencha green tea 100 g" :category :food
                   :qty 3 :net-total (eur 2685)}]
    :order/totals {:subtotal (eur 2685)
                   :discount (eur 0)
                   :tax (eur 242)
                   :shipping (eur 495)
                   :total (eur 3422)}}))

(defn- header
  [separator]
  (str/join separator ["order-id" "status" "created-at" "customer" "units" "subtotal"
                       "discount" "tax" "shipping" "total"]))

(defn- line
  "The expected line for (order n) or (order n email); `customer` is the
  customer field as it has to appear in the file."
  ([separator n]
   (line separator n (str "c" n "@example.com")))
  ([separator n customer]
   (str/join separator [(str "ORD-" n) "paid" "2026-03-02T10:00:00Z" customer "3"
                        "26.85 EUR" "0.00 EUR" "2.42 EUR" "4.95 EUR" "34.22 EUR"])))

(defn- export
  "The expected lines of an export of the orders 0 to n-1."
  [separator n]
  (cons (header separator) (map #(line separator %) (range n))))

(defn- differences
  "At most three of the positions at which the two seqs of lines differ (one
  of them ending early counts), so that a failure stays readable for long
  exports. Empty when they are equal."
  [expected actual]
  (->> (map (fn [i e a] (when (not= e a) {:line i :expected e :actual a}))
            (range)
            (concat expected [::end])
            (concat actual [::end]))
       (remove nil?)
       (take 3)
       vec))

(defn- counting-orders
  "A lazy, unchunked seq of the orders 0 to n-1, and an atom that counts how
  many of them have been realised."
  [n]
  (let [realised (atom 0)
        step (fn step [i]
               (lazy-seq
                (when (< i n)
                  (swap! realised inc)
                  (cons (order i) (step (inc i))))))]
    [(step 0) realised]))

;; --- size -------------------------------------------------------------------

(deftest large-exports-work
  (testing "100,000 orders through csv-lines"
    (let [lines (report/csv-lines (map order (range 100000)))]
      (is (= 100001 (count lines)))
      (is (= (line "," 99999) (last lines)))
      (is (= [] (differences (export "," 100000) lines)))))
  (testing "50,000 orders with a separator"
    (let [lines (report/csv-lines (map order (range 50000)) {:separator ";"})]
      (is (= 50001 (count lines)))
      (is (= [] (differences (export ";" 50000) lines)))))
  (testing "60,000 orders through write-csv!"
    (let [file (File/createTempFile "big-export" ".csv")]
      (try
        (is (= 60001 (report/write-csv! file (map order (range 60000)) {:separator "\t"})))
        (with-open [reader (io/reader file)]
          (is (= [] (differences (export "\t" 60000) (line-seq reader)))))
        (is (= 60001 (report/write-csv! file (map order (range 60000)))))
        (with-open [reader (io/reader file)]
          (is (= [] (differences (export "," 60000) (line-seq reader)))))
        (finally
          (.delete file))))))

;; --- laziness ---------------------------------------------------------------

(def ^:private read-ahead
  "How far csv-lines may run ahead of its consumer; generous for a chunk of 32."
  200)

(defn- consumption
  "Exports a lazy seq of 5,000 orders with `export-fn` and reports how many
  orders had been realised at each point."
  [export-fn]
  (let [[orders realised] (counting-orders 5000)
        lines (export-fn orders)
        at-call @realised
        first-line (first lines)
        at-header @realised
        _ (dorun (take 11 lines))
        after-10-orders @realised
        _ (dorun (take 1001 lines))
        after-1000-orders @realised
        total (count lines)]
    {:first-line first-line
     :at-call at-call
     :at-header at-header
     :after-10-orders after-10-orders
     :after-1000-orders after-1000-orders
     :lines total
     :at-end @realised}))

(deftest csv-lines-is-lazy
  (doseq [[label export-fn separator] [["default" #(report/csv-lines %) ","]
                                       ["empty options" #(report/csv-lines % {}) ","]
                                       ["semicolon" #(report/csv-lines % {:separator ";"}) ";"]]]
    (testing label
      (let [{:keys [first-line at-call at-header after-10-orders after-1000-orders lines at-end]}
            (consumption export-fn)]
        (is (= (header separator) first-line))
        (testing "calling csv-lines does not walk the orders"
          (is (<= at-call read-ahead)))
        (testing "neither does reading the header"
          (is (<= at-header read-ahead)))
        (testing "orders are read as their lines are consumed"
          (is (<= 10 after-10-orders (+ 10 read-ahead)))
          (is (<= 1000 after-1000-orders (+ 1000 read-ahead))))
        (is (= 5001 lines))
        (is (= 5000 at-end)))))
  (testing "the lines of a lazily consumed export are right"
    (let [[orders _] (counting-orders 300)]
      (is (= [] (differences (export "|" 300) (report/csv-lines orders {:separator "|"})))))))

;; --- separator and quoting ---------------------------------------------------

(deftest every-line-uses-the-separator
  (doseq [separator [";" "\t" "|"]]
    (testing (pr-str separator)
      (let [lines (report/csv-lines (map order (range 200)) {:separator separator})]
        (is (= (header separator) (first lines)))
        (is (= (line separator 0) (second lines)))
        (is (= (line separator 199) (last lines)))
        (is (= 201 (count lines)))
        (is (= [] (differences (export separator 200) lines))))
      (testing "from a vector of orders"
        (is (= [] (differences (export separator 100)
                               (report/csv-lines (mapv order (range 100)) {:separator separator})))))
      (testing "no orders: just the header"
        (is (= [(header separator)] (report/csv-lines [] {:separator separator}))))))
  (testing "without the option the separator is a comma"
    (is (= [] (differences (export "," 200) (report/csv-lines (map order (range 200))))))
    (is (= [] (differences (export "," 200) (report/csv-lines (map order (range 200)) {}))))
    (is (= [(header ",")] (report/csv-lines [])))))

(defn- row
  "The line of a single order whose customer field is `email`."
  ([email]
   (second (report/csv-lines [(order 7 email)])))
  ([email separator]
   (second (report/csv-lines [(order 7 email)] {:separator separator}))))

(deftest quoting-follows-the-separator
  (testing "semicolon"
    (testing "a field with the separator is quoted"
      (is (= (line ";" 7 "\"ada;countess@example.com\"") (row "ada;countess@example.com" ";"))))
    (testing "a comma is nothing special"
      (is (= (line ";" 7 "Lovelace, Ada <ada@example.com>") (row "Lovelace, Ada <ada@example.com>" ";"))))
    (testing "quotes are doubled, line breaks are quoted"
      (is (= (line ";" 7 "\"\"\"Ada\"\" <ada@example.com>\"") (row "\"Ada\" <ada@example.com>" ";")))
      (is (= (line ";" 7 "\"ada@example.com\nsecond line\"") (row "ada@example.com\nsecond line" ";")))
      (is (= (line ";" 7 "\"ada@example.com\rsecond line\"") (row "ada@example.com\rsecond line" ";")))
      (is (= (line ";" 7 "\"\"\"Ada\"\"; Countess, <ada@example.com>\"")
             (row "\"Ada\"; Countess, <ada@example.com>" ";")))))
  (testing "tab"
    (is (= (line "\t" 7 "\"ada\tcountess@example.com\"") (row "ada\tcountess@example.com" "\t")))
    (is (= (line "\t" 7 "Lovelace, Ada; Countess | <ada@example.com>")
           (row "Lovelace, Ada; Countess | <ada@example.com>" "\t"))))
  (testing "pipe"
    (is (= (line "|" 7 "\"ada|countess@example.com\"") (row "ada|countess@example.com" "|")))
    (is (= (line "|" 7 "Lovelace, Ada; Countess <ada@example.com>")
           (row "Lovelace, Ada; Countess <ada@example.com>" "|")))
    (is (= (line "|" 7 "c7@example.com") (row "c7@example.com" "|"))))
  (testing "comma, the default: as before"
    (is (= (line "," 7 "\"Lovelace, Ada <ada@example.com>\"") (row "Lovelace, Ada <ada@example.com>")))
    (is (= (line "," 7 "ada;countess|x\ty@example.com") (row "ada;countess|x\ty@example.com")))
    (is (= (line "," 7 "\"\"\"Ada\"\", Countess <ada@example.com>\"") (row "\"Ada\", Countess <ada@example.com>")))
    (is (= (line "," 7 "\"ada@example.com\nsecond line\"") (row "ada@example.com\nsecond line")))
    (is (= (line "," 7 "\"Lovelace, Ada <ada@example.com>\"") (row "Lovelace, Ada <ada@example.com>" ",")))))

;; --- one export does not depend on another -------------------------------------

(defn- on-new-thread
  "Runs `f` on a fresh thread (which inherits nothing from the caller) and
  returns its result; a Throwable is returned rather than thrown."
  [f]
  (let [result (promise)]
    (doto (Thread. ^Runnable (fn []
                               (deliver result (try (f) (catch Throwable t t)))))
      (.start))
    (deref result 60000 ::timeout)))

(deftest exports-are-independent
  (testing "interleaved consumption of exports with different separators"
    (let [orders (mapv order (range 150))
          a (report/csv-lines orders {:separator ";"})
          b (report/csv-lines (map order (range 150)) {:separator "\t"})
          c (report/csv-lines orders)
          d (report/csv-lines (first (counting-orders 150)) {:separator "|"})
          rows (mapv vector a b c d)]
      (is (= 151 (count rows)))
      (is (= [] (differences (export ";" 150) (map #(nth % 0) rows))))
      (is (= [] (differences (export "\t" 150) (map #(nth % 1) rows))))
      (is (= [] (differences (export "," 150) (map #(nth % 2) rows))))
      (is (= [] (differences (export "|" 150) (map #(nth % 3) rows))))))
  (testing "consumed only after other exports were made and consumed"
    (let [early (report/csv-lines (map order (range 150)) {:separator ";"})
          default-early (report/csv-lines (map order (range 150)))]
      (is (= [] (differences (export "\t" 150) (report/csv-lines (map order (range 150)) {:separator "\t"}))))
      (is (= [] (differences (export "," 150) (report/csv-lines (map order (range 150))))))
      (is (= [] (differences (export "|" 150) (report/csv-lines (map order (range 150)) {:separator "|"}))))
      (is (= [] (differences (export ";" 150) early)))
      (is (= [] (differences (export "," 150) default-early)))))
  (testing "consumed on another thread"
    (let [a (report/csv-lines (map order (range 150)) {:separator ";"})
          b (report/csv-lines (mapv order (range 150)) {:separator "\t"})
          c (report/csv-lines (map order (range 150)))]
      (is (= [] (differences (export ";" 150) (on-new-thread #(vec a)))))
      (is (= [] (differences (export "\t" 150) @(future (vec b)))))
      (is (= [] (differences (export "," 150) (on-new-thread #(vec c)))))))
  (testing "exports made and consumed on several threads at once"
    (let [separators [";" "\t" "|" ","]
          results (->> (range 16)
                       (mapv (fn [i]
                               (let [separator (nth separators (mod i 4))]
                                 (future
                                   (let [lines (report/csv-lines (map order (range 400)) {:separator separator})]
                                     (differences (export separator 400) (on-new-thread #(vec lines))))))))
                       (mapv deref))]
      (is (= (repeat 16 []) results)))))

;; --- write-csv! -------------------------------------------------------------------

(deftest write-csv-with-a-separator
  (let [file (File/createTempFile "orders" ".csv")]
    (try
      (doseq [separator [";" "\t" "|"]]
        (testing (pr-str separator)
          (is (= 51 (report/write-csv! file (map order (range 50)) {:separator separator})))
          (is (= [] (differences (export separator 50) (str/split-lines (slurp file)))))
          (is (str/ends-with? (slurp file) "\n"))))
      (testing "quoting in the file follows the separator"
        (is (= 3 (report/write-csv! file
                                    [(order 1 "ada;countess@example.com")
                                     (order 2 "Lovelace, Ada <ada@example.com>")]
                                    {:separator ";"})))
        (is (= [(header ";")
                (line ";" 1 "\"ada;countess@example.com\"")
                (line ";" 2 "Lovelace, Ada <ada@example.com>")]
               (str/split-lines (slurp file)))))
      (testing "without options: commas, as before"
        (is (= 51 (report/write-csv! file (map order (range 50)))))
        (is (= [] (differences (export "," 50) (str/split-lines (slurp file)))))
        (is (= 51 (report/write-csv! file (map order (range 50)) {})))
        (is (= [] (differences (export "," 50) (str/split-lines (slurp file))))))
      (testing "a lazy source is written completely"
        (let [[orders realised] (counting-orders 2500)]
          (is (= 2501 (report/write-csv! file orders {:separator ";"})))
          (is (= 2500 @realised))
          (is (= [] (differences (export ";" 2500) (str/split-lines (slurp file)))))))
      (testing "no orders: just the header"
        (is (= 1 (report/write-csv! file [] {:separator ";"})))
        (is (= [(header ";")] (str/split-lines (slurp file)))))
      (finally
        (.delete file)))))
