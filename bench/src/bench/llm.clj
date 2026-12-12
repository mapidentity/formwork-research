(ns bench.llm
  "Minimal OpenAI-compatible chat client with usage/timing capture.
   Endpoint details are read from a Pi-style models.json so the key lives in one place."
  (:require [babashka.http-client :as http]
            [bench.paths :as paths]
            [cheshire.core :as json]
            [clojure.string :as str]))

(def models-json (or (System/getenv "BENCH_MODELS_JSON") (paths/path "models.json")))

(def endpoint
  (delay
    (let [cfg (json/parse-string (slurp models-json) true)
          [_ p] (first (:providers cfg))
          m (first (:models p))]
      {:base-url (:baseUrl p)
       :api-key (:apiKey p)
       :model (:id m)
       :context-window (:contextWindow m)})))

(defn- post-json [path body timeout-ms]
  (let [{:keys [base-url api-key]} @endpoint]
    (http/post (str base-url path)
               {:headers {"Authorization" (str "Bearer " api-key)
                          "Content-Type" "application/json"}
                :body (json/generate-string body)
                :throw false
                :timeout timeout-ms})))

(defn- transient? [status]
  (or (nil? status) (>= status 500) (= status 429)))

(defn request
  "POST body to path with retries on transient failures.
   Returns {:status :body(parsed) :wall-ms :attempts} ; never throws."
  [path body & {:keys [timeout-ms retries] :or {timeout-ms 900000 retries 3}}]
  (loop [attempt 1]
    (let [t0 (System/nanoTime)
          resp (try (post-json path body timeout-ms)
                    (catch Exception e {:status nil :body (json/generate-string {:error {:message (str "client exception: " (ex-message e))}})}))
          ms (/ (- (System/nanoTime) t0) 1e6)
          parsed (try (json/parse-string (:body resp) true)
                      (catch Exception _ {:error {:message (str "unparseable body: " (subs (str (:body resp)) 0 (min 300 (count (str (:body resp))))))}}))]
      (if (and (transient? (:status resp)) (< attempt retries))
        (do (Thread/sleep (* 2000 attempt)) (recur (inc attempt)))
        {:status (:status resp) :body parsed :wall-ms ms :attempts attempt}))))

(defn chat
  "Chat completion. `opts` are merged into the request body (messages, tools, sampling, ...).
   Returns {:message :finish :usage :timings :wall-ms :error}."
  [opts]
  (let [{:keys [status body wall-ms attempts]} (request "/chat/completions" (merge {:model (:model @endpoint)} opts))
        choice (first (:choices body))
        u (:usage body)]
    {:message (:message choice)
     :finish (:finish_reason choice)
     :usage {:prompt (:prompt_tokens u)
             :cached (get-in u [:prompt_tokens_details :cached_tokens])
             :completion (:completion_tokens u)
             :reasoning (get-in u [:completion_tokens_details :reasoning_tokens])}
     :timings (:timings body)
     :wall-ms wall-ms
     :attempts attempts
     :status status
     :error (:error body)}))

(defn complete
  "Raw text completion (no chat template)."
  [opts]
  (let [{:keys [status body wall-ms]} (request "/completions" (merge {:model (:model @endpoint)} opts))]
    {:text (get-in body [:choices 0 :text])
     :finish (get-in body [:choices 0 :finish_reason])
     :usage (:usage body) :timings (:timings body) :wall-ms wall-ms :status status :error (:error body)}))

(defn count-tokens
  "Server-side token count for a message list (and optional tools)."
  [messages & [tools]]
  (let [{:keys [body]} (request "/chat/count_tokens" (cond-> {:model (:model @endpoint) :messages messages}
                                                        (seq tools) (assoc :tools tools)))]
    (:input_tokens body)))

(defn text-tokens
  "Approximate token count of a text: tokens of a user message holding it minus the empty-message overhead."
  [text]
  (let [base (count-tokens [{:role "user" :content "x"}])]
    (when-let [n (count-tokens [{:role "user" :content text}])]
      (inc (- n base)))))

(defn extract-code
  "Extract the last fenced code block from a model reply (or the whole reply if none)."
  [s]
  (let [s (or s "")
        blocks (re-seq #"(?s)```[a-zA-Z]*[ \t]*\n(.*?)```" s)]
    (if (seq blocks)
      (str/trim (second (last blocks)))
      (str/trim s))))
