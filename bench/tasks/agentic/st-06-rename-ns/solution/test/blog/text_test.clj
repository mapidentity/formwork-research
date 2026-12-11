(ns blog.text-test
  (:require [blog.text :as sh]
            [clojure.test :refer [deftest is]]))

(deftest slugify-test
  (is (= "hello-world" (sh/slugify "Hello, World!")))
  (is (= "a-b" (sh/slugify "  a -- b  ")))
  (is (= "" (sh/slugify nil))))

(deftest truncate-test
  (is (= "short" (sh/truncate "short" 10)))
  (is (= "the quick…" (sh/truncate "the quick brown fox" 12)))
  (is (= "abcd…" (sh/truncate "abcdefghij" 5))))

(deftest title-case-test
  (is (= "Hello Big World" (sh/title-case "hello  big WORLD"))))
