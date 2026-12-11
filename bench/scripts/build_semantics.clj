;; Builds datasets/clj-semantics.jsonl from datasets/src/clj-semantics.txt.
;; Ground truth is computed by evaluating each snippet in a fresh namespace (JVM Clojure).
;; Run: clojure -Sdeps '{:deps {org.clojure/data.json {:mvn/version "2.5.1"}}}' -M scripts/build_semantics.clj
(require '[clojure.data.json :as json]
         '[clojure.edn :as edn]
         '[clojure.string :as str])

(defn parse-items [text]
  (->> (str/split text #"(?m)^;;; ")
       (remove str/blank?)
       (map (fn [chunk]
              (let [[header & body] (str/split-lines chunk)
                    [id category] (map str/trim (str/split header #"\|"))]
                {:name id :category category :code (str/trim (str/join "\n" body))})))))

(defn eval-snippet [code]
  (let [ns-sym (gensym "probe")]
    (binding [*ns* (create-ns ns-sym)]
      (try
        (refer-clojure)
        (let [rdr (clojure.lang.LineNumberingPushbackReader. (java.io.StringReader. code))
              value (loop [last-val nil]
                      (let [form (read {:eof ::eof :read-cond :allow} rdr)]
                        (if (= ::eof form) last-val (recur (eval form)))))
              printed (binding [*print-length* nil *print-level* nil] (pr-str value))]
          (if (= value (edn/read-string printed))
            {:expected printed}
            {:dropped (str "not EDN round-trippable: " printed)}))
        (catch Throwable t
          {:dropped (str "throws " (.getSimpleName (class (or (.getCause t) t))) ": " (.getMessage (or (.getCause t) t)))})
        (finally (remove-ns ns-sym))))))

(let [items (parse-items (slurp "datasets/src/clj-semantics.txt"))
      results (map #(merge % (eval-snippet (:code %))) items)
      kept (remove :dropped results)]
  (doseq [r (filter :dropped results)]
    (println "DROPPED" (:name r) "-" (:dropped r)))
  (with-open [w (clojure.java.io/writer "datasets/clj-semantics.jsonl")]
    (doseq [r kept]
      (.write w (str (json/write-str (select-keys r [:name :category :code :expected])) "\n"))))
  (println "kept" (count kept) "of" (count items))
  (println (into (sorted-map) (frequencies (map :category kept))))
  (shutdown-agents))
