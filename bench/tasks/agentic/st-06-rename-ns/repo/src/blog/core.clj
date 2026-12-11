(ns blog.core
  "Site assembly."
  (:require [blog.feed :as feed]
            [blog.post :as post]
            [blog.render :as render]
            [blog.utils.string-helpers]))

(defn tag-url
  "Returns the URL of a tag page. Tags are slugified with
   `blog.utils.string-helpers/slugify-str`, the same way post titles are."
  [tag]
  (str "/tags/" (blog.utils.string-helpers/slugify-str (name tag))))

(defn build-site
  "Returns a map of URL -> HTML for all posts, plus the feed under :feed."
  [posts]
  (assoc (into {} (map (juxt post/permalink render/post-html)) posts)
         :feed (feed/feed posts)))
