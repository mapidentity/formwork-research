;; formwork's test runner for Babashka projects, started as
;;   bb [--config <project>/bb.edn] bb_test_runner.clj '<edn options>'
;; with the options {:root :paths :test-paths :extra-deps :target} (see formwork.runtime).
;;
;; It does for a Babashka project what `clojure -M:test` with formwork's guard
;; (test_guard.clj) does for a JVM project, and prints the same clojure.test report, so
;; formwork reads both the same way:
;;   * values in failure and error reports are printed with limits: an infinite lazy
;;     sequence in a failing assertion would otherwise print until memory runs out;
;;   * file names in reports are relative to the project root;
;;   * FORMWORK_TEST_DEADLINE_S ends a run that takes too long, naming the running test.
;;     (A JVM run is also stopped when it stalls; Babashka cannot see thread CPU time, so
;;     here only the deadline applies.)
;;   * a namespace that does not load is reported with file, line and column.
(require '[babashka.classpath :as cp]
         '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[clojure.string :as str]
         '[clojure.test :as t])

(def opts (edn/read-string (first *command-line-args*)))
(def root (:root opts))

(when (seq (:extra-deps opts))
  ((requiring-resolve 'babashka.deps/add-deps) {:deps (:extra-deps opts)}))
(doseq [p (:paths opts)] (cp/add-classpath p))

(defn- relative [file]
  (let [f (str file)
        prefix (str root java.io.File/separator)]
    (if (str/starts-with? f prefix) (subs f (count prefix)) f)))

(defn- ns-of [^java.io.File f]
  (try
    (with-open [r (java.io.PushbackReader. (io/reader f))]
      (loop []
        (let [form (read {:read-cond :allow :eof ::eof} r)]
          (cond (= ::eof form) nil
                (and (seq? form) (= 'ns (first form)) (symbol? (second form))) (second form)
                :else (recur)))))
    (catch Throwable _ nil)))

(def test-nses
  (let [all (->> (:test-paths opts)
                 (mapcat #(file-seq (io/file %)))
                 (filter #(and (.isFile ^java.io.File %) (re-find #"\.(clj|cljc|bb)$" (.getName ^java.io.File %))))
                 (keep ns-of)
                 distinct
                 sort)
        named (filter #(str/ends-with? (str %) "-test") all)]
    ;; the convention of clojure.test runners: namespaces ending in -test; else all of them
    (vec (if (seq named) named all))))

;; ------------------------------------------------------------------ reporting

;; Babashka's built-in report printer does not see *print-length* bound here, so the values
;; are rendered with limits first and handed on as symbols that print as they are.
(defn- bounded [x]
  (if (instance? Throwable x)
    x
    (symbol (binding [*print-length* (or *print-length* 100)
                      *print-level* (or *print-level* 12)]
              (pr-str x)))))

;; (defmethod, not .addMethod: Babashka dispatches through the multimethod it defines)
(doseq [k [:fail :error]]
  (let [original (get-method t/report k)]
    (defmethod t/report k [m]
      (original (cond-> (-> m (update :expected bounded) (update :actual bounded))
                  (:file m) (update :file relative))))))

(def running (atom {:var nil :since (System/currentTimeMillis)}))

(doseq [[k f] {:begin-test-var (fn [m] (reset! running {:var (:var m) :since (System/currentTimeMillis)}))
               :end-test-var (fn [_] (swap! running assoc :var nil))}]
  (let [original (get-method t/report k)]
    (defmethod t/report k [m] (f m) (original m))))

(when-let [deadline-s (some-> (System/getenv "FORMWORK_TEST_DEADLINE_S") parse-long)]
  (let [^java.io.PrintStream out System/out]
    (doto (Thread.
           ^Runnable
           (fn []
             (Thread/sleep (* 1000 deadline-s))
             (let [{v :var since :since} @running
                   where (if v
                           (str (symbol (str (ns-name (:ns (meta v)))) (str (:name (meta v))))
                                " (running for " (quot (- (System/currentTimeMillis) since) 1000) " s)")
                           "outside a test (while loading code or in a fixture)")]
               (.println out (str "\nTEST TIMED OUT in " where ": the run was stopped after " deadline-s " s."))
               (.flush out)
               (.halt (Runtime/getRuntime) 3))))
      (.setDaemon true)
      (.start))))

;; ------------------------------------------------------------------ running

(defn- load-error [ns-sym ^Throwable e]
  (let [{:keys [file line column]} (ex-data e)]
    (str "Could not load " ns-sym ": " (or (ex-message e) (.getName (class e)))
         (when line (str "\n  at " (relative (or file "?")) ":" line (when column (str ":" column)))))))

(defn- load! [ns-sym]
  (try (require ns-sym) nil
       (catch Throwable e (load-error ns-sym e))))

(defn- run-var [v]
  (binding [t/*report-counters* (ref t/*initial-report-counters*)]
    (t/do-report {:type :begin-test-ns :ns (:ns (meta v))})
    (t/test-vars [v])
    (let [counters @t/*report-counters*]
      (t/do-report (assoc counters :type :summary))
      counters)))

(let [target (:target opts)
      [ns-part var-part] (when (not= "all" target) (str/split target #"/" 2))
      nses (if (= "all" target) test-nses [(symbol ns-part)])
      failure (some load! nses)]
  (cond
    failure
    (do (println failure) (flush) (System/exit 1))

    (empty? nses)
    (do (println "No test namespaces found in" (str/join ", " (map relative (:test-paths opts))))
        (System/exit 1))

    :else
    (let [{:keys [fail error]}
          (if var-part
            (if-let [v (ns-resolve (symbol ns-part) (symbol var-part))]
              (run-var v)
              (do (println (str "No test " target " found.")) (System/exit 1)))
            (apply t/run-tests nses))]
      (flush)
      (System/exit (if (zero? (+ fail error)) 0 1)))))
