(ns rules.operators-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [rules.engine :as rules]))

(def facts
  {:user {:name "Ada" :age 36 :country "NL" :roles [:admin :dev]}
   :order {:total 120
           :lines [{:sku "A1" :qty 2 :price 10}
                   {:sku "B7" :qty 12 :price 5}
                   {:sku "C3" :qty 1 :price 40}]}})

(deftest between-evaluate
  (is (true? (:pass? (rules/evaluate facts [:between [:user :age] 18 65]))))
  (is (true? (:pass? (rules/evaluate facts [:between [:user :age] 36 36]))) "bounds are inclusive")
  (is (true? (:pass? (rules/evaluate facts [:between [:user :age] 36 40]))))
  (is (true? (:pass? (rules/evaluate facts [:between [:user :age] 30 36]))))
  (is (false? (:pass? (rules/evaluate facts [:between [:user :age] 37 65]))))
  (is (false? (:pass? (rules/evaluate facts [:between [:user :age] 0 35.5]))))
  (is (false? (:pass? (rules/evaluate facts [:between [:user :name] 0 100]))) "non-numbers never pass")
  (is (false? (:pass? (rules/evaluate facts [:between [:user :missing] 0 100]))))
  (is (= {:pass? true :trace [{:rule [:between [:order :total] 100 200] :pass? true :actual 120}]}
         (rules/evaluate facts [:between [:order :total] 100 200]))))

(deftest in-evaluate
  (is (true? (:pass? (rules/evaluate facts [:in [:user :country] ["NL" "BE"]]))))
  (is (false? (:pass? (rules/evaluate facts [:in [:user :country] ["DE" "FR"]]))))
  (is (false? (:pass? (rules/evaluate facts [:in [:user :country] []]))))
  (is (false? (:pass? (rules/evaluate facts [:in [:user :missing] ["NL"]]))))
  (is (true? (:pass? (rules/evaluate facts [:in [:order :lines 0 :qty] [1 2 3]]))))
  (is (= {:pass? false :trace [{:rule [:in [:user :country] ["DE"]] :pass? false :actual "NL"}]}
         (rules/evaluate facts [:in [:user :country] ["DE"]]))))

(deftest any-evaluate
  (testing "passes on the first matching element and stops there"
    (is (= {:pass? true
            :trace [{:rule [:> [:qty] 10] :pass? false :actual 2}
                    {:rule [:> [:qty] 10] :pass? true :actual 12}]}
           (rules/evaluate facts [:any [:order :lines] [:> [:qty] 10]]))))
  (testing "fails after trying every element"
    (is (= {:pass? false
            :trace [{:rule [:= [:sku] "ZZ"] :pass? false :actual "A1"}
                    {:rule [:= [:sku] "ZZ"] :pass? false :actual "B7"}
                    {:rule [:= [:sku] "ZZ"] :pass? false :actual "C3"}]}
           (rules/evaluate facts [:any [:order :lines] [:= [:sku] "ZZ"]]))))
  (testing "compound sub-rules"
    (is (true? (:pass? (rules/evaluate facts [:any [:order :lines] [:and [:between [:qty] 1 5] [:>= [:price] 40]]]))))
    (is (false? (:pass? (rules/evaluate facts [:any [:order :lines] [:and [:> [:qty] 10] [:> [:price] 5]]])))))
  (testing "not a collection"
    (is (= {:pass? false :trace []} (rules/evaluate facts [:any [:order :total] [:exists [:sku]]])))
    (is (= {:pass? false :trace []} (rules/evaluate facts [:any [:order :missing] [:exists [:sku]]])))
    (is (= {:pass? false :trace []} (rules/evaluate {:order {:lines []}} [:any [:order :lines] [:exists [:sku]]]))))
  (testing "nested inside other rules"
    (is (true? (:pass? (rules/evaluate facts [:and [:in [:user :country] ["NL"]]
                                              [:not [:any [:order :lines] [:> [:qty] 100]]]]))))))

(deftest validate-new-operators
  (is (= [] (rules/validate [:between [:user :age] 18 65])))
  (is (= [] (rules/validate [:in [:user :country] ["NL" "BE"]])))
  (is (= [] (rules/validate [:any [:order :lines] [:> [:qty] 10]])))
  (is (= [] (rules/validate [:and [:between [:a] 1 2] [:or [:in [:b] [1]] [:any [:c] [:exists [:d]]]]])))
  (testing "arity"
    (is (= ["between takes 3 arguments in [:between [:user :age] 18]"] (rules/validate [:between [:user :age] 18])))
    (is (= ["in takes 2 arguments in [:in [:user :country]]"] (rules/validate [:in [:user :country]])))
    (is (= ["any takes 2 arguments in [:any [:order :lines]]"] (rules/validate [:any [:order :lines]]))))
  (testing "argument checks report a problem"
    (is (= 1 (count (rules/validate [:between [:user :age] "18" 65]))))
    (is (= 1 (count (rules/validate [:between [:user :age] 18 nil]))))
    (is (= 1 (count (rules/validate [:in [:user :country] "NL"]))))
    (is (= 1 (count (rules/validate [:in [:user :country] #{"NL"}]))))
    (is (= ["path must be a non-empty vector in [:between :age 1 2]"] (rules/validate [:between :age 1 2])))
    (is (= ["path must be a non-empty vector in [:in [] [1]]"] (rules/validate [:in [] [1]])))
    (is (= ["path must be a non-empty vector in [:any :lines [:exists [:sku]]]"] (rules/validate [:any :lines [:exists [:sku]]]))))
  (testing "problems of :any's sub-rule are reported"
    (is (= ["unknown operator :wat in [:wat [:a] 1]"] (rules/validate [:any [:order :lines] [:wat [:a] 1]])))
    (is (= ["> needs a number to compare with in [:> [:qty] \"x\"]"] (rules/validate [:any [:order :lines] [:> [:qty] "x"]]))))
  (testing "invalid new-style rules are rejected by evaluate"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Invalid rule" (rules/evaluate facts [:between [:user :age] 18])))))

(deftest describe-and-explain
  (is (= "user.age between 18 and 65" (rules/describe [:between [:user :age] 18 65])))
  (is (= "user.country in [\"NL\" \"BE\"]" (rules/describe [:in [:user :country] ["NL" "BE"]])))
  (is (= "order.lines.0.qty in [1 2]" (rules/describe [:in [:order :lines 0 :qty] [1 2]])))
  (is (= ["✓ user.age between 18 and 65 (actual: 36)"
          "✗ user.country in [\"DE\"] (actual: \"NL\")"]
         (rules/explain facts [:and [:between [:user :age] 18 65] [:in [:user :country] ["DE"]]])))
  (is (= ["✗ qty > 10 (actual: 2)" "✓ qty > 10 (actual: 12)"]
         (rules/explain facts [:any [:order :lines] [:> [:qty] 10]]))))

(deftest matching-with-new-operators
  (is (= [:bulk-line :working-age]
         (rules/matching {:working-age [:between [:user :age] 18 67]
                          :bulk-line [:any [:order :lines] [:>= [:qty] 10]]
                          :nordic [:in [:user :country] ["SE" "NO" "DK" "FI"]]}
                         facts))))
