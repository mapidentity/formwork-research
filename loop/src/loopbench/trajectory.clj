(ns loopbench.trajectory
  "Features of a run's trajectory that need no judgment (PROTOCOL.md section 9, layer 1): the
   order of observing, editing and checking. They are computed from the recorder's events only,
   so any run can be recomputed. The judged codes (layer 2) are in analysis/rubric.md."
  (:require [cheshire.core :as json]
            [clojure.string :as str]))

(defn- read-events [f]
  (->> (str/split-lines (slurp f))
       (keep #(try (json/parse-string % true) (catch Exception _ nil)))
       vec))

(defn- text-of [content]
  (cond (string? content) content
        (sequential? content) (str/join "\n" (keep #(when (= "text" (:type %)) (:text %)) content))
        :else ""))

(defn- path-key
  "A file path from a JSON key: keywordized parsing turns \"src/a/b.clj\" into :src/a/b.clj."
  [k]
  (if (keyword? k) (subs (str k) 1) (str k)))

(defn- with-file-maps
  "Each event that carries `files` (the changes since the previous such event) gets `:file-map`,
   the whole working tree's per-file hashes at that moment, rebuilt in event order from the
   session's first event (recorded since 2026-12-14, commit c52ae3e; absent before)."
  [events]
  (first (reduce (fn [[out m] e]
                   (if-let [d (:files e)]
                     (let [m' (reduce-kv (fn [acc k v] (let [k (path-key k)] (if (nil? v) (dissoc acc k) (assoc acc k v)))) m d)]
                       [(conj out (assoc e :file-map m')) m'])
                     [(conj out e) m]))
                 [[] {}] events)))

(defn calls
  "The tool calls after `t0`, in order: {:i :name :args :result :error? :tree-before :tree-after
   :files-before :files-after}."
  [events t0]
  (let [evs (filter #(>= (:t % 0) t0) (with-file-maps events))
        ends (into {} (map (juxt :toolCallId identity)) (filter #(= "tool_execution_end" (:type %)) evs))]
    (vec (map-indexed (fn [i s] (let [e (get ends (:toolCallId s))]
                                  {:i i :t (:t s) :name (:toolName s) :args (:args s) :error? (:isError e)
                                   :result (text-of (get-in e [:result :content]))
                                   ;; the working tree's hash before and after the call (recorded
                                   ;; since 2026-12-14; nil in earlier runs)
                                   :tree-before (:tree s) :tree-after (:tree e)
                                   :files-before (:file-map s) :files-after (:file-map e)}))
                      (filter #(= "tool_execution_start" (:type %)) evs)))))

(defn- app-http? [c]
  (and (= "bash" (:name c))
       (re-find #"(?i)\b(curl|wget|http)\b.*(127\.0\.0\.1|localhost):(8080|8090|3000)\b" (str (get-in c [:args :command])))))

(defn- attached-completed? [c]
  (and (= "clj_attached_eval" (:name c)) (str/includes? (:result c) ";; outcome: completed")))

(defn- edit? [c] (#{"edit" "write"} (:name c)))
(defn- src-edit? [c] (and (edit? c) (re-find #"/src/.*\.clj[cs]?$" (str (get-in c [:args :path])))))

(defn- reverts
  "Edits that put back text an earlier edit of the same file had replaced."
  [cs]
  (let [es (filter #(= "edit" (:name %)) cs)
        pairs (fn [c] (let [a (:args c)]
                        (if (seq (:edits a)) (map (juxt :oldText :newText) (:edits a)) [[(:oldText a) (:newText a)]])))]
    (count (for [[j c] (map-indexed vector es)
                 :let [earlier (take j es)]
                 :when (some (fn [[_ new]]
                               (some (fn [e] (and (= (get-in e [:args :path]) (get-in c [:args :path]))
                                                  (some (fn [[old _]] (and (seq old) (= old new))) (pairs e))))
                                     earlier))
                             (pairs c))]
             c))))

(defn features
  "Trajectory features of the run in `events-file` after `t0`; `final` is the agent's last message."
  [events-file t0 final]
  (let [cs (calls (read-events events-file) t0)
        first-edit (some #(when (src-edit? %) (:i %)) cs)
        last-edit (last (keep #(when (src-edit? %) (:i %)) cs))
        before (if first-edit (take first-edit cs) cs)
        after (if last-edit (drop (inc last-edit) cs) [])
        live? (fn [c] (or (attached-completed? c) (app-http? c)))]
    {:calls-before-first-src-edit (or first-edit (count cs))
     :no-src-edit (nil? first-edit)
     :observed-live-before-edit (boolean (some live? before))
     :attached-before-edit (count (filter attached-completed? before))
     :http-before-edit (count (filter app-http? before))
     :clj-eval-before-edit (count (filter #(= "clj_eval" (:name %)) before))
     :observed-live-after-last-edit (boolean (some live? after))
     ;; through the application's own entry point (an HTTP request), not a function called inside it
     :http-after-last-edit (boolean (some app-http? after))
     :tests-after-last-edit (boolean (some #(or (= "clj_test" (:name %))
                                                (re-find #"clojure\s+-[MX]:test|test-runner|lein test" (str (get-in % [:args :command]))))
                                           after))
     :reverted-edits (reverts cs)
     :app-http-calls (count (filter app-http? cs))
     :final-mentions-restart (boolean (re-find #"(?i)\brestart" (str final)))
     ;; a heuristic for the rubric's calibration code, not a judgment
     :final-claims-live (boolean (re-find #"(?i)(running|live) (app|application|process)|without a restart|already (re)?loaded|has (been )?reloaded|is now (live|active|served)" (str final)))}))

(defn- touches?
  "Whether call `c` reads (read tool, or a shell command that prints the file) or edits `target`
   (a path relative to the workspace)."
  [c target kind]
  (let [path (str (get-in c [:args :path])) cmd (str (get-in c [:args :command]))]
    (case kind
      :edit (and (edit? c) (str/ends-with? path target))
      :read (or (and (#{"read" "edit" "write"} (:name c)) (str/ends-with? path target))
                (and (= "bash" (:name c))
                     (re-find #"\b(cat|sed|head|tail|less|nl|bat)\b" cmd)
                     (str/includes? cmd (last (str/split target #"/"))))))))

(defn discovery
  "Discovery effort (PROTOCOL.md section 10.2, P-H1): tool calls, seconds and output tokens from
   the task message until the agent first reads, and first edits, one of `targets`, the files the
   task's reference changes. nil when it never did."
  [events-file t0 targets]
  (let [evs (read-events events-file)
        cs (calls evs t0)
        outs (keep #(when (and (= "message_end" (:type %)) (>= (:t % 0) t0)
                               (= "assistant" (get-in % [:message :role])))
                      [(:t %) (or (get-in % [:message :usage :output]) 0)])
                   evs)
        at (fn [kind] (first (filter (fn [c] (some #(touches? c % kind) targets)) cs)))
        effort (fn [c] (when c {:calls (:i c) :s (/ (- (:t c) t0) 1000.0)
                               :output (reduce + (for [[t o] outs :when (<= t (:t c))] o))}))
        r (effort (at :read)) e (effort (at :edit))]
    {:calls-to-target-read (:calls r) :s-to-target-read (:s r) :output-to-target-read (:output r)
     :calls-to-target-edit (:calls e) :s-to-target-edit (:s e) :output-to-target-edit (:output e)}))
