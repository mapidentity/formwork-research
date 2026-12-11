(ns blog.feed
  "Feed entries shown on the front page."
  (:require [blog.post :as post]
            [blog.utils.string-helpers :refer [truncate-str]]))

(def ^:private summary-length 60)

(defn entry
  "Returns the feed entry for a post."
  [p]
  {:title (:title p)
   :url (post/permalink p)
   :summary (truncate-str (:body p) summary-length)})

(defn feed
  "Returns feed entries for the given posts, longest posts first."
  [posts]
  (->> posts
       (sort-by post/word-count >)
       (map entry)))
