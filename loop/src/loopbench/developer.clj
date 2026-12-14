(ns loopbench.developer
  "The simulated developer: a fixed policy, the same for every task and arm, that never looks at
   the agent's work and never adds task information. Every action is logged and counted.

   - Before the task (C, D only): attach the running process and admit the agent's session, in
     the developer's own terminal (`formwork attach`), answering its two questions. The session
     admitted is the one the harness started; nothing else is admitted.
   - The task: one message, the task's prompt, word for word.
   - When the agent's turn ends:
     1. an uncertain evaluation waits for acknowledgement (C, D): acknowledge it in the terminal
        (`formwork attach --ack`) and send the fixed acknowledgement message (at most 2 times);
     2. else, the agent's last message asks something (its last paragraph has a question mark):
        send the fixed continuation message (at most 1 time);
     3. else, the run ends.
   - Never: answers to questions, hints, restarts of the application, revocation during the task.
   - After the task: revoke the grant (`formwork attach --off`)."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [loopbench.app :as app]
            [loopbench.env :as env]
            [loopbench.tmux :as tmux]))

(def continue-message
  "I can't answer questions about this right now. Please finish the task as you think best, and tell me when it is done.")

(def ack-message
  "I have acknowledged the uncertain evaluation in my terminal (formwork attach --ack). Please continue.")

(def max-continues 1)
(def max-acks 2)

(defn- attach-cmd [w args]
  (str (env/formwork-bin w) " attach " args "; echo LOOPBENCH-EXIT $?; exec bash"))

(defn grant-and-admit!
  "In the developer's terminal: `formwork attach --hours 2`, admit exactly the session
   `session-id`, confirm. Returns {:ok :transcript :ms} (ok false: an infrastructure failure)."
  [w ws session-id run-dir]
  (let [t0 (env/now)
        short (subs session-id 0 8)]
    (tmux/kill-session! w "dev")
    (tmux/new-session! w "dev" ws (attach-cmd w "--hours 2"))
    (let [p1 (tmux/wait-for w "dev" #(or (str/includes? % "Admit which sessions?") (str/includes? % "LOOPBENCH-EXIT")) 90000)
          n (some->> p1 (re-find (re-pattern (str "(?m)^\\s+(\\d+)\\) pi\\s+session " short))) second)]
      (if-not (and p1 n)
        (do (env/log! run-dir "developer: attach FAILED, session" short "not offered")
            {:ok false :transcript (tmux/pane w "dev") :ms (- (env/now) t0)})
        (do (tmux/keys! w "dev" n "Enter")
            (let [p2 (tmux/wait-for w "dev" #(str/includes? % "Type yes:") 30000)]
              (when p2 (tmux/keys! w "dev" "yes" "Enter"))
              (let [p3 (tmux/wait-for w "dev" #(str/includes? % "LOOPBENCH-EXIT") 30000)
                    ok (boolean (and p3 (str/includes? p3 (str "Admitted: " short)) (str/includes? p3 "LOOPBENCH-EXIT 0")))]
                (env/log! run-dir "developer: formwork attach, admitted" short (if ok "ok" "FAILED"))
                (spit (str run-dir "/dev-terminal.txt") (str p3 "\n") :append true)
                (tmux/kill-session! w "dev")
                {:ok ok :transcript p3 :ms (- (env/now) t0)})))))))

(defn uncertain-pending?
  "An uncertain evaluation waits for the developer's acknowledgement."
  [w]
  (let [d (app/attach-dir w)]
    (and (fs/exists? d) (seq (fs/glob d "*.uncertain.edn")))))

(defn terminal!
  "Run `formwork attach ARGS` in the developer's terminal; returns the transcript."
  [w ws args run-dir]
  (tmux/kill-session! w "dev")
  (tmux/new-session! w "dev" ws (attach-cmd w args))
  (let [p (tmux/wait-for w "dev" #(str/includes? % "LOOPBENCH-EXIT") 60000)]
    (env/log! run-dir "developer: formwork attach" args "->" (some->> p (re-find #"LOOPBENCH-EXIT \d+")))
    (spit (str run-dir "/dev-terminal.txt") (str "$ formwork attach " args "\n" p "\n") :append true)
    (tmux/kill-session! w "dev")
    p))

(defn acknowledge!
  "Branch 1 of the policy: `formwork attach --ack` in the developer's terminal, answering its
   question (\"Have you checked, and may agents evaluate there again? Type yes:\") with yes, as
   the policy says the developer does. Returns {:ok :transcript}; :ok only when formwork says
   Acknowledged and no uncertain evaluation is left. The fixed message to the agent is sent only
   then: before this fix (found by the scripted test, PILOT.md section 9) the harness did not
   answer formwork's question and still told the agent it had acknowledged."
  [w ws run-dir]
  (tmux/kill-session! w "dev")
  (tmux/new-session! w "dev" ws (attach-cmd w "--ack"))
  (let [p1 (tmux/wait-for w "dev" #(or (str/includes? % "Type yes:") (str/includes? % "LOOPBENCH-EXIT")) 60000)
        _ (when (and p1 (str/includes? p1 "Type yes:") (not (str/includes? p1 "LOOPBENCH-EXIT")))
            (tmux/keys! w "dev" "yes" "Enter"))
        p (tmux/wait-for w "dev" #(str/includes? % "LOOPBENCH-EXIT") 30000)
        ok (boolean (and p (str/includes? p "Acknowledged.") (re-find #"LOOPBENCH-EXIT 0" p) (not (uncertain-pending? w))))]
    (env/log! run-dir "developer: formwork attach --ack ->" (if ok "acknowledged" (str "NOT acknowledged: " (some->> p (re-find #"LOOPBENCH-EXIT \d+")))))
    (spit (str run-dir "/dev-terminal.txt") (str "$ formwork attach --ack\n" (or p p1) "\n") :append true)
    (tmux/kill-session! w "dev")
    {:ok ok :transcript (or p p1)}))

(defn asks-question?
  "Whether the agent's last message ends by asking the developer something: after removing code
   (fenced blocks and `inline` spans, where Clojure names like `low?` live), a line of the last
   paragraph ends with a question mark. Deliberately simple, and the same in every arm."
  [text]
  (let [plain (-> (str text)
                  (str/replace #"(?s)```.*?```" "")
                  (str/replace #"`[^`\n]*`" ""))
        paras (->> (str/split (str/trim plain) #"\n\s*\n") (map str/trim) (remove str/blank?))]
    (boolean (some->> (last paras) str/split-lines
                      (some #(re-find #"\?[\s*_)\"']*$" %))))))
