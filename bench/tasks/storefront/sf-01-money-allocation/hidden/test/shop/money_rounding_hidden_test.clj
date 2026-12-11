(ns shop.money-rounding-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.cart :as cart]
            [shop.catalog :as catalog]
            [shop.config :as config]
            [shop.money :as money]
            [shop.orders :as orders]
            [shop.pricing :as pricing]
            [shop.report :as report]
            [shop.test-support :as support :refer [eur thrown-type]])
  (:import (java.math BigDecimal RoundingMode)))

(def shop-config (config/load-config))
(def shop-catalog (catalog/load-catalog))

(defn- amounts [moneys]
  (mapv :amount moneys))

(defn- split
  "The amounts of (allocate amount ratios)."
  [amount ratios]
  (amounts (money/allocate (eur amount) ratios)))

;; An independent statement of the allocation rule: every part is its
;; proportional share rounded towards zero; the cents left over go, one each,
;; to the parts with the largest remainders, earlier parts first on a tie; a
;; negative amount is the mirror image of the positive one.
(defn- expected-split
  [amount ratios]
  (let [total (reduce + ratios)
        magnitude (abs amount)
        parts (vec (map-indexed (fn [i ratio]
                                  {:i i
                                   :base (quot (* magnitude ratio) total)
                                   :remainder (rem (* magnitude ratio) total)})
                                ratios))
        leftover (- magnitude (reduce + (map :base parts)))
        winners (loop [candidates parts
                       winners #{}]
                  (if (= leftover (count winners))
                    winners
                    (let [best (reduce (fn [a b] (if (> (:remainder b) (:remainder a)) b a))
                                       candidates)]
                      (recur (remove #(= (:i best) (:i %)) candidates)
                             (conj winners (:i best))))))]
    (mapv (fn [{:keys [i base]}]
            (* (if (neg? amount) -1 1)
               (if (winners i) (inc base) base)))
          parts)))

(def ratio-vectors
  [[1 1 1]
   [1 1]
   [2 1]
   [1 2 3]
   [1 1 1 1 1 1 1]
   [5 0 5]
   [0 3 0 3 3]
   [7 7 3 3 1]
   [1 4 1]
   [3999 1999 1999]
   [4950 1999 1999]
   [4900 3700 6400]
   [4950 4950 1999 1999]])

(deftest leftover-cents-go-one-each-to-the-largest-remainders
  (testing "several cents left over, equal remainders"
    (is (= [67 67 66] (split 200 [1 1 1])))
    (is (= [167 167 166] (split 500 [1 1 1])))
    (is (= [17 17 17 17 16 16] (split 100 [1 1 1 1 1 1])))
    (is (= [1 1 1 1 1 0 0] (split 5 [1 1 1 1 1 1 1])))
    (is (= [3 0 3 2] (split 8 [1 0 1 1]))))
  (testing "the examples from the orders that were reported"
    (is (= [495 200 200] (split 895 [4950 1999 1999])))
    (is (= [327 247 426] (split 1000 [4900 3700 6400])))
    (is (= [400 200 200] (split 800 [3999 1999 1999])))
    (is (= [495 495 200 200] (split 1390 [4950 4950 1999 1999]))))
  (testing "larger remainders come before smaller ones, whatever their position"
    (is (= [400 400] (split 800 [3999 3998])))
    (is (= [1 3 6] (split 10 [1 3 5])))
    (is (= [14 14 14 29 29] (split 100 [1 1 1 2 2])))
    (is (= [29 29 14 14 14] (split 100 [2 2 1 1 1]))))
  (testing "earlier parts first when remainders tie"
    (is (= [34 33 33] (split 100 [1 1 1])))
    (is (= [3 5 2] (split 10 [1 2 1])))
    (is (= [1 1 0] (split 2 [1 4 1])))
    (is (= [1 0 0] (split 1 [1 1 1])))))

(deftest allocation-follows-the-rule-for-all-amounts
  (doseq [ratios ratio-vectors]
    (let [mismatches (for [amount (range 0 421)
                           :let [expected (expected-split amount ratios)
                                 actual (split amount ratios)]
                           :when (not= expected actual)]
                       {:amount amount :expected expected :actual actual})]
      (is (empty? (take 5 mismatches)) (str "ratios " ratios)))))

(deftest allocation-never-loses-or-invents-a-cent
  (doseq [ratios ratio-vectors
          amount [-12345 -421 -200 -3 -1 0 1 2 3 7 99 200 1000 9999 12345 1000003]]
    (let [parts (split amount ratios)]
      (is (= amount (reduce + parts)) (str amount " over " ratios " gave " parts))
      (is (= (count ratios) (count parts))))))

(deftest negative-amounts-are-split-like-positive-ones
  (is (= [-34 -33 -33] (split -100 [1 1 1])))
  (is (= [-67 -67 -66] (split -200 [1 1 1])))
  (is (= [-667 -333] (split -1000 [2 1])))
  (is (= [-400 -400] (split -800 [3999 3998])))
  (is (= [-495 -200 -200] (split -895 [4950 1999 1999])))
  (is (= [-327 -247 -426] (split -1000 [4900 3700 6400])))
  (is (= [-100 0] (split -100 [1 0])))
  (testing "always the mirror image"
    (doseq [ratios ratio-vectors]
      (let [mismatches (for [amount (range 1 421)
                             :let [positive (split amount ratios)
                                   negative (split (- amount) ratios)]
                             :when (not= (mapv - positive) negative)]
                         {:amount amount :positive positive :negative negative})]
        (is (empty? (take 5 mismatches)) (str "ratios " ratios))))))

(deftest allocation-keeps-working-as-before
  (is (= [(eur 34) (eur 33) (eur 33)] (money/allocate (eur 100) [1 1 1])))
  (is (= [(eur 667) (eur 333)] (money/allocate (eur 1000) [2 1])))
  (is (= [(eur 100) (eur 0)] (money/allocate (eur 100) [1 0])))
  (is (= [(eur 0) (eur 0) (eur 0)] (money/allocate (eur 0) [1 2 3])))
  (is (= [(money/money 67 :USD) (money/money 67 :USD) (money/money 66 :USD)]
         (money/allocate (money/money 200 :USD) [1 1 1])))
  (is (vector? (money/allocate (eur 200) [1 1 1])))
  (is (= [(eur 200)] (money/allocate (eur 200) [5])))
  (is (= :money/invalid-ratios (thrown-type (money/allocate (eur 100) [0 0]))))
  (is (= :money/invalid-ratios (thrown-type (money/allocate (eur 100) [])))))

;; Rounding

(defn- half-away-from-zero
  "amount * numerator / denominator, rounded to the nearest integer with ties
  away from zero."
  [amount numerator denominator]
  (-> (BigDecimal. (biginteger (* amount numerator)))
      (.divide (BigDecimal. (biginteger denominator)) 0 RoundingMode/HALF_UP)
      .longValueExact))

(deftest half-cents-round-away-from-zero-for-negative-amounts
  (testing "multiply"
    (is (= (eur -3) (money/multiply (eur -5) 1/2)))
    (is (= (eur -1) (money/multiply (eur -1) 1/2)))
    (is (= (eur -2) (money/multiply (eur -3) 1/2)))
    (is (= (eur -1000) (money/multiply (eur -3998) 0.25))))
  (testing "percentage"
    (is (= (eur -167) (money/percentage (eur -1850) 9)))
    (is (= (eur -221) (money/percentage (eur -2450) 9)))
    (is (= (eur -11) (money/percentage (eur -50) 21)))
    (is (= (eur -1040) (money/percentage (eur -4950) 21))))
  (testing "a negative factor"
    (is (= (eur -3) (money/multiply (eur 5) -1/2)))
    (is (= (eur -167) (money/multiply (eur 1850) -0.09)))
    (is (= (eur 3) (money/multiply (eur -5) -1/2)))))

(deftest negative-amounts-that-are-not-on-a-half-cent
  (is (= (eur -333) (money/multiply (eur -1000) 1/3)))
  (is (= (eur -667) (money/multiply (eur -1000) 2/3)))
  (is (= (eur -420) (money/multiply (eur -1999) 0.21)))
  (is (= (eur -31) (money/percentage (eur -250) 12.5)))
  (is (= (eur -360) (money/percentage (eur -3999) 9)))
  (is (= (eur -5997) (money/multiply (eur -1999) 3)))
  (is (= (eur -1999) (money/multiply (eur 1999) -1)))
  (is (= (eur 0) (money/multiply (eur -1) 1/3)))
  (is (= (eur 0) (money/multiply (eur 0) 1/2))))

(deftest positive-amounts-round-as-before
  (is (= (eur 3) (money/multiply (eur 5) 1/2)))
  (is (= (eur 1) (money/multiply (eur 1) 1/2)))
  (is (= (eur 167) (money/percentage (eur 1850) 9)))
  (is (= (eur 1000) (money/percentage (eur 3998) 25)))
  (is (= (eur 333) (money/multiply (eur 1000) 1/3)))
  (is (= (eur 667) (money/multiply (eur 1000) 2/3)))
  (is (= (eur 420) (money/multiply (eur 1999) 0.21)))
  (is (= (eur 31) (money/percentage (eur 250) 12.5)))
  (is (= (eur 5997) (money/multiply (eur 1999) 3))))

(deftest rounding-is-symmetric-and-to-the-nearest-cent
  (doseq [[numerator denominator] [[1 2] [1 3] [2 3] [1 4] [3 4] [1 8] [9 100] [21 100]
                                   [7 100] [19 100] [3 2] [7 4] [1 200]]]
    (let [factor (/ numerator denominator)
          mismatches (for [amount (range -420 421)
                           :let [expected (half-away-from-zero amount numerator denominator)
                                 actual (:amount (money/multiply (eur amount) factor))]
                           :when (not= expected actual)]
                       {:amount amount :expected expected :actual actual})]
      (is (empty? (take 5 mismatches)) (str "factor " factor))))
  (testing "percentages"
    (doseq [percent [6 7 9 19 21 50]]
      (let [mismatches (for [amount (range -420 421)
                             :let [expected (half-away-from-zero amount percent 100)
                                   actual (:amount (money/percentage (eur amount) percent))]
                             :when (not= expected actual)]
                         {:amount amount :expected expected :actual actual})]
        (is (empty? (take 5 mismatches)) (str percent "%"))))))

;; Through pricing and orders

(defn- quote-for
  [items options]
  (pricing/quote-cart shop-config shop-catalog {:items items} options))

(def ten-percent
  [{:discount/type :discount/percentage :percent 10}])

(deftest discount-is-split-correctly-over-three-lines
  (testing "a hoodie and two identical T-shirt lines, 10% off"
    (let [quoted (quote-for {"HOODIE-M" 1 "TSHIRT-L" 1 "TSHIRT-M" 1} {:discounts ten-percent})]
      (is (= ["HOODIE-M" "TSHIRT-L" "TSHIRT-M"] (mapv :sku (:lines quoted))))
      (is (= [(eur 4455) (eur 1799) (eur 1799)] (mapv :net-total (:lines quoted))))
      (is (= {:subtotal (eur 8948)
              :discount (eur 895)
              :tax (eur 1692)
              :shipping (eur 495)
              :total (eur 10240)}
             (dissoc quoted :lines)))))
  (testing "the same cart shipped to Germany"
    (let [quoted (quote-for {"HOODIE-M" 1 "TSHIRT-L" 1 "TSHIRT-M" 1} {:discounts ten-percent :region :de})]
      (is (= [(eur 4455) (eur 1799) (eur 1799)] (mapv :net-total (:lines quoted))))
      (is (= (eur 1530) (:tax quoted)))
      (is (= (eur 10478) (:total quoted)))))
  (testing "a fixed discount of 10.00 on three lines"
    (let [quoted (quote-for {"BOOK-GEB" 2 "COFFEE-1KG" 2 "KETTLE" 1}
                            {:discounts [{:discount/type :discount/fixed :amount 1000}]})]
      (is (= [(eur 4573) (eur 3453) (eur 5974)] (mapv :net-total (:lines quoted))))
      (is (= {:subtotal (eur 15000)
              :discount (eur 1000)
              :tax (eur 1978)
              :shipping (eur 695)
              :total (eur 16673)}
             (dissoc quoted :lines)))))
  (testing "a book and two identical T-shirt lines"
    (let [quoted (quote-for {"BOOK-CLJ" 1 "TSHIRT-L" 1 "TSHIRT-M" 1} {:discounts ten-percent})]
      (is (= [(eur 3599) (eur 1799) (eur 1799)] (mapv :net-total (:lines quoted))))
      (is (= (eur 8772) (:total quoted)))))
  (testing "four lines, two pairs of equal value"
    (let [quoted (quote-for {"CABLE-USBC" 5 "HOODIE-M" 1 "TSHIRT-L" 1 "TSHIRT-M" 1} {:discounts ten-percent})]
      (is (= [(eur 4455) (eur 4455) (eur 1799) (eur 1799)] (mapv :net-total (:lines quoted))))
      (is (= (eur 2628) (:tax quoted)))
      (is (= (eur 15631) (:total quoted))))))

(deftest net-totals-always-add-up-to-subtotal-minus-discount
  (doseq [items [{"HOODIE-M" 1 "TSHIRT-L" 1 "TSHIRT-M" 1}
                 {"BOOK-GEB" 2 "COFFEE-1KG" 2 "KETTLE" 1}
                 {"KETTLE" 3 "KEYBOARD" 1 "LAMP-DESK" 1}
                 {"CABLE-USBC" 5 "HOODIE-M" 1 "TSHIRT-L" 1 "TSHIRT-M" 1}
                 {"CHOC-BAR" 3 "TEA-100" 1 "MUG-STONE" 2 "SOCKS-3PK" 1 "GIFT-CARD" 1}
                 {"TSHIRT-L" 2 "TSHIRT-M" 2 "SOCKS-3PK" 1 "CHOC-BAR" 7}]
          discount (concat (for [percent [5 10 15 20 25 33]]
                             {:discount/type :discount/percentage :percent percent})
                           (for [amount [1 2 3 200 250 500 1000]]
                             {:discount/type :discount/fixed :amount amount}))]
    (let [{:keys [lines subtotal discount]} (quote-for items {:discounts [discount]})
          line-totals (mapv (comp :amount :line-total) lines)
          net-totals (mapv (comp :amount :net-total) lines)]
      (is (= (- (:amount subtotal) (:amount discount)) (reduce + net-totals))
          (str "net totals " net-totals " of " items))
      (is (= (mapv - line-totals (expected-split (:amount discount) line-totals)) net-totals)
          (str "net totals of " items)))))

(deftest orders-carry-the-corrected-net-totals
  (let [system (support/test-system)
        order (orders/place-order system {:cart {:items {"HOODIE-M" 1 "TSHIRT-L" 1 "TSHIRT-M" 1}}
                                          :customer {:name "Ada Lovelace" :email "ada@example.com"}
                                          :discounts ten-percent})]
    (is (= [(eur 4455) (eur 1799) (eur 1799)] (mapv :net-total (:order/lines order))))
    (is (= {:subtotal (eur 8948)
            :discount (eur 895)
            :tax (eur 1692)
            :shipping (eur 495)
            :total (eur 10240)}
           (:order/totals order)))
    (orders/apply-event! system (:order/id order) {:event/type :pay})
    (is (= {:apparel 8053} (report/sales-by-category (orders/all-orders system))))))

(deftest tax-on-credit-lines-mirrors-the-invoice
  (let [lines (cart/lines shop-catalog {:items {"COFFEE-1KG" 1}})
        credit (mapv #(update-in % [:line-total :amount] -) lines)]
    (is (= (eur 167) (pricing/tax shop-config :nl lines)))
    (is (= (eur -167) (pricing/tax shop-config :nl credit)))
    (is (= (eur -130) (pricing/tax shop-config :de credit))))
  (testing "for every product and region"
    (doseq [region [:nl :de :be :uk]
            product (catalog/products shop-catalog)
            qty [1 3]]
      (let [lines (cart/lines shop-catalog {:items {(:sku product) qty}})
            credit (mapv #(update-in % [:line-total :amount] -) lines)
            charged (:amount (pricing/tax shop-config region lines))]
        (is (= (- charged) (:amount (pricing/tax shop-config region credit)))
            (str qty " x " (:sku product) " in " region))))))
