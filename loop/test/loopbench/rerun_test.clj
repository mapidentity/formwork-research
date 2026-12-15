(ns loopbench.rerun-test
  "The order of runs and reruns of a batch (SAP.md §7.2), on a temporary results directory."
  (:require [babashka.fs :as fs]
            [cheshire.core :as json]
            [clojure.test :refer [deftest is testing]]
            [loopbench.env :as env]
            [loopbench.run :as run]))

(def sched (vec (map-indexed vector [{:task-id "t1" :arm "A" :rep 1}
                                     {:task-id "t1" :arm "D" :rep 1}
                                     {:task-id "t2" :arm "A" :rep 1}])))

(defn- with-records [recs marks f]
  (let [d (str (fs/create-temp-dir))]
    (try
      (fs/create-dirs (str d "/e"))
      (spit (str d "/e/runs.jsonl") (apply str (map #(str (json/generate-string %) "\n") recs)))
      (when (seq marks)
        (spit (str d "/e/infra-marks.jsonl") (apply str (map #(str (json/generate-string %) "\n") marks))))
      (with-redefs [env/results-dir d]
        (f))
      (finally (fs/delete-tree d)))))

(defn- rec [task arm end & [at]]
  {:task task :arm arm :rep 1 :pointing "none" :end end :started-at (or at (str task arm end))})

(defn- nxt [recs & [marks]]
  (let [r (atom nil)]
    (with-records recs marks #(reset! r (run/next-run "e" sched)))
    (when-let [[i _ pass] @r] [i pass])))

(deftest scheduled-runs-come-first-and-reruns-after
  (testing "nothing recorded: the first scheduled run"
    (is (= [0 :scheduled] (nxt []))))
  (testing "an infrastructure failure does not block the schedule"
    (is (= [2 :scheduled] (nxt [(rec "t1" "A" "done") (rec "t1" "D" "infra-error")]))))
  (testing "after the schedule, the failure is rerun once"
    (is (= [1 :rerun] (nxt [(rec "t1" "A" "done") (rec "t1" "D" "infra-error") (rec "t2" "A" "done")]))))
  (testing "a second failure is not rerun again"
    (is (nil? (nxt [(rec "t1" "A" "done") (rec "t1" "D" "infra-error" "x1") (rec "t2" "A" "done")
                    (rec "t1" "D" "infra-error" "x2")]))))
  (testing "a successful rerun completes the cell"
    (is (nil? (nxt [(rec "t1" "A" "done") (rec "t1" "D" "infra-error") (rec "t2" "A" "done")
                    (rec "t1" "D" "done" "y")])))))

(deftest a-failure-marked-after-the-fact-is-rerun-once
  (let [recs [(rec "t1" "A" "done" "a") (rec "t1" "D" "done" "b") (rec "t2" "A" "limit" "c")]
        mark {:task "t2" :arm "A" :rep 1 :pointing "none" :started-at "c" :criterion 4 :reason "model 5xx"}]
    (is (nil? (nxt recs)))
    (is (= [2 :rerun] (nxt recs [mark])))
    (is (nil? (nxt (conj recs (rec "t2" "A" "done" "d")) [mark])))
    (is (env/infra-record? #{["t2" "A" 1 "none" "c"]} {:task "t2" :arm "A" :rep 1 :end :done :started-at "c"}))
    (is (env/infra-record? #{} {:end :infra-error}))
    (is (not (env/infra-record? #{} {:end :limit :task "t" :arm "A" :rep 1 :started-at "z"})))))
