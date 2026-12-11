(ns importer.core
  "Imports users from simple CSV files with lines of the form `id,name,email`."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [importer.store :as store]))

(defn parse-line
  "Parses \"id,name,email\" into a user map, or returns nil when the line is malformed."
  [line]
  (let [[id name email] (map str/trim (str/split line #","))]
    (when (and (seq id) (seq name) (seq email) (str/includes? email "@"))
      {:id (parse-long id)
       :name name
       :email (str/lower-case email)})))

(defn read-records
  "Reads the user records from the file at `path`, skipping blank and malformed lines."
  [path]
  (with-open [rdr (io/reader path)]
    (->> (line-seq rdr)
         (remove str/blank?)
         (keep parse-line))))

(defn import-users!
  "Imports the users found in the file at `path` into `store`.
   Returns the number of imported users."
  [store path]
  (let [users (read-records path)]
    (map #(store/save-user! store %) users)
    (count users)))
