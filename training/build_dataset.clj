#!/usr/bin/env bb
;; Builds fine-tuning data from benchmark runs.
;;
;;   bb training/build_dataset.clj trajectories --exp E[,E..] --config C [--tasks GLOB] [--per-task K]
;;                                              [--max-turns N] [--max-syntax-episode N] --out FILE.jsonl
;;   bb training/build_dataset.clj episodes     --exp E[,E..] [--config C]
;;
;; `trajectories` writes one JSON object per line in the chat fine-tuning format that Unsloth
;; Studio's /v1/fine_tuning/jobs endpoint and Hugging Face chat templates accept:
;;     {"messages": [system, user, assistant(+tool_calls, +reasoning_content), tool, ...],
;;      "tools": [...], "meta": {...}}
;; Selection is deterministic and uses only facts established by execution:
;;   * the run passed the hidden tests and ended by itself (no turn, time or token limit);
;;   * the task belongs to the development split (validation and test tasks are refused);
;;   * the final code has no more clj-kondo errors than the starting point;
;;   * it used at most --max-turns turns (default 30) and never spent more than
;;     --max-syntax-episode consecutive turns (default 3) repairing a reader or compile error
;;     (long test-failure phases are normal in debugging tasks and are not a criterion);
;;   * per task, only the K most economical runs are kept (fewest turns, then fewest output
;;     tokens; default K = 2), so no task dominates and spirals are not taught.
;; Sandbox paths are replaced by a neutral one.
;;
;; `episodes` reports what repair episodes exist in the runs (also in failed ones): how many, of
;; which class, how long - the raw material for correction examples and preference pairs.
(require '[babashka.classpath :as cp]
         '[babashka.fs :as fs]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(def root (str (fs/parent (fs/parent (fs/absolutize *file*)))))
(cp/add-classpath (str root "/bench/src:" root "/formwork/src"))
(require '[bench.analyze :as analyze]
         '[bench.report :as report])

(def results-root (str root "/results"))

(defn- glob->re [g] (re-pattern (str "^" (str/replace (java.util.regex.Pattern/quote g) "*" "\\E.*\\Q") "$")))

(defn- load-runs [exps config tasks]
  (for [exp exps
        r (report/load-runs exp)
        :when (and (or (nil? config) (contains? config (:config r)))
                   (or (nil? tasks) (re-find tasks (:task r))))]
    (assoc r :exp exp)))

(defn- run-dir [r] (str (fs/path results-root (:exp r) (:config r) (:task r) (str "r" (:rep r)))))

(defn- sequence-tokens [r]
  (let [resps (->> (try (report/load-trace (:exp r) (:config r) (:task r) (:rep r)) (catch Exception _ nil))
                   (filter #(= "response" (:type %))))
        l (last resps)]
    (when l (+ (get-in l [:usage :prompt] 0) (get-in l [:usage :completion] 0)))))

(defn- longest-syntax-episode
  "The longest run of consecutive turns the agent spent on a reader or compile error."
  [r]
  (let [eps (try (:episodes (analyze/analyse-run (report/load-trace (:exp r) (:config r) (:task r) (:rep r))))
                 (catch Exception _ nil))]
    (reduce max 0 (for [e eps :when (#{:fix-reader-error :fix-compile-error} (:class e))] (:turns e)))))

(defn- neutral-paths [s]
  (when s (str/replace s #"/home/agent\d+/" "/work/")))

(defn- clean-message [m]
  (cond-> (select-keys m [:role :content :reasoning_content :tool_calls :tool_call_id])
    (string? (:content m)) (update :content neutral-paths)
    (:reasoning_content m) (update :reasoning_content neutral-paths)
    (:tool_calls m) (update :tool_calls
                            (fn [tcs] (mapv #(update-in % [:function :arguments] neutral-paths) tcs)))))

(defn- tools-of
  "The tool definitions the run was offered: recorded with the run (newer runs), else rebuilt
   from the configuration as it is in the working tree (older runs; check :code :git)."
  [r]
  (let [f (str (run-dir r) "/tools.json")]
    (if (fs/exists? f)
      {:tools (json/parse-string (slurp f) true) :tools-source "run"}
      (do (require 'bench.configs 'bench.agent)
          {:tools ((resolve 'bench.agent/tool-schemas) (:tools ((resolve 'bench.configs/get-config) (:config r))))
           :tools-source "working-tree"}))))

(defn- eligible? [{:keys [max-turns max-syntax]} r]
  (and (true? (:pass r))
       (= "finished" (name (:outcome r)))
       (<= (get-in r [:lint :after :error] 0) (get-in r [:lint :before :error] 0))
       (<= (get-in r [:totals :turns] 0) max-turns)
       (<= (:syntax-episode r) max-syntax)))

(defn trajectories [{:keys [exps config tasks per-task out] :as opts}]
  (let [runs (load-runs exps config tasks)
        heldout (remove #(= "dev" (name (:split %))) runs)]
    (when (seq heldout)
      (binding [*out* *err*]
        (println "refusing: runs of held-out tasks selected:" (str/join ", " (distinct (map :task heldout)))))
      (System/exit 2))
    (let [runs (map #(assoc % :syntax-episode (longest-syntax-episode %)) runs)
          ok (filter #(eligible? opts %) runs)
          chosen (for [[_ rs] (group-by (juxt :task :config) ok)
                       r (take per-task (sort-by (juxt #(get-in % [:totals :turns]) #(get-in % [:totals :completion-tokens])) rs))]
                   r)
          chosen (map #(assoc % :sequence-tokens (sequence-tokens %)) chosen)
          lines (for [r (sort-by (juxt :config :task :rep) chosen)
                      :let [conv (json/parse-string (slurp (str (run-dir r) "/messages.json")) true)
                            {:keys [tools tools-source]} (tools-of r)]]
                  {:messages (mapv clean-message (:messages conv))
                   :tools tools
                   :meta {:exp (:exp r) :config (:config r) :task (:task r) :rep (:rep r)
                          :turns (get-in r [:totals :turns]) :completion_tokens (get-in r [:totals :completion-tokens])
                          ;; length of the whole conversation as the server counted it: the prompt
                          ;; of the last request (system, tools, everything before) plus its answer
                          :sequence_tokens (:sequence-tokens r)
                          :code (get-in r [:code :git]) :tools_source tools-source}})]
      (fs/create-dirs (fs/parent (fs/absolutize out)))
      (spit out (str/join (map #(str (json/generate-string %) "\n") lines)))
      (println (format "runs considered %d; eligible %d; written %d trajectories for %d tasks to %s"
                       (count runs) (count ok) (count lines) (count (distinct (map :task chosen))) out))
      (println (format "%-12s %-30s %5s %8s %8s %8s" "config" "task" "kept" "eligible" "of runs" "turns"))
      (doseq [[[cfg task] rs] (sort-by key (group-by (juxt :config :task) runs))
              :let [kept (filter #(and (= cfg (:config %)) (= task (:task %))) chosen)]]
        (println (format "%-12s %-30s %5d %8d %8d %8s" cfg task (count kept) (count (filter #(eligible? opts %) rs)) (count rs)
                         (str/join "," (map #(get-in % [:totals :turns]) kept)))))
      (let [lens (sort (keep :sequence-tokens chosen))]
        (when (seq lens)
          (println (format "sequence length in tokens (server count, including system prompt and tool definitions): median %d, max %d, total %d; %d of %d fit in 8,192, %d in 16,384"
                           (nth lens (quot (count lens) 2)) (last lens) (reduce + lens)
                           (count (filter #(<= % 8192) lens)) (count lens) (count (filter #(<= % 16384) lens)))))))))

(defn episodes [{:keys [exps config tasks]}]
  (let [runs (load-runs exps config tasks)
        eps (for [r runs
                  :let [events (try (report/load-trace (:exp r) (:config r) (:task r) (:rep r)) (catch Exception _ nil))]
                  :when events
                  e (:episodes (analyze/analyse-run events))]
              (assoc e :pass (:pass r) :last-turn (get-in r [:totals :turns])))]
    (println (format "%d runs, %d repair episodes" (count runs) (count eps)))
    (println (format "%-20s %8s %12s %12s %12s %14s" "class" "episodes" "1-2 turns" "3-5 turns" ">5 turns" "open at end"))
    (doseq [[cls es] (sort-by key (group-by :class eps))
            :let [len (fn [lo hi] (count (filter #(<= lo (:turns %) hi) es)))]]
      (println (format "%-20s %8d %12d %12d %12d %14d" (name cls) (count es) (len 1 2) (len 3 5) (len 6 1000)
                       (count (filter #(>= (+ (:from %) (:turns %)) (:last-turn %)) es)))))))

(let [[cmd & args] *command-line-args*
      opts (apply hash-map args)
      common {:exps (some-> (get opts "--exp") (str/split #","))
              :config (some-> (get opts "--config") (str/split #",") set)
              :tasks (some-> (get opts "--tasks") glob->re)}]
  (when-not (:exps common) (println "usage: see the head of this file") (System/exit 1))
  (case cmd
    "trajectories" (trajectories (assoc common
                                        :per-task (parse-long (get opts "--per-task" "2"))
                                        :max-turns (parse-long (get opts "--max-turns" "30"))
                                        :max-syntax (parse-long (get opts "--max-syntax-episode" "3"))
                                        :out (or (get opts "--out") (do (println "--out is required") (System/exit 1)))))
    "episodes" (episodes common)
    (do (println "unknown command" cmd) (System/exit 1))))
