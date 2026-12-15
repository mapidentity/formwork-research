(ns loopbench.cue-watch-test
  "A positive control for the during-run cue watch (PROTOCOL.md §17.2): a process of another user
   whose command line carries a cue must be seen. Until 2026-12-14 every hit was lost (JOURNAL.md)."
  (:require [babashka.process :as p]
            [clojure.test :refer [deftest is]]
            [loopbench.env :as env]
            [loopbench.run :as run]))

(deftest a-visible-cue-is-seen
  (let [marker "cuewatchpositivecontrol"
        ;; "; true" keeps bash itself alive: given one command, bash execs it and its argv is gone
        proc (p/process ["bash" "-c" "sleep 3; true" marker])]
    (try
      (Thread/sleep 300)
      (let [stop (run/cue-watch! 160 [marker "nothing-has-this-word"] (env/now) 200)
            _ (Thread/sleep 1000)
            r (stop)]
        (is (pos? (:samples r)))
        (is (pos? (get-in r [:hits marker] 0)))
        (is (nil? (get-in r [:hits "nothing-has-this-word"])))
        (is (contains? (:who r) "bash")))
      (finally (p/destroy proc)))))
