;; Counterfactual replay: what would the deterministic repair have done with the delimiter
;; errors the model REALLY made in a run without repair (baseline traces)?
;;
;; File states are reconstructed from the trace (writes, exact edits, full reads). Whenever a
;; write/edit turns a readable Clojure file into an unreadable one, the repair is applied to
;; that state and compared with the next readable state the model itself produced.
;;
;; Usage: bb scripts/replay_repairs.clj EXP CONFIG [--show]
(require '[bench.paths :as paths] '[bench.report :as report] '[babashka.fs :as fs] '[clojure.string :as str]
         '[formwork.repair :as repair] '[formwork.forms :as forms] '[formwork.check :as check])

(def tokens @#'forms/tokens)
(defn token-texts [text] (some->> (tokens text) (mapv :text)))

(defn initial-files [task]
  (let [root (fs/path (paths/path "bench/tasks/agentic") task "repo")]
    (into {} (for [f (fs/glob root "**") :when (and (fs/regular-file? f) (check/clojure-file? f))]
               [(str (fs/relativize root f)) (slurp (str f))]))))

(defn rel-path [path]
  (when (string? path)
    (-> path (str/replace #"^/home/agent\d+/[^/]+/" "") (str/replace #"^\./" ""))))

(defn exact-replace [text old new]
  (when (and text (seq old))
    (let [i (.indexOf ^String text ^String old)]
      (when (and (>= i 0) (neg? (.indexOf ^String text ^String old (int (inc i)))))
        (str (subs text 0 i) new (subs text (+ i (count old))))))))

(defn bash-modifies? [cmd]
  (boolean (re-find #">\s*\S|sed\s+-i|python|perl\s+-|git\s+(checkout|restore|stash|reset|apply)|\bmv\b|\bcp\b|\brm\b|tee\b|patch\b" (str cmd))))

(defn form-diff
  "Names of top-level forms whose tokens differ between two readable texts."
  [a b]
  (let [idx (fn [t] (into {} (for [f (forms/index t)] [(or (:id f) (str (:kind f) "@" (:start-line f)))
                                                        (token-texts (subs t (:start f) (:end f)))])))
        ia (idx a) ib (idx b)]
    (vec (sort (for [k (distinct (concat (keys ia) (keys ib))) :when (not= (get ia k) (get ib k))] k)))))

(let [[exp config & flags] *command-line-args*
      show? (some #{"--show"} flags)
      events (atom [])]
  (doseq [r (report/load-runs exp) :when (= config (:config r))]
    (let [trace (filter #(= "tool" (:type %)) (report/load-trace exp config (:task r) (:rep r)))]
      (loop [files (initial-files (:task r)), es trace, open nil]
        ;; `open` = pending break event for a file, waiting for the model's own fix
        (when-let [{:keys [name args result turn] :as e} (first es)]
          (let [path (rel-path (:path args))
                ok? (not (:error? e))
                before (get files path)
                after (case name
                        "write" (when ok? (:content args))
                        "edit" (when ok? (exact-replace before (:oldText args) (:newText args)))
                        "read" (when (and ok? (nil? (:offset args)) (nil? (:limit args))
                                          (not (re-find #"more lines|truncated" (str/join (take-last 200 (str result))))))
                                 result)
                        nil)
                files (cond
                        (and (= "bash" name) (bash-modifies? (:command args))) {}   ; unknown until re-read
                        (and path (#{"write" "edit" "read"} name)) (if after (assoc files path after) (if (= "read" name) files (dissoc files path)))
                        :else files)
                clj? (and path (check/clojure-file? path))
                broke? (and clj? (#{"write" "edit"} name) after
                            (or (nil? before) (nil? (repair/check before path)))
                            (some? (repair/check after path)))
                ;; the model's own fix: next known readable state of the file with a pending break
                fixed? (and open clj? (= path (:path open)) after (nil? (repair/check after path)))
                bash-reset? (and open (= "bash" name) (bash-modifies? (:command args)))]
            (when fixed?
              (let [rep (:repair open)
                    same (when (= :repaired (:status rep)) (= (token-texts (:text rep)) (token-texts after)))
                    diff (when (and (= :repaired (:status rep)) (not same)) (form-diff (:text rep) after))]
                (swap! events conj (assoc open :model-fix-turn turn :turns-to-fix (- turn (:turn open))
                                          :same-as-model-fix same :differing-forms diff :model-fixed after))))
            (when bash-reset?
              (swap! events conj (assoc open :model-fix-turn nil :lost-track true)))
            (recur files (rest es)
                   (cond
                     (or fixed? bash-reset?) nil
                     (and broke? (nil? open))
                     (let [err (repair/check after path)
                           rep (repair/repair after path)]
                       {:task (:task r) :rep (:rep r) :turn turn :tool name :path path
                        :error (repair/describe err) :err-kind (:kind err)
                        :repair rep :broken after})
                     :else open)))))))
  (let [es @events
        repaired (filter #(= :repaired (get-in % [:repair :status])) es)]
    (println exp config ": break events with a known file state:" (count es))
    (println "  repair offered:" (count repaired) " refused:" (count (remove #(= :repaired (get-in % [:repair :status])) es)))
    (println "  of the repaired: identical to the model's own later fix:" (count (filter :same-as-model-fix repaired))
             " different:" (count (filter #(false? (:same-as-model-fix %)) repaired))
             " model's fix not observed:" (count (filter #(nil? (:same-as-model-fix %)) repaired)))
    (println "  turns the model needed until the file read again (where observed):"
             (sort (keep :turns-to-fix es)))
    (doseq [e es]
      (println (format "  %-26s r%s turn %-3s %-5s %-28s %-9s %-10s fix@%s  %s"
                       (:task e) (:rep e) (:turn e) (:tool e) (:path e) (name (get-in e [:repair :status]))
                       (cond (:lost-track e) "lost" (nil? (:same-as-model-fix e)) "-" (:same-as-model-fix e) "SAME" :else "DIFF")
                       (:model-fix-turn e)
                       (str (get-in e [:repair :summary] (subs (:error e) 0 (min 70 (count (:error e)))))
                            (when (seq (:differing-forms e)) (str "  | differing forms: " (str/join ", " (:differing-forms e)))))))
      (when (and show? (false? (:same-as-model-fix e)))
        (spit (str "/tmp/claude-0/s/745269556350/scratchpad/replay-" (:task e) "-r" (:rep e) "-t" (:turn e) ".repaired.clj") (get-in e [:repair :text]))
        (spit (str "/tmp/claude-0/s/745269556350/scratchpad/replay-" (:task e) "-r" (:rep e) "-t" (:turn e) ".model.clj") (:model-fixed e))))))
