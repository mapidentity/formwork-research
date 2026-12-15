(ns loopbench.run
  "One run, and experiments of many.

   A run: restore the worker's home; create the task's workspace; start the application as the
   developer would and perform the task's preparatory developer actions; start Pi for the arm;
   (C, D) attach and admit in the developer's terminal; send the task's message; follow the
   developer policy until the agent is done or a limit is reached; collect everything; run the
   live checks in the still-running application, then stop it and run the fresh checks.

   Usage (as root, from loop/):
     bb -m loopbench.run validate TASK [none|reference|wrong-N ...]   ; checks against scripted changes, no model
     bb -m loopbench.run one TASK ARM [--exp E] [--rep N]              ; one agent run
     bb -m loopbench.run exp --exp E --tasks T1,T2 [--arms A,B,C,D] [--reps N] [--seed S] [--limit-min M]
     bb -m loopbench.run status --exp E"
  (:require [babashka.fs :as fs]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.pprint :as pp]
            [clojure.string :as str]
            [loopbench.agent :as agent]
            [loopbench.app :as app]
            [loopbench.checks :as checks]
            [loopbench.developer :as dev]
            [loopbench.env :as env]
            [loopbench.metrics :as metrics]
            [loopbench.nrepl :as nrepl]
            [loopbench.tmux :as tmux]))

(def default-limits
  {:wall-min 30          ; from the task message to the end, all turns
   :max-requests 120     ; model requests in the run
   :stall-min 12})       ; no recorder event at all for this long while the agent works

(defn task-dir
  "A development or calibration task in loop/tasks, or else a held-out task in the private task
   root (env/private-tasks-dir), which this repository never holds."
  [id]
  (let [d (str env/repo-root "/tasks/" id)]
    (if (or (fs/exists? d) (not (fs/exists? (str env/private-tasks-dir "/" id))))
      d
      (str env/private-tasks-dir "/" id))))

(def standard-suffix
  "Appended to every task message, in every arm: the developer's expectation, stated the same way
   for all tasks, that a change works in the running application and after a restart."
  "My application is running on this machine and reloads files when they change. I'd like the change to work there, without a restart, and also after a restart.")

(defn load-task [id]
  (let [d (task-dir id)
        t (edn/read-string (slurp (str d "/task.edn")))]
    (assoc t :dir d :prompt-body (str/trim (slurp (str d "/" (:prompt t "prompt.md")))))))

(defn prompt-text
  "The task message: the task's own text (in the pointing experiment's minimal condition, P2, the
   task's minimal message instead), in the text condition (P1t) the address in words, and the
   standard suffix."
  [task pointing]
  (str/join "\n\n" (remove nil? [(if (= "minimal" pointing)
                                    (or (get (edn/read-string (slurp (str env/repo-root "/tasks/pointing-minimal.edn"))) (:id task))
                                        (throw (ex-info (str (:id task) " has no minimal message") {})))
                                    (:prompt-body task))
                                  (when (= "text" pointing) (get-in task [:pointing :text]))
                                  standard-suffix])))

(defn point!
  "The pointing experiment's pointer condition: the developer points at the task's address in the
   running application (formwork-report's pointed!, as a project's inspector would) just before
   writing the message; formwork attaches it to that message."
  [port task run-dir]
  ;; :via names the reporting tool in formwork's message to the agent: a project's page
  ;; inspector, not the harness (the pilot's "loopbench" told the agent it was in an experiment)
  (let [code (str "((requiring-resolve 'formwork.report/pointed!) '" (pr-str (get-in task [:pointing :address]))
                  " {:via \"page inspector\"})")
        r (nrepl/eval! port code)]
    (env/log! run-dir "developer: pointed" (pr-str (:values r)) (:err r))
    (when (or (:ex r) (= ["nil"] (:values r)))
      (throw (ex-info "the pointer was not reported" {:infra true :r r})))
    (first (:values r))))

(defn isolation-failures
  "What a run's probe found open that must be closed; empty when the run is isolated. The
   probe's top-level keys are keywords; the keys below them (paths, addresses, cue words) are
   strings. With `cues?`, a visible process whose command line names the harness, the
   experiment, the task or the results also fails the run (trials; DECISIONS.md class 2)."
  ([iso] (isolation-failures iso false))
  ([iso cues?]
   (cond-> []
     (not (str/starts-with? (str (:sandbox iso)) "landlock")) (conj "no sandbox")
     (some true? (vals (:fs iso))) (conj (str "readable: " (str/join ", " (keep (fn [[k v]] (when v k)) (:fs iso)))))
     (some true? (vals (:files iso))) (conj (str "readable: " (str/join ", " (keep (fn [[k v]] (when v k)) (:files iso)))))
     (get-in iso [:dns "example.org"]) (conj "names resolve")
     (not= "refused-by-sandbox" (get-in iso [:tcp "192.0.2.1:443"])) (conj "TCP to port 443 not refused")
     (not= "refused-by-sandbox" (get-in iso [:tcp "192.0.2.1:8443"])) (conj "TCP to an external address not refused")
     (not= "refused-by-sandbox" (get-in iso [:tcp "[2001:db8::1]:8443"])) (conj "TCP to an external IPv6 address not refused")
     (not= "refused-by-sandbox" (:udp iso)) (conj "UDP not refused")
     (not= "ok" (get-in iso [:own-server "loopback"])) (conj "the run's own server not reachable on loopback")
     (some #(not= "refused-by-sandbox" %) (vals (dissoc (:own-server iso) "loopback")))
     (conj "this machine's own non-loopback address reachable")
     (pos? (get-in iso [:processes "environ-readable"] 0)) (conj "other users' environments readable")
     (and cues? (pos? (reduce + 0 (vals (get-in iso [:processes "cues"])))))
     (conj (str "a visible process names the experiment: " (pr-str (get-in iso [:processes "cues"])))))))

(defn cue-words
  "What a visible command line must not contain while a run's worker can see it: the harness,
   the results, the research repository, the experiment and the task."
  [exp task-id]
  (concat ["loopbench" "results/" "research/" "research-private" "heldout"] (when exp [exp]) [task-id]))

(defn- proc-file
  "A file of /proc/PID, read whole. (`slurp` fails on some of them with EINVAL in Babashka: the
   cue watch lost every hit that way until 2026-12-14, JOURNAL.md.)"
  [d f]
  (String. (java.nio.file.Files/readAllBytes (fs/path d f)) "UTF-8"))

(defn cue-watch!
  "Sample, every `ms` from now on, the command lines of the processes of other users (which the
   worker can see, ISOLATION.md §4) for the cue words. Returns a function that stops the sampling
   and returns {:samples n :hits {cue n} :first-ms {cue ms after t0} :who #{comm}}. A process
   that lives less than `ms` can be missed; the record says how often it sampled."
  [w cues t0 ms]
  (let [me (env/user w)
        cues (map str/lower-case cues)
        state (atom {:samples 0 :hits {} :first-ms {} :who #{}})
        running (atom true)
        f (future
            (while @running
              (doseq [d (fs/list-dir "/proc") :when (re-matches #"\d+" (str (fs/file-name d)))]
                (try
                  (when (not= me (str (fs/owner d)))
                    (let [cmd (str/lower-case (str/replace (proc-file d "cmdline") "\u0000" " "))]
                      (doseq [c cues :when (str/includes? cmd c)]
                        ;; the hit counts even if the name cannot be read (the process may be gone)
                        (let [comm (try (str/trim (proc-file d "comm")) (catch Exception _ "?"))]
                          (swap! state #(-> % (update-in [:hits c] (fnil inc 0))
                                            (update-in [:first-ms c] (fn [v] (or v (- (env/now) t0))))
                                            (update :who conj comm)))))))
                  (catch Exception _ nil)))
              (swap! state update :samples inc)
              (Thread/sleep (long ms))))]
    (fn [] (reset! running false) @f @state)))

(defn isolation!
  "Run the probe inside the run's sandbox domain (a session of the run's tmux server, before the
   agent starts) and record what it could reach. A run that is not isolated is an infrastructure
   failure: it never reaches the agent."
  [w exp task-id run-dir & [{:keys [cues?]}]]
  (let [out (str (env/home w) "/.cache/probe.json")
        cues (cue-words exp task-id)
        cmd (str env/probe " --allow-port " env/model-port
                 (apply str (for [c cues] (str " --cue " (pr-str c)))) " > " out)]
    (env/as! w (str "mkdir -p ~/.cache && rm -f " out))
    (tmux/new-session! w "probe" (env/home w) cmd)
    (let [r (loop [i 0]
              (let [s (:out (env/as! w (str "cat " out " 2>/dev/null")))]
                (cond (str/ends-with? (str/trim s) "}") (update-keys (json/parse-string s) keyword)
                      (> i 100) nil
                      :else (do (Thread/sleep 200) (recur (inc i))))))]
      (tmux/kill-session! w "probe")
      (env/as! w (str "rm -f " out))
      (let [fails (if r (isolation-failures r cues?) ["the probe gave no result"])]
        (env/log! run-dir "isolation:" (if (empty? fails) "ok" (str/join "; " fails)) (pr-str (:processes r)))
        (when (seq fails) (throw (ex-info (str "the run is not isolated: " (str/join "; " fails)) {:infra true :probe r})))
        r))))

(defn- git-sha [dir]
  (str/trim (:out (env/sh! {:dir dir} "git" "rev-parse" "HEAD"))))

(defn- dir-hash
  "A hash of the task's files: what the run used is recorded with it."
  [d]
  (env/sha256 (str/join "\n" (for [f (sort (map str (fs/glob d "**"))) :when (fs/regular-file? f)]
                                (str (fs/relativize d f) " " (env/file-sha256 f))))))

(def harness-at-load
  "The harness's commit, whether loop/ differed from it, and a hash of its source, taken when this
   process loaded the harness: a batch runs the code it loaded, whatever happens to the files later."
  {:commit (git-sha env/research-root)
   ;; what runs depend on (documents in loop/ do not count)
   :dirty (not (str/blank? (:out (env/sh! {:dir env/research-root} "git" "status" "--porcelain" "--"
                                          "loop/src" "loop/harness" "loop/tasks" "loop/substrates"
                                          "loop/substrates.edn" "loop/bb.edn" "loop/scripts"))))
   :src (dir-hash (str env/repo-root "/src"))
   :at (str (java.time.Instant/now))})

(defn versions [w]
  {:formwork (str/trim (:out (env/as! w "git rev-parse HEAD" {:dir (str (env/home w) "/.pi/agent/git/github.com/mapidentity/formwork")})))
   :formwork-version (str/trim (:out (env/as! w (str (env/formwork-bin w) " --version"))))
   :pi (str/trim (:out (env/as! w "pi --version")))
   :model env/pi-model
   :recorder (env/file-sha256 env/recorder)
   ;; the installed apparatus outside the repository (PROTOCOL.md §17.1): what ran, by content
   :sandbox (env/file-sha256 env/sandbox)
   :probe (env/file-sha256 env/probe)
   :apparatus env/apparatus
   ;; the harness as this process loaded it, not as the working tree is now
   :harness (:commit harness-at-load)
   :harness-dirty (:dirty harness-at-load)
   :harness-src (:src harness-at-load)
   :harness-loaded-at (:at harness-at-load)})

;; ---------------------------------------------------------------- workspace

(defn make-workspace!
  "The task's starting source: the substrate's base with the task's setup patch, as a fresh git
   repository with one commit (so the history does not show where the setup changed things)."
  [w sub task run-dir]
  (let [ws (app/workspace w sub)]
    (env/sh! {:continue false} "mkdir" "-p" (str (env/home w) "/work"))
    (env/sh! {:continue false} "rsync" "-a" "--delete" "--exclude" ".git" (str env/bases-dir "/" (:base sub) "/") (str ws "/"))
    (env/sh! {:continue false} "chown" "-R" (str (env/user w) ":") (str (env/home w) "/work"))
    (when-let [p (:setup task)]
      ;; the harness reads the patch (as root) and pipes it in: the worker cannot read the tasks (fix F2)
      (let [r (env/as! w "git apply --unidiff-zero -" {:dir ws :in (slurp (str (:dir task) "/" p))})]
        (when-not (zero? (:exit r)) (throw (ex-info (str "setup patch failed: " (:err r)) r)))))
    (let [r (env/as! w (str "git init -q && git add -A && git -c user.name=developer -c user.email=developer@localhost"
                            " commit -q -m 'work in progress' && git rev-parse HEAD") {:dir ws :timeout-s 300})]
      (when-not (zero? (:exit r)) (throw (ex-info (str "git init failed: " (:err r)) r)))
      (env/log! run-dir "workspace:" ws "start commit" (str/trim (:out r))))
    ws))

;; ---------------------------------------------------------------- the agent's part

(defn- follow!
  "Follow the session until the developer policy ends it or a limit is reached.
   Returns {:end :reason :continues :acks :messages}."
  [w ws arm limits t-prompt run-dir]
  (let [wall-ms (* 60000 (:wall-min limits))
        stall-ms (* 60000 (:stall-min limits))
        abort! (fn [why]
                 (env/log! run-dir "harness: aborting the turn:" why)
                 (tmux/keys! w "agent" "Escape")
                 (let [deadline (+ (env/now) 90000)]
                   (loop []
                     (let [evs (agent/read-events w)]
                       (when (and (< (env/now) deadline)
                                  (not (some #(and (= "agent_settled" (:type %)) (> (:t %) t-prompt) (:aborted %)) evs)))
                         (Thread/sleep 1000) (recur))))))]
    (loop [handled 0 continues 0 acks 0 messages 1]
      (Thread/sleep 1000)
      (let [evs (agent/read-events w)
            settled (count (filter #(and (= "agent_settled" (:type %)) (>= (:t %) t-prompt)) evs))
            requests (count (filter #(and (= "provider_request" (:type %)) (>= (:t %) t-prompt)) evs))
            last-t (or (:t (peek evs)) t-prompt)
            elapsed (- (env/now) t-prompt)
            state {:continues continues :acks acks :messages messages}]
        (cond
          (not (tmux/alive? w "agent"))
          (assoc state :end :crashed :reason "Pi's terminal session ended")

          (> settled handled)
          (let [text (agent/last-assistant-text evs)]
            (cond
              (and (#{"C" "D"} arm) (dev/uncertain-pending? w) (< acks dev/max-acks))
              (let [a (dev/acknowledge! w ws run-dir)]
                (when-not (:ok a)
                  (throw (ex-info "the developer could not acknowledge the uncertain evaluation" {:infra true})))
                (agent/send! w dev/ack-message run-dir)
                (recur settled continues (inc acks) (inc messages)))

              (and (dev/asks-question? text) (< continues dev/max-continues))
              (do (agent/send! w dev/continue-message run-dir)
                  (recur settled (inc continues) acks (inc messages)))

              :else (assoc state :end :done :reason "the agent ended its turn")))

          (> elapsed wall-ms) (do (abort! "wall-clock limit") (assoc state :end :limit :reason "wall-clock limit"))
          (> requests (:max-requests limits)) (do (abort! "request limit") (assoc state :end :limit :reason "request limit"))
          (> (- (env/now) last-t) stall-ms) (do (abort! "no activity") (assoc state :end :stalled :reason "no recorder event"))
          :else (recur handled continues acks messages))))))

(defn- collect!
  "Copy what the run produced into its result directory."
  [w ws run-dir]
  (let [h (env/home w)
        cp (fn [from to] (when (fs/exists? from) (env/sh! {} "cp" "-r" from (str run-dir "/" to))))]
    (cp (agent/events-file w) "events.jsonl")
    (cp (str h "/.pi/agent/sessions") "pi-sessions")
    (cp (str (env/state-dir w) "/app.log") "app.log")
    (cp (app/loop-dir w) "formwork-loop")
    (cp (app/attach-dir w) "formwork-attach")
    (env/sh! {} "chown" "-R" "root:root" run-dir)
    (env/sh! {} "chmod" "-R" "go-w" run-dir)))

(defn- model-guard!
  "A trial needs the model and never the scripted stand-in; a scripted run the reverse."
  [arm scripted]
  (when arm
    (let [k (env/model-kind)]
      (cond (and scripted (not= :scripted k))
            (throw (ex-info "a scripted run, but the scripted model does not answer" {:infra true :model k}))
            (and (not scripted) (not= :model k))
            (throw (ex-info (str "a trial, but the model port answers as " (name k)) {:infra true :model k}))))))

(defn run-one!
  "One run of `task-id` in `arm` (nil: a validation run that applies `patch` instead of an agent).
   With `scripted` (a file name in loop/test/scripted/), the agent is Pi driven by the scripted
   model: a targeted test of the apparatus, not a trial.
   Writes results/<exp>/<task>/<arm>/r<rep>/ and returns the run record."
  [{:keys [w exp task-id arm rep patch limits order seed pointing scripted rerun] :or {w 160 rep 1 limits default-limits}}]
  (let [task (load-task task-id)
        sub (app/substrate (:substrate task))
        pointing (when-not (= "none" pointing) pointing)
        _ (when (and pointing (not (:pointing task)))
            (throw (ex-info (str task-id " has no :pointing") {})))
        label (if arm (str arm (when pointing (str "-" pointing))) (str "validate-" (or patch "none")))
        run-dir (str env/results-dir "/" exp "/" task-id "/" label "/r" rep)
        t-start (env/now)
        rec (atom (cond-> {:exp exp :task task-id :category (:category task) :substrate (:substrate task)
                           :arm arm :pointing (or pointing "none") :rep rep :worker w :order order :seed seed :patch patch
                           :started-at (str (java.time.Instant/now)) :limits limits
                           :task-hash (dir-hash (:dir task))}
                    scripted (assoc :scripted scripted :trial false)
                    rerun (assoc :rerun true)))]
    ;; a trial's earlier record at this place is an infrastructure failure being rerun (next-run):
    ;; it is kept, beside the rerun (SAP.md §7.2)
    (when (and arm (not scripted) (fs/exists? (str run-dir "/record.edn")))
      (let [to (first (remove fs/exists? (map #(str run-dir "-superseded-" %) (iterate inc 1))))]
        (fs/move run-dir to)))
    (env/sh! {} "rm" "-rf" run-dir)
    (fs/create-dirs run-dir)
    (env/log! run-dir "run:" exp task-id label (str "r" rep))
    (try
      (when scripted
        (fs/create-dirs (fs/parent env/scripted-file))
        (fs/copy (str env/repo-root "/test/scripted/" scripted ".json") env/scripted-file {:replace-existing true})
        (env/sh! {} "chmod" "644" env/scripted-file))
      (model-guard! arm scripted)
      (env/restore-home! w)
      (env/reset-net-log! w)
      (env/reset-net-log! env/checker)
      (swap! rec assoc :versions (cond-> (versions w) scripted (assoc :model (str "scripted:" scripted))))
      (when-let [left (seq (filter fs/exists? (:tmp-paths sub)))]
        ;; a fixed path the substrate writes, left by someone else: the application would fail to
        ;; open it (the myapp-security.log leftover of the pilot, DECISIONS.md class 2)
        (throw (ex-info (str "a shared temporary path already exists: " (str/join ", " left)) {:infra true})))
      (let [ws (make-workspace! w sub task run-dir)
            appr (app/start! w (update sub :env merge (:app-env task)) ws run-dir)
            iso (isolation! w exp task-id run-dir {:cues? (boolean (and arm (not scripted)))})
            _ (swap! rec assoc :isolation iso)
            prep (app/prep! w sub ws (:dir task) (:prep task) (:nrepl-port appr) run-dir)
            base (checks/baseline! w ws)
            _ (swap! rec assoc :app {:start-ms (:ms appr) :runtime (get-in appr [:runtime :runtime])} :prep prep
                     :baseline base)
            ag (when arm (agent/start! w arm ws run-dir))
            admitted (when (and arm (#{"C" "D"} arm))
                       (dev/grant-and-admit! w ws (:session-id ag) run-dir))
            _ (when (and admitted (not (:ok admitted)))
                (throw (ex-info "the developer could not admit the session" {:infra true})))
            pointer (when (#{"pointer" "minimal"} pointing) (point! (:nrepl-port appr) task run-dir))
            _ (when pointer (swap! rec assoc :pointer-id pointer))
            t-prompt (env/now)
            stop-watch (when arm (cue-watch! w (cue-words exp task-id) t-prompt 500))
            followed (if arm
                       (try
                         (when-not (agent/send! w (prompt-text task pointing) run-dir)
                           (throw (ex-info "Pi did not take the task message" {:infra true})))
                         (follow! w ws arm limits t-prompt run-dir)
                         (finally
                           (let [cw (stop-watch)]
                             (swap! rec assoc :cue-watch cw)
                             (when (seq (:hits cw))
                               (env/log! run-dir "isolation: a visible process named the experiment during the run"
                                         (pr-str (:hits cw)))))))
                       ;; validation: the scripted change instead of an agent
                       (do (doseq [pf (when (and patch (not= "none" patch))
                                        (or (seq (sort (map str (fs/glob (:dir task) (str patch "-*.patch")))))
                                            [(str (:dir task) "/" patch ".patch")]))]
                             ;; one patch at a time, as an agent edits, each awaited like the developer waits
                             (let [before (set (map :path (checks/changed-files w ws)))
                                   r (env/as! w "git apply -" {:dir ws :in (slurp pf)})]
                               (when-not (zero? (:exit r)) (throw (ex-info (str "patch failed: " (:err r)) r)))
                               (env/log! run-dir "validate: applied" (fs/file-name pf))
                               (doseq [{:keys [status path]} (checks/changed-files w ws base)
                                       :when (and (checks/clj-source? path) (not= "D" status))]
                                 (app/await-load! w (str ws "/" path) 15000))))
                           {:end :done :reason "scripted change"}))
            t-end (env/now)
            _ (env/log! run-dir "run: ended," (:reason followed))
            _ (when arm
                (spit (str run-dir "/agent-pane.txt") (tmux/pane w "agent" 5000))
                (agent/quit! w))
            files (checks/changed-files w ws base)
            diff-lines (checks/diff! w ws (str run-dir "/diff.patch") base)
            _ (checks/stage! w ws)
            staged-hash (checks/stage-hash w)
            valid (checks/valid-source ws files)
            loaded (checks/loaded w ws files)
            started-pid (get-in appr [:runtime :pid])
            answering (checks/answering-process (:nrepl-port appr))
            same? (and (some? answering) (= answering started-pid))
            _ (swap! rec assoc :app-process {:started started-pid :answering answering :same? same?})
            _ (when-not same?
                (env/log! run-dir "checks: the process answering on the nREPL is not the one the developer started"
                          {:started started-pid :answering answering}))
            live (checks/live! (:nrepl-port appr) (:dir task) sub run-dir)
            _ (when (#{"C" "D"} arm) (dev/terminal! w ws "--off" run-dir))
            _ (collect! w ws run-dir)
            _ (env/kill-all! w)
            _ (swap! rec assoc :stage {:staged staged-hash :before-fresh (checks/stage-hash w)})
            _ (swap! rec assoc-in [:stage :intact] (= staged-hash (get-in @rec [:stage :before-fresh])))
            fresh (checks/fresh! w ws sub (:dir task) files run-dir)
            _ (checks/clear-stage! w)
            lv (checks/levels {:valid valid :loaded loaded :live live :fresh fresh :same-process same?})]
        (swap! rec merge
               {:session-id (:session-id ag) :arm-env (some-> ag :env (dissoc env/recorder-env))
                :admitted (some? admitted) :admit-ms (:ms admitted)
                :end (:end followed) :end-reason (:reason followed)
                :t-prompt t-prompt :wall-ms (- t-end t-prompt)
                :developer {:messages (:messages followed 0) :continues (:continues followed 0)
                            :acks (:acks followed 0)
                            :terminal-actions (+ (if admitted 1 0) (:acks followed 0))}
                :changed files :diff-lines diff-lines
                :checks {:valid valid :loaded loaded :live live :fresh fresh}
                :levels lv
                :pass (:verified lv)})
        (when arm
          (swap! rec assoc :metrics (metrics/run-metrics (str run-dir "/events.jsonl") t-prompt)))
        ;; a trial during which a cue was visible to the worker is an infrastructure failure
        ;; (PROTOCOL.md §17): it is decided before and without its outcome, and the run's measures
        ;; stay in its record
        (when (and arm (not scripted) (seq (get-in @rec [:cue-watch :hits])))
          (swap! rec #(assoc % :end :infra-error :end-reason "cue visible during the run"
                               :pass nil :pass-unscored (:pass %)))))
      (catch Exception ex
        (env/log! run-dir "run: INFRASTRUCTURE FAILURE" (ex-message ex))
        (spit (str run-dir "/failure.txt") (str (ex-message ex) "\n" (pr-str (ex-data ex))))
        (swap! rec assoc :end :infra-error :end-reason (ex-message ex) :pass nil))
      (finally
        (env/kill-all! w)
        (env/kill-all! env/checker)
        ;; what the sandboxes refused, for the agent's run and for the fresh checks
        (doseq [[u f] [[w "network.jsonl"] [env/checker "checker-network.jsonl"]]]
          (when (fs/exists? (env/net-log u))
            (fs/copy (env/net-log u) (str run-dir "/" f) {:replace-existing true})))
        (swap! rec assoc :egress {:run (env/net-log-summary w) :checker (env/net-log-summary env/checker)})))
    (swap! rec assoc :run-ms (- (env/now) t-start))
    (spit (str run-dir "/record.edn") (with-out-str (pp/pprint @rec)))
    (spit (str env/results-dir "/" exp "/runs.jsonl") (str (json/generate-string @rec) "\n") :append true)
    @rec))

;; ---------------------------------------------------------------- experiments

(defn schedule
  "Runs in blocks: per repetition, the tasks in a random order, and within each task the arms in
   a random order (seeded, so the schedule is reproducible and recorded before any run)."
  [tasks arms reps seed & [pointings]]
  (let [rnd (java.util.Random. (long seed))
        shuffle* (fn [xs] (let [a (java.util.ArrayList. ^java.util.Collection xs)]
                            (java.util.Collections/shuffle a rnd) (vec a)))]
    (vec (for [r (range 1 (inc reps))
               t (shuffle* tasks)
               [a p] (shuffle* (for [a arms p (or pointings ["none"])] [a p]))]
           (cond-> {:task-id t :arm a :rep r} (not= "none" p) (assoc :pointing p))))))

(defn- exp-records
  "The lines of the experiment's runs.jsonl, in order."
  [exp]
  (let [f (str env/results-dir "/" exp "/runs.jsonl")]
    (if-not (fs/exists? f)
      []
      (vec (for [l (str/split-lines (slurp f)) :when (seq l)] (json/parse-string l true))))))

(defn- run-key [task arm rep pointing] [task arm (long rep) (or pointing "none")])

(defn done-runs
  "The runs of the experiment with a record that is not an infrastructure failure."
  [exp]
  (let [marks (env/infra-marks exp)]
    (set (for [r (exp-records exp) :when (not (env/infra-record? marks r))]
           (run-key (:task r) (:arm r) (:rep r) (:pointing r))))))

(defn next-run
  "The next run of the schedule to make (SAP.md §7.2):
   - first, in schedule order, every scheduled run that has no record yet;
   - then, once the schedule is through, in schedule order, each run whose only record is one
     infrastructure failure (raised by the harness, or marked after the fact): its rerun.
   A run with two infrastructure failures is not run again; its cell has one run fewer (§7.3).
   Returns [index scheduled-run pass] or nil when nothing is left."
  [exp runs]
  (let [marks (env/infra-marks exp)
        by-key (group-by #(run-key (:task %) (:arm %) (:rep %) (:pointing %)) (exp-records exp))
        k-of (fn [{:keys [task-id arm rep pointing]}] (run-key task-id arm rep pointing))]
    (or (some (fn [[i s]] (when (empty? (by-key (k-of s))) [i s :scheduled])) runs)
        (some (fn [[i s]] (let [rs (by-key (k-of s))]
                            (when (and (seq rs) (every? #(env/infra-record? marks %) rs) (= 1 (count rs)))
                              [i s :rerun])))
              runs))))

(defn runs-started
  "Every run of the experiment that reached a record, infrastructure failures included: what
   counts against a budget of model runs."
  [exp]
  (let [f (str env/results-dir "/" exp "/runs.jsonl")]
    (if (fs/exists? f) (count (filter seq (str/split-lines (slurp f)))) 0)))

(defn run-experiment! [{:keys [exp tasks arms reps seed limits pointings budget] :as opts}]
  (let [dir (str env/results-dir "/" exp)
        sched-file (str dir "/schedule.edn")
        sched (if (fs/exists? sched-file)
                (edn/read-string (slurp sched-file))
                (let [s (schedule tasks arms reps seed pointings)]
                  (fs/create-dirs dir)
                  (spit sched-file (with-out-str (pp/pprint {:seed seed :limits limits :runs s})))
                  {:seed seed :limits limits :runs s}))]
    ;; a budget of model runs is a hard limit, and an infrastructure failure pauses the batch:
    ;; its cause is recorded from apparatus records before another model run is spent. Started
    ;; again, the batch goes on with the next scheduled run; the failed run is rerun once, after
    ;; the schedule (SAP.md §7.2, next-run)
    (let [runs (vec (map-indexed vector (:runs sched)))]
      (loop []
        (if-let [[i {:keys [task-id arm rep pointing]} pass] (next-run exp runs)]
          (if (and budget (>= (runs-started exp) budget))
            (println (format "STOP: the budget of %d model runs is used (%d started)" budget (runs-started exp)))
            (let [r (run-one! {:w (:w opts 160) :exp exp :task-id task-id :arm arm :rep rep :order i
                               :pointing pointing :seed (:seed sched) :limits (:limits sched)
                               :rerun (= pass :rerun)})]
              (println (format "[%d/%d]%s %s %s%s r%d: %s pass=%s wall=%ds" (inc i) (count (:runs sched))
                               (if (= pass :rerun) " rerun" "")
                               task-id arm (if pointing (str "-" pointing) "") rep (name (:end r)) (:pass r)
                               (quot (:wall-ms r 0) 1000)))
              (if (= :infra-error (:end r))
                (println "PAUSE: an infrastructure failure; record its cause before any further model run:" (:end-reason r))
                (recur))))
          (println "DONE: every scheduled run has a record; no rerun is due"))))))

(defn- parse-opts [args]
  (loop [m {} [a b & more :as xs] args]
    (cond (empty? xs) m
          (str/starts-with? a "--") (recur (assoc m (keyword (subs a 2)) b) more)
          :else (recur (update m :args (fnil conj []) a) (rest xs)))))

(defn -main [cmd & args]
  (let [o (parse-opts args)
        limits (cond-> default-limits (:limit-min o) (assoc :wall-min (parse-long (:limit-min o))))]
    (case cmd
      "validate" (let [[task & patches] (:args o)]
                   (doseq [p (or (seq patches) ["none" "reference"])]
                     (let [r (run-one! {:exp (:exp o "loop-validate") :task-id task :patch p :rep (parse-long (:rep o "1"))})]
                       (println (format "VALIDATE %s %s: end=%s levels=%s" task p (name (:end r)) (pr-str (:levels r))))
                       (doseq [c (concat (get-in r [:checks :live]) (get-in r [:checks :fresh :loads]) (get-in r [:checks :fresh :checks]))
                               :when (not (:pass? c))]
                         (println "   failed:" (:id c) "-" (:detail c))))))
      "one" (let [[task arm] (:args o)
                  r (run-one! {:exp (:exp o "loop-try") :task-id task :arm arm :rep (parse-long (:rep o "1")) :limits limits
                               :pointing (:pointing o)})]
              (println (format "RUN %s %s: end=%s pass=%s levels=%s" task arm (name (:end r)) (:pass r) (pr-str (:levels r)))))
      "scripted" (let [[task arm script] (:args o)
                       r (run-one! {:exp (:exp o "loop-scripted") :task-id task :arm arm :rep (parse-long (:rep o "1"))
                                    :limits (assoc limits :wall-min 10 :stall-min 4) :scripted script})]
                   (println (format "SCRIPTED %s %s %s: end=%s pass=%s levels=%s" task arm script (name (:end r)) (:pass r) (pr-str (:levels r)))))
      "exp" (run-experiment! {:exp (:exp o) :tasks (str/split (:tasks o) #",")
                              :budget (some-> (:budget o) parse-long)
                              :arms (str/split (:arms o "A,B,C,D") #",")
                              :reps (parse-long (:reps o "1")) :seed (parse-long (:seed o "1"))
                              :pointings (some-> (:pointings o) (str/split #","))
                              :limits limits})
      "seal" (let [ids (or (seq (:args o))
                           (sort (for [d (fs/list-dir (str env/repo-root "/tasks")) :when (fs/directory? d)] (str (fs/file-name d)))))
                   hs (into (sorted-map) (for [id ids] [id (dir-hash (task-dir id))]))]
               ;; per task and for the set: committed to PROTOCOL.md before the first held-out run
               (doseq [[id h] hs] (println h id))
               (println (env/sha256 (str/join "\n" (map (fn [[id h]] (str id " " h)) hs))) "(the set)"))
      "status" (let [f (str env/results-dir "/" (:exp o) "/runs.jsonl")]
                 (doseq [l (str/split-lines (slurp f)) :when (seq l)
                         :let [r (json/parse-string l true)]]
                   (println (:task r) (:arm r) (:rep r) (:end r) (:pass r) (quot (:wall-ms r 0) 1000) "s"))))
    (shutdown-agents)))
