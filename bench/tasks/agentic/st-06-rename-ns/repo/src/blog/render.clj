(ns blog.render
  "Very small HTML renderer."
  (:require [blog.utils.string-helpers :as strings]
            [clojure.string :as str]))

(defn- escape [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")))

(defn heading
  "Renders a heading with an anchor derived from its text."
  [level text]
  (format "<h%d id=\"%s\">%s</h%d>" level (strings/slugify-str text) (escape text) level))

(defn teaser
  "Renders the teaser paragraph for a post body."
  [body]
  (str "<p class=\"teaser\">" (escape (strings/truncate-str body 40)) "</p>"))

(defn post-html [post]
  (str/join "\n" [(heading 1 (:title post))
                  (teaser (:body post))
                  (str "<article>" (escape (:body post)) "</article>")]))
