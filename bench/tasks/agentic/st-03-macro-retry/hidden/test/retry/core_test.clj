(ns retry.core-test
  (:require [clojure.test :refer [deftest is]]
            [retry.core :refer [with-retry]]))

(deftest returns-the-value-of-the-body
  (is (= 42 (with-retry {} 42)))
  (is (nil? (with-retry {} nil))))

(deftest retries-until-the-body-succeeds
  (let [calls (atom 0)]
    (is (= :ok (with-retry {:max-attempts 5}
                 (when (< (swap! calls inc) 3)
                   (throw (ex-info "flaky" {})))
                 :ok)))
    (is (= 3 @calls))))

(deftest gives-up-after-max-attempts
  (let [calls (atom 0)]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"always"
                          (with-retry {:max-attempts 4}
                            (swap! calls inc)
                            (throw (ex-info "always" {})))))
    (is (= 4 @calls))))
