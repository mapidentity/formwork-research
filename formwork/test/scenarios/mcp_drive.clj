(require '[babashka.fs :as fs] '[babashka.process :as p] '[cheshire.core :as json] '[clojure.java.io :as io]
         '[clojure.string :as str])
(def formwork-bin ; this checkout's launcher: test/scenarios/ -> formwork/bin/formwork
  (str (-> *file* fs/absolutize fs/normalize fs/parent fs/parent fs/parent (fs/path "bin/formwork"))))
(def proc (p/process {:dir "proj" :err :inherit} formwork-bin "mcp"))
(def w (io/writer (:in proc)))
(def r (io/reader (:out proc)))
(def id (atom 0))
(defn send! [method params & [notification?]]
  (let [m (cond-> {:jsonrpc "2.0" :method method :params params} (not notification?) (assoc :id (swap! id inc)))]
    (.write w (str (json/generate-string m) "\n")) (.flush w)
    (when-not notification? (json/parse-string (.readLine r) true))))
(defn call [name args]
  (let [t0 (System/currentTimeMillis)
        resp (send! "tools/call" {:name name :arguments args})
        text (get-in resp [:result :content 0 :text])]
    (println "\n---" name (pr-str args) "| isError" (get-in resp [:result :isError]) "|" (- (System/currentTimeMillis) t0) "ms")
    (println (if (> (count (str text)) 700) (str (subs text 0 700) " […]") text))))
(let [init (send! "initialize" {:protocolVersion "2025-03-26" :capabilities {} :clientInfo {:name "drive" :version "0"}})]
  (println "initialize:" (pr-str (update (:result init) :instructions #(str (subs % 0 60) "…")))))
(send! "notifications/initialized" {} true)
(let [tools (get-in (send! "tools/list" {}) [:result :tools])]
  (println "tools:" (mapv :name tools) "| definition chars:" (count (json/generate-string tools))))
(call "clj_eval" {:code "(require '[sales.aggregate :as a]) (a/revenue-by-region [{:region :emea :revenue 2M} {:region :emea :revenue 3M}])"})
;; the harness's own edit tool leaves a file unbalanced and introduces an unresolved symbol
(let [f "proj/src/sales/aggregate.clj" s (slurp f)]
  (spit f (-> s (str/replace "(update-vals (group-by :region sales) total-revenue))" "(update-vals (group-by :region sales) total-revenu)"))))
(call "clj_eval" {:code "(a/revenue-by-region [])"})
(call "clj_replace_form" {:path "src/sales/aggregate.clj" :name "revenue-by-region"
                          :code "(defn revenue-by-region\n  \"Returns a map of region -> total revenue.\"\n  [sales]\n  (update-vals (group-by :region sales) total-revenue)"})
(call "clj_eval" {:code "(a/revenue-by-region [{:region :emea :revenue 2M}])"})
(call "clj_test" {:target "sales.core-test/region-test"})
(call "clj_outline" {:path "src/sales/aggregate.clj"})
(call "clj_check" {})
(call "clj_eval" {})
(println (pr-str (send! "nonsense/method" {})))
(.close w)
(println "exit:" (:exit @proc))
