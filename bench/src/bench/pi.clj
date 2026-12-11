(ns bench.pi
  "Real-harness arm: benchmark tasks solved by the Pi coding agent as shipped, instead of bench.agent.

   Pi runs headless (`--mode json`) as the worker's sandbox user in the task workspace and reaches
   the model through the key-injecting proxy (scripts/model_proxy.sh), so no credential enters the
   sandbox. Its event stream is stored verbatim and converted into the harness's trace format, which
   keeps bench.report, bench.analyze and bench.trace usable on these runs.

   Usage:
     bb -m bench.pi run     --exp NAME [--tasks GLOB,..] [--tier T] [--split S] [--reps N]
                            [--workers N] [--worker-offset K] [--extension PATH ...]
                            [--thinking LEVEL] [--timeout-min M] [--config-id ID] [--base-url URL]
                            [--jvm-guard true]
     bb -m bench.pi convert --exp NAME [--config ID]   ; rebuild trace and metrics from stored events
     bb -m bench.pi info                               ; installed versions

   Results: results/<exp>/<config>/<task>/r<rep>/ with the files bench.run writes (trace.jsonl,
   messages.json, metrics.edn, diff.patch, eval.txt) plus pi-events.jsonl (Pi's stdout, verbatim),
   pi-event-times.txt (arrival time of every event line, ms since Pi was started) and pi-stderr.txt.
   The config id is `pi`, or `pi+<name>` for every extension loaded.

   Where this arm differs from bench.run:
     - no turn limit (Pi has none), no compute budget and no context budget: a run ends when Pi
       stops or after the wall-clock limit (--timeout-min, default 45);
     - Pi retries failed requests and compacts the context on its own; every request that produced
       an assistant message is a turn here, including failed attempts;
     - Pi's bash tool has no default timeout, its file tools are not confined to the workspace, and
       several tool calls of one response run in parallel;
     - the home directory of the worker's user is emptied before every run, because Pi reads
       context files and skills from there and its tools can read all of it."
  (:require [babashka.fs :as fs]
            [babashka.http-client :as http]
            [babashka.process :as p]
            [bench.agent :as agent]
            [bench.llm :as llm]
            [bench.run :as run]
            [bench.sandbox :as sb]
            [bench.task :as task]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.pprint :as pp]
            [clojure.string :as str]))

;; ---------------------------------------------------------------- installation (scripts/install_pi.sh)

(def node-bin (or (System/getenv "BENCH_PI_NODE") "/opt/node/bin/node"))
(def pi-package (or (System/getenv "BENCH_PI_PACKAGE")
                    "/opt/node/lib/node_modules/@earendil-works/pi-coding-agent"))
(def pi-cli (str pi-package "/dist/bundle/cli.js"))

(def default-base-url "http://127.0.0.1:8089/v1")
(def dummy-key "dummy-key-injected-by-proxy")
(def default-timeout-min 45)

(def http-idle-timeout-ms
  "Pi gives up on a request that stays silent for 5 minutes. Requests queue for the single model
   slot, so the limit is raised to the 15 minutes bench.llm allows. The only setting changed."
  900000)

(def thinking-levels #{"off" "minimal" "low" "medium" "high" "xhigh" "max"})

(def context-file-names
  "Files Pi adds to the system prompt when they exist in its agent directory, the working directory
   or any directory above it."
  ["AGENTS.override.md" "AGENTS.md" "AGENTS.MD" "CLAUDE.md" "CLAUDE.MD"])

(def max-update-bytes
  "Budget per run for `tool_execution_update` lines. Each one repeats the output a running command
   has produced so far, so a command that prints for a long time could fill the disk. Lines beyond
   the budget are dropped and counted; the complete result is in `tool_execution_end` either way."
  (* 64 1024 1024))

(defn pi-version []
  (:version (json/parse-string (slurp (str pi-package "/package.json")) true)))

(defn- node-version [worker]
  (str/trim (:out (sb/exec! {:worker worker :dir (sb/home worker) :cmd (str node-bin " --version") :timeout-s 20}))))

;; ---------------------------------------------------------------- Pi configuration for a sandbox user

(defn pi-models
  "Pi's models.json for a sandbox user: the supplied one (bench.llm/models-json) with the endpoint
   replaced by the local proxy and the key by a placeholder. Everything else, `compat` included, is
   kept. Returns {:json :provider :model}."
  [base-url]
  (let [cfg (json/parse-string (slurp llm/models-json))
        [provider p] (first (get cfg "providers"))
        secret (get p "apiKey")
        out (json/generate-string {"providers" {provider (assoc p "baseUrl" base-url "apiKey" dummy-key)}}
                                  {:pretty true})]
    (when (or (contains? p "headers") (some #(contains? % "headers") (get p "models")))
      (throw (ex-info "models.json sets request headers; they may hold credentials and belong in the proxy" {})))
    (when (and (string? secret) (seq secret) (str/includes? out secret))
      (throw (ex-info "refusing to write a Pi configuration that contains the real key" {})))
    {:json out :provider provider :model (get-in p ["models" 0 "id"])}))

(defn extension-name [path]
  (if (str/starts-with? path "builtin:")
    (subs path (count "builtin:"))
    (str/replace (str (fs/file-name path)) #"\.(?:ts|mts|js|mjs)$" "")))

(defn config-id [extensions]
  (str/join "+" (cons "pi" (map extension-name extensions))))

(defn- reset-home!
  "Empty the worker's home directory. Pi's tools can read all of it, and Pi itself picks up context
   files, skills and settings from it, so nothing of an earlier run may remain."
  [worker]
  (sb/kill-all! worker)
  (run! fs/delete-tree (fs/list-dir (sb/home worker)))
  (sb/ensure-user! worker))

(defn- provision!
  "Write the Pi agent directory of the worker's user and copy the extensions to where that user can
   read them. Returns the extension paths to pass to Pi."
  [worker {:keys [base-url extensions]}]
  (let [h (sb/home worker)
        agent-dir (str h "/.pi/agent")
        ext-dir (str h "/pi-ext")]
    (fs/create-dirs agent-dir)
    (spit (str agent-dir "/models.json") (:json (pi-models base-url)))
    (spit (str agent-dir "/settings.json")
          (json/generate-string {"httpIdleTimeoutMs" http-idle-timeout-ms} {:pretty true}))
    (p/shell {:out :string :err :string} "chmod" "-R" "go-rwx" (str h "/.pi"))
    ;; Pi writes auth.json and models-store.json next to them, so the directory belongs to the user.
    (sb/chown! worker (str h "/.pi"))
    (vec (for [e extensions]
           (if (str/starts-with? e "builtin:")
             e
             (let [dst (str ext-dir "/" (fs/file-name e))]
               ;; root-owned and read-only for the agent: it cannot rewrite its own harness
               (fs/create-dirs ext-dir)
               (p/shell {:out :string :err :string} "cp" "-rL" (str e) dst)
               (p/shell {:out :string :err :string} "chmod" "-R" "a+rX,go-w" ext-dir)
               dst))))))

(defn- stray-context-files
  "Context files in the directories above the sandbox homes; Pi would add them to every prompt."
  []
  (for [d ["/home" "/"] f context-file-names
        :let [path (str (fs/path d f))]
        :when (fs/exists? path)]
    path))

;; ---------------------------------------------------------------- running Pi

(defn pi-argv
  "Command line of one headless Pi run, without the prompt."
  [{:keys [provider model thinking ext-paths]}]
  (-> [node-bin pi-cli "--mode" "json" "--no-session" "--approve" "--offline"
       "--provider" provider "--model" model]
      (into (when thinking ["--thinking" thinking]))
      (into (mapcat (fn [e] ["--extension" e]) ext-paths))))

(defn- run-pi!
  "Run Pi as the worker's user in `ws` until it exits or `limit-s` seconds have passed. Every line
   of its stdout goes to pi-events.jsonl as it is, and its arrival time to pi-event-times.txt.
   Returns {:exit :timed-out :ms :dropped-update-lines}."
  [{:keys [worker ws argv prompt limit-s out-dir]}]
  (when (str/starts-with? prompt "@")
    ;; after `--` Pi still reads an argument starting with @ as a file to attach
    (throw (ex-info "prompt starts with @, which Pi would take for a file argument" {})))
  (let [u (sb/user worker)
        ;; Node's compile cache would live in a /tmp directory shared by all users
        env (assoc (sb/env-for worker) "NODE_DISABLE_COMPILE_CACHE" "1")
        cmd (-> ["setpriv" "--reuid" u "--regid" u "--init-groups"
                 "timeout" "--signal=TERM" "--kill-after=10" (str limit-s)]
                (into argv)
                (into ["--" prompt]))
        t0 (System/nanoTime)
        elapsed #(long (/ (- (System/nanoTime) t0) 1e6))
        ;; empty stdin: Pi reads piped stdin to the end before it starts
        proc (apply p/process {:dir (str ws) :env env :in "" :err :string} cmd)
        drained (promise)
        exited (promise)
        ;; `timeout` enforces the limit. Should it fail, or should a process Pi left behind keep
        ;; Pi's stdout or stderr open, everything of this user is killed so that the loop below
        ;; ends. (Dereferencing `proc` would wait for those streams, hence the Java process.)
        guard (future
                (if (.waitFor ^Process (:proc proc) (long (+ limit-s 60)) java.util.concurrent.TimeUnit/SECONDS)
                  (do (deliver exited (elapsed))
                      (when (= ::open (deref drained 5000 ::open)) (sb/kill-all! worker))
                      false)
                  (do (sb/kill-all! worker) true)))
        dropped (with-open [rdr (io/reader (:out proc))
                            events (io/writer (io/file out-dir "pi-events.jsonl"))
                            times (io/writer (io/file out-dir "pi-event-times.txt"))]
                  (loop [update-bytes 0 dropped 0]
                    (if-let [line (.readLine ^java.io.BufferedReader rdr)]
                      (let [update? (str/starts-with? line "{\"type\":\"tool_execution_update\"")
                            update-bytes (cond-> update-bytes update? (+ (count line)))]
                        (if (and update? (> update-bytes max-update-bytes))
                          (recur update-bytes (inc dropped))
                          (do (.write events ^String line) (.write events "\n") (.flush events)
                              (.write times (str (elapsed) "\n")) (.flush times)
                              (recur update-bytes dropped))))
                      dropped)))
        _ (deliver drained true)
        _ (.waitFor ^Process (:proc proc))
        ms (deref exited 1000 (elapsed))
        ;; whatever Pi left running must not go on changing the workspace, nor hold stderr open
        _ (sb/kill-all! worker)
        r @proc
        killed? @guard
        exit (:exit r)
        err (str (:err r))]
    (spit (str out-dir "/pi-stderr.txt") (subs err (max 0 (- (count err) 200000))))
    {:exit exit
     :timed-out (boolean (or killed? (= 124 exit) (and (= 137 exit) (>= ms (* 1000 limit-s)))))
     :ms ms
     :dropped-update-lines dropped
     :stderr-chars (count err)}))

;; ---------------------------------------------------------------- Pi events -> harness trace
;;
;; Pi event                              harness trace event
;; message_end (assistant)               response: one per model request that produced a message
;; tool_execution_start + _end           tool: joined on toolCallId, listed in call order
;; compaction_end, auto_retry_start      compaction / retry (ignored by report, analyze and trace)
;; message_update                        only its arrival time is used (time to first token)
;; everything else                       counted

(defn- content-text
  "Text of a Pi message content: a string or a vector of blocks. Other blocks become a placeholder."
  [content]
  (cond
    (string? content) content
    (sequential? content) (str/join "\n" (map #(if (= "text" (:type %)) (:text %) (str "[" (:type %) "]")) content))
    :else ""))

(defn- blocks-text [content type k]
  (when (sequential? content)
    (not-empty (str/join "\n" (keep #(when (= type (:type %)) (get % k)) content)))))

(defn- system-text
  "The system prompt as Pi sends it: the content followed by the sections in their original order,
   joined by blank lines. The order is taken from the raw line because a parsed map does not keep it."
  [^String line msg]
  (let [from (max 0 (.indexOf line "\"sections\":"))
        at (fn [k] (let [i (.indexOf line (str "\"" (name k) "\":") from)] (if (neg? i) Integer/MAX_VALUE i)))
        sections (->> (:sections msg) (sort-by (comp at key)) (keep val))]
    (str/join "\n\n" (remove empty? (cons (content-text (:content msg)) sections)))))

(defn- wire-tools
  "Tool definitions in the form Pi puts them into a chat-completions request."
  [tools]
  (mapv (fn [t] {:type "function" :function (select-keys t [:name :description :parameters])}) tools))

(defn- rel-path [cwd path]
  (if (and (string? path) cwd (str/starts-with? path (str cwd "/")))
    (subs path (inc (count cwd)))
    path))

(defn- call-failure
  "Class of a tool call that Pi answered itself, without running the tool."
  [text]
  (cond
    (re-find #"^Tool \S+ not found" text) :unknown-tool
    (str/starts-with? text "Invalid arguments for tool") :invalid-json
    (str/starts-with? text "Validation failed for tool") (if (re-find #"(?m)^\s+- .*: missing$" text) :missing-params :invalid-args)
    (str/includes? text "was not executed: the response hit the output token limit") :truncated-call))

(defn- edit-failure [text]
  (condp re-find text
    #"^Could not find (?:the exact text|edits\[\d+\]) in " :no-match
    #"^Found \d+ occurrences " :ambiguous
    #"^No changes made to " :no-op
    #"(?i)overlap" :overlap
    #"ENOENT|(?i)file not found|no such file" :no-file
    #"must not be empty|Edit tool input is invalid" :bad-args
    :other))

(defn- tool-meta
  "Instrumentation in the shape of the harness tools' :meta, derived from the call and its result,
   so that bench.agent/totals and bench.analyze count Pi's tools like the harness's own."
  [name args result text error? cwd]
  (let [failure (when error? (call-failure text))]
    (merge
     (when failure {:failure failure})
     (when-not failure
       (case name
         "read" (when-not error? {:read-file (rel-path cwd (:path args))})
         "write" (when-not error? {:edit true :edit-kind :write :file (rel-path cwd (:path args))
                                   :chars (count (str (:content args)))})
         "edit" (cond-> {:edit true :edit-kind :replace :file (rel-path cwd (:path args))
                         :edits (count (:edits args))}
                  error? (assoc :edit-failed (edit-failure text)))
         "bash" (let [sc (:structuredContent result)
                      timed-out? (boolean (re-find #"Command timed out after" text))
                      exit (or (when (map? sc) (:exit_code sc))
                               (some-> (re-find #"Command exited with code (-?\d+)" text) second parse-long)
                               ;; the harness reports a command it had to stop as exit 124
                               (when timed-out? 124)
                               (when error? 1)
                               0)]
                  {:bash true :exit exit :timed-out timed-out?
                   :out-chars (count (if (map? sc) (str (:output sc)) text))})
         nil)))))

(defn- response-event [turn msg {:keys [t req-t first-t]}]
  (let [u (:usage msg)
        content (:content msg)
        stop (:stopReason msg)
        n (fn [k] (or (get u k) 0))]
    (cond-> {:type :response :turn turn
             ;; Pi splits the prompt into fresh and cached tokens; the harness counts cached ones in :prompt
             :usage {:prompt (+ (n :input) (n :cacheRead) (n :cacheWrite))
                     :cached (n :cacheRead)
                     :completion (n :output)
                     :reasoning (:reasoning u)}
             :wall-ms (or (:durationMs msg) (when (and t req-t) (- t req-t)))
             :finish (or (:rawStopReason msg) (get {"toolUse" "tool_calls"} stop stop))
             :error (when (#{"error" "aborted"} stop) {:message (or (:errorMessage msg) stop) :stop-reason stop})
             :content (blocks-text content "text" :text)
             :reasoning (blocks-text content "thinking" :thinking)
             :tool-calls (mapv (fn [c] (cond-> {:id (:id c) :name (:name c)
                                                :arguments (json/generate-string (:arguments c))}
                                         (:argumentsError c) (assoc :arguments-error (:argumentsError c))))
                               (filter #(= "toolCall" (:type %)) content))
             :t t}
      (and t req-t first-t) (assoc :ttft-ms (- first-t req-t) :gen-ms (- t first-t))
      (:responseId msg) (assoc :response-id (:responseId msg))
      (and (zero? (n :totalTokens)) (not= "error" stop)) (assoc :usage-missing true))))

(defn- tool-event [turn e started t cwd]
  (let [result (:result e)
        text (content-text (:content result))
        error? (boolean (:isError e))
        args (:args started)]
    {:type :tool :turn turn :name (:toolName e) :args args :error? error?
     :meta (or (tool-meta (:toolName e) args result text error? cwd) {})
     ;; Pi gives no duration for a call it rejected without running the tool
     :ms (or (:durationMs e) 0)
     :result-chars (count text) :result text :id (:toolCallId e) :t t}))

(defn- chat-message
  "A Pi message as an OpenAI chat message, the form bench.run stores in messages.json."
  [msg]
  (case (:role msg)
    "assistant" (let [calls (filter #(= "toolCall" (:type %)) (:content msg))]
                  (cond-> {:role "assistant" :content (blocks-text (:content msg) "text" :text)}
                    (blocks-text (:content msg) "thinking" :thinking)
                    (assoc :reasoning_content (blocks-text (:content msg) "thinking" :thinking))
                    (seq calls)
                    (assoc :tool_calls (mapv (fn [c] {:id (:id c) :type "function"
                                                      :function {:name (:name c)
                                                                 :arguments (json/generate-string (:arguments c))}})
                                             calls))))
    "toolResult" {:role "tool" :tool_call_id (:toolCallId msg) :content (content-text (:content msg))}
    {:role (:role msg) :content (content-text (:content msg))}))

(def ^:private type-re #"^\{\"type\":\"([a-z_]+)\"")

(defn- flush-tools
  "Move the finished tool calls of the current turn into the trace, in the order the model made them."
  [{:keys [turn-tools call-order] :as st}]
  (-> st
      (update :events into (sort-by #(get call-order (:id %) Integer/MAX_VALUE) turn-tools))
      (assoc :turn-tools [])))

(defn- step [st [^String line t]]
  (let [quick (second (re-find type-re line))
        ;; one message_update per streamed token: not worth parsing
        e (when-not (= "message_update" quick)
            (try (json/parse-string line true) (catch Exception _ nil)))
        type (or quick (:type e))
        turn (:turn st)
        marker-turn (max 1 turn)
        prev-t (:last-t st)
        st (-> st
               (update-in [:counts (or type "unparsed")] (fnil inc 0))
               (cond-> (not= "message_update" type) (assoc :last-t t)))
        msg (:message e)]
    (case type
      "message_update" (cond-> st (and (:streaming st) (nil? (:first-t st))) (assoc :first-t t))
      "session" (assoc st :session (dissoc e :type))
      "message_start" (cond-> st
                        ;; the event before it marks the moment the request went out
                        (= "assistant" (:role msg)) (assoc :streaming true :req-t prev-t :first-t nil))
      "message_end"
      (case (:role msg)
        "system" (if (:system st)
                   (update st :messages conj {:role "system" :content (system-text line msg)})
                   (assoc st :system (system-text line msg) :tools (vec (:toolsAdded msg))))
        "user" (-> st
                   (update :messages conj (chat-message msg))
                   (cond-> (nil? (:user-text st)) (assoc :user-text (content-text (:content msg)))))
        "assistant" (let [st (flush-tools st)
                          turn (inc turn)
                          calls (filter #(= "toolCall" (:type %)) (:content msg))]
                      (-> st
                          (assoc :turn turn :streaming false :last-assistant (dissoc msg :content)
                                 :call-order (zipmap (map :id calls) (range)))
                          (update :events conj (response-event turn msg (assoc st :t t)))
                          (update :messages conj (chat-message msg))))
        "toolResult" (update st :messages conj (chat-message msg))
        st)
      "tool_execution_start" (assoc-in st [:pending (:toolCallId e)] {:name (:toolName e) :args (:args e) :t t})
      "tool_execution_end" (-> st
                               (update :turn-tools conj
                                       (tool-event turn e (get-in st [:pending (:toolCallId e)]) t
                                                   (get-in st [:session :cwd])))
                               (update :pending dissoc (:toolCallId e)))
      "turn_end" (flush-tools st)
      "compaction_end" (update st :events conj
                               {:type :compaction :turn marker-turn :t t :reason (:reason e)
                                :aborted (:aborted e) :will-retry (:willRetry e) :error (:errorMessage e)
                                :tokens-before (get-in e [:result :tokensBefore])
                                :tokens-after (get-in e [:result :estimatedTokensAfter])
                                :usage (some-> (get-in e [:result :usage]) (dissoc :cost))})
      "auto_retry_start" (update st :events conj
                                 {:type :retry :turn marker-turn :t t :attempt (:attempt e)
                                  :max-attempts (:maxAttempts e) :delay-ms (:delayMs e) :error (:errorMessage e)})
      "agent_settled" (assoc st :settled {:aborted (boolean (:aborted e))})
      st)))

(defn convert
  "Convert Pi's event lines (`lines`, with their arrival times in ms `times`, which may be nil) into
   {:events harness trace events, :system, :tools, :messages, :info}."
  [lines times]
  (let [st (reduce step
                   {:turn 0 :events [] :turn-tools [] :pending {} :call-order {} :messages [] :counts {}}
                   (map vector lines (concat times (repeat nil))))
        st (flush-tools st)
        ;; calls that were still running when Pi was stopped
        cut-off (for [[id {:keys [name args t]}] (sort-by (comp :t val) (:pending st))]
                  {:type :tool :turn (max 1 (:turn st)) :name name :args args :error? true
                   :meta {:failure :interrupted} :ms 0 :result-chars 0 :result "" :id id :t t})
        events (into (:events st) cut-off)
        responses (filter #(= :response (:type %)) events)
        compactions (filter #(= :compaction (:type %)) events)
        counts (:counts st)]
    {:events events
     :system (:system st)
     :tools (:tools st)
     :messages (:messages st)
     :info {:session (:session st)
            :settled (:settled st)
            :final-stop (:stopReason (:last-assistant st))
            :final-error (:errorMessage (:last-assistant st))
            :thinking-level (:thinkingLevel (:last-assistant st))
            :user-text (:user-text st)
            :turns (get counts "turn_end" 0)
            :agent-runs (get counts "agent_end" 0)
            :retries (count (filter #(= :retry (:type %)) events))
            :compactions (count compactions)
            ;; summarisation requests are not assistant messages, so :totals does not contain them
            :compaction-tokens {:prompt (reduce + 0 (for [c compactions k [:input :cacheRead :cacheWrite]]
                                                      (or (get-in c [:usage k]) 0)))
                                :completion (reduce + 0 (keep #(get-in % [:usage :output]) compactions))}
            :error-responses (count (filter :error responses))
            :responses-without-usage (count (filter :usage-missing responses))
            :interrupted-tool-calls (count cut-off)
            :system-chars (count (str (:system st)))
            :tools (mapv :name (:tools st))
            :tools-json-chars (count (json/generate-string (wire-tools (:tools st))))
            :event-lines (reduce + 0 (vals counts))
            :unparsed-lines (get counts "unparsed" 0)
            :event-counts counts}}))

(defn- convert-dir
  "Convert the stored events of one run directory and write trace.jsonl and messages.json."
  [dir]
  (let [times-file (io/file dir "pi-event-times.txt")
        times (when (fs/exists? times-file) (mapv parse-long (str/split-lines (slurp times-file))))
        conv (with-open [r (io/reader (io/file dir "pi-events.jsonl"))]
               (convert (line-seq r) times))]
    (with-open [w (io/writer (io/file dir "trace.jsonl"))]
      (doseq [e (:events conv)] (.write w (str (json/generate-string e) "\n"))))
    (spit (str dir "/messages.json")
          (json/generate-string {:system (:system conv) :tools (wire-tools (:tools conv)) :messages (:messages conv)}
                                {:pretty true}))
    conv))

(def ^:private overflow-re
  #"(?i)exceeds the available context size|context_length_exceeded|context length|context window|maximum context|prompt is too long|too many tokens")

(defn outcome
  "The harness outcome of a Pi run, with the error to record, as [outcome error]."
  [{:keys [final-stop final-error settled]} {:keys [exit timed-out limit-s]}]
  (cond
    timed-out [:wall-timeout {:message (str "wall-clock limit of " limit-s " s reached; Pi was killed")}]
    (nil? final-stop) [:harness-error {:message (str "Pi produced no model response (exit code " exit ")")}]
    (= "error" final-stop) [(if (re-find overflow-re (str final-error)) :context-overflow :llm-error)
                            {:message final-error}]
    (not= 0 exit) [:harness-error {:message (str "Pi exited with code " exit)}]
    (or (nil? settled) (= "aborted" final-stop)) [:harness-error {:message "Pi's event stream ended before the run was settled"}]
    (= "length" final-stop) [:output-truncated nil]
    :else [:finished nil]))

;; ---------------------------------------------------------------- one run

(defn- pi-details [conv proc static]
  (merge static
         (select-keys proc [:exit :timed-out :dropped-update-lines :stderr-chars])
         (dissoc (:info conv) :session :settled :user-text :final-error)
         ;; the code that produced trace.jsonl and :totals; differs from :code after a `convert`
         {:converted-by (:src-hash @run/code-version)}))

(defn run-one!
  "Run one (task, rep) job with Pi on a worker. Returns the metrics record."
  [{:keys [exp config task rep worker limit-s static] :as job}]
  (let [out-dir (str (fs/path run/results-root exp config (:id task) (str "r" rep)))
        _ (fs/create-dirs out-dir)
        _ (reset-home! worker)
        ws (task/materialize! task worker)
        ext-paths (provision! worker job)
        ;; what `formwork guard on` does for a user: the JVM guard on the user-level classpath
        _ (when (:jvm-guard job)
            (sb/user-deps! worker {:deps {'formwork/guard {:local/root "/opt/clj-cache/formwork/guard"}}}))
        lint-before (task/lint ws ["src"])
        argv (pi-argv (assoc job :ext-paths ext-paths))
        proc (try (run-pi! {:worker worker :ws ws :argv argv :prompt (:prompt task) :limit-s limit-s :out-dir out-dir})
                  (catch Exception e {:failed (str (class e) ": " (ex-message e))}))
        _ (sb/kill-all! worker)
        conv (if (:failed proc) {:events [] :info {}} (convert-dir out-dir))
        [outcome error] (if (:failed proc)
                          [:harness-error {:message (:failed proc)}]
                          (outcome (:info conv) (assoc proc :limit-s limit-s)))
        patch (task/diff worker ws)
        lint-after (task/lint ws ["src"])
        ev (try (task/evaluate! task worker ws)
                (catch Exception e {:pass false :error (ex-message e)}))
        ;; the evaluation directory holds the hidden tests
        _ (fs/delete-tree (str (sb/home worker) "/eval"))
        record {:exp exp :config config :task (:id task) :tier (:tier task) :category (:category task)
                :split (:split task) :rep rep
                ;; recorded for parity with bench.run; Pi sends no seed
                :seed (run/seed-for (:id task) rep) :worker worker
                :outcome outcome :error error
                :pass (:pass ev) :eval (dissoc ev :output-tail)
                :totals (agent/totals (:events conv))
                :diff (task/diff-stats patch)
                :lint {:before (select-keys lint-before [:error :warning])
                       :after (select-keys lint-after [:error :warning])
                       :findings (:findings lint-after)}
                :agent-ms (:ms proc)
                :code @run/code-version
                :ts (str (java.time.Instant/now))
                :pi (-> (pi-details conv proc static)
                        (assoc :argv argv
                               :prompt-verbatim (= (:prompt task) (get-in conv [:info :user-text]))))}]
    (spit (str out-dir "/metrics.edn") (with-out-str (pp/pprint record)))
    (spit (str out-dir "/diff.patch") patch)
    (spit (str out-dir "/eval.txt") (str (:output-tail ev)))
    record))

;; ---------------------------------------------------------------- experiment

(defn- done? [exp config task-id rep]
  (fs/exists? (fs/path run/results-root exp config task-id (str "r" rep) "metrics.edn")))

(defn- progress-line [i total rec]
  (format "[%d/%d] %-10s %-28s r%d  %-16s pass=%-5s turns=%-3s out=%-6s in=%-7s %.0fs"
          i total (:config rec) (:task rec) (:rep rec) (name (or (:outcome rec) :?)) (:pass rec)
          (get-in rec [:totals :turns]) (get-in rec [:totals :completion-tokens])
          (get-in rec [:totals :prompt-tokens]) (/ (double (or (:agent-ms rec) 0)) 1000.0)))

(defn- check-setup! [base-url]
  (doseq [f [node-bin pi-cli]]
    (when-not (fs/exists? f) (throw (ex-info (str "not installed: " f) {}))))
  (when-let [stray (seq (stray-context-files))]
    (throw (ex-info (str "Pi would add these files to every prompt: " (str/join ", " stray)) {})))
  (let [status (try (:status (http/get (str base-url "/models")
                                       {:throw false :timeout 15000
                                        :headers {"Authorization" (str "Bearer " dummy-key)}}))
                    (catch Exception _ nil))]
    (when-not (= 200 status)
      (throw (ex-info (str "no model server behind " base-url " (status " status
                           "); start the proxy with scripts/model_proxy.sh start") {})))))

(defn run-experiment!
  [{:keys [exp tasks reps workers worker-offset extensions thinking timeout-min base-url config jvm-guard]}]
  (check-setup! base-url)
  (let [config (or config (config-id extensions))
        {:keys [provider model]} (pi-models base-url)
        limit-s (long (Math/ceil (* 60.0 timeout-min)))
        worker-ids (range (+ 1 worker-offset) (+ 1 worker-offset workers))
        _ (run! sb/ensure-user! worker-ids)
        static {:version (pi-version) :node (node-version (first worker-ids)) :provider provider :model model
                :thinking thinking :extensions (mapv str extensions) :base-url base-url :wall-limit-s limit-s
                :http-idle-timeout-ms http-idle-timeout-ms}
        jobs (shuffle (for [rep (range 1 (inc reps)) t tasks
                            :when (not (done? exp config (:id t) rep))]
                        {:exp exp :config config :task t :rep rep :limit-s limit-s :static static
                         :provider provider :model model :thinking thinking :extensions extensions
                         :base-url base-url :jvm-guard jvm-guard}))
        queue (java.util.concurrent.LinkedBlockingQueue. ^java.util.Collection (vec jobs))
        runs-file (str (fs/path run/results-root exp "runs.jsonl"))
        lock (Object.)
        total (count jobs)
        n-done (atom 0)]
    (fs/create-dirs (fs/path run/results-root exp))
    (force run/code-version)
    (println (format "[%s] %d jobs (%d tasks × %s × %d reps), %d workers, Pi %s on Node %s, limit %d s"
                     exp total (count tasks) config reps workers (:version static) (:node static) limit-s))
    (let [futs (doall
                (for [w worker-ids]
                  (future
                    (loop []
                      (when-let [job (.poll queue)]
                        (let [rec (try (run-one! (assoc job :worker w))
                                       (catch Throwable e
                                         {:exp exp :config config :task (:id (:task job)) :rep (:rep job)
                                          :outcome :harness-error :pass false :error {:message (str e)}}))]
                          (locking lock
                            (spit runs-file (str (json/generate-string rec) "\n") :append true)
                            (println (progress-line (swap! n-done inc) total rec))
                            (flush)))
                        (recur))))))]
      (run! deref futs))
    (println "done:" runs-file)))

(defn reconvert!
  "Rebuild trace.jsonl, messages.json and the derived parts of metrics.edn from the stored events
   of every Pi run of an experiment, without running anything."
  [exp config]
  (let [runs-file (str (fs/path run/results-root exp "runs.jsonl"))]
    (doseq [events-file (sort (fs/glob (fs/path run/results-root exp) "*/*/r*/pi-events.jsonl"))
            :let [dir (str (fs/parent events-file))
                  metrics-file (str dir "/metrics.edn")]
            :when (fs/exists? metrics-file)
            :let [rec (edn/read-string (slurp metrics-file))]
            :when (or (nil? config) (= config (:config rec)))]
      (let [conv (convert-dir dir)
            proc (assoc (select-keys (:pi rec) [:exit :timed-out :dropped-update-lines :stderr-chars])
                        :limit-s (get-in rec [:pi :wall-limit-s]))
            [outcome error] (outcome (:info conv) proc)
            rec (assoc rec :outcome outcome :error error :totals (agent/totals (:events conv))
                       :pi (merge (:pi rec) (pi-details conv proc {})))]
        (spit metrics-file (with-out-str (pp/pprint rec)))
        (spit runs-file (str (json/generate-string rec) "\n") :append true)
        (println (format "%-10s %-28s r%d  %-16s turns=%s" (:config rec) (:task rec) (:rep rec)
                         (name outcome) (get-in rec [:totals :turns])))))))

;; ---------------------------------------------------------------- command line

(defn parse-cli
  "Like bench.run/parse-cli, except that --extension may be given several times."
  [args]
  (loop [m {} [a & more] args]
    (cond
      (nil? a) m
      (#{"--extension" "-e"} a) (recur (update m :extension (fnil conj []) (first more)) (rest more))
      (str/starts-with? a "--") (recur (assoc m (keyword (subs a 2)) (first more)) (rest more))
      :else (recur (update m :_ (fnil conj []) a) more))))

(defn -main [& args]
  (let [cmd (first args)
        {:keys [exp tasks tier split reps workers thinking] :as opts} (parse-cli (rest args))]
    (case cmd
      "run" (let [extensions (vec (:extension opts))]
              (when-not exp (throw (ex-info "--exp required" {})))
              (when (and thinking (not (thinking-levels thinking)))
                (throw (ex-info (str "--thinking must be one of " (str/join ", " (sort thinking-levels))) {})))
              (doseq [e extensions :when (not (or (str/starts-with? e "builtin:") (fs/exists? e)))]
                (throw (ex-info (str "extension not found: " e) {})))
              (when-not (apply distinct? nil (map (comp str fs/file-name) extensions))
                (throw (ex-info "two extensions have the same file name" {})))
              (when (:max-turns opts)
                (println "note: Pi has no turn limit; --max-turns is ignored"))
              (run-experiment! {:exp exp
                                :tasks (task/select-tasks {:ids tasks :tier tier :split split})
                                :reps (parse-long (or reps "1"))
                                :workers (parse-long (or workers "1"))
                                :worker-offset (parse-long (or (:worker-offset opts) "0"))
                                :extensions extensions
                                :thinking thinking
                                :timeout-min (parse-double (or (:timeout-min opts) (str default-timeout-min)))
                                :base-url (or (:base-url opts) default-base-url)
                                :jvm-guard (= "true" (:jvm-guard opts))
                                :config (:config-id opts)}))
      "convert" (reconvert! (or exp (throw (ex-info "--exp required" {}))) (:config opts))
      "info" (println (format "pi %s (%s)\nnode %s" (pi-version) pi-cli node-bin))
      (println "commands: run | convert | info"))
    (shutdown-agents)))
