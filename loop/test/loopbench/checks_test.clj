(ns loopbench.checks-test
  "Which files a run changed (loopbench.checks/changed-files), renames included.
   bb -cp src:test -e \"(require 'clojure.test 'loopbench.checks-test) (clojure.test/run-tests 'loopbench.checks-test)\""
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.test :refer [deftest is testing]]
            [loopbench.checks :as checks]))

(deftest name-status-lines
  (testing "two fields, as git prints them without rename detection"
    (is (= [{:status "M" :path "src/a/b.clj"} {:status "A" :path "src/a/c.clj"} {:status "D" :path "test/a/b_test.clj"}]
           (checks/parse-name-status "M\tsrc/a/b.clj\nA\tsrc/a/c.clj\nD\ttest/a/b_test.clj\n"))))
  (testing "a rename (three fields) is the old path deleted and the new one added"
    (is (= [{:status "D" :path "src/demo/old.clj"} {:status "A" :path "src/demo/new.clj"}]
           (checks/parse-name-status "R095\tsrc/demo/old.clj\tsrc/demo/new.clj"))))
  (testing "a copy adds the new path only"
    (is (= [{:status "A" :path "src/demo/copy.clj"}]
           (checks/parse-name-status "C100\tsrc/demo/orig.clj\tsrc/demo/copy.clj"))))
  (testing "no change"
    (is (= [] (checks/parse-name-status "")))))

(deftest a-moved-file-is-a-deletion-and-an-addition
  ;; the command changed-files runs, in a temporary repository: an edit, a moved namespace file
  ;; (similar enough for git's rename detection) and a new untracked file
  (let [d (str (fs/create-temp-dir {:prefix "checks-test"}))
        git (fn [& args] (apply p/shell {:dir d :out :string :err :string} "git" args))]
    (try
      (fs/create-dirs (str d "/src/demo"))
      (spit (str d "/src/demo/old.clj") (apply str "(ns demo.old)\n" (repeat 40 "(def x 1)\n")))
      (spit (str d "/src/demo/keep.clj") "(ns demo.keep)\n")
      (git "init" "-q")
      (git "add" "-A")
      (git "-c" "user.name=t" "-c" "user.email=t@localhost" "commit" "-q" "-m" "base")
      (fs/move (str d "/src/demo/old.clj") (str d "/src/demo/new.clj"))
      (spit (str d "/src/demo/keep.clj") "(ns demo.keep)\n(def y 2)\n")
      (spit (str d "/src/demo/added.clj") "(ns demo.added)\n")
      (let [cmd "git add -A -N . >/dev/null 2>&1; git diff --no-renames --name-status HEAD"
            out (:out (p/shell {:dir d :out :string :err :string} "bash" "-c" cmd))
            with-renames (:out (p/shell {:dir d :out :string :err :string} "git" "-c" "diff.renames=true" "diff" "--name-status" "HEAD"))]
        (is (re-find #"(?m)^R\d+\t" with-renames) "git detects the move as a rename when asked to")
        (is (= #{{:status "D" :path "src/demo/old.clj"} {:status "A" :path "src/demo/new.clj"}
                 {:status "M" :path "src/demo/keep.clj"} {:status "A" :path "src/demo/added.clj"}}
               (set (checks/parse-name-status out))))
        (is (every? #(fs/exists? (str d "/" (:path %)))
                    (remove #(= "D" (:status %)) (checks/parse-name-status out)))
            "every path the later levels read exists"))
      (finally (fs/delete-tree d)))))
