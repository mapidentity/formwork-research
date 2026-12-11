(ns bench.tools.verify
  "Automatic verification after a change (configurations `auto*`).

   When the last tool call of a turn returns and Clojure files have changed since the whole
   test suite last ran, the project's tests are run - in a fresh JVM, with the project's own
   test command - and the condensed result is appended to that tool result. The model gets the
   answer to the question it would ask next (does it load? do the tests pass? what did I
   break?) without spending a turn on asking.

   Nothing is run when the model ran the whole suite itself after its last change, when a
   changed file does not read (the check note already says so), or when the project has no
   :test alias. The suite's run time counts as tool time of the call it is appended to."
  (:require [babashka.fs :as fs]
            [bench.sandbox :as sb]
            [bench.tools.checked :as checked]
            [bench.tools.repl :as repl]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [formwork.repair :as repair]
            [formwork.testout :as testout]))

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

(defn- block-key
  "Identity of a failing assertion across runs: its condensed report without line numbers
   (they shift with every edit above them) and generated symbol numbers."
  [block]
  (-> block
      (str/replace #":\d+\)" ")")
      (str/replace #"(fn|eval|p\d+)__\d+" "$1")
      (str/replace #" 0x[0-9a-f]+" "")))               ; identity hashes of printed objects

(defn- unreadable-changes?
  "Does one of the files changed since the last tested state not read?"
  [{:keys [ws]} tested now]
  (some (fn [[rel st]]
          (and (not= st (get tested rel))
               (not= rel "deps.edn")
               (some? (repair/check (slurp (str (fs/path ws rel)))))))
        now))

(def ^:private subset-flag #"(?:^|\s)(?:-n|-v|-i|-e|-r|--namespace|--var|--include|--exclude|--namespace-regex)(?:\s|$)")

(defn- full-suite-run?
  "Did this tool call show the model the result of a run of the whole test suite?"
  [tool-name args result]
  (case tool-name
    "clj_test" (contains? #{"" "all"} (str/lower-case (str/trim (str (:target args)))))
    "bash" (and (some? (testout/summary (str (:text result))))
                ;; `clojure -M:test` with nothing that selects a part of the suite
                (when-let [[_ rest-of-command] (re-find #"clojure\s+-[MX]:\S*test\S*([^|;&\n]*)" (str (:command args)))]
                  (not (re-find subset-flag rest-of-command))))
    false))

(defn- note-own-run!
  "The model ran the whole suite itself: that is the state it knows now."
  [ctx tool-name args result]
  (when (full-suite-run? tool-name args result)
    (let [text (str (:text result))
          blocks (testout/failing-blocks text)
          {:keys [failures errors]} (or (testout/summary text)
                                        ;; clj_test's condensed summary line
                                        (when-let [[_ f e] (re-find #": (\d+) failures, (\d+) errors\." text)]
                                          {:failures (parse-long f) :errors (parse-long e)})
                                        {:failures 0 :errors 0})
          all-visible? (= (count blocks) (+ failures errors))]
      (swap! (get-in ctx [:fw :verify]) assoc
             :tested (stamps ctx)
             ;; with only part of the report visible (`| tail`), which tests failed is unknown
             :names (when all-visible? (vec (distinct (keep testout/block-name blocks))))
             :keys (set (map block-key blocks))
             :shown (set (map block-key blocks))))))

(defn- plural [n word] (str n " " word (when (not= 1 n) "s")))

(def ^:private max-details 3)
(def ^:private intro "Tests were run automatically after your changes")

(defn- report
  "Builds the note for the model from the runner output and what the model already knows
   (`prev`: :names :keys :shown of the last completed run). Returns
   {:status :note :names :keys :shown}; :names etc. are nil when the run did not complete."
  [out timed-out? prev]
  (let [{:keys [text summary pass? stopped? blocks stop-report]} (testout/compact out {:max-blocks max-details})
        names (vec (distinct (keep testout/block-name blocks)))
        fresh (remove #(contains? (:keys prev) (block-key %)) blocks)       ; new or changed failures
        unseen (remove #(contains? (:shown prev) (block-key %)) blocks)     ; details never shown
        details (take max-details (if (seq fresh) fresh (when (empty? (:shown prev)) unseen)))
        rest-n (- (count blocks) (count details))
        detail-text (when (seq details)
                      (str "\n\n" (str/join "\n\n" details)
                           (when (pos? rest-n)
                             (str "\n\n… and " (plural rest-n "more failing assertion")
                                  (when (seq fresh)
                                    (let [old (- (count blocks) (count fresh))]
                                      (when (pos? old) (str ", " old " of them unchanged"))))
                                  "."))))]
    (cond
      stopped?
      {:status :stopped
       :note (str intro " and did not finish." detail-text "\n\n" stop-report)}

      timed-out?
      {:status :timeout
       :note (str intro " and did not finish within " deadline-s " seconds.")}

      (nil? summary)
      {:status :load-error
       :note (str intro ", but the code does not load:\n"
                  (str/replace-first text #"^The tests did not run to completion:\n" ""))}

      pass?
      {:status :pass :names [] :keys #{} :shown #{}
       :note (format "%s: all %d pass (%s)." intro (:tests summary) (plural (:assertions summary) "assertion"))}

      :else
      (let [before (:names prev)
            newly (when before (remove (set before) names))
            fixed (when before (remove (set names) before))
            same? (and before (empty? fresh) (= (set names) (set before))
                       (= (count blocks) (count (:keys prev))))
            counts (format "%s, %s in %d of %s"
                           (plural (:failures summary) "failure") (plural (:errors summary) "error")
                           (count names) (plural (:tests summary) "test"))
            delta (remove nil? [(when (seq newly) (str "newly failing: " (str/join ", " newly)))
                                (when (seq fixed) (str "now passing: " (str/join ", " fixed)))])]
        {:status :fail :names names :keys (set (map block-key blocks))
         :shown (into (if (seq fresh) (set (filter (set (map block-key blocks)) (:shown prev))) (set (:shown prev)))
                      (map block-key details))
         :note (if same?
                 (str intro ": no change - still " counts " (" (str/join ", " names) ")." detail-text)
                 (str intro ": " counts
                      (when (seq delta) (str " (" (str/join "; " delta) ")"))
                      "." detail-text))}))))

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
            {:keys [status note] :as r} (report out timed-out? prev)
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
