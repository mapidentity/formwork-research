(ns loopbench.agent
  "The agent: Pi 1.9.1 in its interactive interface (tmux session `agent`), with formwork 0.5.0's
   extension (installed from GitHub in the worker's template home) and the passive recorder.
   The arm decides only the environment Pi is started with."
  (:require [babashka.fs :as fs]
            [cheshire.core :as json]
            [clojure.string :as str]
            [loopbench.env :as env]
            [loopbench.tmux :as tmux]))

(def arms
  "The factorial arms. Everything else is identical: model, Pi, formwork's mechanical checks
   (repair, diagnostics, formatting and verification policies at their defaults), the tools
   clj_eval and clj_test, the task text, the application and its reports."
  {"A" {:attached false :loop false}
   "B" {:attached false :loop true}
   "C" {:attached true :loop false}
   "D" {:attached true :loop true}})

(defn arm-env
  "The environment Pi is started with in `arm`."
  [arm]
  (let [{:keys [attached loop]} (get arms arm)]
    (cond-> {"FORMWORK_TOOLS" (if attached "eval,test,attached-eval" "eval,test")}
      (not loop) (assoc "FORMWORK_LOOP" "off"))))

(defn events-file [w] (str (env/state-dir w) "/events.jsonl"))

(defn read-events
  "The recorder's events so far (each with :type and :t)."
  [w]
  (let [f (events-file w)]
    (if-not (fs/exists? f)
      []
      (->> (str/split-lines (slurp f))
           (keep #(try (json/parse-string % true) (catch Exception _ nil)))
           vec))))

(defn start!
  "Start Pi for `arm` in workspace `ws`. Returns {:session-id :env :ms} once the session started
   and the interface is ready for input."
  [w arm ws run-dir]
  (let [t0 (env/now)
        penv (merge (arm-env arm) {env/recorder-env (events-file w)})
        cmd (str "pi --provider " env/pi-provider " --model " env/pi-model
                 " --offline --extension " env/recorder)]
    (fs/create-dirs (fs/parent (events-file w)))
    (env/sh! {} "chown" "-R" (str (env/user w) ":") (str (env/home w) "/.local"))
    (tmux/new-session! w "agent" ws cmd penv)
    (env/log! run-dir "agent: pi started, arm" arm (pr-str (arm-env arm)))
    (let [sid (loop [i 0]
                (or (some #(when (= "session_start" (:type %)) (:sessionId %)) (read-events w))
                    (when (> i 200) (throw (ex-info "Pi did not start a session" {})))
                    (do (Thread/sleep 300) (recur (inc i)))))
          ready (tmux/wait-for w "agent" #(str/includes? % env/pi-model) 60000)]
      (when-not ready (throw (ex-info "Pi's interface did not come up" {:pane (tmux/pane w "agent")})))
      ;; formwork notes the session in its registry at session start; give its hook a moment
      (Thread/sleep 3000)
      (env/log! run-dir "agent: session" sid)
      {:session-id sid :env penv :ms (- (env/now) t0)})))

(defn send!
  "Type `text` into Pi's editor and submit it. Returns true when Pi took it as input."
  [w text run-dir]
  (let [n0 (count (filter #(= "input" (:type %)) (read-events w)))
        took? (fn [] (> (count (filter #(= "input" (:type %)) (read-events w))) n0))]
    (tmux/paste! w "agent" text)
    (Thread/sleep 700)
    (tmux/keys! w "agent" "Enter")
    (let [ok (loop [i 0]
               (cond (took?) true
                     (= i 20) (do (tmux/keys! w "agent" "Enter") (recur (inc i)))
                     (> i 60) false
                     :else (do (Thread/sleep 250) (recur (inc i)))))]
      (env/log! run-dir "developer: message sent" (if ok "(taken)" "(NOT TAKEN)") (pr-str (subs text 0 (min 80 (count text)))))
      ok)))

(defn quit!
  "End Pi the way a person does (Ctrl+D on an empty editor), then make sure it is gone."
  [w]
  (tmux/keys! w "agent" "Escape")
  (Thread/sleep 500)
  (tmux/keys! w "agent" "C-d")
  (Thread/sleep 1500)
  (when (tmux/alive? w "agent")
    (tmux/keys! w "agent" "C-d")
    (Thread/sleep 1500))
  (tmux/kill-session! w "agent"))

(defn last-assistant-text
  "The text of the last assistant message, or nil."
  [events]
  (some (fn [e]
          (when (and (= "message_end" (:type e)) (= "assistant" (get-in e [:message :role])))
            (let [c (get-in e [:message :content])]
              (if (string? c) c (str/join "\n" (keep #(when (= "text" (:type %)) (:text %)) c))))))
        (rseq events)))
