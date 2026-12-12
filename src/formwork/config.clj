(ns formwork.config
  "The effective configuration of formwork for one project, and where each value came from.

   Precedence, highest first:
     1. invocation   command-line options and FORMWORK_* environment variables
     2. formwork     .formwork.edn in the module root or above it, up to the repository root
     3. project      the project's own tooling (formatter files, tasks, aliases, project files)
     4. user         $XDG_CONFIG_HOME/formwork/config.edn (default ~/.config/formwork/config.edn)
     5. default      built in; the research-backed minimal configuration

   formwork configuration controls integration only — what runs automatically, which command
   or formatter to use. Lint rules stay in .clj-kondo/, formatting rules in the formatter's
   own file; formwork never duplicates or overrides them.

   .formwork.edn (all keys optional):
     {:runtime :bb                          ; jvm | bb | lein | none | auto
      :test    {:command [\"bb\" \"test\"]}       ; the whole suite; a vector, run without a shell
      :format  {:formatter :zprint          ; cljfmt | zprint | none
                :command [\"bb\" \"fmt\"]          ; whole-project formatting, on request only
                :auto :off}                  ; off | edit | batch | finish
      :verify  {:auto :off}                 ; off | batch | each
      :lint    {:enabled true :report #{:broken :suspicious}}  ; or by level: #{:error :warning}
      :tools   []}                          ; extra agent tools: eval test outline replace-form insert-form"
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def defaults
  {:runtime :auto
   :format/formatter :cljfmt
   :format/auto :off
   :verify/auto :off
   :lint/enabled true
   :lint/report #{:broken :suspicious}
   :tools #{}})

(defn user-config-file []
  (str (fs/path (or (System/getenv "XDG_CONFIG_HOME") (str (fs/path (System/getProperty "user.home") ".config")))
                "formwork" "config.edn")))

(defn- read-user-config []
  (let [f (user-config-file)]
    (when (fs/regular-file? f)
      (try (edn/read-string (slurp f)) (catch Exception _ nil)))))

(defn- kw [x] (when (some? x) (keyword (str/lower-case (name x)))))

(defn- words [s]
  (when (some? s)
    (if (coll? s) (vec s) (vec (remove str/blank? (str/split (str s) #"[,\s]+"))))))

(defn- command
  "A command as a vector of strings. A string is split on whitespace (no shell is involved, so
   quoting and expansion do not apply: use a vector for anything else)."
  [x]
  (cond (and (sequential? x) (seq x) (every? string? x)) (vec x)
        (and (string? x) (not (str/blank? x))) (vec (str/split (str/trim x) #"\s+"))))

(defn- from-file
  "The keys formwork knows, from a .formwork.edn or user config map."
  [m]
  (when (map? m)
    (cond-> {}
      (contains? m :runtime) (assoc :runtime (kw (:runtime m)))
      (get-in m [:test :command]) (assoc :test/command (command (get-in m [:test :command])))
      (contains? (:format m) :formatter) (assoc :format/formatter (kw (get-in m [:format :formatter])))
      (get-in m [:format :command]) (assoc :format/command (command (get-in m [:format :command])))
      (contains? (:format m) :auto) (assoc :format/auto (kw (get-in m [:format :auto])))
      (contains? (:verify m) :auto) (assoc :verify/auto (let [v (get-in m [:verify :auto])]
                                                          (cond (true? v) :batch (false? v) :off :else (kw v))))
      (contains? (:lint m) :enabled) (assoc :lint/enabled (boolean (get-in m [:lint :enabled])))
      (contains? (:lint m) :report) (assoc :lint/report (set (map kw (get-in m [:lint :report]))))
      (contains? m :tools) (assoc :tools (set (map kw (words (:tools m))))))))

(defn- from-invocation
  "Command-line options (parsed, keyword keys) and FORMWORK_* environment variables; options win."
  [opts]
  (let [env #(some-> (System/getenv %) str/trim not-empty)
        pick (fn [opt var] (or (get opts opt) (env var)))]
    (cond-> {}
      (pick :runtime "FORMWORK_RUNTIME") (assoc :runtime (kw (pick :runtime "FORMWORK_RUNTIME")))
      (pick :verify "FORMWORK_VERIFY") (assoc :verify/auto (let [v (kw (pick :verify "FORMWORK_VERIFY"))]
                                                            (case v :on :batch :true :batch :false :off v)))
      (pick :formatter "FORMWORK_FORMATTER") (assoc :format/formatter (kw (pick :formatter "FORMWORK_FORMATTER")))
      (pick :format-auto "FORMWORK_FORMAT_AUTO") (assoc :format/auto (kw (pick :format-auto "FORMWORK_FORMAT_AUTO")))
      (pick :tools "FORMWORK_TOOLS") (assoc :tools (set (keep #(when-not (= "none" %) (kw %))
                                                             (words (pick :tools "FORMWORK_TOOLS")))))
      (= "none" (env "FORMWORK_CLJ_KONDO")) (assoc :lint/enabled false))))

(defn- from-project
  "What the project's own tooling says, as far as it concerns formwork's settings."
  [{:keys [formatters tasks]}]
  (let [fmts (keys formatters)
        ;; the project's canonical formatting command decides between formatters
        by-command (some (fn [fmt] (when (get-in formatters [fmt :command]) fmt)) [:cljfmt :zprint])
        chosen (cond by-command by-command
                     (= 1 (count fmts)) (first fmts)
                     ;; several, no command to decide: documented rule — cljfmt (the community
                     ;; default), reported as ambiguous by `formwork doctor`
                     (seq fmts) :cljfmt)]
    (cond-> {}
      chosen (assoc :format/formatter chosen)
      (first (:format tasks)) (assoc :format/command (:command (first (:format tasks))))
      (first (:test tasks)) (assoc :test/command (:command (first (:test tasks)))))))

(defn resolve-config
  "{setting {:value v :source s}} for the project inventory `inv` (formwork.discovery) and the
   invocation options `opts`. :source is one of invocation, formwork (with :file), project,
   user, default."
  [inv opts]
  (let [layers [[:invocation (from-invocation opts) nil]
                [:formwork (from-file (get-in inv [:formwork-config :config])) (get-in inv [:formwork-config :file])]
                [:project (from-project inv) nil]
                [:user (from-file (read-user-config)) (user-config-file)]
                [:default defaults nil]]
        ks (distinct (concat (keys defaults) [:test/command :format/command]))]
    (into {}
          (for [k ks
                :let [[source m file] (some (fn [[_ m _ :as layer]] (when (contains? m k) layer)) layers)]
                :when source]
            [k (cond-> {:value (get m k) :source source} file (assoc :file file))]))))

(defn value [config k] (get-in config [k :value]))

(defn ambiguities
  "Choices the project leaves open that formwork decided by rule, as sentences."
  [inv]
  (let [fmts (:formatters inv)]
    (cond-> []
      (and (> (count fmts) 1) (not (some #(get-in fmts [% :command]) (keys fmts))))
      (conj (str "Both cljfmt (" (str/join ", " (get-in fmts [:cljfmt :evidence])) ") and zprint ("
                 (str/join ", " (get-in fmts [:zprint :evidence])) ") are configured and no formatting "
                 "command decides between them: cljfmt is used. Set {:format {:formatter :zprint}} in "
                 ".formwork.edn to choose zprint."))
      (> (count (:test (:tasks inv))) 1)
      (conj (str "Several test commands are declared (" (str/join ", " (map :source (:test (:tasks inv))))
                 "): the first is used.")))))
