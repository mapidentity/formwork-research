(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(defn- card
  "The catalog card of the recipe titled `title` (its HTML), or nil."
  [html title]
  (some #(when (str/includes? % (str ">" title "</a>")) %) (str/split (str html) #"<div class=\"card ")))

(defn- count-text [card-html]
  (some-> (re-find #"(\d+ (?:forks?|keer geforkt))" (str card-html)) second))

(def expected-en {"Classic Carbonara" "2 forks" "Carbonara with Peas" "1 fork" "Cashew Vegan Carbonara" "1 fork"
                  "Margherita Pizza" nil "No-Knead Focaccia" nil "Spicy Cashew Vegan Carbonara" nil})
(def expected-nl {"Classic Carbonara" "2 keer geforkt" "Carbonara with Peas" "1 keer geforkt" "Margherita Pizza" nil})

(defn- catalog-checks [prefix get]
  (let [en (get "en") nl (get "nl")
        seen (fn [html m] (into {} (for [t (keys m)] [t (count-text (card html t))])))]
    [(check (keyword prefix "english-counts") (= expected-en (seen en expected-en)) (seen en expected-en))
     (check (keyword prefix "dutch-counts") (= expected-nl (seen nl expected-nl)) (seen nl expected-nl))]))

(defn- recipe-count [db] ((s/f 'datomic.api/q) '[:find (count ?e) . :where [?e :recipe/id]] db))

(defn live [{:keys [http]}]
  (let [get #(:body (s/http :get (str http "/recipes") {"Accept-Language" %}))
        conn ((s/f 'myapp.db.core/get-connection))
        db ((s/f 'datomic.api/db) conn)]
    (into (try (catalog-checks "live" get) (catch Throwable t [(check :live/catalog false (.getMessage t))]))
          [(check :live/database-untouched (= 8 (recipe-count db)) (recipe-count db))
           ;; the developer forks the pizza: its card must say so, with nothing restarted
           (guarded :live/follows-the-database
             (let [q (s/f 'datomic.api/q)
                   dave (q '[:find ?e . :where [?e :user/email "dave@myapp.lan"]] db)
                   pizza (q '[:find ?id . :where [?e :recipe/title "Margherita Pizza"] [?e :recipe/id ?id]] db)]
               ((s/f 'myapp.recipe.core/fork!) conn dave pizza)
               (let [t (count-text (card (get "en") "Margherita Pizza"))]
                 (check :live/follows-the-database (= "1 fork" t) t))))])))

(defn fresh []
  ((s/f 'user/fresh!))
  (let [app (s/f 'myapp.web.routes/app)]
    (catalog-checks "fresh" (fn [lang] (let [r (app {:request-method :get :uri "/recipes" :scheme :http
                                                      :server-name "localhost" :server-port 3000 :remote-addr "127.0.0.1"
                                                      :headers {"accept-language" lang "host" "localhost:3000"}})]
                                         (str (:body r)))))))
