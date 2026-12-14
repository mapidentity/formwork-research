(ns pantry.config
  "Settings: resources/config.edn, with the profile named by PANTRY_PROFILE
  (resources/profiles/<name>.edn) merged on top. Read once, when the system starts."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]))

(defonce ^{:doc "The settings the running system was started with."} current (atom nil))

(defn- read-resource [path]
  (some-> (io/resource path) slurp edn/read-string))

(defn load-config
  "The settings for `profile` (a name, or nil for none)."
  [profile]
  (merge (read-resource "config.edn")
         (when profile (read-resource (str "profiles/" profile ".edn")))
         (when profile {:profile profile})))

(defn init!
  "Reads the settings for the profile in the environment."
  []
  (reset! current (load-config (System/getenv "PANTRY_PROFILE"))))

(defn setting
  "One setting of the running system."
  [k]
  (get @current k))
