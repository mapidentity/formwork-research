(ns kv.cache-test
  (:require [clojure.test :refer [deftest is testing]]
            [kv.cache :as cache]))

(deftest fetch-loads-once-per-key
  (let [c (cache/new-cache)
        calls (atom [])
        loader (fn [k] (swap! calls conj k) (str "value-" (name k)))]
    (is (= "value-a" (cache/fetch! c :a loader)))
    (is (= "value-a" (cache/fetch! c :a loader)))
    (is (= "value-b" (cache/fetch! c :b loader)))
    (is (= [:a :b] @calls))))

(deftest nil-values-are-cached
  (let [c (cache/new-cache)
        calls (atom 0)
        loader (fn [_] (swap! calls inc) nil)]
    (is (nil? (cache/fetch! c :a loader)))
    (is (nil? (cache/fetch! c :a loader)))
    (is (= 1 @calls))))

(deftest invalidate-and-inspect
  (let [c (cache/new-cache)]
    (cache/fetch! c :a (constantly 1))
    (cache/fetch! c :b (constantly 2))
    (is (= #{:a :b} (cache/cached-keys c)))
    (is (= 1 (cache/cached-value c :a)))
    (is (= ::none (cache/cached-value c :zzz ::none)))
    (testing "invalidate! forgets the key"
      (is (nil? (cache/invalidate! c :a)))
      (is (= #{:b} (cache/cached-keys c))))))
