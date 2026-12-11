;; Mechanical check (no model) that every configuration planned for the storefront experiments
;; initialises on a storefront development task and that its basic tools work there.
;; Usage: bb test/scenarios/test_storefront_configs.clj [task-dir-name [config-id ...]]
;;        (defaults: sf-01-money-allocation; conv auto auto-repl auto-repl+map cmcp-repl)
(require '[bench.configs :as configs] '[bench.task :as task] '[bench.sandbox :as sb] '[clojure.string :as str])
(def W 9)
(def task-name (or (first *command-line-args*) "sf-01-money-allocation"))
(doseq [id (or (seq (rest *command-line-args*)) ["conv" "auto" "auto-repl" "auto-repl+map" "cmcp-repl"])]
  (sb/ensure-user! W)
  (sb/kill-all! W)
  (sb/clean-home! W)
  (let [t (task/load-task (str "/workspace/bench/tasks/storefront/" task-name))
        ws (task/materialize! t W)
        _ (sb/user-deps! W nil)
        config (configs/get-config id)
        t0 (System/currentTimeMillis)
        ctx0 (merge {:ws ws :worker W :task t :state (atom {})} (:ctx config))
        ctx (if-let [init (:init config)] (init ctx0) ctx0)
        init-ms (- (System/currentTimeMillis) t0)
        tools (:tools config)
        system ((:system config) {:tools tools :ws ws :task t})
        call (fn [name args]
               (if-let [tool (first (filter #(= name (:name %)) tools))]
                 (let [t0 (System/currentTimeMillis)
                       r ((:handler tool) (assoc ctx :last-in-turn? true) args)
                       s (str (:text r))]
                   (println (format "  %-14s error?=%-5s %5d ms | %s" name (boolean (:error? r)) (- (System/currentTimeMillis) t0)
                                    (str/replace (if (> (count s) 260) (str (subs s 0 120) " […] " (subs s (- (count s) 120))) s) "\n" "⏎"))))
                 (println (format "  %-14s (not in this configuration)" name))))]
    (println (format "\n== %s: init %d ms, %d tools %s, system prompt %d chars, project map: %s"
                     id init-ms (count tools) (pr-str (mapv :name tools)) (count system)
                     (boolean (str/includes? system "# Project map"))))
    (call "read" {:path "deps.edn"})
    (call "bash" {:command "clojure -M:test 2>&1 | tail -3"})
    (call "clj_eval" {:code "(+ 1 2)"})
    (call "clj_test" {})
    (call "clojure_eval" {:code "(+ 1 2)"})
    (when-let [done (:done config)] (done ctx))
    (sb/kill-all! W)))
