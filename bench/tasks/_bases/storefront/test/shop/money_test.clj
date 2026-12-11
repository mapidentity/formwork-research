(ns shop.money-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.money :as money]
            [shop.test-support :refer [eur thrown-type]]))

(deftest arithmetic-test
  (is (= (eur 1500) (money/add (eur 1000) (eur 500))))
  (is (= (eur 60) (money/add (eur 10) (eur 20) (eur 30))))
  (is (= (eur -500) (money/subtract (eur 500) (eur 1000))))
  (is (= (eur 60) (money/sum :EUR [(eur 10) (eur 20) (eur 30)])))
  (is (= (eur 0) (money/sum :EUR [])))
  (testing "amounts in different currencies cannot be combined"
    (is (= :money/currency-mismatch
           (thrown-type (money/add (eur 100) (money/money 100 :USD)))))
    (is (= :money/currency-mismatch
           (thrown-type (money/subtract (eur 100) (money/money 100 :USD)))))))

(deftest multiply-test
  (is (= (eur 5997) (money/multiply (eur 1999) 3)))
  (testing "fractions of a cent are rounded to the nearest cent"
    (is (= (eur 420) (money/multiply (eur 1999) 0.21)))
    (is (= (eur 333) (money/multiply (eur 1000) 1/3)))
    (is (= (eur 667) (money/multiply (eur 1000) 2/3))))
  (testing "half a cent is rounded up"
    (is (= (eur 3) (money/multiply (eur 5) 1/2)))))

(deftest percentage-test
  (is (= (eur 2100) (money/percentage (eur 10000) 21)))
  (is (= (eur 420) (money/percentage (eur 1999) 21)))
  (is (= (eur 31) (money/percentage (eur 250) 12.5))))

(deftest allocate-test
  (testing "no cent is lost"
    (is (= [(eur 34) (eur 33) (eur 33)] (money/allocate (eur 100) [1 1 1])))
    (is (= [(eur 667) (eur 333)] (money/allocate (eur 1000) [2 1]))))
  (testing "a zero ratio gets nothing"
    (is (= [(eur 100) (eur 0)] (money/allocate (eur 100) [1 0]))))
  (testing "ratios must add up to something"
    (is (= :money/invalid-ratios (thrown-type (money/allocate (eur 100) [0 0]))))))

(deftest parse-test
  (is (= (eur 1234) (money/parse "12.34 EUR")))
  (is (= (eur 1200) (money/parse "12 EUR")))
  (is (= (money/money -50 :USD) (money/parse "-0.5 USD")))
  (testing "anything else is not money"
    (is (nil? (money/parse "12.345 EUR")))
    (is (nil? (money/parse "EUR 12.34")))
    (is (nil? (money/parse nil)))))

(deftest format-money-test
  (is (= "12.34 EUR" (money/format-money (eur 1234))))
  (is (= "0.05 EUR" (money/format-money (eur 5))))
  (is (= "-0.05 EUR" (money/format-money (eur -5))))
  (testing "parse reads back what format-money writes"
    (doseq [amount [0 99 1999 -250]]
      (is (= (eur amount) (money/parse (money/format-money (eur amount))))))))
