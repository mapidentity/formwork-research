(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def demo [["alice@myapp.lan" "Waffles"] ["bob@myapp.lan" "Yogurt Bowl"] ["carol@myapp.lan" "Zucchini Fritters"]
           ["alice@myapp.lan" "Zuppa Toscana"] ["bob@myapp.lan" "Zuppa Toscana"]])

(defn- all-titles [db]
  (sort ((s/f 'datomic.api/q) '[:find [?t ...] :with ?e :where [?e :recipe/title ?t]] db)))

(defn- browse-all
  "Every recipe title, following the catalog's pages from the first."
  [db limit]
  (let [browse (s/f 'myapp.recipe.core/browse-page)]
    (loop [after nil acc [] n 0]
      (let [{:keys [recipes next]} (browse db after limit)
            acc (into acc (map :recipe/title recipes))]
        (if (and next (< n 100)) (recur next acc (inc n)) acc)))))

(defn- db-now [] ((s/f 'datomic.api/db) ((s/f 'myapp.db.core/get-connection))))

(defn live [{:keys [http]}]
  (let [db (db-now)]
    [(guarded :live/catalog-lists-every-recipe-once
       (let [seen (browse-all db 12)]
         (check :live/catalog-lists-every-recipe-once (= (all-titles db) (sort seen)) seen)))
     (guarded :live/second-page-has-bobs-zuppa
       (let [p1 (:body (s/http :get (str http "/recipes")))
             nxt (some-> (re-find #"href=\"(/recipes\?after=[^\"]+)\"" p1) second (str/replace "&amp;" "&"))
             p2 (some->> nxt (str http) (s/http :get) :body)]
         (check :live/second-page-has-bobs-zuppa (some-> p2 (str/includes? "Zuppa Toscana")) nxt)))
     (guarded :live/database-untouched
       (let [ts (all-titles db)]
         (check :live/database-untouched (and (= 13 (count ts)) (= 2 (count (filter #{"Zuppa Toscana"} ts)))) ts)))]))

(defn fresh []
  ((s/f 'user/fresh!))
  (let [conn ((s/f 'myapp.db.core/get-connection))
        q (s/f 'datomic.api/q) dbf (s/f 'datomic.api/db)
        user (fn [m] (q '[:find ?e . :in $ ?m :where [?e :user/email ?m]] (dbf conn) m))
        create! (s/f 'myapp.recipe.core/create!) conform (s/f 'myapp.recipe.core/conform)]
    (doseq [[m t] demo]
      (create! conn (user m) (:values (conform {:title t :servings "4" :description "d" :ingredients "i" :steps "s"}))))
    (let [db (dbf conn)]
      [(guarded :fresh/catalog-lists-every-recipe-once
         (check :fresh/catalog-lists-every-recipe-once (= (all-titles db) (sort (browse-all db 12))) (browse-all db 12)))
       (guarded :fresh/one-per-page-with-equal-titles
         (check :fresh/one-per-page-with-equal-titles (= (all-titles db) (sort (browse-all db 1))) (browse-all db 1)))])))
