(ns rules.engine-test
  (:require [clojure.test :refer [deftest is testing]]
            [rules.engine :as rules]))

(def facts
  {:user {:name "Ada" :age 36 :country "NL" :email "ada@example.com"}
   :order {:total 120 :lines [{:sku "A1" :qty 2} {:sku "B7" :qty 12}]}})

(deftest validate-test
  (is (= [] (rules/validate [:and [:= [:user :country] "NL"] [:> [:order :total] 100]])))
  (is (= ["> needs a number to compare with in [:> [:order :total] \"100\"]"]
         (rules/validate [:> [:order :total] "100"])))
  (is (= ["not takes 1 argument in [:not]"] (rules/validate [:not])))
  (is (= ["unknown operator :wat in [:wat [:a] 1]"] (rules/validate [:wat [:a] 1])))
  (is (= ["path must be a non-empty vector in [:exists :user]"] (rules/validate [:exists :user])))
  (is (= ["invalid regular expression in [:matches [:user :email] \"(\"]"]
         (rules/validate [:matches [:user :email] "("]))))

(deftest evaluate-test
  (is (true? (:pass? (rules/evaluate facts [:and [:= [:user :country] "NL"] [:>= [:user :age] 18]]))))
  (is (false? (:pass? (rules/evaluate facts [:< [:order :total] 100]))))
  (is (true? (:pass? (rules/evaluate facts [:= [:order :lines 1 :sku] "B7"]))))
  (is (true? (:pass? (rules/evaluate facts [:matches [:user :email] "@example\\.com$"]))))
  (is (true? (:pass? (rules/evaluate facts [:not [:exists [:user :phone]]]))))
  (testing "trace"
    (is (= [{:rule [:= [:user :country] "BE"] :pass? false :actual "NL"}]
           (:trace (rules/evaluate facts [:and [:= [:user :country] "BE"] [:> [:user :age] 18]]))))
    (is (= [{:rule [:= [:user :country] "BE"] :pass? false :actual "NL"}
            {:rule [:> [:user :age] 18] :pass? true :actual 36}]
           (:trace (rules/evaluate facts [:or [:= [:user :country] "BE"] [:> [:user :age] 18] [:exists [:user :name]]])))))
  (testing "invalid rules are rejected"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Invalid rule" (rules/evaluate facts [:wat])))))

(deftest explain-test
  (is (= ["✓ user.country = \"NL\" (actual: \"NL\")"
          "✗ order.total < 100 (actual: 120)"]
         (rules/explain facts [:and [:= [:user :country] "NL"] [:< [:order :total] 100]]))))

(deftest matching-test
  (is (= [:adult :big-order]
         (rules/matching {:adult [:>= [:user :age] 18]
                          :belgian [:= [:user :country] "BE"]
                          :big-order [:> [:order :total] 100]}
                         facts))))
