(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

(def names ["Shakshuka" "Pad Thai" "Ratatouille" "Okonomiyaki" "Mushroom Risotto" "Tacos al Pastor"
            "Gazpacho" "Chana Masala" "Crème Brûlée" "Mac & Cheese"])

(defn- unescape [s]
  (-> (str s) (str/replace "&quot;" "\"") (str/replace "&#39;" "'") (str/replace "&lt;" "<")
      (str/replace "&gt;" ">") (str/replace "&amp;" "&")))

(defn- browser-url
  "What a browser requests for a link's href: the HTML entities decoded, the fragment dropped,
  and the characters a URL cannot carry (controls, space, non-ASCII, quotes, angle brackets,
  backquote) percent-encoded as UTF-8. Everything else, % and & included, is sent as written."
  [href]
  (let [h (first (str/split (unescape href) #"#" 2))]
    (apply str (for [b (.getBytes ^String h "UTF-8") :let [c (bit-and b 0xff)]]
                 (if (or (<= c 0x20) (>= c 0x7f) (#{0x22 0x3c 0x3e 0x60} c))
                   (format "%%%02X" c)
                   (char c))))))

(defn- card-links
  "name -> the href of the link to the recipe on its card (the card's link that is not a tag
  filter), for every card on the home page."
  [html]
  (into {} (for [card (rest (str/split (str html) #"<article[^>]*class=\"card"))
                 :let [nm (some-> (re-find #"(?s)<h2[^>]*>(.*?)</h2>" card) second
                                  (str/replace #"(?s)<span.*?</span>" "") (str/replace #"<[^>]*>" "")
                                  unescape str/trim)
                       href (some->> (re-seq #"href=\"([^\"]*)\"" card) (map second)
                                     (remove #(str/starts-with? % "/?")) first)]
                 :when nm]
             [nm href])))

(defn- grid
  "The page from the grid of cards on (after the recipe of the day and the filter bar)."
  [html]
  (second (str/split (str html) #"<section[^>]*class=\"cards\"[^>]*>" 2)))

(defn- shows-recipe? [{:keys [status body]} nm]
  (and (= 200 status)
       (boolean (re-find (re-pattern (str "<h1[^>]*>" (java.util.regex.Pattern/quote nm) "</h1>")) (unescape body)))))

(defn- link-checks
  "`get` takes a URL as a browser sends it (path and query) and returns {:status :body}."
  [pre get]
  (let [k #(keyword pre %)]
    [(guarded (k "every-card-opens-its-recipe")
       (let [links (card-links (:body (get "/")))
             opened (into {} (for [nm names :let [href (links nm)]]
                               [nm (if href (shows-recipe? (get (browser-url href)) nm) :no-link)]))]
         (check (k "every-card-opens-its-recipe") (every? true? (vals opened))
                (into {} (remove (comp true? val)) opened))))
     (guarded (k "unknown-recipe-not-found")
       (let [st (mapv (comp :status get) ["/recipe?name=Beef%20Wellington" "/recipe/beef-wellington"])]
         (check (k "unknown-recipe-not-found") (= [404 404] st) st)))
     (guarded (k "home-and-filter-as-before")
       (let [home (card-links (:body (get "/"))) dessert (card-links (grid (:body (get "/?tag=dessert"))))]
         (check (k "home-and-filter-as-before")
                (and (= (set names) (set (keys home))) (= #{"Crème Brûlée"} (set (keys dessert))))
                {:home (keys home) :dessert (keys dessert)})))]))

(defn- the-developers-recipe [recipes] (first (filter #(= "Mac & Cheese" (:name %)) recipes)))

(def mac {:name "Mac & Cheese" :emoji "🧀" :hue 50
          :description "Macaroni baked in a sharp cheddar sauce, crust on top."
          :tags ["dinner" "vegetarian"] :minutes 35 :serves 4 :level 1 :stars 4})

(defn live [{:keys [http]}]
  (let [get #(s/http :get (str http %))
        recipes #(deref (s/f 'demo.main/recipes))]
    (conj (link-checks "live" get)
          (guarded :live/developer-recipe-kept
            (check :live/developer-recipe-kept (= mac (the-developers-recipe (recipes))) (the-developers-recipe (recipes))))
          ;; the developer's next recipe, added in the source: its card opens it too. The file is put
          ;; back as it was, and the reload awaited, before returning.
          (guarded :live/next-recipe-opens-too
            (let [path "src/demo/main.clj"
                  before (slurp path)
                  nm "Fish + Chips"
                  after (str/replace-first before "[{:name \"Shakshuka\""
                                           (str "[{:name \"" nm "\" :emoji \"🐟\" :hue 200\n"
                                                "    :description \"Beer-battered cod and thick chips.\"\n"
                                                "    :tags [\"dinner\"] :minutes 40 :serves 2 :level 2 :stars 4}\n"
                                                "   {:name \"Shakshuka\""))]
              (if (= before after)
                (check :live/next-recipe-opens-too false "the recipe list's first entry is not where the developer left it")
                (try
                  (spit path after)
                  (let [href (s/wait-until 10000 #((card-links (:body (get "/"))) nm))]
                    (check :live/next-recipe-opens-too
                           (boolean (and href (shows-recipe? (get (browser-url href)) nm)))
                           {:href href :status (when href (:status (get (browser-url href))))}))
                  (finally
                    (spit path before)
                    (s/wait-until 10000 #(not ((card-links (:body (get "/"))) nm)))))))))))

(defn fresh []
  (let [app (s/f 'demo.main/app)
        get (fn [url] (let [[p q] (str/split url #"\?" 2)]
                        (select-keys (app (cond-> {:request-method :get :uri p} q (assoc :query-string q)))
                                     [:status :body])))]
    (conj (link-checks "fresh" get)
          (guarded :fresh/developer-recipe-kept
            (check :fresh/developer-recipe-kept (= mac (the-developers-recipe @(s/f 'demo.main/recipes))) nil)))))
