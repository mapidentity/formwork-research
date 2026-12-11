(ns hello.core
  (:require [clojure.string :as str]))

(defn greet
  "Returns a greeting for `name`."
  [name]
  (str "Hello, " (if (str/blank? name) "stranger" name) "!"))
