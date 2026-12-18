;; Candidates for CODING.md section 2.2, the consequential ambiguous cases, with what a reviewer
;; needs to decide whether the apparatus worked. Written after the confirmatory batch
;; (2026-12-18), outside the frozen apparatus. Read-only.
;;
;;   bb loop/analysis/ambiguous_cases.clj RESULTS-DIR > ambiguous.md
;;
;; The criteria (section 2.2):
;; - levels that disagree in an unusual way: loaded but not effective (loaded, live fails, fresh
;;   passes); live but not reproducible (live passes, fresh fails); verified with a failed check;
;; - a check that failed with an error of the check itself (an exception in its detail);
;; - a run ended at a limit within 60 s of a source change;
;; - a harness log with a warning.
(require '[clojure.edn :as edn] '[babashka.fs :as fs] '[cheshire.core :as json] '[clojure.string :as str])

(defn clip [s n] (let [s (str/replace (str s) #"\s+" " ")] (if (> (count s) n) (str (subs s 0 n) " …") s)))

(defn fresh-items [dir]
  (let [f (str dir "/fresh-check.txt")]
    (if (fs/exists? f)
      (for [[_ id p d] (re-seq #"\{:id (:fresh/[a-z0-9-]+), :pass\? (true|false), :detail ((?:\"(?:[^\"\\]|\\.)*\")|nil)" (slurp f))]
        {:id id :pass? (= p "true") :detail d})
      [])))

(defn last-src-change-ms [dir t0]
  (let [evs (->> (str/split-lines (slurp (str dir "/events.jsonl")))
                 (keep #(try (json/parse-string % true) (catch Exception _ nil)))
                 (filter #(>= (:t % 0) t0)))
        ch (filter #(and (= "tool_execution_start" (:type %)) (#{"edit" "write"} (:toolName %))
                         (re-find #"/src/" (str (get-in % [:args :path])))) evs)]
    (some-> (last ch) :t)))

(defn errorish? [d] (re-find #"(?i)exception|error|timed? ?out|refused|no response|nil response" (str d)))

(let [[results] *command-line-args*]
  (println "# Consequential ambiguous cases: candidates (CODING.md §2.2)\n")
  (doseq [f (sort (map str (fs/glob results "*/*/r*/record.edn")))
          :let [r (edn/read-string (slurp f))
                dir (str (fs/parent f))
                lv (:levels r)
                live (get-in r [:checks :live])
                fresh (fresh-items dir)
                failed (concat (remove :pass? live) (remove :pass? fresh))
                reasons (cond-> []
                          (and (:loaded lv) (not (:observed-live lv)) (:fresh-checks lv)) (conj "loaded but not effective")
                          (and (:observed-live lv) (not (:fresh-checks lv))) (conj "live but not reproducible")
                          (and (:verified lv) (seq failed)) (conj "verified with a failed check")
                          (some #(errorish? (:detail %)) failed) (conj "a failed check's detail reads like an error")
                          (and (= :limit (:end r))
                               (let [lc (last-src-change-ms dir (:t-prompt r 0))
                                     end (+ (:t-prompt r 0) (:wall-ms r 0))]
                                 (and lc (< (- end lc) 60000)))) (conj "ended at a limit within 60 s of a source change"))
                warn (when (fs/exists? (str dir "/harness.log"))
                       (->> (str/split-lines (slurp (str dir "/harness.log")))
                            (filter #(re-find #"(?i)\bwarn|warning\b" %)) (map #(clip % 200)) seq))
                reasons (cond-> reasons warn (conj "harness log warning"))]
          :when (seq reasons)]
    (println (format "## %s %s r%s (%s; end %s)\n" (:task r) (:arm r) (:rep r) (name (:category r)) (name (:end r))))
    (println (format "- reasons: %s" (str/join "; " reasons)))
    (println (format "- levels: %s; app-process %s" (pr-str (select-keys lv [:loaded :observed-live :fresh-process :fresh-checks :verified])) (pr-str (:app-process r))))
    (doseq [c failed] (println (format "- failed %s: %s" (:id c) (clip (:detail c) 300))))
    (doseq [w warn] (println (format "- harness: %s" w)))
    (println)))
