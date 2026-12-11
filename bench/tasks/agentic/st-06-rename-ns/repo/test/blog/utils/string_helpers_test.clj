(ns blog.utils.string-helpers-test
  (:require [blog.utils.string-helpers :as sh]
            [clojure.test :refer [deftest is]]))

(deftest slugify-str-test
  (is (= "hello-world" (sh/slugify-str "Hello, World!")))
  (is (= "a-b" (sh/slugify-str "  a -- b  ")))
  (is (= "" (sh/slugify-str nil))))

(deftest truncate-str-test
  (is (= "short" (sh/truncate-str "short" 10)))
  (is (= "the quick…" (sh/truncate-str "the quick brown fox" 12)))
  (is (= "abcd…" (sh/truncate-str "abcdefghij" 5))))

(deftest title-case-test
  (is (= "Hello Big World" (sh/title-case "hello  big WORLD"))))
