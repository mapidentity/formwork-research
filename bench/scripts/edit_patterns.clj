;; How do the model's edits look? (multi-edit turns, repairs, what follows a repair)
(require '[bench.report :as report] '[clojure.string :as str])
(doseq [[exp config] (partition 2 *command-line-args*)]
  (let [runs (filter #(= config (:config %)) (report/load-runs exp))
        stats (atom {:runs 0 :turns 0 :edit-calls 0 :write-calls 0 :turns-multi-edit-same-file 0 :multi-edit-calls 0
                     :repaired-edit 0 :repaired-write 0 :unreadable-edit 0 :unreadable-write 0 :bash-unreadable 0
                     :read-after-repair 0 :mismatch-notes 0 :lint-notes 0})]
    (doseq [r runs
            :let [events (report/load-trace exp config (:task r) (:rep r))
                  tools (filter #(= "tool" (:type %)) events)
                  by-turn (group-by :turn tools)]]
      (swap! stats update :runs inc)
      (swap! stats update :turns + (count by-turn))
      (doseq [[turn calls] by-turn
              :let [edits (filter #(= "edit" (:name %)) calls)
                    per-file (frequencies (map #(get-in % [:args :path]) edits))]]
        (swap! stats update :edit-calls + (count edits))
        (swap! stats update :write-calls + (count (filter #(= "write" (:name %)) calls)))
        (when (some #(> % 1) (vals per-file))
          (swap! stats update :turns-multi-edit-same-file inc)
          (swap! stats update :multi-edit-calls + (reduce + (filter #(> % 1) (vals per-file)))))
        (doseq [c calls
                :let [st (get-in c [:meta :check-status])
                      sts (if (sequential? st) st [st])]]
          (when (str/includes? (str (:result c)) "indentation") (when-not (some #{"repaired"} sts) (swap! stats update :mismatch-notes inc)))
          (when (str/includes? (str (:result c)) "clj-kondo found") (swap! stats update :lint-notes inc))
          (cond
            (and (= "bash" (:name c)) (some #{"unreadable"} sts)) (swap! stats update :bash-unreadable inc)
            (some #{"repaired"} sts) (do (swap! stats update (keyword (str "repaired-" (:name c))) (fnil inc 0))
                                         ;; does the model read the same file in the next turn?
                                         (let [path (get-in c [:args :path])
                                               nxt (get by-turn (inc turn))]
                                           (when (some #(and (= "read" (:name %)) (= path (get-in % [:args :path]))) nxt)
                                             (swap! stats update :read-after-repair inc))))
            (some #{"unreadable"} sts) (swap! stats update (keyword (str "unreadable-" (:name c))) (fnil inc 0))))))
    (println exp config (pr-str (into (sorted-map) @stats)))))
