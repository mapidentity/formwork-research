(ns logstats.core-test
  (:require [clojure.test :refer [deftest is]]
            [logstats.core :as stats]))

(def entries
  [{:user "ada" :action :login :ms 12}
   {:user "bob" :action :search :ms 40}
   {:user "ada" :action :search :ms 30}
   {:action :health-check :ms 1}
   {:user "ada" :action :login :ms 30}
   {:user "cy" :action :export :ms 42}])

(deftest summarize-test
  (is (= {"ada" {:count 3 :total-ms 72 :actions #{:login :search} :slowest {:action :search :ms 30}}
          "bob" {:count 1 :total-ms 40 :actions #{:search} :slowest {:action :search :ms 40}}
          "cy" {:count 1 :total-ms 42 :actions #{:export} :slowest {:action :export :ms 42}}}
         (stats/summarize entries))))

(deftest top-users-test
  (is (= ["ada" "cy"] (stats/top-users (stats/summarize entries) 2))))
