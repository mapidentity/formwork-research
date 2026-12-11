(ns formwork.lint
  "Static diagnostics through clj-kondo, as the project configured it.

   formwork adds no lint policy of its own: the project's .clj-kondo configuration (with its
   hooks, imported library configurations, exclusions and levels) decides what is found and
   how severe it is, and without one clj-kondo's own defaults apply. formwork only decides
   what to *push* to the agent after an edit: findings the edit introduced, at the levels
   the :lint/report setting names (default: errors and warnings; `:info` findings are style
   suggestions and are not pushed)."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [cheshire.core :as json]
            [clojure.string :as str]
            [formwork.kondo :as kondo]))

(defn level
  "A finding's level as clj-kondo reports it: :error, :warning or :info."
  [finding]
  (keyword (str (:level finding))))

(def ^:private base-config
  ;; only the output format: lint rules come from the project or clj-kondo's defaults
  "{:output {:format :json}}")

(defn available?
  "Is there a clj-kondo to run (see formwork.kondo)? Without one, every lint call returns no
   findings and the other checks go on."
  []
  (boolean (kondo/executable)))

(defn- run-kondo [dir args stdin]
  (if-let [exe (kondo/executable)]
    (let [{:keys [out exit err]} @(apply p/process (cond-> {:out :string :err :string :in (or stdin "")}
                                                     dir (assoc :dir dir))
                                         exe args)]
      (if (#{0 2 3} exit)
        (try (:findings (json/parse-string out true))
             (catch Exception _ []))
        (throw (ex-info "clj-kondo failed" {:exit exit :err err}))))
    []))

(defn- context
  "`project` is a project root path, or a map {:root r :config-dir d :cache-dir c} (see
   formwork.project/kondo-project). Returns [working-directory args]: clj-kondo runs in the
   project root, with the project's configuration directory when it has one."
  [project]
  (let [{:keys [root cache-dir config-dir]} (if (map? project) project {:root project})
        project-config (or config-dir (when root (let [d (fs/path root ".clj-kondo")] (when (fs/directory? d) (str d)))))
        ;; a bare root (library use): clj-kondo's usual place, .clj-kondo/.cache in the root
        cache (some-> (or cache-dir
                          (when project-config (fs/path project-config ".cache"))
                          (when root (fs/path root ".clj-kondo" ".cache")))
                      str)
        ;; clj-kondo (v2026.12.07) throws an NPE when a cache dir is given without a config
        ;; dir; a project without configuration gets an empty one next to formwork's cache,
        ;; which means clj-kondo's defaults
        config (or project-config
                   (when cache (str (fs/create-dirs (fs/path cache ".." (str (fs/file-name cache) "-config"))))))]
    [(some-> root str)
     (cond-> []
       cache (into ["--cache-dir" cache])
       config (into ["--config-dir" (str (fs/normalize config))]))]))

(defn- cache-args [project] (second (context project)))

(defn lint-text
  "Lints source text as if it were the file `filename` (relative to the project root). With a
   `project` (root path or {:root :config-dir :cache-dir}), the project's configuration and
   analysis cache are used, which enables cross-namespace diagnostics."
  ([text filename] (lint-text text filename nil))
  ([text filename project]
   (let [[dir args] (context project)]
     (run-kondo dir (concat ["--lint" "-" "--filename" (str filename) "--config" base-config] args) text))))

(defn lint-paths
  "Lints files/directories on disk. Also refreshes the analysis cache for those namespaces."
  [paths project]
  (let [[dir args] (context project)]
    (run-kondo dir (concat ["--lint"] (map str paths) ["--config" base-config] args) nil)))

(defn prime!
  "Populates the analysis cache for a project so that cross-namespace diagnostics (unresolved
   var in another namespace, wrong arity of a project/library function) work.
   `classpath` (optional) additionally indexes dependencies. Returns the findings in the
   project's own sources."
  [project & [{:keys [classpath source-paths] :or {source-paths ["src" "test"]}}]]
  (let [root (if (map? project) (:root project) project)
        cache (second (drop-while #(not= "--cache-dir" %) (cache-args project)))]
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
  "Keeps the findings at `levels` (default errors and warnings), errors first, in file order."
  [findings & [{:keys [levels] :or {levels #{:error :warning}}}]]
  (->> findings
       (filter #(levels (level %)))
       (sort-by (juxt #(case (level %) :error 0 :warning 1 2) :row :col))
       vec))

(defn format-finding [{:keys [row col message] :as finding}]
  (str "  " row ":" col " " (case (level finding) :error "error" :warning "warning" "style") ": " message))

(defn format-findings
  "Compact text block for a tool result. Caps the list at `limit` lines."
  [findings & [{:keys [limit] :or {limit 12}}]]
  (when (seq findings)
    (let [shown (take limit findings)]
      (str (str/join "\n" (map format-finding shown))
           (when (> (count findings) limit)
             (str "\n  … and " (- (count findings) limit) " more"))))))
