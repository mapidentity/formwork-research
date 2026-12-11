(ns formwork.lint-test
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [formwork.lint :as lint]))

(def sample
  "(ns x (:require [clojure.string :as str] [clojure.set :as set]))
(defn f [a b] (str/upper a))
(defn g [xs] (f 1) (map inc xs) (let [q 1] (undefined-fn 2)))
")

(deftest levels-test
  (let [fs (lint/actionable (lint/lint-text sample "src/x.clj"))
        by-type (group-by (comp keyword :type) fs)]
    (testing "levels are clj-kondo's own: without project configuration, its defaults"
      (is (= :error (lint/level (first (:invalid-arity by-type)))))
      (is (= :error (lint/level (first (:unresolved-symbol by-type)))))
      (is (= :warning (lint/level (first (:unresolved-var by-type)))))
      (is (= :warning (lint/level (first (:unused-value by-type)))))
      (is (= :warning (lint/level (first (:unused-binding by-type))))))
    (testing "errors sort first"
      (is (= [:error :warning] (dedupe (map lint/level fs)))))))

(deftest project-configuration-test
  (fs/with-temp-dir [root {}]
    (fs/create-dirs (fs/path root ".clj-kondo"))
    (spit (str (fs/path root ".clj-kondo" "config.edn"))
          "{:linters {:unresolved-var {:level :error} :unused-binding {:level :off}}}")
    (let [fs (lint/lint-text sample "src/x.clj" {:root (str root)})
          by-type (group-by (comp keyword :type) fs)]
      (is (= :error (lint/level (first (:unresolved-var by-type)))) "the project raised a level")
      (is (empty? (:unused-binding by-type)) "the project switched a linter off")
      (is (= :warning (lint/level (first (:unused-value by-type)))) "everything else: clj-kondo's defaults"))))

(deftest new-findings-test
  (let [before (lint/lint-text sample "src/x.clj")
        after (lint/lint-text (str "\n\n" sample "(defn h [] (nope))\n") "src/x.clj")
        fresh (lint/new-findings before after)]
    (is (= ["Unresolved symbol: nope"] (map :message fresh))
        "shifting code by two lines does not re-report old findings")
    (is (empty? (lint/new-findings before before)))))

(deftest format-test
  (let [text (lint/format-findings (lint/actionable (lint/lint-text sample "src/x.clj")) {:limit 3})]
    (is (str/includes? text "error: x/f is called with 1 arg but expects 2"))
    (is (str/includes? text "… and "))))

(deftest cross-namespace-test
  (fs/with-temp-dir [root {}]
    (fs/create-dirs (fs/path root "src" "app"))
    (spit (str (fs/path root "src" "app" "util.clj")) "(ns app.util)\n(defn double-it [x] (* 2 x))\n")
    (lint/prime! root)
    (let [text "(ns app.core (:require [app.util :as u]))\n(defn run [] (u/triple-it 1) (u/double-it 1 2))\n"
          msgs (map :message (lint/actionable (lint/lint-text text "src/app/core.clj" (str root))))]
      (is (some #(str/includes? % "Unresolved var: u/triple-it") msgs) "hallucinated project function")
      (is (some #(str/includes? % "app.util/double-it is called with 2 args but expects 1") msgs)))))
