(ns importer.import-hidden-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [importer.core :as core]
            [importer.store :as store]))

(defn- temp-csv [content]
  (let [f (java.io.File/createTempFile "users" ".csv")]
    (.deleteOnExit f)
    (spit f content)
    (.getPath f)))

(deftest read-records-is-usable-after-return
  (let [path (temp-csv "1,Ada,ada@example.com\n\n2,Grace,GRACE@example.com\nbroken line\n3,Linus,linus@example.com\n")
        records (core/read-records path)]
    (is (= [{:id 1 :name "Ada" :email "ada@example.com"}
            {:id 2 :name "Grace" :email "grace@example.com"}
            {:id 3 :name "Linus" :email "linus@example.com"}]
           (vec records)))))

(deftest read-records-large-file
  (let [path (temp-csv (apply str (for [i (range 5000)] (str i ",User" i ",u" i "@example.com\n"))))]
    (is (= 5000 (count (core/read-records path))))
    (is (= {:id 4999 :name "User4999" :email "u4999@example.com"} (last (core/read-records path))))))

(deftest non-numeric-ids-are-malformed
  (is (nil? (core/parse-line "abc,Ada,ada@example.com")))
  (is (nil? (core/parse-line "1.5,Ada,ada@example.com")))
  (is (nil? (core/parse-line "12x,Ada,ada@example.com")))
  (is (= {:id 12 :name "Ada" :email "ada@example.com"} (core/parse-line " 12 ,Ada,ada@example.com")))
  (let [path (temp-csv "x,Ada,ada@example.com\n2,Grace,grace@example.com\n")]
    (is (= [2] (mapv :id (core/read-records path))))))

(deftest import-stores-users
  (let [s (store/new-store)
        path (temp-csv "1,Ada,ada@example.com\n2,Grace,grace@example.com\nbroken\n3,Linus,linus@example.com\n")]
    (is (= 3 (core/import-users! s path)))
    (is (= [1 2 3] (mapv :id (store/all-users s))))
    (is (= "grace@example.com" (:email (store/find-user s 2))))))

(deftest import-does-not-overwrite-existing-users
  (let [s (store/new-store)
        _ (store/save-user! s {:id 2 :name "Existing" :email "existing@example.com"})
        path (temp-csv "1,Ada,ada@example.com\n2,Grace,grace@example.com\n3,Linus,linus@example.com\n")]
    (testing "returns the number of users actually added"
      (is (= 2 (core/import-users! s path))))
    (is (= "Existing" (:name (store/find-user s 2))))
    (is (= 3 (count (store/all-users s))))
    (testing "importing the same file again adds nothing"
      (is (= 0 (core/import-users! s path))))))

(deftest import-duplicate-ids-within-one-file
  (let [s (store/new-store)
        path (temp-csv "1,Ada,ada@example.com\n1,Ada Again,ada2@example.com\n")]
    (is (= 1 (core/import-users! s path)))
    (is (= "Ada" (:name (store/find-user s 1))))))

(deftest bundled-sample-file
  (let [s (store/new-store)]
    (is (= 3 (core/import-users! s (.getPath (io/file (io/resource "users.csv"))))))))
