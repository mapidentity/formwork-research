;; Offline: how well do static diagnostics (clj-kondo via formwork.lint) predict that a
;; generated solution is broken?  Usage: bb scripts/lint_offline.clj <exp> <dataset> <variant>...
(require '[cheshire.core :as json] '[clojure.java.io :as io] '[clojure.string :as str]
         '[bench.paths :as paths] '[formwork.lint :as lint] '[formwork.repair :as repair])
(let [[exp dataset & variants] *command-line-args*]
  (doseq [v variants]
    (let [rows (with-open [r (io/reader (paths/path "results" exp dataset v "items.jsonl"))]
                 (mapv #(json/parse-string % true) (line-seq r)))
          rows (filter :code rows)
          analysed (for [row rows
                         :let [readable? (nil? (repair/check (:code row)))
                               fs (when readable? (lint/actionable (lint/lint-text (:code row) "src/solution.clj")))]]
                     (assoc row :readable readable?
                            :broken (filter #(= :broken (:tier %)) fs)
                            :suspicious (filter #(= :suspicious (:tier %)) fs)))
          pass (filter :pass analysed) fail (remove :pass analysed)
          flagged? #(or (not (:readable %)) (seq (:broken %)))]
      (println "==" v)
      (println (format "   failing: %d, flagged broken/unreadable: %d (%.0f%%); with suspicious-only: %d"
                       (count fail) (count (filter flagged? fail)) (* 100.0 (/ (count (filter flagged? fail)) (max 1 (count fail))))
                       (count (filter #(and (not (flagged? %)) (seq (:suspicious %))) fail))))
      (println (format "   passing: %d, flagged broken: %d (false alarms); with suspicious: %d"
                       (count pass) (count (filter flagged? pass)) (count (filter #(seq (:suspicious %)) pass))))
      (println "   broken findings on failing code:" (pr-str (frequencies (mapcat #(map :type (:broken %)) fail))))
      (println "   by stage (flagged/total):"
               (pr-str (into (sorted-map) (for [[st rs] (group-by :stage fail)] [st [(count (filter flagged? rs)) (count rs)]]))))
      (doseq [r (filter flagged? pass)]
        (println "   FALSE ALARM" (:name r) (pr-str (map :message (:broken r)))))
      (println "   suspicious on passing:" (pr-str (frequencies (mapcat #(map :type (:suspicious %)) pass))))
      (println "   suspicious on failing:" (pr-str (frequencies (mapcat #(map :type (:suspicious %)) fail)))))))
