(ns bench.agent
  "A deliberately plain tool-calling agent loop with full instrumentation.

   The loop is the constant across experiments; what varies is the configuration:
   system prompt, tool set, and model parameters. Every model response and tool call is
   recorded as an event so that trajectories can be analysed afterwards."
  (:require [babashka.fs :as fs]
            [bench.llm :as llm]
            [cheshire.core :as json]
            [clojure.string :as str]))

(defn tool-schemas [tools]
  (mapv (fn [{:keys [name description parameters]}]
          {:type "function" :function {:name name :description description :parameters parameters}})
        tools))

(defn- parse-args [s]
  (cond
    (map? s) [s nil]
    (or (nil? s) (str/blank? s)) [{} nil]
    :else (try [(json/parse-string s true) nil]
               (catch Exception e [nil (str "Invalid JSON in tool arguments: " (ex-message e))]))))

(defn- missing-required [tool args]
  (seq (remove #(contains? args (keyword %)) (get-in tool [:parameters :required]))))

(defn call-tool
  "Execute one tool call. Returns {:text :error? :meta :ms :name :args}."
  [tools-by-name ctx {:keys [function]}]
  (let [name (:name function)
        tool (get tools-by-name name)
        [args arg-err] (parse-args (:arguments function))
        t0 (System/nanoTime)
        result (cond
                 (nil? tool)
                 {:text (str "Unknown tool: " name ". Available tools: " (str/join ", " (keys tools-by-name)))
                  :error? true :meta {:failure :unknown-tool}}
                 arg-err
                 {:text arg-err :error? true :meta {:failure :invalid-json}}
                 (not (map? args))
                 {:text "Tool arguments must be a JSON object." :error? true :meta {:failure :invalid-args}}
                 (missing-required tool args)
                 {:text (str "Missing required parameter(s): " (str/join ", " (missing-required tool args)))
                  :error? true :meta {:failure :missing-params}}
                 :else
                 (try ((:handler tool) ctx args)
                      (catch clojure.lang.ExceptionInfo e
                        (if (:user-error (ex-data e))
                          {:text (ex-message e) :error? true :meta {:failure :user-error}}
                          {:text (str "Tool failed: " (ex-message e)) :error? true :meta {:failure :exception}}))
                      (catch Exception e
                        {:text (str "Tool failed: " (or (ex-message e) (str (class e)))) :error? true
                         :meta {:failure :exception}})))]
    (assoc result :name name :args args :ms (/ (- (System/nanoTime) t0) 1e6))))

(defn- pending-edit-flags
  "For each tool call of one turn: does a later call of the same turn modify the same file?
   Models often send several edits to one file in a single turn; tools that check a file after
   changing it use this flag to check once, after the last edit, instead of judging (or
   repairing) intermediate states."
  [by-name ctx tool-calls]
  (let [target (fn [tc]
                 (let [tool (get by-name (get-in tc [:function :name]))
                       [args err] (parse-args (get-in tc [:function :arguments]))
                       path (when (and (nil? err) (map? args)) (:path args))]
                   (when (and (:modifies-path? tool) (string? path) (seq path))
                     (str (fs/normalize (if (fs/absolute? path) path (fs/path (str (:ws ctx)) path)))))))
        targets (mapv target tool-calls)]
    (mapv (fn [i] (let [t (nth targets i)]
                    (boolean (and t (some #{t} (subvec targets (inc i)))))))
          (range (count targets)))))

(defn run
  "Run the agent to completion.

   opts:
     :system      system prompt (string)
     :user        task prompt (string)
     :tools       seq of tool maps
     :ctx         map passed to tool handlers (workspace, worker, ...)
     :params      extra request params (temperature, reasoning_effort, seed, max_tokens, ...)
     :max-turns   inference-cycle budget
     :max-compute-ms budget of model + tool time (server-side prompt and generation time plus tool
                  execution time). Unlike wall-clock time it does not depend on how many other
                  experiments are queueing for the single model slot.
     :max-wall-ms wall-clock safety net
     :max-context prompt-token budget (stop before the server rejects)
     :on-event    (fn [event]) called for every event

   Returns {:outcome :messages :events :totals}."
  [{:keys [system user tools ctx params max-turns max-wall-ms max-compute-ms max-context on-event]
    :or {max-turns 40 max-wall-ms 3600000 max-compute-ms 900000 max-context 100000 on-event identity}}]
  (let [by-name (into {} (map (juxt :name identity)) tools)
        schemas (tool-schemas tools)
        t-start (System/nanoTime)
        elapsed #(/ (- (System/nanoTime) t-start) 1e6)
        events (atom [])
        compute-ms (atom 0.0)
        emit! (fn [e] (let [e (assoc e :t (Math/round (double (elapsed))))]
                        (swap! compute-ms + (case (:type e)
                                              :response (if-let [t (:timings e)]
                                                          (+ (or (:prompt_ms t) 0) (or (:predicted_ms t) 0))
                                                          (or (:wall-ms e) 0))
                                              :tool (or (:ms e) 0)
                                              0))
                        (swap! events conj e) (on-event e) e))]
    (loop [messages (cond-> [] system (conj {:role "system" :content system})
                            true (conj {:role "user" :content user}))
           turn 1]
      (cond
        (> turn max-turns)
        {:outcome :max-turns :messages messages :events @events}

        (> @compute-ms max-compute-ms)
        {:outcome :compute-timeout :messages messages :events @events}

        (> (elapsed) max-wall-ms)
        {:outcome :wall-timeout :messages messages :events @events}

        :else
        (let [resp (llm/chat (cond-> (merge {:messages messages :max_tokens 16384} params)
                               (seq schemas) (assoc :tools schemas)))
              msg (:message resp)
              tool-calls (seq (:tool_calls msg))]
          (emit! {:type :response :turn turn
                  :usage (:usage resp) :timings (:timings resp) :wall-ms (:wall-ms resp)
                  :finish (:finish resp) :error (:error resp)
                  :content (:content msg) :reasoning (:reasoning_content msg)
                  :tool-calls (mapv (fn [tc] {:id (:id tc) :name (get-in tc [:function :name])
                                              :arguments (get-in tc [:function :arguments])})
                                    tool-calls)})
          (cond
            (:error resp)
            {:outcome (if (= "context_length_exceeded" (get-in resp [:error :code])) :context-overflow :llm-error)
             :error (:error resp) :messages messages :events @events}

            (nil? msg)
            {:outcome :llm-error :error {:message "no message in response"} :messages messages :events @events}

            :else
            (let [assistant (cond-> {:role "assistant" :content (:content msg)}
                              (:reasoning_content msg) (assoc :reasoning_content (:reasoning_content msg))
                              tool-calls (assoc :tool_calls (vec tool-calls)))
                  messages (conj messages assistant)]
              (cond
                (and (= "length" (:finish resp)) (not tool-calls))
                {:outcome :output-truncated :messages messages :events @events}

                (not tool-calls)
                {:outcome :finished :messages messages :events @events}

                (> (or (get-in resp [:usage :prompt]) 0) max-context)
                {:outcome :context-budget :messages messages :events @events}

                :else
                (let [pending (pending-edit-flags by-name ctx tool-calls)
                      last? (concat (repeat (dec (count tool-calls)) false) [true])
                      results (mapv (fn [tc more-edits? last-in-turn?]
                                      (let [r (call-tool by-name (assoc ctx :turn turn :more-edits-to-path? more-edits?
                                                                        :last-in-turn? last-in-turn?) tc)]
                                        (emit! {:type :tool :turn turn :name (:name r) :args (:args r)
                                                :error? (boolean (:error? r)) :meta (:meta r) :ms (:ms r)
                                                :result-chars (count (str (:text r)))
                                                :result (:text r)})
                                        {:role "tool" :tool_call_id (:id tc) :content (str (:text r))}))
                                    tool-calls pending last?)]
                  (recur (into messages results) (inc turn)))))))))))

(defn totals
  "Aggregate metrics over a run's events."
  [events]
  (let [resps (filter #(= :response (:type %)) events)
        tools (filter #(= :tool (:type %)) events)
        sum (fn [f coll] (reduce + 0 (keep f coll)))
        edits (filter #(get-in % [:meta :edit]) tools)]
    {:turns (count resps)
     :prompt-tokens (sum #(get-in % [:usage :prompt]) resps)
     :cached-tokens (sum #(get-in % [:usage :cached]) resps)
     :completion-tokens (sum #(get-in % [:usage :completion]) resps)
     :reasoning-tokens (sum #(get-in % [:usage :reasoning]) resps)
     :max-prompt-tokens (reduce max 0 (keep #(get-in % [:usage :prompt]) resps))
     :first-prompt-tokens (get-in (first resps) [:usage :prompt])
     :llm-ms (Math/round (double (sum :wall-ms resps)))
     :tool-ms (Math/round (double (sum :ms tools)))
     :tool-calls (count tools)
     :tool-calls-by-name (frequencies (map :name tools))
     :failed-tool-calls (count (filter :error? tools))
     :failed-by-name (frequencies (map :name (filter :error? tools)))
     :tool-failures (frequencies (keep #(get-in % [:meta :failure]) tools))
     :tool-result-chars (sum :result-chars tools)
     :edit-calls (count edits)
     :failed-edits (count (filter #(get-in % [:meta :edit-failed]) edits))
     :edit-failures (frequencies (keep #(get-in % [:meta :edit-failed]) edits))
     :file-reads (count (filter #(get-in % [:meta :read-file]) tools))
     :bash-calls (count (filter #(get-in % [:meta :bash]) tools))
     :bash-nonzero (count (filter #(and (get-in % [:meta :bash]) (not (zero? (or (get-in % [:meta :exit]) 0)))) tools))}))
