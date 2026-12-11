(ns hello.core-test
  (:require [clojure.test :refer [deftest is]]
            [hello.core :as core]))

(deftest greet-test
  (is (= "Hello, World!" (core/greet "World"))))

(deftest greet-blank-test
  (is (= "Hello, stranger!" (core/greet nil)))
  (is (= "Hello, stranger!" (core/greet "  "))))
