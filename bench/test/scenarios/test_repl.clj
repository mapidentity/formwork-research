(require '[bench.task :as task] '[bench.sandbox :as sb] '[formwork.repl :as repl] '[clojure.string :as str] '[babashka.fs :as fs])
(sb/ensure-user! 9)
(let [t (task/load-task "/workspace/bench/tasks/agentic/st-08-rules-operators")
      ws (task/materialize! t 9)
      cp (str/trim (:out (sb/exec! {:worker 9 :dir ws :cmd "clojure -Spath -A:test 2>/dev/null" :timeout-s 120})))
      t0 (System/currentTimeMillis)
      h (repl/start! {:dir ws :classpath cp :server-file "/opt/clj-cache/formwork_repl_server.clj"
                      :cmd-prefix ["setpriv" "--reuid" (sb/user 9) "--regid" (sb/user 9) "--init-groups"]
                      :env (sb/base-env 9)})
      ready (repl/await-ready! h 60000)
      _ (println "ready" (:response ready) "async" (:async ready) "in ms" (- (System/currentTimeMillis) t0))
      ev (fn [code & [ns]]
           (let [t (System/currentTimeMillis)
                 r (repl/request! h (cond-> {:op :eval :code code} ns (assoc :ns ns)) 15000)]
             (println "-----" (pr-str (subs code 0 (min 70 (count code)))) (str "[" (- (System/currentTimeMillis) t) " ms]"))
             (println (if (:response r) (repl/format-eval (:response r) (:async r)) (pr-str r)))))]
  (ev "(+ 1 2) (println \"hi\") (map inc [1 2 3])")
  (ev "(require '[rules.engine :as r])\n(r/evaluate {:user {:age 36}} [:> [:user :age] 18])")
  (ev "(/ 1 0)")
  (ev "(r/evaluate {} [:bogus])")
  (ev "(doc r/validate)")
  (ev "(defn ^:private helper [x] (* 2 x)) (helper 21)" "rules.engine")
  ;; edit the source: add a function, rename another -> reload should pick it up and a stale call must fail
  (let [f (str ws "/src/rules/engine.clj") src (slurp f)]
    (spit f (str src "\n(defn brand-new [] :fresh)\n"))
    (ev "(r/brand-new)")
    (spit f (str/replace (str src "\n(defn brand-new [] :fresh)\n") "(defn brand-new [] :fresh)" "(defn renamed-new [] :fresh)"))
    (Thread/sleep 1100)
    (fs/set-last-modified-time f (System/currentTimeMillis))
    (ev "(r/brand-new)")
    (ev "(r/renamed-new)")
    (spit f (str src "\n(defn broken [] (undefined-thing 1))\n"))
    (ev "(r/renamed-new)")
    (spit f src)
    (ev "(count (r/validate [:and]))"))
  (ev "(loop [] (recur))")
  (println "alive after timeout?" (repl/alive? h))
  (repl/stop! h)
  (sb/kill-all! 9))
