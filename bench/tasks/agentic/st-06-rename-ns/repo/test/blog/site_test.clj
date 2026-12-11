(ns blog.site-test
  (:require [blog.core :as core]
            [blog.feed :as feed]
            [blog.plugins :as plugins]
            [blog.post :as post]
            [blog.render :as render]
            [clojure.test :refer [deftest is]]))

(def hello (post/new-post "hello, world" "A first post about nothing in particular, really." :tags ["Meta Stuff"]))

(deftest post-test
  (is (= "Hello, World" (:title hello)))
  (is (= "hello-world" (:slug hello)))
  (is (= [:meta-stuff] (:tags hello)))
  (is (= "/posts/hello-world" (post/permalink hello))))

(deftest feed-test
  (is (= [{:title "Hello, World" :url "/posts/hello-world" :summary "A first post about nothing in particular, really."}]
         (feed/feed [hello]))))

(deftest render-test
  (is (= "<h2 id=\"tips-tricks\">Tips &amp; Tricks</h2>" (render/heading 2 "Tips & Tricks")))
  (is (= "<p class=\"teaser\">A first post about nothing in…</p>" (render/teaser (:body hello)))))

(deftest plugins-test
  (is (= "hello-world" (plugins/apply-filters "Hello World" [:slug])))
  (is (= "HELLO WORLD" (plugins/apply-filters "hello world" [:title :upper]))))

(deftest core-test
  (is (= "/tags/meta-stuff" (core/tag-url :Meta_Stuff)))
  (is (contains? (core/build-site [hello]) "/posts/hello-world")))
