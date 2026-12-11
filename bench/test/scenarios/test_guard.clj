(require '[bench.task :as task] '[bench.sandbox :as sb] '[bench.configs :as configs] '[clojure.string :as str])
(sb/ensure-user! 9)
(let [t (task/load-task "/workspace/bench/tasks/agentic/st-04-lazy-streams")
      ws (task/materialize! t 9)
      config (configs/get-config "full")
      ctx ((:init config) {:ws ws :worker 9 :task t :state (atom {})})
      tool (fn [name] (:handler (first (filter #(= name (:name %)) (:tools config)))))
      show (fn [label r] (println "---" label "| error?" (:error? r) "| ms" (some-> (:ms (:meta r)) long)) (println (:text r)))]
  ;; a buggy moving-average that yields an infinite sequence
  (show "edit" ((tool "clj_replace_form") ctx {:path "src/streams/core.clj" :name "moving-average"
                                    :code "(defn moving-average [n coll] (repeat (first coll)))"}))
  (show "test all" ((tool "clj_test") ctx {:target "all"}))
  (show "eval infinite value" ((tool "clj_eval") ctx {:code "(require '[streams.core :as s]) (s/moving-average 3 [1 2 3 4 5])"}))
  (show "eval infinite print" ((tool "clj_eval") ctx {:code "(println (iterate inc 0))"}))
  (show "eval pr-str fidelity" ((tool "clj_eval") ctx {:code "(count (pr-str (range 500)))"}))
  (show "eval after" ((tool "clj_eval") ctx {:code "(+ 1 2)"}))
  ((:done config) ctx)
  (sb/kill-all! 9))
