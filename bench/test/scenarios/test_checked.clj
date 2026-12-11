(require '[bench.task :as task] '[bench.sandbox :as sb] '[bench.configs :as configs] '[bench.tools.checked :as checked] '[clojure.string :as str])
(sb/ensure-user! 9)
(let [t (task/load-task "/workspace/bench/tasks/agentic/st-08-rules-operators")
      ws (task/materialize! t 9)
      config (configs/get-config "check")
      t0 (System/currentTimeMillis)
      ctx ((:init config) {:ws ws :worker 9 :task t :state (atom {})})
      _ (println "init ms" (- (System/currentTimeMillis) t0) "files in snapshot:" (count @(get-in ctx [:fw :snapshot])))
      tool (fn [name] (:handler (first (filter #(= name (:name %)) (:tools config)))))
      show (fn [label r] (println "---" label "| error?" (:error? r) "| meta" (select-keys (:meta r) [:check-status :check-findings :edit-failed])) (println (:text r)))]
  (show "write new file, missing closer"
        ((tool "write") ctx {:path "src/rules/extra.clj" :content "(ns rules.extra\n  (:require [clojure.string :as str]))\n\n(defn shout [s]\n  (let [u (str/upper-case s)]\n    (str u \"!\")\n\n(defn nope [x]\n  (str/uppercase x))\n"}))
  (println (slurp (str ws "/src/rules/extra.clj")))
  (show "edit: introduce call to non-existing project fn + wrong arity"
        ((tool "edit") ctx {:path "src/rules/extra.clj" :oldText "(str u \"!\")" :newText "(str u (rules.engine/no-such-fn 1) (shout) \"!\")"}))
  (show "edit: unrepairable (number syntax)"
        ((tool "edit") ctx {:path "src/rules/extra.clj" :oldText "(shout)" :newText "1.0/3"}))
  (show "bash: break a file with sed"
        ((tool "bash") ctx {:command "sed -i 's/(defn nope \\[x\\]/(defn nope [x/' src/rules/extra.clj && echo done"}))
  (show "bash: no change"
        ((tool "bash") ctx {:command "ls src/rules"}))
  (show "read is unchanged"
        (update ((tool "read") ctx {:path "src/rules/extra.clj"}) :text #(subs % 0 60)))
  (sb/kill-all! 9))
