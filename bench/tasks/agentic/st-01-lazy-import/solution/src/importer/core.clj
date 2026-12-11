(ns importer.core
  "Imports users from simple CSV files with lines of the form `id,name,email`."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [importer.store :as store]))

(defn parse-line
  "Parses \"id,name,email\" into a user map, or returns nil when the line is malformed."
  [line]
  (let [[id name email] (map str/trim (str/split line #","))
        id (some-> id parse-long)]
    (when (and id (seq name) (seq email) (str/includes? email "@"))
      {:id id
       :name name
       :email (str/lower-case email)})))

(defn read-records
  "Reads the user records from the file at `path`, skipping blank and malformed lines."
  [path]
  (with-open [rdr (io/reader path)]
    (into []
          (comp (remove str/blank?) (keep parse-line))
          (line-seq rdr))))

(defn import-users!
  "Imports the users found in the file at `path` into `store`, leaving users whose id
   is already present untouched. Returns the number of users added."
  [store path]
  (reduce (fn [added user]
            (if (store/find-user store (:id user))
              added
              (do (store/save-user! store user)
                  (inc added))))
          0
          (read-records path)))
