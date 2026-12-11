(ns bench.configs
  "Experimental configurations. A configuration fixes everything the agent sees except the
   task: system prompt, tool set and model parameters."
  (:require [babashka.fs :as fs]
            [bench.tools.checked :as checked]
            [bench.tools.core :as core]
            [bench.tools.mcp :as mcp]
            [bench.tools.repl :as repl]
            [bench.tools.structural :as structural]
            [bench.tools.verify :as verify]
            [clojure.string :as str]))

(defn project-context
  "Contents of the project's AGENTS.md, appended to the system prompt the way general-purpose
   harnesses do."
  [ws]
  (let [f (fs/path ws "AGENTS.md")]
    (when (fs/exists? f)
      (str "\n\n# Project Context\n\nProject-specific instructions and guidelines:\n\n## " f "\n\n" (str/trim (slurp (str f)))))))

(defn generic-system
  "System prompt in the style of a minimal general-purpose coding harness (modelled on Pi)."
  [{:keys [ws tools]}]
  (str "You are an expert coding assistant. You help users by reading files, executing commands, editing code, and writing new files.\n\n"
       "Available tools:\n"
       (str/join "\n" (map (fn [t] (str "- " (:name t) ": " (first (str/split (:description t) #"\. ")))) tools))
       "\n\nGuidelines:\n"
       "- Use bash for file operations like ls, grep, find\n"
       "- Use read to examine files before editing\n"
       "- Use edit for precise changes (old text must match exactly)\n"
       "- Use write only for new files or complete rewrites\n"
       "- Be concise in your responses\n"
       "- Show file paths clearly when working with files"
       (project-context ws)
       "\n\nCurrent working directory: " ws))

(defn clojure-system
  "The generic prompt plus the guideline lines that introduce the Clojure tools."
  [{:keys [tools] :as m}]
  (let [names (set (map :name tools))]
    (-> (generic-system m)
        (str/replace "- Be concise in your responses"
                     (str (when (names "clj_eval")
                            "- Use clj_eval to try out code and check behaviour in the running REPL instead of `clojure -e` in bash\n")
                          (when (names "clj_test")
                            "- Use clj_test to run tests (not bash)\n")
                          (when (names "clj_outline")
                            "- Use clj_outline to see what a file or directory contains before reading it\n")
                          (when (names "clj_replace_form")
                            "- Use clj_replace_form / clj_insert_form to rewrite or add whole definitions; use edit for small changes inside one\n")
                          "- Be concise in your responses")))))

(def ^:private tool-guidelines
  "The guideline lines of the generic prompt that are about one tool."
  {"bash" "- Use bash for file operations like ls, grep, find\n"
   "read" "- Use read to examine files before editing\n"
   "edit" "- Use edit for precise changes (old text must match exactly)\n"
   "write" "- Use write only for new files or complete rewrites\n"})

(defn mcp-system
  "The generic prompt for a tool set that comes partly or wholly from an MCP server: the same
   parts in the same order, without the guideline lines about tools that are not in the tool
   set, followed by the server's `instructions` (from its initialize result) verbatim, which is
   how an MCP host passes them to the model. A server's tool descriptions run over many lines,
   so the tool list shows the first sentence of each on one line; the harness's own tools are
   listed as in every other configuration."
  [profile]
  (fn [{:keys [tools] :as m}]
    (let [names (set (map :name tools))
          one-line #(cond-> % (= :clojure-mcp (:source %)) (update :description mcp/summary))
          generic (generic-system (assoc m :tools (map one-line tools)))]
      (str (reduce (fn [prompt [tool line]]
                     (if (names tool) prompt (str/replace-first prompt line "")))
                   generic
                   tool-guidelines)
           "\n\n" (mcp/instructions profile)))))

(defn- with-repl
  "Wraps a checked :init so the context also carries the REPL slot."
  [init]
  (fn [ctx]
    (let [ctx (init ctx)]
      (assoc-in ctx [:fw :repl] (atom {})))))

(def configs
  {"conv"
   {:doc "A: conventional tools (read/bash/edit/write), generic prompt, server-default sampling, default reasoning (high)."
    :system generic-system
    :tools core/conventional
    :params {}}

   "check"
   {:doc "B: conventional tools + automatic checks after every change of a Clojure file: delimiter repair, new clj-kondo diagnostics (broken + suspicious tiers). Prompt and tool schemas identical to conv."
    :system generic-system
    :tools checked/tools
    :init (checked/init {:classpath? true})
    :params {}}

   "repl"
   {:doc "C: check + persistent REPL tool (clj_eval, safe auto-reload) + compact fresh-JVM test runner (clj_test). Two guideline lines added to the prompt."
    :system clojure-system
    :tools (into checked/tools [repl/eval-tool repl/test-tool])
    :init (with-repl (checked/init {:classpath? true}))
    :done repl/stop!
    :params {}}

   "full"
   {:doc "D: repl + structural tools (clj_outline, clj_replace_form, clj_insert_form)."
    :system clojure-system
    :tools (-> checked/tools (into [repl/eval-tool repl/test-tool]) (into structural/tools))
    :init (with-repl (checked/init {:classpath? true}))
    :done repl/stop!
    :params {}}

   "struct"
   {:doc "D1 (ablation): check + structural tools, no REPL/test tools."
    :system clojure-system
    :tools (into checked/tools structural/tools)
    :init (checked/init {:classpath? true})
    :params {}}

   "repl-only"
   {:doc "C1 (ablation): conventional tools without automatic checks + clj_eval + clj_test."
    :system clojure-system
    :tools (into core/conventional [repl/eval-tool repl/test-tool])
    :init (fn [ctx] (assoc ctx :fw {:repl (atom {})}))
    :done repl/stop!
    :params {}}

   "check-repair"
   {:doc "B1 (ablation): as check, but delimiter repair only — no clj-kondo diagnostics."
    :system generic-system
    :tools checked/tools
    :init (checked/init {:lint? false})
    :params {}}

   "check-lint"
   {:doc "B2 (ablation): as check, but no automatic repair — unreadable files are reported, diagnostics as in check."
    :system generic-system
    :tools checked/tools
    :init (checked/init {:classpath? true :repair? false})
    :params {}}

   "auto"
   {:doc "E: check + automatic verification: after the last tool call of a turn that changed Clojure files, the project's tests are run in a fresh JVM and the condensed result is appended to the tool result. No new tools; prompt and tool schemas identical to conv."
    :system generic-system
    :tools (mapv verify/wrap checked/tools)
    :init (verify/init (checked/init {:classpath? true}))
    :params {}}

   "auto-repl"
   {:doc "E1: repl + automatic verification (see auto)."
    :system clojure-system
    :tools (mapv verify/wrap (into checked/tools [repl/eval-tool repl/test-tool]))
    :init (verify/init (with-repl (checked/init {:classpath? true})))
    :done repl/stop!
    :params {}}

   "auto-full"
   {:doc "E2: full + automatic verification (see auto)."
    :system clojure-system
    :tools (mapv verify/wrap (-> checked/tools (into [repl/eval-tool repl/test-tool]) (into structural/tools)))
    :init (verify/init (with-repl (checked/init {:classpath? true})))
    :done repl/stop!
    :params {}}

   "cmcp-repl"
   {:doc "M1: conventional tools + the tools of clojure-mcp v0.7.0 in its :repl profile (list_nrepl_ports, clojure_eval, paren_repair) as the server reports them, on an nREPL server of the project. Generic prompt + the server's instructions."
    :system (mcp-system :repl)
    :tools (into core/conventional (mcp/tools :repl))
    :init (mcp/init :repl)
    :done mcp/done
    :params {}}

   "cmcp-full"
   {:doc "M2: only the tools of clojure-mcp v0.7.0, default profile (read_file, grep, glob_files, clojure_inspect_project, list_nrepl_ports, deps_*, clojure_eval, bash, clojure_edit, clojure_edit_replace_sexp, file_edit, file_write, paren_repair, scratch_pad) without its four LLM sub-agent tools. Generic prompt without the lines about absent tools + the server's instructions."
    :system (mcp-system :full)
    :tools (mcp/tools :full)
    :init (mcp/init :full)
    :done mcp/done
    :params {}}})

(defn with-map
  "Adds a generated project map (one line per Clojure file: namespace, size, public names) to
   the system prompt, after the project context."
  [system]
  (fn [{:keys [ws] :as m}]
    (let [prompt (system m)
          section (str "\n\n# Project map\n\nGenerated overview of the Clojure files in this project "
                       "(file, namespace, size, names defined):\n\n"
                       (structural/dir-outline {:ws ws} ws))
          cwd "\n\nCurrent working directory: "
          i (str/last-index-of prompt cwd)]
      (if i
        (str (subs prompt 0 i) section (subs prompt i))
        (str prompt section)))))

(def efforts
  "Reasoning effort (and, for thinking off, optionally the sampling settings) by modifier id.
   The server keeps its thinking-mode sampling (temperature 1.0, top_p 0.95) when thinking is
   off; `none_t07` and `none_nt` set what the model card recommends for non-thinking mode,
   without and with its presence penalty (journal, E19)."
  {"none" {:reasoning_effort "none"}
   "low" {:reasoning_effort "low"}
   "high" {:reasoning_effort "high"}
   "xhigh" {:reasoning_effort "xhigh"}
   "none_t07" {:reasoning_effort "none" :temperature 0.7 :top_p 0.8 :top_k 20}
   "none_nt" {:reasoning_effort "none" :temperature 0.7 :top_p 0.8 :top_k 20 :presence_penalty 1.5}})

(defn get-config
  "A configuration by id: `base`, optionally followed by modifiers -
     +map       project map in the system prompt
     @effort    reasoning effort (none, low, high, xhigh; none_t07, none_nt) instead of the server default
   e.g. `repl+map`, `conv@low`, `auto-repl+map@none`."
  [id]
  (let [[_ base map? effort] (re-matches #"([^+@]+)(\+map)?(?:@(\w+))?" id)
        config (get configs base)]
    (when-not config
      (throw (ex-info (str "Unknown config: " id " (known: " (str/join ", " (sort (keys configs))) "; modifiers +map, @effort)") {})))
    (when (and effort (not (efforts effort)))
      (throw (ex-info (str "Unknown reasoning effort: " effort) {})))
    (cond-> (assoc config :id id)
      map? (update :system with-map)
      effort (update :params merge (efforts effort)))))
