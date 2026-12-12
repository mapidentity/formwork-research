;; Offline experiment: how many single-shot generations that fail to READ are recovered by
;; deterministic delimiter repair (parinfer indent mode via parinferish), with zero model calls?
;; Usage: bb scripts/repair_offline.clj <exp> <dataset> <variant>...
(require '[babashka.fs :as fs]
         '[bench.oneshot :as oneshot]
         '[bench.paths :as paths]
         '[bench.sandbox :as sb]
         '[cheshire.core :as json]
         '[clojure.java.io :as io]
         '[edamame.core :as e]
         '[parinferish.core :as par])

(defn parse-error [s]
  (try (e/parse-string-all s {:all true :read-cond :allow :features #{:clj}
                              :readers (fn [_] identity) :auto-resolve name})
       nil
       (catch clojure.lang.ExceptionInfo ex
         (let [d (ex-data ex)]
           {:delimiter? (contains? d :edamame/opened-delimiter)
            :message (ex-message ex)}))
       (catch Exception ex {:delimiter? false :message (ex-message ex)})))

(defn repair [s]
  (try (par/flatten (par/parse s {:mode :indent}))
       (catch Exception _ nil)))

(let [[exp dataset & variants] *command-line-args*
      tests (into {} (map (juxt :name :tests)) (oneshot/load-dataset dataset))]
  (sb/ensure-user! 1)
  (fs/copy (paths/path "bench/resources/oneshot_runner.clj") oneshot/runner {:replace-existing true})
  (doseq [v variants]
    (let [rows (with-open [r (io/reader (paths/path "results" exp dataset v "items.jsonl"))]
                 (mapv #(json/parse-string % true) (line-seq r)))
          unreadable (filter #(= "read" (:stage %)) rows)
          outcomes (for [row unreadable]
                     (let [code (:code row)
                           err (parse-error code)
                           fixed (repair code)
                           fixed-ok? (and fixed (nil? (parse-error fixed)))
                           result (when fixed-ok? (oneshot/execute! 1 fixed (get tests (:name row))))]
                       {:name (:name row)
                        :edamame-delimiter-error (:delimiter? err)
                        :error (:message err)
                        :repair-parses fixed-ok?
                        :after-repair (some-> result :stage name)}))]
      (println "==" v ": unreadable" (count unreadable) "of" (count rows))
      (doseq [o outcomes] (println "  " (pr-str o)))
      (println "   summary:" {:unreadable (count unreadable)
                              :repair-parses (count (filter :repair-parses outcomes))
                              :pass-after-repair (count (filter #(= "pass" (:after-repair %)) outcomes))})
      ;; safety: repair must be the identity on code that already reads
      (let [readable (remove #(#{"read" "empty" "llm-error"} (:stage %)) rows)
            changed (remove (fn [row] (let [c (:code row)] (or (parse-error c) (= c (repair c))))) readable)]
        (println "   parinfer changed" (count changed) "of" (count readable) "already-readable programs (if applied unconditionally)")))))
