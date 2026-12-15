;; The developer, at the REPL this morning: two recipes for the site.
(demo.main/add-recipe! {:name "Pad Thai" :emoji "🥢" :hue 120
                        :description "The tofu version: no fish sauce, extra peanuts."
                        :tags ["noodles" "vegetarian"] :minutes 25 :serves 2 :level 2 :stars 4})
(demo.main/add-recipe! {:name "Miso Soup" :emoji "🥣" :hue 30
                        :description "Dashi, white miso, silken tofu and spring onion."
                        :tags ["soup" "vegetarian"] :minutes 15 :serves 2 :level 1 :stars 4})
(count @demo.main/db)
