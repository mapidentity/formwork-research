(ns retry.retry-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [retry.core :as retry :refer [with-retry]]))

(deftest falsey-values-are-returned
  (is (false? (with-retry {} false)))
  (is (nil? (with-retry {:max-attempts 1} nil))))

(deftest default-max-attempts-is-three
  (let [calls (atom 0)]
    (is (thrown? Exception (with-retry {} (swap! calls inc) (throw (Exception. "x")))))
    (is (= 3 @calls))))

(deftest only-matching-exceptions-are-retried
  (let [calls (atom 0)]
    (is (thrown? IllegalStateException
                 (with-retry {:retry-on java.io.IOException}
                   (swap! calls inc)
                   (throw (IllegalStateException. "no")))))
    (is (= 1 @calls)))
  (let [calls (atom 0)]
    (is (= :ok (with-retry {:retry-on java.io.IOException}
                 (when (= 1 (swap! calls inc))
                   (throw (java.io.IOException. "io")))
                 :ok)))
    (is (= 2 @calls))))

(deftest options-are-evaluated-once
  (let [evals (atom 0)
        calls (atom 0)]
    (is (thrown? Exception
                 (with-retry (do (swap! evals inc) {:max-attempts 4})
                   (swap! calls inc)
                   (throw (Exception. "x")))))
    (is (= 4 @calls))
    (is (= 1 @evals))))

(deftest body-sees-its-own-locals
  (let [attempt 5
        result :mine
        e "outer e"
        opts :outer-opts]
    (is (= [5 :mine "outer e" :outer-opts]
           (with-retry {} [attempt result e opts]))))
  (testing "also after a retry"
    (let [attempt 5
          calls (atom 0)]
      (is (= 5 (with-retry {}
                 (when (= 1 (swap! calls inc)) (throw (ex-info "once" {})))
                 attempt))))))

(deftest multiple-body-forms
  (let [log (atom [])]
    (is (= :last (with-retry {}
                   (swap! log conj :a)
                   (swap! log conj :b)
                   :last)))
    (is (= [:a :b] @log))))

(deftest on-retry-is-called-before-each-retry
  (let [seen (atom [])
        calls (atom 0)]
    (is (= :done
           (with-retry {:max-attempts 3
                        :on-retry (fn [attempt ex] (swap! seen conj [attempt (ex-message ex)]))}
             (when (< (swap! calls inc) 3)
               (throw (ex-info (str "fail" @calls) {})))
             :done)))
    (is (= [[1 "fail1"] [2 "fail2"]] @seen))))

(deftest on-retry-is-not-called-when-giving-up
  (let [seen (atom [])]
    (is (thrown? Exception
                 (with-retry {:max-attempts 2
                              :on-retry (fn [attempt _] (swap! seen conj attempt))}
                   (throw (Exception. "always")))))
    (is (= [1] @seen)))
  (let [seen (atom [])]
    (is (thrown? IllegalStateException
                 (with-retry {:retry-on java.io.IOException
                              :on-retry (fn [attempt _] (swap! seen conj attempt))}
                   (throw (IllegalStateException. "not retried")))))
    (is (= [] @seen))))

(deftest waits-between-attempts
  (let [sleeps (atom [])
        calls (atom 0)]
    (with-redefs [retry/sleep (fn [ms] (swap! sleeps conj ms))]
      (is (= :ok (with-retry {:max-attempts 5 :delay-ms 250}
                   (when (< (swap! calls inc) 3) (throw (ex-info "flaky" {})))
                   :ok))))
    (is (= [250 250] @sleeps))))

(deftest no-delay-by-default
  (let [sleeps (atom [])
        calls (atom 0)]
    (with-redefs [retry/sleep (fn [ms] (swap! sleeps conj ms))]
      (is (= :ok (with-retry {}
                   (when (< (swap! calls inc) 2) (throw (ex-info "flaky" {})))
                   :ok))))
    (is (every? zero? @sleeps))))

(deftest sleep-is-a-public-function
  (is (fn? retry/sleep))
  (is (nil? (retry/sleep 0))))
