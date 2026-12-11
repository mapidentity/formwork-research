;; Staged execution of one generated solution, in a fresh JVM:
;;   1. read every form      -> failure = :read     (unbalanced delimiters, invalid tokens)
;;   2. load the candidate   -> failure = :compile  (unresolved symbols, bad special forms) or :load (runtime error at top level)
;;   3. load the tests       -> clojure.test prints its own summary; uncaught failure = :test-load
;; The last line printed is `::RESULT <edn>`; the harness combines it with the clojure.test summary.
(require '[clojure.string :as str])

(defn read-all [^String s]
  (let [rdr (clojure.lang.LineNumberingPushbackReader. (java.io.StringReader. s))]
    (loop [n 0]
      (let [form (read {:eof ::eof :read-cond :allow} rdr)]
        (if (= form ::eof) n (recur (inc n)))))))

(defn describe [^Throwable e]
  (let [root (loop [t e] (if-let [c (.getCause t)] (recur c) t))
        phase (some-> (ex-data e) :clojure.error/phase)]
    {:class (.getName (class root))
     :phase phase
     :message (let [m (str (.getMessage root))] (subs m 0 (min 400 (count m))))}))

;; Record what clojure.test reports, so that the harness gets the exception class/message of
;; each erroring assertion instead of only a stack-trace tail.
(require 'clojure.test)
(def problems (atom []))
(alter-var-root #'clojure.test/report
                (fn [orig]
                  (fn [m]
                    (when (#{:error :fail} (:type m))
                      (swap! problems conj
                             (binding [*print-length* 20 *print-level* 6]
                               (let [clip #(let [s (pr-str %)] (subs s 0 (min 300 (count s))))]
                                 (if (instance? Throwable (:actual m))
                                   (assoc (describe (:actual m)) :type :error :expected (clip (:expected m)))
                                   {:type (:type m) :expected (clip (:expected m)) :actual (clip (:actual m))})))))
                    (orig m))))

(let [[cand tests] *command-line-args*
      result
      (try
        (let [n (read-all (slurp cand))]
          (try
            (load-file cand)
            (try
              (load-file tests)
              {:stage :done :forms n :problems (vec (take 6 @problems)) :problem-count (count @problems)}
              (catch Throwable e (assoc (describe e) :stage :test-load :forms n)))
            (catch Throwable e
              (let [d (describe e)]
                (assoc d :forms n
                       :stage (if (#{:read-source :macro-syntax-check :macroexpansion :compile-syntax-check :compilation} (:phase d))
                                :compile
                                :load))))))
        (catch Throwable e (assoc (describe e) :stage :read)))]
  (flush)
  (println)
  (println "::RESULT" (pr-str result))
  (flush)
  (shutdown-agents)
  (System/exit 0))
