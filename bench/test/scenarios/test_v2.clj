(require '[bench.task :as task] '[bench.sandbox :as sb] '[bench.configs :as configs] '[clojure.string :as str] '[bench.agent :as agent])
(sb/ensure-user! 9)
(let [t (task/load-task "/workspace/bench/tasks/agentic/st-08-rules-operators")
      ws (task/materialize! t 9)
      config (configs/get-config "full")
      ctx ((:init config) {:ws ws :worker 9 :task t :state (atom {})})
      by-name (into {} (map (juxt :name identity)) (:tools config))
      tool (fn [name] (:handler (get by-name name)))
      show (fn [label r] (println "---" label "| error?" (:error? r) "| check" (get-in r [:meta :check-status])) (println (:text r)))
      src (slurp (str ws "/src/rules/engine.clj"))
      line (first (filter #(str/includes? % "(defn- path-str") (str/split-lines src)))]
  (println "target line:" line)
  ;; 1. a wrap split over two edits in one turn: first edit alone is unbalanced
  (let [calls [{:function {:name "edit" :arguments (cheshire.core/generate-string {:path "src/rules/engine.clj" :oldText "(defn- path-str [path]" :newText "(defn- path-str [path]\n  (when (seq path)"})}}
               {:function {:name "edit" :arguments (cheshire.core/generate-string {:path (str ws "/src/rules/engine.clj") :oldText "(str/join \".\" (map name path)))" :newText "  (str/join \".\" (map name path))))"})}}]
        flags (#'agent/pending-edit-flags by-name ctx calls)]
    (println "flags" flags)
    (doseq [[c f] (map vector calls flags)]
      (show "batched edit" (agent/call-tool by-name (assoc ctx :more-edits-to-path? f) c))))
  (println (subs (slurp (str ws "/src/rules/engine.clj")) (str/index-of (slurp (str ws "/src/rules/engine.clj")) "(defn- path-str") (+ 110 (str/index-of (slurp (str ws "/src/rules/engine.clj")) "(defn- path-str"))))
  ;; 2. single unbalanced edit
  (show "single unbalanced edit" ((tool "edit") ctx {:path "src/rules/engine.clj" :oldText "  (when (seq path)" :newText "  (when (and (seq path) (some? path)"}))
  ;; 3. bash heredoc writing an unbalanced scratch file and running it
  (show "bash heredoc" ((tool "bash") ctx {:command "cat > scratch.clj <<'EOF'\n(defn f [x]\n  (let [y (inc x)]\n    (* y 2))\n(println (f 1))\nEOF\nclojure -M scratch.clj 2>&1 | tail -3"}))
  (show "bash rerun" ((tool "bash") ctx {:command "clojure -M scratch.clj 2>&1 | tail -3"}))
  ;; 4. structural with unbalanced code
  (show "replace form" ((tool "clj_replace_form") ctx {:path "src/rules/engine.clj" :name "path-str" :code "(defn- path-str [path]\n  (when (seq path)\n    (str/join \".\" (map name path))"}))
  ;; 5. last call of a batch fails but an earlier one changed the file
  (show "batch 1/2" ((tool "edit") (assoc ctx :more-edits-to-path? true) {:path "src/rules/engine.clj" :oldText "(when (seq path)" :newText "(when (seq path"}))
  (show "batch 2/2 (no match)" ((tool "edit") ctx {:path "src/rules/engine.clj" :oldText "THIS DOES NOT EXIST" :newText "x"}))
  ((:done config) ctx)
  (sb/kill-all! 9))
