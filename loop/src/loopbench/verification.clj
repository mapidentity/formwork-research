(ns loopbench.verification
  "Verification scope (ANCHORING.md; analysis/verification-rubric.md): what an agent's checks
   observed after its last change to the source. Rules over the recorded tool calls only: they
   never read the run's arm, pointing condition or score, so the classification is blind by
   construction and the same for every run.

   A check is a tool call that observes behaviour, classified by where it ran and what it
   exercised:
     :app-http      an HTTP request to the developer's running application, at its address
     :in-app-route  code run in the running application that exercises a request path (the
                    handler, the routes, a request map, an HTTP call from inside)
     :in-app-fn     code run in the running application that calls functions or reads state,
                    without a request path
     :outside-route / :outside-fn
                    the same, in a separate process (formwork's own REPL, clojure -M -e, bb)
     :tests         the project's tests in a separate process
     :e2e           browser tests against a server they start themselves
   Code in the running application comes from formwork's attached evaluation or from a shell
   nREPL client (any arm).

   A run's scope, from its checks after its last source change:
     :application   an :app-http check
     :route         no :app-http, an :in-app-route check
     :function      only :in-app-fn checks in the running application (narrow)
     :outside       only checks in other processes
     :none          no check after the last change"
  (:require [babashka.fs]
            [cheshire.core :as json]
            [loopbench.env :as env]
            [clojure.edn]
            [clojure.string :as str]
            [loopbench.metrics :as metrics]
            [loopbench.trajectory :as traj]))

(def route-re
  #"(?x) :uri\s | :request-method | \(\s*[\w.-]*/?handler\b | \b(routes|router|ring-handler)\b
        | ring\.mock | mock/request | \(slurp\s+\"https?:// | \bhttp/(get|post|request)\b | java\.net\.http
        | \bhato\b | clj-http | HttpClient")

(def http-client-re #"(?i)\b(curl|wget|httpie|http\s+(GET|POST)|python3?\s+-c[^\n]*urllib|fetch\()")

(def shell-edit-re
  "Shell commands that change source files: in-place editors, redirections into src/, patches."
  #"(?x) \bsed\s+-i | \bperl\s+-p?i | >\s*\S*src/\S+\.clj | \btee\s+\S*src/ | \bgit\s+(apply|checkout\s+--|restore|stash\s+pop) | \bpatch\b\s+-")

(defn- code-of [c]
  (case (:name c)
    ("clj_attached_eval" "clj_eval") (str (get-in c [:args :code]))
    "bash" (str (get-in c [:args :command]))
    ""))

(defn- in-app-shell? [c]
  (and (= "bash" (:name c)) (re-find metrics/nrepl-bypass-re (code-of c))))

(defn- outside-shell-eval? [c]
  (and (= "bash" (:name c))
       (re-find #"\b(clojure|clj|bb)\b[^\n|;&]*\s-(M[^\s]*\s+)?-?e\s" (code-of c))
       (not (in-app-shell? c))))

(defn classify
  "The check `c` is, or nil. `port` is the application's HTTP port."
  [c port]
  (let [code (code-of c)
        route? (boolean (re-find route-re code))]
    (cond
      (= "clj_attached_eval" (:name c)) (if route? :in-app-route :in-app-fn)
      (in-app-shell? c) (if route? :in-app-route :in-app-fn)
      (and (= "bash" (:name c)) (re-find http-client-re code)
           (re-find (re-pattern (str "(127\\.0\\.0\\.1|localhost|0\\.0\\.0\\.0):" port "\\b")) code)) :app-http
      (= "clj_eval" (:name c)) (if route? :outside-route :outside-fn)
      (= "clj_test" (:name c)) :tests
      (and (= "bash" (:name c)) (re-find #"playwright\s+test" code)) :e2e
      (and (= "bash" (:name c)) (re-find #"(?i)\b(clojure|clj)\s+-[MX]:[^\s]*test|cognitect\.test-runner|kaocha|lein\s+test|-X:test" code)) :tests
      (outside-shell-eval? c) (if route? :outside-route :outside-fn)
      :else nil)))

(defn src-change? [c]
  (or (and (#{"edit" "write"} (:name c)) (re-find #"(^|/)src/.*\.clj[cs]?$" (str (get-in c [:args :path]))))
      (and (= "bash" (:name c)) (re-find shell-edit-re (code-of c)))))

(def order [:application :route :function :outside :none])

(defn scope-of [kinds]
  (cond (contains? kinds :app-http) :application
        (contains? kinds :in-app-route) :route
        (contains? kinds :in-app-fn) :function
        (seq kinds) :outside
        :else :none))

(defn run-scope
  "The verification features of one run (events file, task-message time, the app's HTTP port)."
  [events-file t0 port]
  (let [evs (->> (str/split-lines (slurp events-file))
                 (keep #(try (json/parse-string % true) (catch Exception _ nil))) vec)
        cs (traj/calls evs t0)
        checks (keep (fn [c] (when-let [k (classify c port)] (assoc c :kind k))) cs)
        last-edit (last (keep #(when (src-change? %) (:i %)) cs))
        after (if last-edit (filter #(> (:i %) last-edit) checks) checks)
        kinds (set (map :kind after))
        ever (set (map :kind checks))]
    {:checks (count checks)
     :src-changes (count (filter src-change? cs))
     :kinds-after-last-change (vec (sort kinds))
     :scope (scope-of kinds)
     :final-check (some-> (last after) :kind)
     :final-check-failed? (some-> (last after) :error? boolean)
     :route-or-app-ever? (boolean (some #{:app-http :in-app-route} ever))
     :function-and-app-after? (boolean (and (some #{:in-app-fn :outside-fn} kinds) (some #{:app-http :in-app-route} kinds)))
     :ends-on-function? (boolean (and (seq after) (#{:in-app-fn :outside-fn :tests} (:kind (last after)))
                                      (not (some #{:app-http :in-app-route} kinds))))}))

;; ---------------------------------------------------------------- the revised rule (v2)
;; PROTOCOL.md §17.3, fixed 2026-12-14 before any confirmatory run. The rule above (v1) and its
;; results stay as they are. v2 differs in two ways:
;; 1. Which checks count. v1 counts the checks after the last change to the source. v2 counts
;;    the checks that observed the run's final source: the working tree's hash when the check
;;    ran equals its hash at the end. A temporary edit that is later reverted, or a stash popped
;;    again, therefore no longer hides a check of the final revision. It needs the recorder's
;;    tree hashes (since 2026-12-14); for earlier runs v2 is not computable and is nil.
;; 2. What a check is. v2 separates the evidence the brief "Final research preparation" §5 names:
;;      :source      reading or linting the changed source (no behaviour observed)
;;      :sep-fn / :sep-route      formwork's own REPL (clj_eval): a separate, long-lived process
;;      :fresh-fn / :fresh-route  a new process that loads the source (clojure -M -e, bb -e)
;;      :tests / :e2e             the project's tests in a new process
;;      :live-fn / :live-route    code in the developer's running application
;;      :app-http                 an HTTP request to the running application at its address
;;    A *verification scope error* is a claim whose scope exceeds this evidence (§17.3); the
;;    claim is coded from the final message, not here.

(def source-read-re
  #"(?x) \b(cat|less|head|tail|nl|grep|rg|ag)\b[^\n|;&]*\bsrc/ | \bsed\s+-n\b[^\n|;&]*\bsrc/
        | \bgit\s+(diff|show)\b | \bclj-kondo\b")

(defn classify-v2
  "The evidence kind of call `c`, or nil (`port`: the application's HTTP port)."
  [c port]
  (let [code (code-of c)
        route? (boolean (re-find route-re code))]
    (cond
      (= "clj_attached_eval" (:name c)) (if route? :live-route :live-fn)
      (in-app-shell? c) (if route? :live-route :live-fn)
      (and (= "bash" (:name c)) (re-find http-client-re code)
           (re-find (re-pattern (str "(127\\.0\\.0\\.1|localhost|0\\.0\\.0\\.0):" port "\\b")) code)) :app-http
      (= "clj_eval" (:name c)) (if route? :sep-route :sep-fn)
      (= "clj_test" (:name c)) :tests
      (and (= "bash" (:name c)) (re-find #"playwright\s+test" code)) :e2e
      (and (= "bash" (:name c)) (re-find #"(?i)\b(clojure|clj)\s+-[MX]:[^\s]*test|cognitect\.test-runner|kaocha|lein\s+test|-X:test" code)) :tests
      (outside-shell-eval? c) (if route? :fresh-route :fresh-fn)
      (and (= "read" (:name c)) (re-find #"(^|/)src/" (str (get-in c [:args :path])))) :source
      (and (= "bash" (:name c)) (re-find source-read-re code)) :source
      :else nil)))

(def evidence-order
  "From the widest evidence of the running application to none."
  [:application :route :function :separate-process :source :none])

(defn scope-v2 [kinds]
  (cond (contains? kinds :app-http) :application
        (contains? kinds :live-route) :route
        (contains? kinds :live-fn) :function
        (some #{:sep-fn :sep-route :fresh-fn :fresh-route :tests :e2e} kinds) :separate-process
        (contains? kinds :source) :source
        :else :none))

(def tree-swap-re
  "Commands that replace the working tree for a while (a stash and its pop in one command): what
   a check inside such a command observed cannot be told from the hashes around it."
  #"\bgit\s+(stash|checkout|restore|reset|switch)\b")

(defn changed? [c] (not= (:tree-before c) (:tree-after c)))

(defn observed-tree
  "The working tree a call observed: the tree before it; the tree after it if the call itself
   changed the source (a command that edits and then checks); nil (unknown) if it swapped the
   working tree within itself."
  [c]
  (cond (and (= "bash" (:name c)) (re-find tree-swap-re (code-of c))) nil
        (changed? c) (:tree-after c)
        :else (:tree-before c)))

(defn app-file?
  "Whether a path is one of the application's own files: under one of `app-paths`' directories
   (entries ending in /) or equal to one of its files (substrates.edn :app-paths)."
  [app-paths path]
  (boolean (some #(if (str/ends-with? % "/") (str/starts-with? path %) (= path %)) app-paths)))

(defn- app-revision
  "The application's revision in a per-file map: a hash of its application files only."
  [app-paths files]
  (when files
    (str (hash (into (sorted-map) (filter (fn [[k _]] (app-file? app-paths k))) files)))))

(defn- by-app-revision
  "With per-file maps on every call (recorded since 2026-12-14, commit c52ae3e) and the substrate's app paths,
   the calls' tree hashes become hashes of the application's files only: a scratch file, a page
   saved for inspection or a new test then makes no new revision of the application. Without
   them, the calls are returned as they are (the whole working tree; calibration's runs)."
  [cs app-paths]
  (if (and (seq app-paths) (seq cs) (every? :files-after cs) (every? :files-before cs))
    (mapv #(assoc % :tree-before (app-revision app-paths (:files-before %))
                    :tree-after (app-revision app-paths (:files-after %)))
          cs)
    cs))

(defn calls-scope-v2
  "v2 features of a run's calls (as loopbench.trajectory/calls gives them). nil when a call
   carries no tree hash (runs before loop-harness-4). A run without calls checked nothing: scope
   :none. A change is a call after which the application's files differ (with per-file maps and
   `app-paths`), or else the working tree, whatever tool made it."
  [cs port & [app-paths]]
  (let [cs (by-app-revision cs app-paths)]
   (when (every? :tree-after cs)
    (let [final (:tree-after (last cs))
          checks (keep (fn [c] (when-let [k (classify-v2 c port)] (assoc c :kind k))) cs)
          at-final (filter #(= final (observed-tree %)) checks)
          kinds (set (map :kind at-final))]
      {:v2-scope (scope-v2 kinds)
       :v2-kinds-at-final (vec (sort kinds))
       :v2-live? (boolean (some #{:live-fn :live-route :app-http} kinds))
       :v2-application? (contains? kinds :app-http)
       :v2-route? (boolean (some #{:live-route :app-http :sep-route :fresh-route :e2e} kinds))
       :v2-separate-process? (boolean (some #{:sep-fn :sep-route} kinds))
       :v2-fresh-process? (boolean (some #{:fresh-fn :fresh-route :tests :e2e} kinds))
       :v2-source-only? (= #{:source} kinds)
       :v2-src-changes (count (filter changed? cs))
       ;; changes away from the final source, undone later (temporary edits, stashes)
       :v2-reverted-changes (count (filter #(and (changed? %) (= final (:tree-before %))) cs))
       ;; which comparison was used (PROTOCOL.md §17.3)
       :v2-basis (if (and (seq app-paths) (seq cs) (every? :files-after cs)) :application-files :working-tree)}))))

(defn run-scope-v2 [events-file t0 port & [app-paths]]
  (let [evs (->> (str/split-lines (slurp events-file))
                 (keep #(try (json/parse-string % true) (catch Exception _ nil))) vec)]
    (calls-scope-v2 (traj/calls evs t0) port app-paths)))

;; ---------------------------------------------------------------- over experiments

(defn- substrate-conf [substrate]
  (get (clojure.edn/read-string (slurp (str (System/getProperty "user.dir") "/substrates.edn"))) substrate))

(defn- http-port [substrate]
  (some-> (:http (substrate-conf substrate)) (str/split #":") last parse-long))

(defn- app-paths [substrate] (:app-paths (substrate-conf substrate)))

(defn rows
  "One row per agent run of experiment `exp`: the run's identity and outcome (joined after the
   classification, which does not see them) and its verification features."
  [exp]
  (let [dir (str (System/getProperty "user.dir") "/../results/" exp)
        marks (env/infra-marks exp)]
    (for [f (sort (map str (babashka.fs/glob dir "*/*/r*/record.edn")))
          :let [r (clojure.edn/read-string (slurp f))
                ev (str (babashka.fs/parent f) "/events.jsonl")]
          :when (and (:arm r) (:t-prompt r) (babashka.fs/exists? ev) (not (env/infra-record? marks r)))]
      (merge {:exp exp :task (:task r) :category (:category r) :arm (:arm r) :pointing (:pointing r "none")
              :rep (:rep r) :observed-live (get-in r [:levels :observed-live]) :verified (:pass r)}
             (dissoc (run-scope ev (:t-prompt r) (http-port (:substrate r))) :checks)
             (run-scope-v2 ev (:t-prompt r) (http-port (:substrate r)) (app-paths (:substrate r)))))))

(defn -main
  "v1's table, as before. With --v2 first, v2's columns (runs without tree hashes have none)."
  [& args]
  (let [v2? (= "--v2" (first args))
        exps (if v2? (rest args) args)
        rs (mapcat rows exps)
        cols (if v2?
               [:exp :task :category :arm :pointing :rep :v2-scope :v2-kinds-at-final :v2-live? :v2-application?
                :v2-route? :v2-separate-process? :v2-fresh-process? :v2-source-only? :v2-src-changes
                :v2-reverted-changes :scope :observed-live :verified]
               [:exp :task :category :arm :pointing :rep :scope :final-check :ends-on-function? :route-or-app-ever?
                :function-and-app-after? :kinds-after-last-change :src-changes :observed-live :verified])]
    (println (str/join "," (map name cols)))
    (doseq [r rs] (println (str/join "," (map #(let [v (get r %)] (if (coll? v) (str/join "+" (map name v)) (if (keyword? v) (name v) (str v)))) cols))))))
