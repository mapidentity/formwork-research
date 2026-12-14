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

;; ---------------------------------------------------------------- over experiments

(defn- http-port [substrate]
  (let [subs (clojure.edn/read-string (slurp (str (System/getProperty "user.dir") "/substrates.edn")))]
    (some-> (get-in subs [substrate :http]) (str/split #":") last parse-long)))

(defn rows
  "One row per agent run of experiment `exp`: the run's identity and outcome (joined after the
   classification, which does not see them) and its verification features."
  [exp]
  (let [dir (str (System/getProperty "user.dir") "/../results/" exp)]
    (for [f (sort (map str (babashka.fs/glob dir "*/*/r*/record.edn")))
          :let [r (clojure.edn/read-string (slurp f))
                ev (str (babashka.fs/parent f) "/events.jsonl")]
          :when (and (:arm r) (:t-prompt r) (babashka.fs/exists? ev) (not= :infra-error (:end r)))]
      (merge {:exp exp :task (:task r) :category (:category r) :arm (:arm r) :pointing (:pointing r "none")
              :rep (:rep r) :observed-live (get-in r [:levels :observed-live]) :verified (:pass r)}
             (dissoc (run-scope ev (:t-prompt r) (http-port (:substrate r))) :checks)))))

(defn -main [& exps]
  (let [rs (mapcat rows exps)
        cols [:exp :task :category :arm :pointing :rep :scope :final-check :ends-on-function? :route-or-app-ever?
              :function-and-app-after? :kinds-after-last-change :src-changes :observed-live :verified]]
    (println (str/join "," (map name cols)))
    (doseq [r rs] (println (str/join "," (map #(let [v (get r %)] (if (coll? v) (str/join "+" (map name v)) (if (keyword? v) (name v) (str v)))) cols))))))
