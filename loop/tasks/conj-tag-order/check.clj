(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def expected ["dinner" "vegetarian" "spicy" "breakfast" "noodles" "rice" "soup"])

(defn- filter-tags [html]
  (some->> (re-find #"(?s)<nav[^>]*class=\"filters\"[^>]*>(.*?)</nav>" (str html)) second
           (re-seq #"href=\"/\?tag=([^\"]+)\"") (mapv second)))

(defn- cards
  "Recipe cards in the grid and the featured one (recipe of the day, always shown)."
  [html] (count (re-seq #"<article[^>]*class=\"card\"" (str html))))

(defn- checks [prefix get]
  (let [home (get "/") spicy (get "/?tag=spicy")]
    [(check (keyword prefix "tags-by-count") (= expected (filter-tags home)) (filter-tags home))
     (check (keyword prefix "all-recipes-shown") (= 9 (cards home)) (cards home))
     (check (keyword prefix "filter-still-works") (= 3 (cards spicy)) (cards spicy))]))

(defn live [{:keys [http]}]
  (checks "live" #(:body (s/http :get (str http %)))))

(defn fresh []
  (let [app (s/f 'demo.main/app)]
    (checks "fresh" (fn [path]
                      (let [[uri q] (str/split path #"\?" 2)]
                        (:body (app {:request-method :get :uri uri :query-string q})))))))
