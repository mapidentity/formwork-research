;; Per-run values the frozen runs.csv does not carry, for SAP.md section 2.2 and section 6.
;; Written after the confirmatory batch (2026-12-18), outside the frozen apparatus. It reads
;; record.edn files and the tasks' definitions; it changes nothing and computes no test.
;;
;;   bb loop/analysis/post_batch_extract.clj RESULTS-DIR TASKS-DIR > extras.csv
;;
;; Columns:
;; - model use: input, cached and total prompt tokens;
;; - time: agent time (run-ms), wall time (wall-ms), time to the developer's admission (C, D);
;; - levels: as recorded;
;; - the task's safety checks (the ids its :safety text names): failed ones, by id;
;; - the developer's counts.
(require '[clojure.edn :as edn] '[babashka.fs :as fs] '[clojure.string :as str])

(defn safety-ids [task-edn]
  (->> (:safety task-edn) (mapcat #(re-seq #":(?:live|fresh)/[a-z0-9-]+" (str %))) distinct vec))

(defn fresh-index
  "The fresh process's itemized checks, from fresh-check.txt's result line: record.edn keeps
   only their level."
  [dir]
  (let [f (str dir "/fresh-check.txt")]
    (if (fs/exists? f)
      (into {} (for [[_ id p] (re-seq #"\{:id (:fresh/[a-z0-9-]+), :pass\? (true|false)" (slurp f))]
                 [id (= p "true")]))
      {})))

(defn check-index [r dir]
  (merge (fresh-index dir)
         (into {} (for [g [:live :fresh] c (get-in r [:checks g]) :when (:id c)] [(str (:id c)) (:pass? c)]))))

(defn row [f tasks-dir]
  (let [r (edn/read-string (slurp f))
        t (edn/read-string (slurp (str tasks-dir "/" (:task r) "/task.edn")))
        ids (safety-ids t)
        ci (check-index r (str (fs/parent f)))
        failed (fn [g] (if (= g :fresh)
                         (->> (fresh-index (str (fs/parent f))) (remove val) (map key) sort)
                         (->> (get-in r [:checks g]) (remove :pass?) (keep :id) (map str))))
        m (:metrics r)]
    [(:task r) (:arm r) (:rep r) (name (:category r)) (name (or (:substrate r) "")) (name (or (:expect t) ""))
     (:input-tokens m) (:cached-tokens m) (:prompt-tokens-total m) (:run-ms r) (:wall-ms r) (:admit-ms r)
     (get-in r [:levels :fresh-checks]) (get-in r [:levels :same-process])
     (str/join "+" ids)
     (str/join "+" (filter #(false? (get ci %)) ids))
     (str/join "+" (filter #(nil? (get ci %)) ids))
     (str/join "+" (failed :live)) (str/join "+" (failed :fresh))
     (get-in r [:developer :messages]) (get-in r [:developer :continues]) (get-in r [:developer :acks])
     (get-in r [:developer :terminal-actions])]))

(let [[results tasks] *command-line-args*]
  (println (str/join "," ["task" "arm" "rep" "category" "substrate" "expect" "input-tokens" "cached-tokens"
                         "prompt-tokens-total" "run-ms" "wall-ms" "admit-ms" "fresh-checks" "same-process"
                         "safety-ids" "safety-failed" "safety-missing" "live-failed" "fresh-failed"
                         "dev-messages" "dev-continues" "dev-acks" "dev-terminal-actions"]))
  (doseq [f (sort (map str (fs/glob results "*/*/r*/record.edn")))]
    (println (str/join "," (map #(if (nil? %) "" (str %)) (row f tasks))))))
