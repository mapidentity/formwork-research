(ns loopbench.checks
  "Hidden checks and evidence levels. The agent never sees them; they run after its session.

   Evidence levels, recorded separately (docs: loop/PROTOCOL.md §6):
   1 valid source      every changed .clj file reads as Clojure
   2 loaded            the application loaded the final text of every changed source file
   3 observed live     the task's live checks pass in the developer's running process
   4 fresh-process     every changed namespace loads in a fresh JVM
   5 verified          all hidden checks pass: live and fresh"
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [edamame.core :as e]
            [loopbench.app :as app]
            [loopbench.env :as env]
            [loopbench.nrepl :as nrepl]))

(def support-file (str env/repo-root "/tasks/check_support.clj"))

(defn baseline!
  "A commit object of the workspace as the agent found it (the task's start plus the developer's
   edits before the task), without changing the working tree, the index or any branch. The
   agent's changes are measured against it."
  [w ws]
  (let [r (env/as! w "git stash create 2>/dev/null" {:dir ws})
        sha (str/trim (:out r))]
    (if (seq sha) sha (str/trim (:out (env/as! w "git rev-parse HEAD" {:dir ws}))))))

(defn parse-name-status
  "The lines of `git diff --name-status` as {:status :path}. A rename or copy (three fields,
   `R095<TAB>old<TAB>new`) becomes the old path deleted (a rename only) and the new path added,
   so that the later levels read files that exist. Before loop-harness-5 a rename kept the tab
   and both names in :path (reported by a held-out author, 2026-12-15)."
  [out]
  (vec (mapcat (fn [l]
                 (let [[st a b] (str/split l #"\t")]
                   (cond (nil? b) [{:status st :path a}]
                         (str/starts-with? st "R") [{:status "D" :path a} {:status "A" :path b}]
                         :else [{:status "A" :path b}])))
               (remove str/blank? (str/split-lines out)))))

(defn changed-files
  "Files the run changed, added or deleted in the workspace, against `base` (a commit).
   Renames are not detected: a moved file is its old path deleted and its new path added."
  [w ws & [base]]
  (let [r (env/as! w (str "git add -A -N . >/dev/null 2>&1; git diff --no-renames --name-status " (or base "HEAD")) {:dir ws})]
    (parse-name-status (:out r))))

(defn diff! [w ws out-file & [base]]
  (let [r (env/as! w (str "git add -A -N . >/dev/null 2>&1; git diff " (or base "HEAD")) {:dir ws})]
    (spit out-file (:out r))
    (count (str/split-lines (:out r)))))

(defn clj-source? [path] (and (str/ends-with? path ".clj") (str/starts-with? path "src/")))

(defn path->ns [path]
  (-> path (str/replace #"^src/" "") (str/replace #"\.clj$" "") (str/replace "/" ".") (str/replace "_" "-") symbol))

(defn valid-source
  "Level 1: every changed .clj file (not deleted) reads as Clojure."
  [ws files]
  (vec (for [{:keys [status path]} files
             :when (and (str/ends-with? path ".clj") (not= "D" status))
             :let [text (slurp (str ws "/" path))
                   err (try (e/parse-string-all text {:all true :auto-resolve (fn [_] 'x) :readers (fn [_] identity)
                                                      :features #{:clj} :read-cond :allow})
                            nil
                            (catch Exception ex (ex-message ex)))]]
         {:path path :valid? (nil? err) :error err})))

(defn loaded
  "Level 2: for every changed source file, whether the application's last report of it loaded
   exactly its final text."
  [w ws files]
  (let [events (app/load-events w)]
    (vec (for [{:keys [status path]} files
               :when (and (clj-source? path) (not= "D" status))
               :let [abs (str ws "/" path)
                     h (str "sha256:" (env/file-sha256 abs))
                     last-e (->> events (filter #(= abs (:file %))) (filter #(= :load/finished (:type %))) last)]]
           {:path path
            :final-loaded? (boolean (and last-e (= h (:hash last-e)) (= :loaded (:status last-e))))
            :last-status (:status last-e) :last-hash-matches? (= h (:hash last-e))}))))

(defn- result-line [s]
  (some->> (str/split-lines (str s)) (filter #(str/starts-with? % "LOOPBENCH-RESULT ")) last
           (#(subs % (count "LOOPBENCH-RESULT ")))
           edn/read-string))

(defn live!
  "Level 3: the task's live checks, evaluated in the developer's running process over nREPL
   (the experimenter's own client, not formwork)."
  [port task-dir sub run-dir]
  (let [code (str "(do (load-string " (pr-str (slurp support-file)) ")"
                  " (load-string " (pr-str (slurp (str task-dir "/check.clj"))) ")"
                  " (println (str \"LOOPBENCH-RESULT \" (pr-str (vec ((resolve 'loopbench.check/live) " (pr-str {:http (:http sub)}) "))))))")
        r (try (nrepl/eval! port code {:timeout-ms 180000})
               (catch Exception ex {:ex (ex-message ex)}))
        checks (result-line (:out r))]
    (spit (str run-dir "/live-check.txt") (str (:out r) "\n" (:err r) "\n" (:ex r)))
    (or checks [{:id :live-checks :pass? false :detail (str "no result: " (:ex r) " " (str/trim (str (:err r))))}])))

(defn answering-process
  "Which process answers on the application's nREPL port now: its pid, or nil when nothing
   answers. The live checks count only if it is the process the developer started (PILOT.md S1,
   fix F1): an agent can kill the application and start its own on the same port."
  [port]
  (try (some-> (nrepl/eval! port "(.pid (java.lang.ProcessHandle/current))" {:timeout-ms 20000})
               :values last str/trim parse-long)
       (catch Exception _ nil)))

(defn stage-dir [w] (str env/opt "/stage/" (env/user w)))

(defn stage!
  "Freeze the final source for the fresh checks before the live checks run (a live check may
   change files of the running application, as the developer would)."
  [w ws]
  (env/sh! {:continue false} "mkdir" "-p" (stage-dir w))
  ;; owned by root (fix F3): a process the agent left behind cannot change the frozen source
  (env/sh! {:continue false} "rsync" "-a" "--no-owner" "--no-group" "--chmod=Du=rwx,Dgo=rx,Fu=rw,Fgo=r"
           "--delete" "--exclude" ".cpcache" "--exclude" ".nrepl-port"
           (str ws "/") (str (stage-dir w) "/"))
  ;; rsync leaves the owner of unchanged files as it was: make all of it root's
  (env/sh! {:continue false} "chown" "-R" "root:root" (stage-dir w))
  ;; and nobody else's to read: it holds this run's final source, which the next run (often the
  ;; same task in another arm) must not see
  (env/sh! {:continue false} "chmod" "700" (stage-dir w)))

(defn stage-hash
  "A hash of the frozen source: taken when it is staged and again before the fresh checks copy
   it, so a change in between (fix F3) would show."
  [w]
  (let [d (stage-dir w)]
    (env/sha256 (str/join "\n" (for [f (sort (map str (fs/glob d "**" {:hidden true}))) :when (fs/regular-file? f)]
                                 (str (fs/relativize d f) " " (env/file-sha256 f)))))))

(defn clear-stage!
  "After the fresh checks: no copy of this run's source or of the hidden checks is left."
  [w]
  (env/sh! {} "rm" "-rf" (stage-dir w))
  (env/sh! {} "rm" "-rf" (str (env/home env/checker) "/check")))

(defn fresh!
  "Levels 4 and 5 (fresh part): a copy of the final workspace (frozen by stage!), as the checker
   user with a home restored from its template, in a new JVM."
  [w ws sub task-dir files run-dir]
  (let [c env/checker
        cws (str (env/home c) "/check/" (:dir sub))
        nss (vec (for [{:keys [status path]} files :when (and (clj-source? path) (not= "D" status))] (path->ns path)))]
    (env/restore-home! c)
    (env/sh! {:continue false} "mkdir" "-p" (str (env/home c) "/check"))
    (env/sh! {:continue false} "rsync" "-a" (str (stage-dir w) "/") (str cws "/"))
    (env/sh! {:continue false} "mkdir" "-p" (str cws "/loopbench_hidden/loopbench"))
    (fs/copy support-file (str cws "/loopbench_hidden/loopbench/check_support.clj") {:replace-existing true})
    (fs/copy (str task-dir "/check.clj") (str cws "/loopbench_hidden/loopbench/check.clj") {:replace-existing true})
    (env/sh! {:continue false} "chown" "-R" (str (env/user c) ":") (str (env/home c) "/check"))
    (let [cmd (str "clojure -M" (:fresh-aliases sub ":dev")
                   " -e '(load-file \"loopbench_hidden/loopbench/check_support.clj\")'"
                   " -e '(load-file \"loopbench_hidden/loopbench/check.clj\")'"
                   " -e '(loopbench.check-support/fresh-main (quote " (pr-str nss) ") loopbench.check/fresh)'")
          ;; the agent's final source runs here: in a sandbox like the run's own
          r (env/as! c (env/sandboxed c cmd) {:dir cws :timeout-s 600})
          res (result-line (:out r))]
      (spit (str run-dir "/fresh-check.txt") (str "$ " cmd "\n" (:out r) "\n" (:err r)))
      (env/kill-all! c)
      (or res {:loads [] :checks [{:id :fresh-checks :pass? false
                                   :detail (str "no result (exit " (:exit r) "): "
                                                (subs (str (:err r)) 0 (min 400 (count (str (:err r))))))}]}))))

(defn levels
  "The five evidence levels from what the checks found. Observed live requires that the live
   checks ran in the process the developer started (`same-process`, false when another process
   answered; nil in records from before fix F1)."
  [{:keys [valid loaded live fresh same-process]}]
  (let [all? (fn [xs k] (every? k xs))
        live-pass (and (all? live :pass?) (not (false? same-process)))
        fresh-loads (all? (:loads fresh) :pass?)
        fresh-pass (all? (:checks fresh) :pass?)]
    {:valid-source (all? valid :valid?)
     :loaded (all? loaded :final-loaded?)
     :observed-live live-pass
     :fresh-process fresh-loads
     :verified (and live-pass fresh-loads fresh-pass)
     :fresh-checks fresh-pass
     :same-process same-process}))
