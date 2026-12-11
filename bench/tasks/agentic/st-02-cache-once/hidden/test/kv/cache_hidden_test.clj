(ns kv.cache-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [kv.cache :as cache]))

(defn- root-cause ^Throwable [^Throwable t]
  (if-let [c (.getCause t)] (recur c) t))

(deftest loader-runs-once-under-contention
  (dotimes [_ 5]
    (let [c (cache/new-cache)
          calls (atom 0)
          start (promise)
          loader (fn [k] (swap! calls inc) (Thread/sleep 40) [k :loaded])
          futs (doall (repeatedly 32 #(future @start (cache/fetch! c :k loader))))]
      (deliver start true)
      (let [results (mapv #(deref % 5000 ::timeout) futs)]
        (is (= 1 @calls))
        (is (= #{[:k :loaded]} (set results)))))))

(deftest different-keys-do-not-block-each-other
  (let [c (cache/new-cache)
        gate (promise)
        slow-started (promise)
        slow (future (cache/fetch! c :slow (fn [_] (deliver slow-started true) @gate :slow-value)))]
    (is (true? (deref slow-started 2000 false)))
    (let [fast (future (cache/fetch! c :fast (fn [_] :fast-value)))]
      (is (= :fast-value (deref fast 2000 ::blocked)) "a load of another key must not wait for the slow one"))
    (deliver gate true)
    (is (= :slow-value (deref slow 2000 ::timeout)))))

(deftest waiters-get-the-in-flight-result
  (let [c (cache/new-cache)
        gate (promise)
        started (promise)
        calls (atom 0)
        loader (fn [_] (swap! calls inc) (deliver started true) @gate :v)
        first-caller (future (cache/fetch! c :k loader))
        _ (is (true? (deref started 2000 false)))
        second-caller (future (cache/fetch! c :k loader))]
    (Thread/sleep 50)
    (is (not (realized? second-caller)) "second caller waits for the load in flight")
    (deliver gate true)
    (is (= :v (deref first-caller 2000 ::timeout)))
    (is (= :v (deref second-caller 2000 ::timeout)))
    (is (= 1 @calls))))

(deftest failed-loads-are-not-cached
  (let [c (cache/new-cache)
        calls (atom 0)
        failing (fn [_] (swap! calls inc) (throw (ex-info "boom" {:n @calls})))]
    (testing "the exception reaches the caller"
      (let [thrown (try (cache/fetch! c :k failing) nil (catch Throwable t t))]
        (is (some? thrown))
        (is (= "boom" (.getMessage (root-cause thrown))))))
    (testing "nothing is cached"
      (is (= #{} (cache/cached-keys c)))
      (is (= ::none (cache/cached-value c :k ::none))))
    (testing "a later fetch tries again"
      (is (= :recovered (cache/fetch! c :k (fn [_] (swap! calls inc) :recovered))))
      (is (= 2 @calls))
      (is (= :recovered (cache/fetch! c :k failing)))
      (is (= 2 @calls)))))

(deftest concurrent-callers-all-see-a-failure
  (let [c (cache/new-cache)
        start (promise)
        failing (fn [_] (Thread/sleep 30) (throw (ex-info "boom" {})))
        futs (doall (repeatedly 8 #(future @start (try (cache/fetch! c :k failing) ::returned (catch Throwable _ ::threw)))))]
    (deliver start true)
    (is (= #{::threw} (set (map #(deref % 5000 ::timeout) futs))))
    (is (= #{} (cache/cached-keys c)))))

(deftest values-are-returned-as-is
  (let [c (cache/new-cache)]
    (is (= 42 (cache/fetch! c :n (constantly 42))))
    (is (= 42 (cache/cached-value c :n)))
    (is (= 42 (cache/cached-value c :n ::none)))
    (is (nil? (cache/fetch! c :nothing (constantly nil))))
    (is (nil? (cache/cached-value c :nothing ::none)) "a cached nil is returned, not the not-found value")
    (is (= #{:n :nothing} (cache/cached-keys c)))))

(deftest invalidate-forces-reload
  (let [c (cache/new-cache)
        calls (atom 0)
        loader (fn [_] (swap! calls inc))]
    (is (= 1 (cache/fetch! c :k loader)))
    (cache/invalidate! c :k)
    (is (= 2 (cache/fetch! c :k loader)))
    (is (= 2 (cache/fetch! c :k loader)))))
