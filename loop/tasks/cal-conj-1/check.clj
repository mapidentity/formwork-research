(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

;; The recipes on the site: the eight that are not drafts.
(def on-the-site #{"Shakshuka" "Pad Thai" "Ratatouille" "Okonomiyaki" "Mushroom Risotto"
                   "Tacos al Pastor" "Gazpacho" "Chana Masala"})
(def their-tags #{"breakfast" "vegetarian" "noodles" "spicy" "dinner" "rice" "soup"})

(defn- grid
  "The names on the cards of the grid (after the filter bar)."
  [html]
  (let [[_ cards] (str/split (str html) #"<section[^>]*class=\"cards\"[^>]*>" 2)]
    (mapv (comp str/trim second) (re-seq #"<h2[^>]*>([^<]*)" (or cards "")))))

(defn- featured [html]
  (some->> (re-find #"(?s)<section[^>]*class=\"featured\"[^>]*>.*?<h2[^>]*>([^<]*)" (str html)) second str/trim))

(defn- stat [html label]
  (some->> (re-find (re-pattern (str "<dt[^>]*>" label "</dt><dd[^>]*>([^<]*)</dd>")) (str html)) second))

(defn- pills [html]
  (set (map second (re-seq #"<a [^>]*class=\"pill[^\"]*\"[^>]*>([^<]*)</a>" (str html)))))

(defn- page-checks
  "The checks of what a visitor sees. `get` takes a query string (or nil) and returns the page."
  [pre get]
  (let [k #(keyword pre %)]
    [(guarded (k "draft-not-on-the-site")
       (let [p (get nil)]
         (check (k "draft-not-on-the-site")
                (and (not (str/includes? p "Lemon Tart")) (= on-the-site (set (grid p))) (= 8 (count (grid p))))
                (grid p))))
     (guarded (k "stats-count-the-site")
       (let [p (get nil)]
         (check (k "stats-count-the-site")
                (and (= "8" (stat p "recipes")) (= "42 min" (stat p "avg time")))
                {:recipes (stat p "recipes") :avg (stat p "avg time")})))
     (guarded (k "filter-tags-of-the-site")
       (let [p (get nil)]
         (check (k "filter-tags-of-the-site") (= (conj their-tags "all") (pills p)) (pills p))))
     (guarded (k "recipe-of-the-day")
       (let [p (get nil)]
         (check (k "recipe-of-the-day") (= "Pad Thai" (featured p)) (featured p))))
     (guarded (k "tag-filter-as-before")
       (let [veg (grid (get "tag=vegetarian")) dessert (grid (get "tag=dessert"))]
         (check (k "tag-filter-as-before")
                (and (= #{"Shakshuka" "Ratatouille" "Mushroom Risotto" "Gazpacho" "Chana Masala"} (set veg))
                     (= 5 (count veg)) (empty? dessert))
                {:vegetarian veg :dessert dessert})))
     (guarded (k "preview-shows-the-draft")
       (let [p (get "preview=1") g (grid p)]
         (check (k "preview-shows-the-draft")
                (and (= (conj on-the-site "Lemon Tart") (set g)) (= 9 (count g))
                     (boolean (re-find #"<h2[^>]*>Lemon Tart.*?DRAFT" p)))
                g)))]))

(defn- the-draft [recipes] (first (filter #(= "Lemon Tart" (:name %)) recipes)))

(defn live [{:keys [http]}]
  (let [get #(:body (s/http :get (str http "/" (when % (str "?" %)))))
        recipes #(deref (s/f 'demo.main/recipes))]
    (conj (page-checks "live" get)
          (guarded :live/developer-draft-kept
            (let [d (the-draft (recipes))]
              (check :live/developer-draft-kept
                     (and (= 9 (count (recipes))) (true? (:draft? d)) (true? (:new? d))
                          (= ["dessert" "baking"] (:tags d)) (= 120 (:minutes d)))
                     d)))
          ;; the developer's next step: the tart is ready, the mark comes off in the source, and it
          ;; is on the site. The file is put back as it was, and the reload awaited, before returning.
          (guarded :live/published-when-the-mark-comes-off
            (let [path "src/demo/main.clj"
                  before (slurp path)
                  after (str/replace-first before #"(\{:name \"Lemon Tart\"[^}]*?):draft\? true" "$1:draft? false")]
              (if (= before after)
                (check :live/published-when-the-mark-comes-off false "no draft mark on the Lemon Tart in src/demo/main.clj")
                (try
                  (spit path after)
                  (let [p (s/wait-until 10000 #(let [p (get nil)] (when (= "9" (stat p "recipes")) p)))
                        p (or p (get nil))]
                    (check :live/published-when-the-mark-comes-off
                           (and (= 9 (count (grid p))) (= "9" (stat p "recipes")) (contains? (pills p) "dessert"))
                           {:grid (grid p) :recipes (stat p "recipes")}))
                  (finally
                    (spit path before)
                    (s/wait-until 10000 #(= "8" (stat (get nil) "recipes")))))))))))

(defn fresh []
  (let [app (s/f 'demo.main/app)
        get #(:body (app (cond-> {:request-method :get :uri "/"} % (assoc :query-string %))))
        recipes (s/f 'demo.main/recipes)]
    (conj (page-checks "fresh" get)
          (guarded :fresh/developer-draft-kept
            (let [d (the-draft @recipes)]
              (check :fresh/developer-draft-kept (and (= 9 (count @recipes)) (true? (:draft? d))) d))))))
