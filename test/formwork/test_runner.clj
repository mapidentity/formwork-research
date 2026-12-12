(ns formwork.test-runner
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.test :as t]))

(defn- test-nses []
  (->> (fs/glob "test" "**/*_test.clj")
       (map #(-> (str (fs/relativize "test" %))
                 (str/replace #"\.clj$" "")
                 (str/replace "/" ".")
                 (str/replace "_" "-")
                 symbol))
       sort))

(defn- run-nses [nses]
  (apply require nses)
  (let [{:keys [fail error]} (apply t/run-tests nses)]
    (when (pos? (+ fail error)) (System/exit 1))))

(defn run
  "Unit tests (everything but the integration tests)."
  [_]
  (run-nses (remove #{'formwork.integration-test} (test-nses))))

(defn integration
  "End-to-end tests with real projects and the real launcher (slower)."
  [_]
  (run-nses ['formwork.integration-test]))
