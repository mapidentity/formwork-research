(ns idiom
  "Post-hoc code-shape metrics for finished runs (RESEARCH.md §12): how idiomatic and how large
   is the code an agent left behind, compared with the task's starting point and with its
   reference solution? No model is involved.

     bb scripts/idiom.clj EXP [EXP ...] [--config C,..] [--tasks GLOB] [--worker N]

   For every run the final state of the project is rebuilt (task base + repo + the run's
   diff.patch); the starting point and the reference solution are rebuilt the same way. Then

     splint     style/idiom findings of splint 1.26.0 in src/ (run as the sandbox user), counted
                per rule; `new` = findings the run added, `fixed` = findings it removed
     state      forms that create or mutate state: atom swap! reset! volatile! vswap! vreset! set! aset
     loops      explicit iteration: loop recur dotimes while
     loc        code lines (not blank, not comment-only) in src/; loc.test the same in test/

   and each is reported as the change against the starting point, next to the same change in the
   reference solution. Output: results/<first EXP>/idiom.edn (one map per run) and a table."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [bench.paths :as paths]
            [bench.sandbox :as sb]
            [bench.task :as task]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [edamame.core :as e]))

(def results-root (paths/path "results"))
(def splint-deps "{:deps {io.github.noahtheduke/splint {:mvn/version \"1.26.0\"}}}")

(def ignored-rules
  "splint rules left out of the counts: `lint/prefer-method-values` asks for the Clojure 1.12
   `Class/.method` syntax, which neither the task code nor the reference solutions use."
  #{"lint/prefer-method-values"})

(def state-ops '#{atom swap! reset! volatile! vswap! vreset! set! aset swap-vals! reset-vals! compare-and-set!})
(def loop-ops '#{loop recur dotimes while})

;; ------------------------------------------------------------------ rebuilding states

(defn- copy-tree! [src dst]
  (when (fs/exists? src)
    (fs/create-dirs dst)
    (p/shell {:out :string :err :string} "cp" "-rT" (str src) (str dst))))

(defn- init-state! [task dst]
  (when-let [base (:base task)] (copy-tree! (fs/path task/tasks-root base) dst))
  (copy-tree! (fs/path (:dir task) "repo") dst))

(defn- apply-patch! [dir patch-file]
  (if (or (not (fs/exists? patch-file)) (str/blank? (slurp (str patch-file))))
    :empty
    (let [r (p/shell {:dir (str dir) :out :string :err :string :continue true}
                     "patch" "-p1" "-s" "-f" "--no-backup-if-mismatch" "-i" (str patch-file))]
      (if (zero? (:exit r)) :ok :failed))))

;; ------------------------------------------------------------------ measuring

(defn- clojure-files [dir]
  (->> (fs/glob dir "**.{clj,cljc}")
       (remove #(some #{".clj-kondo" ".cpcache" ".git"} (map str (fs/components (fs/relativize dir %)))))
       (map #(str (fs/relativize dir %)))
       (filter #(re-find #"^(src|test)/" %))
       sort))

(defn- code-lines [text]
  (count (remove #(re-matches #"\s*(;.*)?" %) (str/split-lines text))))

(defn- forms [text]
  (try (e/parse-string-all text {:all true :auto-resolve (fn [x] (if (= :current x) 'user x))
                                 :readers (fn [_] identity) :features #{:clj} :read-cond :allow})
       (catch Exception _ nil)))

(defn- count-ops [form]
  (let [acc (volatile! {:state 0 :loops 0})]
    ((fn walk [x]
       (cond
         (seq? x) (do (when (symbol? (first x))
                        (let [s (symbol (name (first x)))]
                          (cond (state-ops s) (vswap! acc update :state inc)
                                (loop-ops s) (vswap! acc update :loops inc))))
                      (run! walk x))
         (map? x) (run! walk (mapcat identity x))
         (coll? x) (run! walk x)))
     form)
    @acc))

(defn- measure-file [text]
  (let [fs* (forms text)
        ops (reduce (partial merge-with +) {:state 0 :loops 0} (map count-ops fs*))]
    (assoc ops :loc (code-lines text) :unreadable (if (nil? fs*) 1 0))))

(defn- measure-dir [dir]
  (into {} (for [rel (clojure-files dir)]
             [rel (measure-file (slurp (str (fs/path dir rel))))])))

(def ^:private zero {:state 0 :loops 0 :loc 0 :unreadable 0})

(defn- delta
  "Sum over files of (after - before) for the numeric keys; :state and :loops count source
   files only (tests legitimately use atoms and loops), :loc-test is the test code."
  [before after]
  (let [rels (distinct (concat (keys before) (keys after)))
        sum (fn [rels] (reduce (partial merge-with +) zero
                               (for [rel rels]
                                 (merge-with - (merge zero (get after rel)) (merge zero (get before rel))))))
        src (sum (filter #(str/starts-with? % "src/") rels))
        tst (sum (filter #(str/starts-with? % "test/") rels))]
    (assoc src :loc-test (:loc tst) :unreadable (+ (:unreadable src) (:unreadable tst)))))

(defn- splint!
  "Runs splint once over everything below root (as the sandbox user); returns
   {state-dir {rule count}} for state dirs given as paths relative to root."
  [worker root state-dirs]
  (let [r (sb/exec! {:worker worker :dir root :timeout-s 900
                     :cmd (str "clojure -Sdeps '" splint-deps "' -M -m noahtheduke.splint --output json --no-summary -- "
                               (str/join " " (map #(str "'" % "'") state-dirs)) " 2>&1")})
        diags (keep #(when (str/starts-with? % "{") (try (json/parse-string % true) (catch Exception _ nil)))
                    (str/split-lines (str (:out r))))
        dir-of (fn [filename] (first (filter #(str/starts-with? filename (str % "/")) (sort-by (comp - count) state-dirs))))]
    (when (and (empty? diags) (not (str/blank? (:out r))) (not (re-find #"^\s*$" (:out r))))
      (binding [*out* *err*] (println "splint output (no diagnostics parsed):" (subs (:out r) 0 (min 400 (count (:out r)))))))
    (reduce (fn [m d]
              (if-let [dir (when-not (ignored-rules (:rule-name d)) (dir-of (:filename d)))]
                (if (str/starts-with? (subs (:filename d) (inc (count dir))) "src/")
                  (update-in m [dir (:rule-name d)] (fnil inc 0))
                  m)
                m))
            {} diags)))

(defn- rule-delta [before after]
  (let [rules (distinct (concat (keys before) (keys after)))
        d (into {} (for [r rules :let [n (- (get after r 0) (get before r 0))] :when (not (zero? n))] [r n]))]
    {:new (reduce + 0 (filter pos? (vals d)))
     :fixed (- (reduce + 0 (filter neg? (vals d))))
     :by-rule d}))

;; ------------------------------------------------------------------ main

(defn- runs [exps configs task-glob]
  (for [exp exps
        f (sort (fs/glob (fs/path results-root exp) "*/*/r*/metrics.edn"))
        :let [m (edn/read-string (slurp (str f)))]
        :when (or (nil? configs) (configs (:config m)))
        :when (or (nil? task-glob) (re-matches (re-pattern (str/replace task-glob "*" ".*")) (:task m)))]
    (assoc (select-keys m [:exp :config :task :rep :pass :outcome]) :dir (str (fs/parent f)))))

(defn- mean [xs] (if (seq xs) (/ (reduce + 0.0 xs) (count xs)) 0.0))

(defn -main [& args]
  (let [opts (apply hash-map (drop-while #(not (str/starts-with? % "--")) args))
        exps (take-while #(not (str/starts-with? % "--")) args)
        worker (parse-long (get opts "--worker" "9"))
        configs (some-> (get opts "--config") (str/split #",") set)
        rs (vec (runs exps configs (get opts "--tasks")))
        by-id (into {} (map (juxt :id identity)) (task/all-tasks))
        tasks (into {} (for [id (distinct (map :task rs))] [id (by-id id)]))
        root (str (sb/home worker) "/idiom")
        key-of (fn [r] (str "run/" (:exp r) "/" (:config r) "/" (:task r) "/r" (:rep r)))]
    (sb/ensure-user! worker)
    (fs/delete-tree root)
    (fs/create-dirs root)
    (doseq [[id t] tasks]
      (init-state! t (fs/path root "init" id))
      (init-state! t (fs/path root "ref" id))
      (copy-tree! (fs/path (:dir t) "solution") (fs/path root "ref" id)))
    (let [rs (vec (for [r rs]
                    (let [dst (fs/path root (key-of r))]
                      (init-state! (tasks (:task r)) dst)
                      (assoc r :patch (apply-patch! dst (fs/path (:dir r) "diff.patch"))))))
          _ (sb/chown! worker root)
          state-dirs (concat (map #(str "init/" %) (keys tasks)) (map #(str "ref/" %) (keys tasks)) (map key-of rs))
          splint (splint! worker root state-dirs)
          init-m (into {} (for [id (keys tasks)] [id (measure-dir (fs/path root "init" id))]))
          ref-m (into {} (for [id (keys tasks)] [id (measure-dir (fs/path root "ref" id))]))
          rows (vec (for [r rs
                          :let [id (:task r)
                                final (measure-dir (fs/path root (key-of r)))]]
                      (-> (dissoc r :dir)
                          (assoc :shape (delta (init-m id) final)
                                 :ref-shape (delta (init-m id) (ref-m id))
                                 :splint (rule-delta (get splint (str "init/" id)) (get splint (key-of r)))
                                 :ref-splint (rule-delta (get splint (str "init/" id)) (get splint (str "ref/" id)))))))
          out (str (fs/path results-root (first exps) "idiom.edn"))]
      (spit out (str/join "\n" (map pr-str rows)))
      (println (format "%d runs, %d tasks; patches: %s" (count rows) (count tasks) (pr-str (frequencies (map :patch rows)))))
      (println "\nReference solutions (change against the starting point):")
      (println (format "  %-28s %6s %8s %6s %6s %8s %8s" "task" "loc" "loc.test" "state" "loops" "spl.new" "spl.fix"))
      (doseq [id (sort (keys tasks))
              :let [s (delta (init-m id) (ref-m id))
                    sp (rule-delta (get splint (str "init/" id)) (get splint (str "ref/" id)))]]
        (println (format "  %-28s %+6d %+8d %+6d %+6d %8d %8d" id (:loc s) (:loc-test s) (:state s) (:loops s) (:new sp) (:fixed sp))))
      (doseq [[label sel] [["all runs" identity] ["passing runs" :pass]]]
        (println (str "\nPer configuration, " label " (means per run; change against the starting point):"))
        (println (format "  %-12s %5s %8s %8s %8s %8s %8s %8s %9s %9s %10s" "config" "runs" "loc" "ref.loc" "loc.test" "ref.test" "state" "loops" "spl.new" "spl.fixed" "unreadable"))
        (doseq [[config xs] (sort-by key (group-by :config (filter sel rows)))]
          (println (format "  %-12s %5d %+8.1f %+8.1f %+8.1f %+8.1f %+8.2f %+8.2f %9.2f %9.2f %10d"
                           config (count xs)
                           (mean (map (comp :loc :shape) xs)) (mean (map (comp :loc :ref-shape) xs))
                           (mean (map (comp :loc-test :shape) xs)) (mean (map (comp :loc-test :ref-shape) xs))
                           (mean (map (comp :state :shape) xs)) (mean (map (comp :loops :shape) xs))
                           (mean (map (comp :new :splint) xs)) (mean (map (comp :fixed :splint) xs))
                           (long (reduce + 0 (map (comp :unreadable :shape) xs)))))))
      (println "\nMost frequent new splint findings per configuration:")
      (doseq [[config xs] (sort-by key (group-by :config rows))]
        (let [by-rule (apply merge-with + (map (fn [x] (into {} (filter (comp pos? val) (get-in x [:splint :by-rule])))) xs))]
          (println (format "  %-12s %s" config (str/join ", " (map (fn [[r n]] (str r " " n)) (take 6 (sort-by (comp - val) by-rule))))))))
      (println "\nwritten:" (str (fs/relativize paths/root out)))
      (fs/delete-tree root))))

(apply -main *command-line-args*)
