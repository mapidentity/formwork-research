(ns logstats.logstats-hidden-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [clojure.walk :as walk]
            [logstats.core :as stats]))

(deftest summarize-behaviour
  (is (= {} (stats/summarize [])))
  (is (= {} (stats/summarize nil)))
  (is (= {} (stats/summarize [{:action :ping :ms 1} {:user nil :action :ping :ms 2}])))
  (testing "works on lazy input"
    (is (= {"u" {:count 100 :total-ms 4950 :actions #{:a} :slowest {:action :a :ms 99}}}
           (stats/summarize (map (fn [i] {:user "u" :action :a :ms i}) (range 100))))))
  (testing "the earliest of equally slow entries is kept"
    (is (= {:action :first :ms 7}
           (get-in (stats/summarize [{:user "u" :action :first :ms 7}
                                     {:user "u" :action :second :ms 7}
                                     {:user "u" :action :third :ms 3}])
                   ["u" :slowest]))))
  (testing "values"
    (let [s (stats/summarize [{:user "a" :action :x :ms 5} {:user "b" :action :y :ms 0} {:user "a" :action :y :ms 9}])]
      (is (= {:count 2 :total-ms 14 :actions #{:x :y} :slowest {:action :y :ms 9}} (get s "a")))
      (is (= {:count 1 :total-ms 0 :actions #{:y} :slowest {:action :y :ms 0}} (get s "b")))
      (is (set? (get-in s ["a" :actions]))))))

(deftest top-users-behaviour
  (let [summary {"dan" {:total-ms 10} "amy" {:total-ms 30} "bea" {:total-ms 10} "cat" {:total-ms 20}}]
    (is (= ["amy" "cat" "bea" "dan"] (stats/top-users summary 10)))
    (is (= ["amy" "cat" "bea"] (stats/top-users summary 3)))
    (is (= ["amy"] (stats/top-users summary 1)))
    (is (= [] (stats/top-users summary 0)))
    (is (= [] (stats/top-users {} 3)))))

(def ^:private banned
  '#{atom swap! reset! swap-vals! reset-vals! volatile! vswap! vreset! while nth aget aset
     ref ref-set alter commute agent send send-off dotimes})

(defn- read-forms [path]
  (with-open [rdr (java.io.PushbackReader. (io/reader path))]
    (doall (take-while #(not= ::eof %) (repeatedly #(read {:eof ::eof} rdr))))))

(deftest no-mutable-state-or-index-loops
  (let [symbols (->> (read-forms "src/logstats/core.clj")
                     (tree-seq coll? seq)
                     (filter symbol?)
                     (map (comp symbol name))
                     set)]
    (doseq [sym (sort banned)]
      (is (not (contains? symbols sym)) (str "`" sym "` should not be needed here")))))
