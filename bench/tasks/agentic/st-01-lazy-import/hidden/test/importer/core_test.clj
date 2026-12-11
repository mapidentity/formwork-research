(ns importer.core-test
  (:require [clojure.test :refer [deftest is testing]]
            [importer.core :as core]))

(deftest parse-line-test
  (testing "well-formed lines"
    (is (= {:id 7 :name "Ada" :email "ada@example.com"}
           (core/parse-line "7, Ada, Ada@Example.com"))))
  (testing "malformed lines"
    (is (nil? (core/parse-line "7,Ada")))
    (is (nil? (core/parse-line "7,Ada,not-an-email")))))
