(ns shop.rename-hidden-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [shop.http]
            [shop.system]
            [shop.util :as util]))

;; The old name is put together here so that this file does not contain it.
(def ^:private old-name (str "index" "-by"))
(def ^:private new-name "keyed-by")

(defn- util-var
  [var-name]
  (ns-resolve (the-ns 'shop.util) (symbol var-name)))

(defn- call
  "Calls the renamed helper through its var, so that this file still compiles
  when the var is missing."
  [& args]
  (if-let [v (util-var new-name)]
    (apply @v args)
    ::no-such-var))

(deftest helper-exists-under-the-new-name
  (let [v (util-var new-name)]
    (is (some? v) "shop.util/keyed-by exists")
    (when v
      (is (fn? @v))
      (is (contains? (ns-publics 'shop.util) (symbol new-name)) "it is public")
      (is (not (str/blank? (:doc (meta v)))) "it kept a docstring"))))

(deftest helper-behaves-as-before
  (is (= {1 {:id 1 :name "a"} 2 {:id 2 :name "b"}}
         (call :id [{:id 1 :name "a"} {:id 2 :name "b"}])))
  (is (= {} (call :id [])))
  (is (= {} (call :id nil)))
  (testing "the last item wins when keys collide"
    (is (= {1 {:id 1 :name "z"}}
           (call :id [{:id 1 :name "a"} {:id 1 :name "z"}])))
    (is (= {true 4 false 5} (call even? [1 2 3 4 5]))))
  (testing "any function will do as the key, any seqable as the collection"
    (is (= {:b [:a :b] :d [:c :d]} (call peek [[:a :b] [:c :d]])))
    (is (= {0 0 1 1 2 2} (call identity (range 3))))
    (is (= {"a" "a" "bb" "bb"} (call identity #{"a" "bb"})))
    (is (= {1 "a" 2 "bb"} (call count (list "a" "bb")))))
  (is (map? (call :id [{:id 1}]))))

(deftest old-name-is-gone
  (is (nil? (util-var old-name)) "shop.util has no var with the old name")
  (is (not (contains? (ns-interns 'shop.util) (symbol old-name))))
  (testing "and nothing refers to it"
    (doseq [ns-sym '[shop.catalog shop.pricing shop.events shop.orders shop.http shop.report]]
      (is (nil? (ns-resolve (the-ns ns-sym) (symbol old-name))) (str ns-sym)))))

(defn- files-under
  [dir]
  (->> (file-seq (io/file dir))
       (filter #(.isFile ^java.io.File %))
       (sort-by str)))

(defn- mentions?
  [file word]
  (str/includes? (slurp file) word))

(deftest old-name-is-not-mentioned-anywhere
  (doseq [file (concat (files-under "src") (files-under "test") [(io/file "AGENTS.md")])]
    (is (not (mentions? file old-name)) (str file " still mentions the old name"))))

(deftest callers-use-the-new-name
  (doseq [caller ["catalog" "pricing" "events" "orders" "http" "report"]]
    (let [file (io/file "src" "shop" (str caller ".clj"))]
      (is (.isFile file) (str file))
      (when (.isFile file)
        (is (mentions? file new-name) (str file " calls the helper by its new name")))))
  (testing "the definition"
    (is (mentions? (io/file "src" "shop" "util.clj") new-name))))

(deftest tests-and-docs-moved-along
  (let [util-test (io/file "test" "shop" "util_test.clj")]
    (is (.isFile util-test) "test/shop/util_test.clj is still there")
    (when (.isFile util-test)
      (is (mentions? util-test new-name) "and tests the helper under its new name")))
  (let [agents (io/file "AGENTS.md")]
    (is (.isFile agents))
    (when (.isFile agents)
      (is (mentions? agents new-name) "AGENTS.md lists the new name"))))

(deftest other-helpers-are-untouched
  (is (= 6 (util/sum-by :n [{:n 1} {:n 2} {:n 3}])))
  (is (= 0 (util/sum-by :n [])))
  (is (= {:a {:b 1 :c 3 :d 4}} (util/deep-merge {:a {:b 1 :c 2}} {:a {:c 3 :d 4}})))
  (is (= {:a [3]} (util/deep-merge {:a [1 2]} {:a [3]})))
  (is (= {} (util/deep-merge)))
  (is (= 42 (util/parse-long-safe "42")))
  (is (= -7 (util/parse-long-safe " -7 ")))
  (is (nil? (util/parse-long-safe nil)))
  (is (nil? (util/parse-long-safe "abc")))
  (is (= #{'deep-merge 'parse-long-safe 'sum-by (symbol new-name)}
         (set (keys (ns-publics 'shop.util))))
      "shop.util has the same public functions as before, one of them renamed"))
