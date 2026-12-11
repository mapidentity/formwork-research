(ns shop.report-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [shop.report :as report]
            [shop.test-support :refer [eur]])
  (:import (java.io File)
           (java.time Instant LocalDate)))

(defn- line
  [sku name category qty net-total]
  {:sku sku :name name :category category :qty qty :net-total (eur net-total)})

(def book (partial line "BOOK-CLJ" "The Joy of Clojure" :books))
(def tea (partial line "TEA-100" "Sencha green tea 100 g" :food))
(def mug (partial line "MUG-STONE" "Stoneware mug" :home))

(defn- order
  [id status created-at lines [subtotal discount tax shipping total]]
  {:order/id id
   :order/status status
   :order/created-at (Instant/parse created-at)
   :order/customer {:name "Ada Lovelace" :email (str (str/lower-case id) "@example.com")}
   :order/lines lines
   :order/totals {:subtotal (eur subtotal)
                  :discount (eur discount)
                  :tax (eur tax)
                  :shipping (eur shipping)
                  :total (eur total)}})

(def orders
  [(order "ORD-1" :paid "2026-03-02T10:00:00Z" [(book 2 7998) (tea 1 895)] [8893 0 801 495 10189])
   (order "ORD-2" :delivered "2026-03-02T23:30:00Z" [(tea 3 2685)] [2685 0 242 495 3422])
   (order "ORD-3" :pending "2026-03-03T09:00:00Z" [(mug 5 7250)] [7250 0 1523 495 9268])
   (order "ORD-4" :cancelled "2026-03-03T10:00:00Z" [(book 1 3999)] [3999 0 360 495 4854])
   (order "ORD-5" :shipped "2026-03-04T08:00:00Z" [(mug 2 2900) (tea 1 895)] [3795 0 690 495 4980])])

(deftest sales-by-category-test
  (testing "only paid, shipped and delivered orders count"
    (is (= {:books 7998 :food 4475 :home 2900} (report/sales-by-category orders))))
  (is (= {} (report/sales-by-category []))))

(deftest top-products-test
  (is (= [{:sku "TEA-100" :name "Sencha green tea 100 g" :units 5 :revenue 4475}
          {:sku "BOOK-CLJ" :name "The Joy of Clojure" :units 2 :revenue 7998}
          {:sku "MUG-STONE" :name "Stoneware mug" :units 2 :revenue 2900}]
         (report/top-products orders 10)))
  (is (= ["TEA-100" "BOOK-CLJ"] (mapv :sku (report/top-products orders 2))))
  (is (= [] (report/top-products [] 5))))

(deftest daily-revenue-test
  (testing "days follow the given time zone"
    (is (= {(LocalDate/parse "2026-03-02") 10189
            (LocalDate/parse "2026-03-03") 3422
            (LocalDate/parse "2026-03-04") 4980}
           (report/daily-revenue orders "Europe/Amsterdam")))
    (is (= {(LocalDate/parse "2026-03-02") 13611
            (LocalDate/parse "2026-03-04") 4980}
           (report/daily-revenue orders "UTC"))))
  (is (= {} (report/daily-revenue [] "UTC"))))

(deftest csv-lines-test
  (let [lines (report/csv-lines orders)]
    (is (= 6 (count lines)))
    (is (= "order-id,status,created-at,customer,units,subtotal,discount,tax,shipping,total"
           (first lines)))
    (is (= "ORD-1,paid,2026-03-02T10:00:00Z,ord-1@example.com,3,88.93 EUR,0.00 EUR,8.01 EUR,4.95 EUR,101.89 EUR"
           (second lines))))
  (testing "fields with commas or quotes are quoted"
    (let [tricky (assoc-in (first orders) [:order/customer :email] "\"Ada\", Countess <ada@example.com>")]
      (is (str/includes? (second (report/csv-lines [tricky]))
                         ",\"\"\"Ada\"\", Countess <ada@example.com>\","))))
  (testing "no orders: just the header"
    (is (= 1 (count (report/csv-lines []))))))

(deftest csv-separator-test
  (let [lines (report/csv-lines orders {:separator ";"})]
    (is (= 6 (count lines)))
    (is (= "order-id;status;created-at;customer;units;subtotal;discount;tax;shipping;total"
           (first lines)))
    (is (= "ORD-1;paid;2026-03-02T10:00:00Z;ord-1@example.com;3;88.93 EUR;0.00 EUR;8.01 EUR;4.95 EUR;101.89 EUR"
           (second lines))))
  (testing "a field is quoted when it contains the separator in use"
    (let [tricky (assoc-in (first orders) [:order/customer :email] "Ada; Countess <ada@example.com>")]
      (is (str/includes? (second (report/csv-lines [tricky] {:separator ";"}))
                         ";\"Ada; Countess <ada@example.com>\";"))
      (is (str/includes? (second (report/csv-lines [tricky]))
                         ",Ada; Countess <ada@example.com>,")))))

(deftest write-csv-test
  (let [file (File/createTempFile "orders" ".csv")]
    (try
      (is (= 6 (report/write-csv! file orders)))
      (is (= (report/csv-lines orders) (str/split-lines (slurp file))))
      (testing "with a separator"
        (is (= 6 (report/write-csv! file orders {:separator "\t"})))
        (is (= (report/csv-lines orders {:separator "\t"}) (str/split-lines (slurp file))))
        (is (str/starts-with? (slurp file) "order-id\tstatus\tcreated-at\t")))
      (finally
        (.delete file)))))
