(ns blog.post
  "Posts are plain maps: {:title .. :body .. :tags [..] :slug ..}."
  (:require [blog.utils.string-helpers :as sh]
            [clojure.string :as str]))

(defn new-post
  "Creates a post from a title and a body, deriving the slug from the title."
  [title body & {:keys [tags] :or {tags []}}]
  {:title (sh/title-case title)
   :slug (sh/slugify-str title)
   :body body
   :tags (mapv (comp keyword sh/slugify-str name) tags)})

(defn word-count [post]
  (count (remove str/blank? (str/split (:body post) #"\s+"))))

(defn permalink
  "Returns the site-relative URL of a post."
  [post]
  (str "/posts/" (:slug post)))
