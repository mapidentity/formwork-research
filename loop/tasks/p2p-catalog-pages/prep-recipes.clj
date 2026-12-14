;; The developer's REPL this morning: five recipes for a demo, two of them called "Zuppa Toscana".
(let [conn ((requiring-resolve 'myapp.db.core/get-connection))
      q (requiring-resolve 'datomic.api/q)
      db (requiring-resolve 'datomic.api/db)
      user (fn [email] (q '[:find ?e . :in $ ?m :where [?e :user/email ?m]] (db conn) email))
      create! (requiring-resolve 'myapp.recipe.core/create!)
      conform (requiring-resolve 'myapp.recipe.core/conform)]
  (doseq [[email title] [["alice@myapp.lan" "Waffles"]
                         ["bob@myapp.lan" "Yogurt Bowl"]
                         ["carol@myapp.lan" "Zucchini Fritters"]
                         ["alice@myapp.lan" "Zuppa Toscana"]
                         ["bob@myapp.lan" "Zuppa Toscana"]]]
    (create! conn (user email)
             (:values (conform {:title title :servings "4"
                                :description (str title ", from the demo set.")
                                :ingredients "water\nsalt" :steps "Cook it."}))))
  :created)
