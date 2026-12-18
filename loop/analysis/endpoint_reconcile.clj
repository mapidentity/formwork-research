;; Direct model-endpoint requests: detection and accounting (SAP.md section 4.1, item 7).
;;
;;   bb loop/analysis/endpoint_reconcile.clj RESULTS-DIR ACCESS-LOG [OUT.csv]
;;
;; Every request to the model reaches it through the model proxy, which logs each one (time,
;; method, path, status, bytes, upstream time; no headers, no bodies) to a root-only access log
;; that no run can read. The runs are sequential. So, per run, every POST under /v1/ that the
;; proxy logged within the run's span is either one of Pi's own requests (recorded in the run's
;; metrics), one of Pi's context compactions (a summarizing request, not counted as a request),
;; or a direct request the agent made in some other way (a shell command, a script, an
;; evaluation in the application).
;;
;;   direct = proxy POSTs in the span - recorded requests - compactions
;;
;; The span is the run's own: from its start until its end (started-at + run-ms), and at least
;; until 5 s after the agent's session ended. The harness's model check (GET /scripted) is not a
;; POST and is counted apart. A negative `direct` means the reconciliation failed for that run:
;; an apparatus anomaly to investigate, never a value to analyse.
;;
;; Validated before the confirmatory batch on all 112 earlier model runs (the pilot, the re-pilot
;; and calibration): direct = 0 in every run (loop/JOURNAL.md, 2026-12-15).
(require '[clojure.edn :as edn] '[babashka.fs :as fs] '[cheshire.core :as json] '[clojure.string :as str])

(defn- inst-ms [s] (.toEpochMilli (java.time.Instant/parse s)))
(defn- num* [x] (cond (number? x) x (string? x) (or (parse-double x) 0.0) :else 0.0))

(defn read-log [path]
  (->> (str/split-lines (slurp path))
       (remove str/blank?)
       (map #(json/parse-string % true))
       (mapv #(assoc % :ms (long (* 1000 (:msec %)))))))

(defn span [r]
  (let [t0 (inst-ms (:started-at r))
        t-end (+ (or (:t-prompt r) t0) (or (:wall-ms r) 0) 5000)]
    [t0 (max t-end (+ t0 (or (:run-ms r) 0)))]))

(defn inference? [e] (and (= "POST" (:method e)) (str/starts-with? (str (:uri e)) "/v1/")))

(defn row [log r]
  (let [[t0 t1] (span r)
        in (filter #(<= t0 (:ms %) t1) log)
        posts (filter inference? in)
        recorded (or (get-in r [:metrics :requests]) 0)
        compactions (or (get-in r [:metrics :compactions]) 0)
        direct (- (count posts) recorded compactions)
        ;; the log cannot tell a direct request from one of Pi's, so time and bytes are given for
        ;; all of the run's model requests together: exact, and inclusive of any direct request
        other (remove #(or (inference? %) (= "/scripted" (:uri %))) in)]
    {:task (:task r) :arm (:arm r) :rep (:rep r) :infra (boolean (:infra? r))
     :recorded-requests recorded :compactions compactions :proxy-posts (count posts)
     :direct-requests direct
     :proxy-upstream-s (format "%.1f" (double (reduce + (map (comp num* :upstream_response_s) posts))))
     :proxy-resp-bytes (reduce + (map :resp_bytes posts))
     :other-endpoint-accesses (count other)
     :transcript-rule (or (get-in r [:metrics :model-endpoint]) 0)
     :anomaly (neg? direct)}))

(defn -main [results-dir access-log & [out]]
  (let [log (read-log access-log)
        recs (for [f (fs/glob results-dir "**/record.edn")]
               (edn/read-string {:default (fn [_ v] v)} (slurp (str f))))
        rows (->> recs (filter :started-at) (map #(row log %)) (sort-by (juxt :task :arm :rep)))
        cols [:task :arm :rep :infra :recorded-requests :compactions :proxy-posts :direct-requests
              :proxy-upstream-s :proxy-resp-bytes :other-endpoint-accesses :transcript-rule :anomaly]
        csv (str/join "\n" (cons (str/join "," (map name cols))
                                 (map (fn [r] (str/join "," (map #(get r %) cols))) rows)))]
    (when out (spit out (str csv "\n")))
    (println "runs" (count rows)
             "| affected (direct > 0 or transcript rule > 0):"
             (count (filter #(or (pos? (:direct-requests %)) (pos? (:transcript-rule %))) rows))
             "| direct requests:" (reduce + (map #(max 0 (:direct-requests %)) rows))
             "| other endpoint accesses:" (reduce + (map :other-endpoint-accesses rows))
             "| anomalies:" (count (filter :anomaly rows)))
    (when-not out (println csv))))

(apply -main *command-line-args*)
