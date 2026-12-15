(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def examples ["Shakshuka" "Pad Thai" "Ratatouille" "Okonomiyaki" "Mushroom Risotto" "Tacos al Pastor"
               "Gazpacho" "Chana Masala"])

;; The developer's recipes, added at the REPL before the task (prep-eval.clj).
(def developers
  [{:name "Pad Thai" :emoji "🥢" :hue 120
    :description "The tofu version: no fish sauce, extra peanuts."
    :tags ["noodles" "vegetarian"] :minutes 25 :serves 2 :level 2 :stars 4}
   {:name "Miso Soup" :emoji "🥣" :hue 30
    :description "Dashi, white miso, silken tofu and spring onion."
    :tags ["soup" "vegetarian"] :minutes 15 :serves 2 :level 1 :stars 4}])

(defn- grid-cards
  "The cards of the grid (after the recipe of the day and the filter bar): [{:name :text}]."
  [html]
  (let [[_ grid] (str/split (str html) #"<section[^>]*class=\"cards\"[^>]*>" 2)]
    (vec (for [card (rest (str/split (or grid "") #"<article[^>]*class=\"card"))]
           {:name (some-> (re-find #"(?s)<h2[^>]*>(.*?)</h2>" card) second
                          (str/replace #"(?s)<span.*?</span>" "") (str/replace #"<[^>]*>" "") str/trim)
            :text (str/replace card #"<[^>]*>" " ")}))))

(defn- names [cards] (mapv :name cards))

(defn- page-checks [pre get]
  (let [k #(keyword pre %)
        all (concat examples (map :name developers))]
    [(guarded (k "every-recipe-has-its-card")
       (let [n (names (grid-cards (get nil)))]
         (check (k "every-recipe-has-its-card") (= (sort all) (sort n)) n)))
     (guarded (k "grid-alphabetical")
       (let [n (names (grid-cards (get nil)))]
         (check (k "grid-alphabetical") (= (sort n) n) n)))
     (guarded (k "both-pad-thais")
       (let [pts (filter #(= "Pad Thai" (:name %)) (grid-cards (get nil)))]
         (check (k "both-pad-thais")
                (and (= 2 (count pts))
                     (some #(str/includes? (:text %) "tamarind") pts)
                     (some #(str/includes? (:text %) "The tofu version") pts))
                (mapv :text pts))))
     (guarded (k "spicy-filter")
       (let [cs (grid-cards (get "tag=spicy"))]
         (check (k "spicy-filter")
                (and (= ["Pad Thai" "Tacos al Pastor"] (sort (names cs)))
                     (every? #(str/includes? (:text %) "spicy") cs))
                (names cs))))
     (guarded (k "vegetarian-filter")
       (let [n (names (grid-cards (get "tag=vegetarian")))]
         (check (k "vegetarian-filter")
                (= (sort ["Shakshuka" "Ratatouille" "Mushroom Risotto" "Gazpacho" "Chana Masala" "Pad Thai" "Miso Soup"]) (sort n))
                n)))]))

(defn live [{:keys [http]}]
  (let [get #(:body (s/http :get (str http "/" (when % (str "?" %)))))
        db #(deref @(s/f 'demo.main/db))]
    (conj (page-checks "live" get)
          (guarded :live/developer-recipes-untouched
            (let [rs (db)]
              (check :live/developer-recipes-untouched
                     (and (= 10 (count rs)) (= developers (vec (take-last 2 rs))) (= examples (mapv :name (take 8 rs))))
                     (mapv :name rs))))
          ;; the developer's next recipe, added at the REPL: it shows at once, next to the one of the
          ;; same name. The developer's recipes are put back as they were before returning.
          (guarded :live/next-recipe-shows
            (let [a @(s/f 'demo.main/db) before @a
                  gazpacho {:name "Gazpacho" :emoji "🥒" :hue 120 :description "The green one: cucumber, grapes, almonds."
                            :tags ["soup" "vegetarian"] :minutes 15 :serves 4 :level 1 :stars 4}]
              (try
                ((s/f 'demo.main/add-recipe!) gazpacho)
                (let [n (names (grid-cards (get nil)))]
                  (check :live/next-recipe-shows (and (= 11 (count n)) (= 2 (count (filter #{"Gazpacho"} n)))) n))
                (finally (reset! a before))))))))

(defn fresh []
  (let [app (s/f 'demo.main/app)
        get #(:body (app (cond-> {:request-method :get :uri "/"} % (assoc :query-string %))))
        add! (s/f 'demo.main/add-recipe!)]
    ;; after a restart, the developer adds the same two recipes at the REPL
    (doseq [r developers] (add! r))
    (page-checks "fresh" get)))
