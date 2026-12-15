(ns loopbench.tmux
  "Terminals of the worker's user: the developer's application, the agent (Pi's interactive
   interface), and the developer's own terminal for `formwork attach`. Driven the way a person
   types into them: pasted text, keys."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [loopbench.env :as env]))

(defn- q [s] (str "'" (str/replace (str s) "'" "'\\''") "'"))

(defn new-session!
  "Start a detached tmux session `name` running `cmd` (a shell command) in `dir`. Variables in
   `env` are set for that command only."
  [w name dir cmd & [env]]
  (let [assigns (str/join " " (for [[k v] env] (str k "=" (q v))))
        full (str "cd " (q dir) " && " (when (seq assigns) (str "env " assigns " ")) cmd)]
    ;; the first session starts the run's tmux server inside the sandbox; every later session
    ;; (the agent, the developer's terminal) is forked by that server and shares its domain
    (env/as! w (str env/sandbox " --allow-port " env/model-port " --log " (env/net-log w)
                    " -- tmux new-session -d -s " name " -x 220 -y 60 " (q full)))))

(defn alive? [w name]
  (zero? (:exit (env/as! w (str "tmux has-session -t " name " 2>/dev/null")))))

(defn pane
  "The visible text of session `name` (with `history` lines of scrollback)."
  [w name & [history]]
  (:out (env/as! w (str "tmux capture-pane -p -J -t " name (when history (str " -S -" history)) " 2>/dev/null"))))

(defn keys! [w name & ks]
  (env/as! w (str "tmux send-keys -t " name " " (str/join " " (map q ks)))))

(defn paste!
  "Paste `text` into session `name` as one bracketed paste (newlines stay in the text)."
  [w name text]
  (let [f (str (env/state-dir w) "/paste.txt")]
    (fs/create-dirs (fs/parent f))
    (spit f text)
    (env/sh! {} "chown" "-R" (str (env/user w) ":") (str (env/home w) "/.local"))
    (env/as! w (str "tmux load-buffer -b lbpaste " (q f) " && tmux paste-buffer -p -d -b lbpaste -t " name))
    (fs/delete-if-exists f)))

(defn wait-for
  "Poll session `name` every 300 ms until (pred pane-text) is truthy or `timeout-ms` passes.
   Returns the pane text that satisfied it, or nil."
  [w name pred timeout-ms]
  (let [deadline (+ (env/now) timeout-ms)]
    (loop []
      (let [t (pane w name)]
        (cond (pred t) t
              (> (env/now) deadline) nil
              :else (do (Thread/sleep 300) (recur)))))))

(defn kill-session! [w name]
  (env/as! w (str "tmux kill-session -t " name " 2>/dev/null")))
