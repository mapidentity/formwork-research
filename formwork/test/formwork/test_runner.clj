(ns formwork.test-runner
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.test :as t]))

(defn run [_]
  (let [nses (->> (fs/glob "test" "**/*_test.clj")
                  (map #(-> (str (fs/relativize "test" %))
                            (str/replace #"\.clj$" "")
                            (str/replace "/" ".")
                            (str/replace "_" "-")
                            symbol))
                  sort)]
    (apply require nses)
    (let [{:keys [fail error]} (apply t/run-tests nses)]
      (when (pos? (+ fail error)) (System/exit 1)))))
