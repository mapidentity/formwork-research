(ns bench.tools.repl
  "Configuration C tools: a persistent project REPL (`clj_eval`) and a compact test runner
   (`clj_test`), on top of the checked conventional tools.

   clj_eval  persistent JVM with the project's classpath (incl. the :test alias); changed
             namespaces and their dependents are reloaded before each evaluation
             (formwork.repl / resources/formwork/repl_server.clj)
   clj_test  runs the project's test command in a FRESH JVM (so results cannot be coloured by
             REPL state) and returns a condensed report (formwork.testout)"
  (:require [babashka.fs :as fs]
            [bench.sandbox :as sb]
            [bench.tools.core :as core]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [formwork.repair :as repair]
            [formwork.repl :as repl]
            [formwork.testout :as testout]))

;; formwork's JVM-side files (resources/formwork/*.clj), readable by the sandbox users
(def server-file "/opt/clj-cache/formwork/repl_server.clj")

(defn- deps-stamp [ws]
  (let [f (fs/path ws "deps.edn")]
    (when (fs/exists? f) (fs/file-time->millis (fs/last-modified-time f)))))

(defn- start-repl! [{:keys [ws worker]}]
  (let [{:keys [exit out]} (sb/exec! {:worker worker :dir ws :cmd "clojure -Spath -A:test 2>&1" :timeout-s 180})]
    (if-not (zero? exit)
      {:error (str "Could not compute the project classpath:\n" (str/trim out))}
      (let [h (repl/start! {:dir ws
                            :classpath (last (str/split-lines (str/trim out)))
                            :server-file server-file
                            :cmd-prefix ["setpriv" "--reuid" (sb/user worker) "--regid" (sb/user worker) "--init-groups"]
                            :env (sb/env-for worker)})
            ready (repl/await-ready! h 90000)]
        (if (get-in ready [:response :ready])
          {:handle h :deps-stamp (deps-stamp ws)}
          {:error (str "The REPL did not start:\n" (str/join "\n" (take-last 20 (:async ready))))})))))

(defn- ensure-repl!
  "Returns {:handle h :note str?} or {:error str}. Restarts the JVM when it died or when
   deps.edn changed."
  [ctx]
  (let [slot (get-in ctx [:fw :repl])
        {:keys [handle] :as current} @slot
        stale-deps? (and handle (not= (:deps-stamp current) (deps-stamp (:ws ctx))))]
    (cond
      (and handle (repl/alive? handle) (not stale-deps?)) {:handle handle}
      :else
      (do (when handle (repl/stop! handle))
          (let [r (start-repl! ctx)]
            (reset! slot (if (:error r) {} r))
            (cond-> r
              (and handle stale-deps?) (assoc :note ";; deps.edn changed: the REPL was restarted with the new classpath")
              (and handle (not stale-deps?)) (assoc :note ";; the REPL process had exited and was restarted; earlier REPL definitions are gone")))))))

(defn stop! [ctx]
  (when-let [h (:handle @(get-in ctx [:fw :repl]))]
    (repl/stop! h)))

(defn eval-handler [ctx {:keys [code ns timeout]}]
  (if (str/blank? code)
    (core/fail "Missing required parameter: code")
    (let [fix (repair/repair code)
          code' (if (= :repaired (:status fix)) (:text fix) code)]
      (if (= :failed (:status fix))
        (core/fail (str "The code was not evaluated: " (repair/describe (:error fix)) ".")
                   {:repl true :eval-rejected (get-in fix [:error :kind])})
        (let [{:keys [handle note error]} (ensure-repl! ctx)]
          (if error
            (core/fail error {:repl true :repl-start-failed true})
            (let [timeout-s (min (or timeout 30) 120)
                  t0 (System/nanoTime)
                  ;; the JVM enforces the timeout itself (and reports where the code was);
                  ;; the client-side limit is only the backstop for a JVM that does not answer
                  r (repl/request! handle (cond-> {:op :eval :code code' :timeout-ms (* 1000 timeout-s)}
                                            (not (str/blank? ns)) (assoc :ns ns))
                                   (* 1000 (+ timeout-s 15)))
                  ms (/ (- (System/nanoTime) t0) 1e6)
                  resp (:response r)
                  errors (keep :error (:results resp))
                  stuck? (:stuck resp)
                  _ (when stuck?                       ; a busy loop ignored the interrupt
                      (repl/stop! handle)
                      (reset! (get-in ctx [:fw :repl]) {}))
                  meta {:repl true :ms ms
                        :stopped (#{"Stalled" "Timeout"} (some-> (first errors) :class))
                        :reloaded (count (get-in resp [:refresh :reloaded]))
                        :reload-errors (count (get-in resp [:refresh :errors]))
                        :eval-error (some-> (first errors) :class)
                        :code-repaired (= :repaired (:status fix))}
                  notes (remove nil? [note (when (= :repaired (:status fix))
                                             (str ";; note: unbalanced delimiters in the code were fixed before evaluation ("
                                                  (:summary fix) ")"))])
                  text (fn [body] (str/join "\n" (concat notes [body])))]
              (cond
                (:timeout r)
                (do (reset! (get-in ctx [:fw :repl]) {})
                    (core/fail (text (str "Evaluation timed out after " timeout-s
                                          " seconds. The REPL was restarted; definitions made in it are lost."))
                               (assoc meta :timed-out true)))
                (:dead r)
                (do (reset! (get-in ctx [:fw :repl]) {})
                    (core/fail (text (str "The REPL process exited during evaluation"
                                          (when (seq (:async r)) (str ":\n" (str/join "\n" (take-last 15 (:async r)))))
                                          "\nIt will be restarted on the next call; definitions made in it are lost."))
                               (assoc meta :died true)))
                stuck?
                (core/fail (text (str (repl/format-eval resp (:async r))
                                      "\nThe code kept running after it was interrupted, so the REPL was restarted;"
                                      " definitions made in it are lost."))
                           (assoc meta :timed-out true))
                (or (seq errors) (seq (get-in resp [:refresh :errors])))
                (core/fail (text (repl/format-eval resp (:async r))) meta)
                :else
                (core/ok (text (repl/format-eval resp (:async r))) meta)))))))))

(def eval-tool
  {:name "clj_eval"
   :description "Evaluate Clojure code in the project's running REPL and return what it prints and the value of each form. All project and test namespaces are on the classpath; files you changed are reloaded automatically before each call, and definitions made here persist between calls. Use it to try expressions, call project functions with real data, reproduce a bug, or look things up with (doc f) and (source f). Much faster and safer than `clojure -e` in bash (no shell quoting)."
   :parameters {:type "object"
                :properties {:code {:type "string" :description "Clojure code: one or more forms, e.g. (require '[shop.cart :as cart]) (cart/add-item {} \"A1\" 2)"}
                             :ns {:type "string" :description "Namespace to evaluate in (optional, default user). Use a project namespace to call its private functions."}
                             :timeout {:type "integer" :description "Timeout in seconds (optional, default 30)"}}
                :required ["code"]}
   :handler eval-handler})

(def test-guard-file "/opt/clj-cache/formwork/test_guard.clj")

(defn- test-command
  "The project's own test command (`clojure -M:test`), with formwork's report guard loaded
   first when the :test alias starts a main namespace: an extra alias repeats the alias's
   :main-opts behind `-i guard`, everything else (paths, deps, JVM options) is the project's."
  [ws]
  (let [main-opts (try (get-in (edn/read-string (slurp (str (fs/path ws "deps.edn")))) [:aliases :test :main-opts])
                       (catch Exception _ nil))]
    (if (and (= "-m" (first main-opts)) (every? string? main-opts))
      (str "clojure -Sdeps "
           (pr-str (pr-str {:aliases {:formwork/test {:main-opts (into ["-i" test-guard-file] main-opts)}}}))
           " -M:test:formwork/test")
      "clojure -M:test")))

(defn test-handler [ctx {:keys [target timeout]}]
  (let [target (str/trim (str target))
        cmd (str (test-command (:ws ctx))
                 (cond (or (str/blank? target) (= "all" (str/lower-case target))) ""
                       (str/includes? target "/") (str " -v " (pr-str target))
                       :else (str " -n " (pr-str target))))
        timeout-s (min (or timeout 180) 300)
        ;; the watchdog in the test JVM ends a run that hangs or exceeds the deadline and
        ;; says where it was; the outer timeout is only the backstop
        {:keys [exit out timed-out? ms]} (sb/exec! {:worker (:worker ctx) :dir (:ws ctx) :cmd cmd :timeout-s (+ timeout-s 20)
                                                    :env {"FORMWORK_TEST_DEADLINE_S" (str timeout-s)}})
        {:keys [text summary pass? stopped?]} (testout/compact out)
        meta {:bash true :test-run true :exit exit :ms ms :out-chars (count out) :timed-out timed-out?
              :stopped (boolean stopped?) :test-summary summary}]
    (cond
      stopped? (core/fail text meta)
      timed-out? (core/fail (str text "\n\nThe test run timed out after " timeout-s " seconds.") meta)
      pass? (core/ok text meta)
      :else (core/fail text meta))))

(def test-tool
  {:name "clj_test"
   :description "Run the project's tests in a fresh JVM and return a condensed report: the totals plus, for each failing assertion, its location, expected/actual and the relevant stack frames."
   :parameters {:type "object"
                :properties {:target {:type "string" :description "What to run: `all` for every test, a test namespace (e.g. shop.cart-test), or one test var (e.g. shop.cart-test/add-item-test)"}
                             :timeout {:type "integer" :description "Timeout in seconds (optional, default 180)"}}
                :required ["target"]}
   :handler test-handler})
