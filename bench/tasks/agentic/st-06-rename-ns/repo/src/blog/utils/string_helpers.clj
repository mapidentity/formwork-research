(ns blog.utils.string-helpers
  "Text helpers shared by the blog engine."
  (:require [clojure.string :as str]))

(defn- collapse-dashes [s]
  (-> s
      (str/replace #"-{2,}" "-")
      (str/replace #"^-|-$" "")))

(defn slugify-str
  "Turns a title into a URL slug: lower-case, ASCII letters and digits only,
   words separated by single dashes."
  [s]
  (-> (str/lower-case (str s))
      (str/replace #"[^a-z0-9]+" "-")
      collapse-dashes))

(defn truncate-str
  "Shortens `s` to at most `max-len` characters, ending in an ellipsis when it was cut.
   Cuts at the last space before the limit when there is one."
  [s max-len]
  (if (<= (count s) max-len)
    s
    (let [cut (subs s 0 (max 0 (dec max-len)))
          space (str/last-index-of cut " ")]
      (str (str/trimr (if (and space (pos? space)) (subs cut 0 space) cut)) "…"))))

(defn title-case
  "Capitalises the first letter of every word."
  [s]
  (->> (str/split (str s) #"\s+")
       (remove str/blank?)
       (map str/capitalize)
       (str/join " ")))
