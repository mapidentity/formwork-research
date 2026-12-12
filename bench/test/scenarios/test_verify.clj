(require '[bench.configs :as configs] '[bench.task :as task] '[bench.sandbox :as sb] '[babashka.fs :as fs] '[clojure.string :as str])
(def W 9)
(sb/ensure-user! W)
(sb/kill-all! W)
(sb/clean-home! W)
(let [t (task/load-task (str task/tasks-root "/agentic/st-05-debug-sales"))
      ws (task/materialize! t W)
      _ (sb/user-deps! W nil)
      config (configs/get-config (or (first *command-line-args*) "auto"))
      ctx ((:init config) {:ws ws :worker W :state (atom {})})
      call (fn [label last? name args]
             (let [tool (first (filter #(= name (:name %)) (:tools config)))
                   t0 (System/currentTimeMillis)
                   r ((:handler tool) (assoc ctx :last-in-turn? last?) args)]
               (println "\n--- " label "|" name "| last?" last? "| error?" (boolean (:error? r)) "|" (- (System/currentTimeMillis) t0) "ms | verify:" (pr-str (get-in r [:meta :verify])))
               (println (let [s (str (:text r))] (if (> (count s) 1500) (str (subs s 0 600) "\n   […]\n" (subs s (- (count s) 800))) s)))))]
  (call "1 read only" true "read" {:path "src/sales/aggregate.clj"})
  (call "2 first edit of a turn (not last)" false "edit"
        {:path "src/sales/aggregate.clj" :oldText "(sort-by :revenue)" :newText "(sort-by (juxt (comp - :revenue) :product))"})
  (call "3 last call of the turn: a read" true "read" {:path "src/sales/core.clj"})
  (call "4 break a function" true "edit"
        {:path "src/sales/aggregate.clj" :oldText "(update-vals (group-by :region sales) total-revenue)" :newText "(update-vals (group-by :region sales) count)"})
  (call "5 repair it" true "edit"
        {:path "src/sales/aggregate.clj" :oldText "(update-vals (group-by :region sales) count)" :newText "(update-vals (group-by :region sales) total-revenue)"})
  (call "6 compile error" true "edit"
        {:path "src/sales/aggregate.clj" :oldText "(transduce (map :revenue) + 0M sales)" :newText "(transduce (map :revenue) + 0M (remove-nils sales))"})
  (call "7 undo through bash and run the suite there" true "bash"
        {:command "sed -i 's/(remove-nils sales)/sales/' src/sales/aggregate.clj && clojure -M:test 2>&1 | tail -3"})
  (call "8 unreadable beyond repair" true "edit"
        {:path "src/sales/aggregate.clj" :oldText "(defn revenue-by-region" :newText "(defn revenue-by-region \"oops"})
  (call "9 undo" true "edit"
        {:path "src/sales/aggregate.clj" :oldText "(defn revenue-by-region \"oops" :newText "(defn revenue-by-region"})
  (call "10 a hanging test" true "write"
        {:path "test/sales/hang_test.clj" :content "(ns sales.hang-test\n  (:require [clojure.test :refer [deftest is]]))\n\n(deftest hanging-test\n  (is (= 1 @(promise))))\n"})
  (call "11 bash subset run after a change" true "bash"
        {:command "rm test/sales/hang_test.clj && clojure -M:test -n sales.core-test 2>&1 | tail -3"})
  (when-let [done (:done config)] (done ctx))
  (sb/kill-all! W))
