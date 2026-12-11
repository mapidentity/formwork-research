(ns bench.tools.verify
  "Automatic verification after a change (configurations `auto*`).

   When the last tool call of a turn returns and Clojure files have changed since the whole
   test suite last ran, the project's tests are run - in a fresh JVM, with the project's own
   test command - and the condensed result is appended to that tool result. The model gets the
   answer to the question it would ask next (does it load? do the tests pass? what did I
   break?) without spending a turn on asking.

   Nothing is run when the model ran the whole suite itself after its last change, when a
   changed file does not read (the check note already says so), or when the project has no
   :test alias. The suite's run time counts as tool time of the call it is appended to.

   What the note says is decided by formwork.verify (shared with the formwork CLI); this
   namespace runs the tests in the sandbox and keeps the state of a run."
  (:require [babashka.fs :as fs]
            [bench.sandbox :as sb]
            [bench.tools.checked :as checked]
            [bench.tools.repl :as repl]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [formwork.repair :as repair]
            [formwork.testout :as testout]
            [formwork.verify :as verify]))

(def ^:private deadline-s 60)
(def ^:private too-slow-ms 45000)

(defn- stamps
  "File stamps of everything a test result depends on: the Clojure sources and deps.edn."
  [{:keys [ws]}]
  (into {} (for [rel (cons "deps.edn" (checked/clojure-files ws))
                 :let [f (fs/path ws rel)]
                 :when (fs/exists? f)]
             [rel [(fs/file-time->millis (fs/last-modified-time f)) (fs/size f)]])))

(defn- has-test-alias? [ws]
  (try (some? (get-in (edn/read-string (slurp (str (fs/path ws "deps.edn")))) [:aliases :test]))
       (catch Exception _ false)))

(defn init
  "Config :init hook, to be composed after checked/init."
  [init-checked]
  (fn [ctx]
    (let [ctx (init-checked ctx)]
      (assoc-in ctx [:fw :verify]
                (atom {:tested (stamps ctx)      ; the state the model last saw a full result for
                       :names nil                ; failing test names of the last completed run
                       :keys #{}                 ; its failing assertions
                       :shown #{}                ; those whose details the model has been shown
                       :disabled (when-not (has-test-alias? (:ws ctx)) :no-test-alias)})))))

(defn- unreadable-changes?
  "Does one of the files changed since the last tested state not read?"
  [{:keys [ws]} tested now]
  (some (fn [[rel st]]
          (and (not= st (get tested rel))
               (not= rel "deps.edn")
               (some? (repair/check (slurp (str (fs/path ws rel)))))))
        now))

(defn- full-suite-run?
  "Did this tool call show the model the result of a run of the whole test suite?"
  [tool-name args result]
  (case tool-name
    "clj_test" (contains? #{"" "all"} (str/lower-case (str/trim (str (:target args)))))
    "bash" (boolean (and (some? (testout/summary (str (:text result))))
                         (verify/full-suite-command? (:command args))))
    false))

(defn- note-own-run!
  "The model ran the whole suite itself: that is the state it knows now."
  [ctx tool-name args result]
  (when (full-suite-run? tool-name args result)
    (when-let [seen (verify/seen-run (:text result))]
      (swap! (get-in ctx [:fw :verify]) merge {:tested (stamps ctx)} seen))))

(defn- verify!
  "Runs the suite when the workspace differs from the last tested state; returns the result
   with the note appended (or unchanged)."
  [ctx result]
  (let [v (get-in ctx [:fw :verify])
        {:keys [tested disabled] :as prev} @v
        now (stamps ctx)]
    (cond
      disabled result
      (= now tested) result
      (unreadable-changes? ctx tested now) result
      :else
      (let [{:keys [out timed-out? ms]} (sb/exec! {:worker (:worker ctx) :dir (:ws ctx)
                                                   :cmd (repl/test-command (:ws ctx))
                                                   :timeout-s (+ deadline-s 20)
                                                   :env {"FORMWORK_TEST_DEADLINE_S" (str deadline-s)}})
            {:keys [status note] :as r} (verify/report out prev {:timed-out? timed-out? :deadline-s deadline-s})
            slow? (or timed-out? (> ms too-slow-ms))]
        (swap! v merge
               {:tested now :disabled (when slow? :slow)}
               (when (:names r) (select-keys r [:names :keys :shown])))   ; a run that did not complete tells nothing new
        (-> result
            (update :text str "\n\n" note
                    (when slow? "\n(The test suite takes too long to be run automatically; from now on run it yourself when needed.)"))
            (update :meta assoc :verify {:status status :ms (Math/round (double ms))
                                         :failing (count (:names r))
                                         :note-chars (count note)
                                         :summary (testout/summary out)}))))))

(defn wrap
  "Adds verification to a tool: the turn's last tool call gets the test result appended."
  [tool]
  (let [handler (:handler tool)
        tool-name (:name tool)]
    (assoc tool :handler
           (fn [ctx args]
             (let [result (handler ctx args)]
               (note-own-run! ctx tool-name args result)
               (if (:last-in-turn? ctx)
                 (verify! ctx result)
                 result))))))
