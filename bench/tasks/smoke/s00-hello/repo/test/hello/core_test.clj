(ns hello.core-test
  (:require [clojure.test :refer [deftest is]]
            [hello.core :as core]))

(deftest greet-test
  (is (= "Hello, World!" (core/greet "World"))))
