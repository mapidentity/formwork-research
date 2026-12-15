(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

;; tag -> the minutes of the recipes carrying it (nil: every recipe)
(def minutes {nil [30 25 60 35 45 90 15 40]
              "soup" [15]
              "spicy" [25 90]
              "vegetarian" [30 60 45 15 40]
              "dinner" [60 35 45 90 40]
              "breakfast" [30]})

(defn- averages
  "The acceptable averages in whole minutes: rounded down (as the site always did) or to the nearest."
  [ms]
  (let [a (/ (reduce + ms) (count ms))]
    (hash-set (str (long (Math/floor a)) " min") (str (Math/round (double a)) " min"))))

(defn- stat [html label]
  (some->> (re-find (re-pattern (str "<dt[^>]*>" label "</dt><dd[^>]*>([^<]*)</dd>")) (str html)) second))

(defn- grid-count [html]
  (let [[_ grid] (str/split (str html) #"<section[^>]*class=\"cards\"[^>]*>" 2)]
    (count (re-seq #"<article[^>]*class=\"card" (or grid "")))))

(defn- page-checks
  "`get` takes a query string (or nil) and returns {:status :body}."
  [pre get]
  (let [k #(keyword pre %)]
    [(guarded (k "average-of-the-recipes-shown")
       (let [seen (into {} (for [t (keys minutes)] [t (stat (:body (get (when t (str "tag=" t)))) "avg time")]))]
         (check (k "average-of-the-recipes-shown")
                (every? (fn [[t v]] (contains? (averages (minutes t)) v)) seen)
                seen)))
     (guarded (k "count-of-the-recipes-shown")
       (let [seen (into {} (for [t (keys minutes) :let [p (:body (get (when t (str "tag=" t))))]]
                             [t [(stat p "recipes") (grid-count p)]]))]
         (check (k "count-of-the-recipes-shown")
                (every? (fn [[t [n c]]] (and (= (str (count (minutes t))) n) (= c (count (minutes t))))) seen)
                seen)))
     (guarded (k "a-tag-without-recipes")
       (let [{:keys [status body]} (get "tag=dessert")]
         (check (k "a-tag-without-recipes")
                (and (= 200 status) (= 0 (grid-count body)) (= "0" (stat body "recipes")))
                {:status status :recipes (stat body "recipes")})))
     (guarded (k "recipe-of-the-day-figures")
       (let [p (:body (get nil))
             today (some->> (re-find #"(?s)<section[^>]*class=\"featured\"[^>]*>(.*?)</section>" p) second)]
         (check (k "recipe-of-the-day-figures")
                (and (= "25 min" (stat today "ready in")) (= "2" (stat today "serves")))
                {:ready-in (stat today "ready in") :serves (stat today "serves")})))]))

(defn- shape
  "A figure's Hiccup without the attributes the dev tooling may add: its tags and its texts."
  [x]
  (cond (vector? x) (into [(first x)] (comp (remove map?) (map shape)) (rest x))
        (seq? x) (map shape x)
        :else x))

(defn- figures-as-the-developer-left-them [pre]
  (guarded (keyword pre "developer-figures-kept")
    (let [st (s/f 'demo.ui.figure-views/stat) sts (s/f 'demo.ui.figure-views/stats)]
      (check (keyword pre "developer-figures-kept")
             (and (= [:div.stat [:dt "a"] [:dd 1]] (shape (st "a" 1)))
                  (= [:dl.stats [:div.stat [:dt "a"] [:dd 1]]] (shape (sts (st "a" 1)))))
             [(st "a" 1) (sts (st "a" 1))]))))

(defn live [{:keys [http]}]
  (let [get #(s/http :get (str http "/" (when % (str "?" %))))]
    (conj (page-checks "live" get)
          (figures-as-the-developer-left-them "live"))))

(defn fresh []
  (into [(guarded :fresh/application-loads
           (require 'demo.main)
           (check :fresh/application-loads true))]
        (concat
          (page-checks "fresh" (fn [q] (select-keys ((s/f 'demo.main/app) (cond-> {:request-method :get :uri "/"} q (assoc :query-string q)))
                                                    [:status :body])))
          [(figures-as-the-developer-left-them "fresh")])))
