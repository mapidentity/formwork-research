(ns loopbench.app
  "The developer's running application: started in the developer's terminal (tmux session
   `app`) the way the project documents it, then started from the developer's own nREPL client.
   The application loads its own edits and reports them through formwork-report in every arm."
  (:require [babashka.fs :as fs]
            [babashka.http-client :as http]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [loopbench.env :as env]
            [loopbench.nrepl :as nrepl]
            [loopbench.tmux :as tmux]))

(def substrates
  (delay (edn/read-string (slurp (str env/repo-root "/substrates.edn")))))

(defn substrate [id]
  (or (get @substrates id) (throw (ex-info (str "unknown substrate " id) {}))))

(defn workspace [w sub] (str (env/home w) "/work/" (:dir sub)))

(defn loop-dir [w] (str (env/home w) "/.cache/formwork/loop"))
(defn attach-dir [w] (str (env/home w) "/.cache/formwork/attach"))

(defn http!
  "One request to the application. Returns {:status :body :ms}, or {:error msg}."
  [sub method path & [{:keys [timeout-ms] :or {timeout-ms 30000}}]]
  (let [t0 (env/now)]
    (try
      (let [r (http/request {:method method :uri (str (:http sub) path) :throw false
                             :timeout timeout-ms})]
        {:status (:status r) :body (:body r) :ms (- (env/now) t0)})
      (catch Exception e {:error (or (ex-message e) (str (class e))) :ms (- (env/now) t0)}))))

(defn nrepl-port [w sub]
  (or (:nrepl-port sub)
      (some-> (str (workspace w sub) "/.nrepl-port") (#(when (fs/exists? %) %)) slurp str/trim parse-long)))

;; ---------------------------------------------------------------- loader reports

(defn load-events
  "Every event the application's loaders reported (formwork-report), oldest first."
  [w]
  (let [d (loop-dir w)]
    (if-not (fs/exists? d)
      []
      (->> (fs/glob d "*.events")
           (mapcat #(->> (str/split-lines (slurp (str %)))
                         (keep (fn [l] (try (edn/read-string l) (catch Exception _ nil))))))
           (sort-by (juxt :at :seq))
           vec))))

(defn runtimes
  "The application processes that reported (their runtime.edn records)."
  [w]
  (let [d (loop-dir w)]
    (if-not (fs/exists? d)
      []
      (vec (for [f (fs/glob d "*.runtime.edn")]
             (try (edn/read-string (slurp (str f))) (catch Exception _ {:unreadable (str f)})))))))

(defn await-load!
  "Wait until the application reported loading `file` (absolute) with its current content.
   Returns the event, or nil after `timeout-ms`."
  [w file timeout-ms]
  (let [deadline (+ (env/now) timeout-ms)
        h (str "sha256:" (env/file-sha256 file))]
    (loop []
      (let [e (->> (load-events w)
                   (filter #(and (= file (:file %)) (= h (:hash %)) (= :load/finished (:type %))))
                   last)]
        (cond e e
              (> (env/now) deadline) nil
              :else (do (Thread/sleep 250) (recur)))))))

;; ---------------------------------------------------------------- start and stop

(defn start!
  "Start the application of substrate `sub` in workspace `ws` as worker `w`. Returns
   {:nrepl-port :ms :runtime} or throws (an infrastructure failure)."
  [w sub ws run-dir]
  (let [t0 (env/now)
        log (str (env/state-dir w) "/app.log")
        path (str (when-let [pp (:path-prepend sub)] (str pp ":")) (get (env/base-env w) "PATH"))]
    (fs/create-dirs (fs/parent log))
    (env/sh! {} "chown" "-R" (str (env/user w) ":") (str (env/home w) "/.local"))
    (tmux/new-session! w "app" ws (:start sub) (merge {"PATH" path} (:env sub)))
    (env/as! w (str "tmux pipe-pane -o -t app 'cat >> " log "'"))
    (env/log! run-dir "app: started" (:start sub))
    (let [port (loop [i 0]
                 (or (nrepl-port w sub)
                     (when (> i 600) (throw (ex-info "the application's nREPL did not come up" {})))
                     (do (Thread/sleep 300) (recur (inc i)))))]
      ;; the port file can appear before the server accepts
      (loop [i 0]
        (when-not (try (nrepl/eval! port "1" {:timeout-ms 5000}) true (catch Exception _ false))
          (when (> i 300) (throw (ex-info "the application's nREPL does not answer" {})))
          (Thread/sleep 300) (recur (inc i))))
      (let [r (nrepl/eval! port (:init sub) {:timeout-ms 600000})]
        (env/log! run-dir "app: init" (:init sub) "->" (pr-str (:values r)) (str/trim (str (:err r))))
        (when (or (:ex r) (contains? (:status r) "eval-error"))
          (throw (ex-info (str "starting the application failed: " (:err r)) r))))
      (loop [i 0]
        (let [r (http! sub :get (:ready-path sub "/"))]
          (when-not (= 200 (:status r))
            (when (> i 400) (throw (ex-info "the application does not serve its page" r)))
            (Thread/sleep 300) (recur (inc i)))))
      (let [rt (loop [i 0]
                 (or (first (filter #(str/starts-with? (str (:root %)) ws) (runtimes w)))
                     (when (> i 200) (throw (ex-info "the application does not report to formwork" {})))
                     (do (Thread/sleep 300) (recur (inc i)))))]
        (env/log! run-dir "app: ready, runtime" (:runtime rt) "pid" (:pid rt))
        {:nrepl-port port :ms (- (env/now) t0) :runtime rt}))))

;; ---------------------------------------------------------------- the developer's actions before the task

(defn prep!
  "The developer's actions in the running application before they ask the agent (a task's
   :prep): requests, edits (waiting for the application's own load), evaluations in their
   REPL. Returns what each did."
  [w sub ws task-dir prep port run-dir]
  (vec
   (for [{:keys [op] :as step} prep]
     (let [r (case op
               :http (http! sub (:method step :get) (:path step))
               :edit (let [patch (str task-dir "/" (:patch step))
                           r (env/as! w "git apply -" {:dir ws :in (slurp patch)})
                           waited (for [f (:await-load step)]
                                    [f (some? (await-load! w (str ws "/" f) 30000))])]
                       (when-not (zero? (:exit r)) (throw (ex-info (str "prep edit failed: " (:err r)) r)))
                       {:loaded (into {} waited)})
               :eval (select-keys (nrepl/eval! port (or (:code step) (slurp (str task-dir "/" (:file step))))
                                              {:timeout-ms 120000})
                                  [:values :err :ex])
               :sleep (do (Thread/sleep (:ms step)) {}))]
       (env/log! run-dir "prep:" (pr-str (dissoc step :body)) "->" (pr-str (dissoc r :body)))
       (when (and (= :http op) (not (<= 200 (:status r 0) 399)))
         (throw (ex-info (str "prep request failed: " (pr-str step)) r)))
       (when (and (= :eval op) (:ex r))
         (throw (ex-info (str "prep evaluation failed: " (:err r)) r)))
       (when (and (= :edit op) (some false? (vals (:loaded r))))
         (throw (ex-info (str "prep edit did not load: " (pr-str step)) r)))
       (assoc step :result (dissoc r :body))))))
