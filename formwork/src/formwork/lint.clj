(ns formwork.lint
  "Static diagnostics via clj-kondo, reduced to what an agent can act on.

   clj-kondo reports ~200 kinds of finding. Most are style; an agent that gets all of them after
   every edit drowns in noise. We keep two tiers:
     :broken      the code will not read, compile or run (unresolved symbols, wrong arity, …)
     :suspicious  very likely a logic bug (discarded lazy value, unused binding, inline def, …)
   and report, after an edit, only findings that the edit introduced."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [cheshire.core :as json]
            [clojure.string :as str]
            [formwork.kondo :as kondo]))

(def broken-types
  #{:syntax :unresolved-symbol :unresolved-namespace :unresolved-var :unresolved-protocol-method
    :invalid-arity :type-mismatch :private-call :not-a-function
    :duplicate-map-key :duplicate-set-key :missing-map-value :unsupported-binding-form
    :namespace-name-mismatch :conflicting-alias :unknown-require-option :duplicate-case-test-constant
    :missing-body-in-when :missing-clause-in-try :unbound-destructuring-default
    :conflicting-fn-arity :unexpected-recur})

(def suspicious-types
  #{:unused-value :unused-binding :inline-def :redefined-var :misplaced-docstring
    :unreachable-code :unused-namespace :unused-referred-var :unused-private-var
    :redundant-call :duplicate-require :def-fn :condition-always-true})

(defn tier [finding]
  (let [t (keyword (:type finding))]
    (cond (or (broken-types t) (= "error" (:level finding))) :broken
          (suspicious-types t) :suspicious
          :else :style)))

(def ^:private base-config
  ;; Linters that are off by default in clj-kondo but valuable as agent feedback.
  "{:output {:format :json}
    :linters {:unused-value {:level :warning}
              :unresolved-var {:level :error}}}")

(defn available?
  "Is there a clj-kondo to run (see formwork.kondo)? Without one, every lint call returns no
   findings and the other checks go on."
  []
  (boolean (kondo/executable)))

(defn- run-kondo [args stdin]
  (if-let [exe (kondo/executable)]
    (let [{:keys [out exit err]} @(apply p/process {:out :string :err :string :in (or stdin "")}
                                         exe args)]
      (if (#{0 2 3} exit)
        (try (:findings (json/parse-string out true))
             (catch Exception _ []))
        (throw (ex-info "clj-kondo failed" {:exit exit :err err}))))
    []))

(defn- cache-args
  "`project` is a project root path, or a map {:root r :cache-dir d} when the analysis cache
   should live outside the project."
  [project]
  (let [{:keys [root cache-dir]} (if (map? project) project {:root project})
        cache (some-> (or cache-dir (when root (fs/path root ".clj-kondo" ".cache"))) str)
        project-config (when root (fs/path root ".clj-kondo"))
        ;; clj-kondo (v2026.12.07) throws an NPE when a cache dir is given without a config
        ;; dir, so there always is one: the project's, or an empty one next to the cache.
        config (cond (and project-config (fs/exists? project-config)) (str project-config)
                     cache (str (fs/create-dirs (fs/path cache ".." (str (fs/file-name cache) "-config")))))]
    (cond-> []
      cache (into ["--cache-dir" cache])
      config (into ["--config-dir" (str (fs/normalize config))]))))

(defn lint-text
  "Lints source text as if it were the file `filename`. With a `project` (root path or
   {:root :cache-dir}), the project's clj-kondo config and analysis cache are used, which
   enables cross-namespace diagnostics."
  ([text filename] (lint-text text filename nil))
  ([text filename project]
   (run-kondo (concat ["--lint" "-" "--filename" (str filename) "--config" base-config]
                      (cache-args project))
              text)))

(defn lint-paths
  "Lints files/directories on disk. Also refreshes the analysis cache for those namespaces."
  [paths project]
  (run-kondo (concat ["--lint"] (map str paths) ["--config" base-config] (cache-args project)) nil))

(defn prime!
  "Populates the analysis cache for a project so that cross-namespace diagnostics (unresolved
   var in another namespace, wrong arity of a project/library function) work.
   `classpath` (optional) additionally indexes dependencies. Returns the findings in the
   project's own sources."
  [project & [{:keys [classpath source-paths] :or {source-paths ["src" "test"]}}]]
  (let [root (if (map? project) (:root project) project)
        cache (second (cache-args project))]
    (fs/create-dirs cache)
    (when-let [exe (and (seq classpath) (kondo/executable))]
      (p/shell {:dir (str root) :out :string :err :string :continue true}
               exe "--lint" classpath "--dependencies" "--parallel" "--cache-dir" cache))
    (let [paths (filter fs/exists? (map #(fs/path root %) source-paths))]
      (if (seq paths) (lint-paths paths project) []))))

(defn- finding-key
  "Identity of a finding that survives line shifts: type + message."
  [f]
  [(:type f) (:message f)])

(defn new-findings
  "Findings in `after` that were not already present in `before` (multiset difference on
   type+message, so moving code around does not re-report old findings)."
  [before after]
  (let [budget (atom (frequencies (map finding-key before)))]
    (vec (remove (fn [f]
                   (let [k (finding-key f)]
                     (when (pos? (get @budget k 0))
                       (swap! budget update k dec)
                       true)))
                 after))))

(defn actionable
  "Keeps :broken and (optionally) :suspicious findings, most severe first, in file order."
  [findings & [{:keys [tiers] :or {tiers #{:broken :suspicious}}}]]
  (->> findings
       (map #(assoc % :tier (tier %)))
       (filter #(tiers (:tier %)))
       (sort-by (juxt #(if (= :broken (:tier %)) 0 1) :row :col))
       vec))

(defn format-finding [{:keys [row col message tier]}]
  (str "  " row ":" col " " (if (= :broken tier) "error" "warning") ": " message))

(defn format-findings
  "Compact text block for a tool result. Caps the list at `limit` lines."
  [findings & [{:keys [limit] :or {limit 12}}]]
  (when (seq findings)
    (let [shown (take limit findings)]
      (str (str/join "\n" (map format-finding shown))
           (when (> (count findings) limit)
             (str "\n  … and " (- (count findings) limit) " more"))))))
