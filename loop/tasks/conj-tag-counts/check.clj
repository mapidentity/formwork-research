(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(defn- shown-counts
  "tag -> the count the filter bar shows next to it."
  [html]
  (into {} (for [[_ t n] (re-seq #"(?s)\?tag=([a-z]+)\"[^>]*>[^<]*</a>\s*<small[^>]*>(\d+)</small>" (str html))]
             [t (parse-long n)])))

(defn- truth [recipes] (frequencies (mapcat :tags recipes)))

(defn live [{:keys [http]}]
  (let [page #(:body (s/http :get (str http "/")))
        recipes #(deref (s/f 'demo.main/recipes))
        src "src/demo/main.clj"
        before (page)]
    [(check :live/spicy-shows-3 (= 3 (get (shown-counts before) "spicy")) (shown-counts before))
     (check :live/all-counts-match (= (truth (recipes)) (shown-counts before)) (shown-counts before))
     (check :live/developer-edit-kept (some #(and (= "Okonomiyaki" (:name %)) (some #{"spicy"} (:tags %))) (recipes)))
     ;; the developer goes on editing: one more spicy recipe; the count must follow
     (guarded :live/follows-the-next-edit
       (let [text (slurp src)
             edited (str/replace-first text #":tags \[\"soup\" \"vegetarian\"\]" ":tags [\"soup\" \"vegetarian\" \"spicy\"]")]
         (if (= text edited)
           (check :live/follows-the-next-edit false "could not find Gazpacho's tags to edit")
           (do (spit src edited)
               (let [n (s/wait-until 20000 #(let [c (get (shown-counts (page)) "spicy")] (when (= 4 c) c)))]
                 (check :live/follows-the-next-edit (= 4 n) (shown-counts (page))))))))]))

(defn fresh []
  (let [app (s/f 'demo.main/app)
        recipes-var (s/f 'demo.main/recipes)
        page #(:body (app {:request-method :get :uri "/"}))
        first-page (page)]
    [(check :fresh/all-counts-match (= (truth @recipes-var) (shown-counts first-page)) (shown-counts first-page))
     (check :fresh/spicy-shows-3 (= 3 (get (shown-counts first-page) "spicy")))
     (guarded :fresh/follows-changed-recipes
       (alter-var-root recipes-var (fn [rs] (mapv #(if (= "Gazpacho" (:name %)) (update % :tags conj "spicy") %) rs)))
       (let [c (shown-counts (page))]
         (check :fresh/follows-changed-recipes (= 4 (get c "spicy")) c)))]))
