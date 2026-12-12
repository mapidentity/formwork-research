(ns bench.run
  "Experiment runner: tasks × configurations × repetitions, on a pool of sandboxed workers.

   Usage:
     bb -m bench.run run      --exp NAME --configs conv[,..] [--tasks GLOB,..] [--tier T] [--split S] [--reps N] [--workers N]
     bb -m bench.run validate [--tasks GLOB,..] [--tier T]
     bb -m bench.run list

   Results: results/<exp>/<config>/<task>/r<rep>/{trace.jsonl,messages.json,metrics.edn,diff.patch,eval.txt}
            results/<exp>/runs.jsonl   (one line of metrics per finished run)"
  (:require [babashka.fs :as fs]
            [babashka.process]
            [bench.agent :as agent]
            [bench.configs :as configs]
            [bench.paths :as paths]
            [bench.sandbox :as sb]
            [bench.task :as task]
            [cheshire.core :as json]
            [clojure.pprint :as pp]
            [clojure.string :as str]))

(def results-root (or (System/getenv "BENCH_RESULTS") (paths/path "results")))

(def code-version
  "Identity of the code this process runs, taken once at start-up: a hash over the harness
   and formwork sources (their paths below the repository root and their contents), plus the
   git commit. Recorded with every run, because a long experiment must not silently mix code
   versions with one started a few minutes later."
  (delay
    (let [files (->> ["bench/src" "formwork/src" "formwork/resources"]
                     (mapcat #(fs/glob (paths/path %) "**.{clj,edn}"))
                     (map #(str (fs/relativize paths/root %)))
                     sort)
          md (java.security.MessageDigest/getInstance "SHA-256")
          _ (doseq [f files]
              (.update md (.getBytes ^String f "UTF-8"))
              (.update md ^bytes (fs/read-all-bytes (paths/path f))))
          git (fn [& args]
                (try (str/trim (:out (apply babashka.process/shell {:out :string :err :string :dir paths/root :continue true} "git" args)))
                     (catch Exception _ nil)))]
      {:src-hash (subs (apply str (map #(format "%02x" %) (.digest md))) 0 16)
       :git (git "rev-parse" "--short" "HEAD")
       :dirty? (boolean (seq (git "status" "--porcelain" "--" "bench/src" "formwork/src" "formwork/resources")))
       :started (str (java.time.Instant/now))})))

(defn parse-cli [args]
  (loop [m {} [a & more] args]
    (cond
      (nil? a) m
      (str/starts-with? a "--") (recur (assoc m (keyword (subs a 2)) (first more)) (rest more))
      :else (recur (update m :_ (fnil conj []) a) more))))

(defn seed-for [task-id rep]
  (mod (Math/abs (long (hash [task-id rep]))) 2147483647))

(defn run-one!
  "Run one (config, task, rep) job on a worker. Returns the metrics record."
  [{:keys [exp config task rep worker max-turns]}]
  (let [out-dir (str (fs/path results-root exp (:id config) (:id task) (str "r" rep)))
        _ (fs/create-dirs out-dir)
        _ (sb/kill-all! worker)
        _ (sb/clean-home! worker)                    ; nothing of earlier runs is visible to this one
        ws (task/materialize! task worker)
        _ (sb/user-deps! worker nil)                 ; every run starts from the plain user config
        lint-before (task/lint ws ["src"])
        tools (:tools config)
        ctx (merge {:ws ws :worker worker :task task :state (atom {})} (:ctx config))
        ctx (if-let [init (:init config)] (init ctx) ctx)
        system ((:system config) {:ws ws :tools tools :task task})
        ;; what the model is offered, next to what it did with it (needed to replay or train)
        _ (spit (str out-dir "/tools.json") (json/generate-string (agent/tool-schemas tools) {:pretty true}))
        seed (seed-for (:id task) rep)
        t0 (System/nanoTime)
        trace-file (str out-dir "/trace.jsonl")
        _ (spit trace-file "")
        result (try
                 (agent/run {:system system
                             :user (:prompt task)
                             :tools tools
                             :ctx ctx
                             :params (cond->> (:params config)
                                       ;; NB: on this server a `seed` disables the prompt cache (see journal E00b),
                                       ;; so seeds are only sent when a config explicitly asks for them.
                                       (:seed? config) (merge {:seed seed}))
                             :max-turns (or max-turns (:max-turns config) (:max-turns task) 40)
                             :max-compute-ms (or (:max-compute-ms config) 900000)
                             :on-event (fn [e] (spit trace-file (str (json/generate-string e) "\n") :append true))})
                 (catch Exception e
                   {:outcome :harness-error :error {:message (str (class e) ": " (ex-message e))} :events [] :messages []}))
        agent-ms (/ (- (System/nanoTime) t0) 1e6)
        _ (when-let [done (:done config)] (try (done ctx) (catch Exception _ nil)))
        patch (task/diff worker ws)
        lint-after (task/lint ws ["src"])
        ev (try (task/evaluate! task worker ws)
                (catch Exception e {:pass false :error (ex-message e)}))
        totals (agent/totals (:events result))
        record {:exp exp :config (:id config) :task (:id task) :tier (:tier task) :category (:category task)
                :split (:split task) :rep rep :seed seed :worker worker
                :outcome (:outcome result) :error (:error result)
                :pass (:pass ev) :eval (dissoc ev :output-tail)
                :totals totals
                :diff (task/diff-stats patch)
                :lint {:before (select-keys lint-before [:error :warning])
                       :after (select-keys lint-after [:error :warning])
                       :findings (:findings lint-after)}
                :agent-ms (Math/round (double agent-ms))
                :code @code-version
                :ts (str (java.time.Instant/now))}]
    (spit (str out-dir "/messages.json") (json/generate-string {:system system :messages (:messages result)} {:pretty true}))
    (spit (str out-dir "/metrics.edn") (with-out-str (pp/pprint record)))
    (spit (str out-dir "/diff.patch") patch)
    (spit (str out-dir "/eval.txt") (str (:output-tail ev)))
    record))

(defn done? [exp config-id task-id rep]
  (fs/exists? (fs/path results-root exp config-id task-id (str "r" rep) "metrics.edn")))

(defn run-experiment! [{:keys [exp configs tasks reps workers max-turns worker-offset] :or {worker-offset 0}}]
  (let [jobs (for [rep (range 1 (inc reps)) t tasks c configs
                   :when (not (done? exp (:id c) (:id t) rep))]
               {:exp exp :config c :task t :rep rep :max-turns max-turns})
        jobs (shuffle jobs)
        queue (java.util.concurrent.LinkedBlockingQueue. ^java.util.Collection (vec jobs))
        runs-file (str (fs/path results-root exp "runs.jsonl"))
        lock (Object.)
        total (count jobs)
        n-done (atom 0)]
    (fs/create-dirs (fs/path results-root exp))
    ;; taken now, not when the first run finishes: sources edited in between are not what this process runs
    (force code-version)
    (println (format "[%s] %d jobs (%d tasks × %d configs × %d reps), %d workers" exp total (count tasks) (count configs) reps workers))
    (doseq [w (range (+ 1 worker-offset) (+ 1 worker-offset workers))] (sb/ensure-user! w))
    (let [futs (doall
                (for [w (range (+ 1 worker-offset) (+ 1 worker-offset workers))]
                  (future
                    (loop []
                      (when-let [job (.poll queue)]
                        (let [rec (try (run-one! (assoc job :worker w))
                                       (catch Throwable e
                                         {:exp exp :config (:id (:config job)) :task (:id (:task job)) :rep (:rep job)
                                          :outcome :harness-error :pass false :error {:message (str e)}}))]
                          (locking lock
                            (spit runs-file (str (json/generate-string rec) "\n") :append true)
                            (println (format "[%d/%d] %-10s %-28s r%d  %-16s pass=%-5s turns=%-3s out=%-6s in=%-7s %.0fs"
                                             (swap! n-done inc) total (:config rec) (:task rec) (:rep rec)
                                             (name (or (:outcome rec) :?)) (:pass rec)
                                             (get-in rec [:totals :turns]) (get-in rec [:totals :completion-tokens])
                                             (get-in rec [:totals :prompt-tokens])
                                             (/ (double (or (:agent-ms rec) 0)) 1000.0)))
                            (flush)))
                        (recur))))))]
      (run! deref futs))
    (println "done:" runs-file)))

(defn -main [& args]
  (let [{:keys [exp configs tasks tier split reps workers max-turns] :as opts} (parse-cli (rest args))
        cmd (first args)
        selected (task/select-tasks {:ids tasks :tier tier :split split})]
    (case cmd
      "list" (doseq [t (task/all-tasks)]
               (println (format "%-34s %-10s %-14s %-6s %s" (:id t) (name (:tier t)) (name (or (:category t) :-)) (name (or (:split t) :-)) (or (:title t) ""))))
      "validate" (let [w (parse-long (or (:worker opts) "1"))]
                     (sb/ensure-user! w)
                     (let [rs (mapv (fn [t]
                                      (let [r (try (task/validate! t w) (catch Exception e {:id (:id t) :ok false :error (ex-message e)}))]
                                        (println (format "%-34s %s  before=%s after=%s %s" (:id r) (if (:ok r) "OK  " "FAIL")
                                                         (pr-str (:summary (:before r))) (pr-str (:summary (:after r)))
                                                         (or (:error r) "")))
                                        (when (and (not (:ok r)) (:after-tail r)) (println (:after-tail r)))
                                        r))
                                    selected)]
                       (println (count (filter :ok rs)) "/" (count rs) "tasks valid")
                       (when-not (every? :ok rs) (System/exit 1))))
      "run" (run-experiment! {:exp (or exp (throw (ex-info "--exp required" {})))
                              :configs (mapv configs/get-config (str/split (or configs "conv") #","))
                              :tasks selected
                              :reps (parse-long (or reps "1"))
                              :workers (parse-long (or workers "1"))
                              ;; lets two experiments run side by side without sharing sandbox users
                              :worker-offset (parse-long (or (:worker-offset opts) "0"))
                              :max-turns (some-> max-turns parse-long)})
      (println "commands: run | validate | list"))
    (shutdown-agents)))
