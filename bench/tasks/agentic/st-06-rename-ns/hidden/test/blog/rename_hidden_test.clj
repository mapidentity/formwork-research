(ns blog.rename-hidden-test
  (:require [blog.core]
            [blog.plugins :as plugins]
            [blog.text :as text]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]))

(deftest new-namespace-has-the-renamed-functions
  (is (= "hello-world" (text/slugify "Hello, World!")))
  (is (= "a-b" (text/slugify "  a -- b  ")))
  (is (= "" (text/slugify nil)))
  (is (= "short" (text/truncate "short" 10)))
  (is (= "the quick…" (text/truncate "the quick brown fox" 12)))
  (is (= "abcd…" (text/truncate "abcdefghij" 5)))
  (is (= "Hello Big World" (text/title-case "hello  big WORLD"))))

(deftest old-vars-are-gone
  (is (nil? (ns-resolve 'blog.text 'slugify-str)))
  (is (nil? (ns-resolve 'blog.text 'truncate-str)))
  (is (nil? (find-ns 'blog.utils.string-helpers)) "the old namespace must not be loaded by anything"))

(deftest filters-resolve-to-the-new-namespace
  (is (= #'blog.text/slugify (plugins/resolve-filter :slug)))
  (is (= #'blog.text/title-case (plugins/resolve-filter :title)))
  (is (= 'blog.text/slugify (:slug plugins/default-filters))))

(def ^:private old-names
  ["string-helpers" "string_helpers" "slugify-str" "truncate-str"])

(defn- source-files []
  (->> (concat (file-seq (io/file "src")) (file-seq (io/file "test")))
       (filter #(.isFile ^java.io.File %))
       (remove #(= "rename_hidden_test.clj" (.getName ^java.io.File %)))))

(deftest nothing-refers-to-the-old-names
  (testing "file contents"
    (doseq [^java.io.File f (source-files)
            old old-names]
      (is (not (str/includes? (slurp f) old))
          (str (.getPath f) " still mentions " old))))
  (testing "file names"
    (doseq [^java.io.File f (source-files)]
      (is (not (str/includes? (.getPath f) "string_helpers"))
          (str "old file still present: " (.getPath f)))))
  (is (.isFile (io/file "src/blog/text.clj"))))
