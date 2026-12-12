(ns bench.editbench
  "Edit-interface microbenchmark (RESEARCH.md §11).

   One item = one file of the storefront base + one precise change request + a check that
   decides whether the change was made correctly. The model gets a single turn and a single
   editing interface; we measure whether its first attempt lands.

   Interfaces:
     write   whole-file rewrite                       {content}
     edit    exact text replacement (Pi-style)        {oldText, newText}
     form    top-level form by name                   replace_form {name, code} / insert_form {code, before|after}
     sexp    structural expression replacement        {old, new}  (whitespace-insensitive, complete forms)
     patch   unified diff                             {patch}
     lines   line-range replacement (numbered view)   {start_line, end_line, code}

   For every trial two outcomes are recorded: `raw` (the edit exactly as the model made it) and
   `repaired` (after formwork's deterministic delimiter repair, when the result did not read).

   Usage:
     bb -m bench.editbench validate [--items GLOB]
     bb -m bench.editbench run --exp NAME --ifaces write,edit,form,sexp,patch,lines --variants none,high [--items GLOB] [--reps N] [--workers N]
                               [--one-response true]   tell the model that it gets one response only (system prompt)
                               [--worker-base N]       first sandbox user id (default 131)
                               [--context src|all]     add the other project files to the prompt (sources and
                                                       resources, or these and the tests)
                               [--context-position before|after]   where they stand relative to the file to change
     bb -m bench.editbench summary --exp NAME"
  (:require [babashka.fs :as fs]
            [bench.llm :as llm]
            [bench.paths :as paths]
            [bench.report :as report]
            [bench.sandbox :as sb]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [formwork.forms :as forms]
            [formwork.repair :as repair]))

(def base-dir (paths/path "bench/tasks/_bases/storefront"))
(def items-dir (paths/path "bench/edit-items"))
(def results-root (paths/path "results"))

(defn load-items [glob]
  (->> (fs/glob items-dir "*.edn")
       (map #(assoc (edn/read-string (slurp (str %))) :item-file (str %)))
       (filter #(or (nil? glob) (some (fn [g] (re-matches (re-pattern (str/replace g "*" ".*")) (:id %))) (str/split glob #","))))
       (sort-by :id)
       vec))

;; ------------------------------------------------------------------ interfaces

(defn- exact-replace [text old new]
  (let [n (if (empty? old) 0 (count (re-seq (re-pattern (java.util.regex.Pattern/quote old)) text)))]
    (cond (zero? n) {:error :no-match}
          (> n 1) {:error :ambiguous}
          :else (let [i (.indexOf ^String text ^String old)]
                  {:text (str (subs text 0 i) new (subs text (+ i (count old))))}))))

(defn- apply-patch [text path patch]
  (fs/with-temp-dir [d {}]
    (let [f (fs/path d path)]
      (fs/create-dirs (fs/parent f))
      (spit (str f) text)
      (spit (str (fs/path d "change.patch")) (str (str/trimr patch) "\n"))
      (let [try-patch (fn [p] @(babashka.process/process
                                {:dir (str d) :out :string :err :string}
                                "patch" (str "-p" p) "-l" "-F3" "--no-backup-if-mismatch" "-i" "change.patch" (str path)))
            r (or (first (filter #(zero? (:exit %)) (map try-patch [1 0]))) (try-patch 1))]
        (if (zero? (:exit r))
          {:text (slurp (str f))}
          {:error :patch-failed :detail (str/trim (str (:out r) (:err r)))})))))

(defn- numbered [text]
  (str/join "\n" (map-indexed (fn [i l] (format "%4d| %s" (inc i) l)) (str/split-lines text))))

(def interfaces
  {"write"
   {:tools [{:name "write_file"
             :description "Replace the entire content of the file."
             :parameters {:type "object"
                          :properties {:content {:type "string" :description "The complete new content of the file"}}
                          :required ["content"]}}]
    :apply (fn [text _path {:keys [content]}] (if (string? content) {:text content} {:error :bad-args}))}

   "edit"
   {:tools [{:name "edit"
             :description "Edit the file by replacing exact text. The oldText must match exactly (including whitespace) and must occur exactly once. Call it several times for several changes."
             :parameters {:type "object"
                          :properties {:oldText {:type "string" :description "Exact text to find and replace (must match exactly)"}
                                       :newText {:type "string" :description "New text to replace the old text with"}}
                          :required ["oldText" "newText"]}}]
    :apply (fn [text _path {:keys [oldText newText]}]
             (if (and (string? oldText) (string? newText)) (exact-replace text oldText newText) {:error :bad-args}))}

   "form"
   {:tools [{:name "replace_form"
             :description "Replace one top-level form of the file (a defn, def, defmethod, deftest, ns …) with new code. The form is identified by its name; for a defmethod add the dispatch value, e.g. `area :circle`. `code` is the complete new form."
             :parameters {:type "object"
                          :properties {:name {:type "string" :description "Name of the top-level form to replace, e.g. place-order"}
                                       :code {:type "string" :description "The complete new form (it may be followed by further new forms)"}}
                          :required ["name" "code"]}}
            {:name "insert_form"
             :description "Insert new top-level code into the file, before or after an existing top-level form identified by its name. With neither `before` nor `after` the code is appended at the end of the file."
             :parameters {:type "object"
                          :properties {:code {:type "string" :description "The complete new top-level form(s)"}
                                       :before {:type "string" :description "Name of the form to insert before (optional)"}
                                       :after {:type "string" :description "Name of the form to insert after (optional)"}}
                          :required ["code"]}}]
    :apply (fn [text path {:keys [name code before after] :as args}]
             (let [r (cond
                       (not (string? code)) {:error :bad-args}
                       (contains? args :name) (forms/replace-form text name code {:path path})
                       :else (forms/insert-form text code {:before before :after after :path path}))]
               (if (and (:error r) (string? (:error r)))
                 {:error (cond (str/includes? (:error r) "does not read") :new-code-unreadable
                               (str/includes? (:error r) "ambiguous") :ambiguous
                               :else :no-match)
                  :detail (:error r)}
                 r)))}

   "sexp"
   {:tools [{:name "replace_sexp"
             :description "Replace an expression in the file with new code. `old` must be one or more complete expressions exactly as they occur in the file (differences in whitespace and line breaks do not matter) and must occur exactly once; `new` must be complete expressions too. Call it several times for several changes."
             :parameters {:type "object"
                          :properties {:old {:type "string" :description "The complete expression(s) to replace, as in the file"}
                                       :new {:type "string" :description "The complete expression(s) to put in their place"}}
                          :required ["old" "new"]}}]
    :apply (fn [text path {:keys [old new]}]
             (if-not (and (string? old) (string? new))
               {:error :bad-args}
               (let [r (forms/replace-sexp text old new {:path path})]
                 (if (:error r)
                   {:error (cond (str/includes? (:error r) "complete expression") :old-unreadable
                                 (str/includes? (:error r) "does not read") :new-code-unreadable
                                 (str/includes? (:error r) "occurs") :ambiguous
                                 :else :no-match)
                    :detail (:error r)}
                   r))))}

   "patch"
   {:tools [{:name "apply_patch"
             :description "Apply a unified diff to the file. Use standard unified diff format with `--- a/<path>` / `+++ b/<path>` headers and `@@` hunks with a few lines of context."
             :parameters {:type "object"
                          :properties {:patch {:type "string" :description "The unified diff"}}
                          :required ["patch"]}}]
    :apply (fn [text path {:keys [patch]}] (if (string? patch) (apply-patch text path patch) {:error :bad-args}))}

   "lines"
   {:tools [{:name "replace_lines"
             :description "Replace a range of lines of the file (line numbers as shown in the listing, both inclusive) with new code. Call it several times for several changes; line numbers always refer to the ORIGINAL listing."
             :parameters {:type "object"
                          :properties {:start_line {:type "integer" :description "First line to replace"}
                                       :end_line {:type "integer" :description "Last line to replace"}
                                       :code {:type "string" :description "New lines to put in their place"}}
                          :required ["start_line" "end_line" "code"]}}]
    :numbered? true
    ;; applied bottom-up so that original line numbers stay valid
    :order (fn [calls] (sort-by #(- (or (get-in % [:args :start_line]) 0)) calls))
    :apply (fn [text _path {:keys [start_line end_line code]}]
             (let [lines (str/split-lines text)]
               (if (and (integer? start_line) (integer? end_line) (string? code)
                        (<= 1 start_line end_line (count lines)))
                 {:text (str (str/join "\n" (concat (take (dec start_line) lines)
                                                    [(str/replace code #"\n$" "")]
                                                    (drop end_line lines)))
                             "\n")}
                 {:error :bad-args})))}})

(def variants
  {"none" {:reasoning_effort "none"}
   "low" {:reasoning_effort "low"}
   "high" {}
   ;; thinking off with the model card's non-thinking sampling, without and with its presence
   ;; penalty (the server keeps thinking-mode sampling when thinking is off; journal, E19)
   "none+t07" {:reasoning_effort "none" :temperature 0.7 :top_p 0.8 :top_k 20}
   "none+nt" {:reasoning_effort "none" :temperature 0.7 :top_p 0.8 :top_k 20 :presence_penalty 1.5}})

(def system-prompt
  "You are an expert Clojure developer making one precise change to one file. Make the change with the provided tool; do not reply with code in your message. Change only what the task requires and keep everything else exactly as it is.")

(defn context-files
  "Other files of the project that are put into the prompt as context: level \"src\" = sources
   and resources, \"all\" = these and the tests; never the file the item changes."
  [level target]
  (when-let [dirs (case level "src" ["src" "resources"] "all" ["src" "resources" "test"] nil)]
    (->> dirs
         (mapcat #(fs/glob (str base-dir "/" %) "**"))
         (filter fs/regular-file?)
         (map #(str (fs/relativize base-dir %)))
         (remove #{target})
         sort)))

(defn- context-block [level target]
  (when-let [files (seq (context-files level target))]
    (str "Other files of the project, for reference only (they must not be changed):\n\n"
         (str/join "\n"
                   (for [f files :let [t (slurp (str base-dir "/" f))]]
                     (str "File `" f "`:\n\n```clojure\n" t (when-not (str/ends-with? t "\n") "\n") "```\n"))))))

(defn- user-prompt
  "The file and the change request. With a context level, the other project files are added
   before the file (position \"before\": the file to change stands directly above the task) or
   between the file and the task (\"after\")."
  [item text iface & [{:keys [context position]}]]
  (let [file-part (str "File `" (:file item) "`:\n\n```clojure\n"
                       (if (:numbered? iface) (numbered text) text)
                       (when-not (str/ends-with? text "\n") "\n")
                       "```\n\n")
        ctx (context-block context (:file item))]
    (cond
      (nil? ctx) (str file-part "Task: " (:instruction item))
      (= "after" position) (str file-part ctx "\nTask (the change goes into `" (:file item) "`, shown first): " (:instruction item))
      :else (str ctx "\n" file-part "Task (the change goes into `" (:file item) "`): " (:instruction item)))))

;; ------------------------------------------------------------------ checking

(defn- project-dir [worker] (str (sb/home worker) "/editbench/storefront"))

(defn prepare-worker! [worker]
  (sb/ensure-user! worker)
  (let [dir (project-dir worker)]
    (fs/delete-tree (fs/parent dir))
    (fs/create-dirs (fs/parent dir))
    (fs/copy-tree base-dir dir)
    (sb/chown! worker (fs/parent dir))
    (let [{:keys [exit out]} (sb/exec! {:worker worker :dir dir :cmd "clojure -Spath -A:test 2>/dev/null" :timeout-s 300})]
      (when-not (zero? exit) (throw (ex-info "classpath failed" {:out out})))
      (str/trim out))))

(defn- check-script [{:keys [tests]}]
  (str "(require 'clojure.test)\n"
       ;; the check is loaded form by form (so a `require` takes effect before the next form
       ;; is compiled); its value is the value of the last form
       "(def check-result\n  (try (boolean (load-file \".check_body.clj\"))\n"
       "       (catch Throwable t (println \"::CHECK-ERROR\" (.getName (class t)) (str (.getMessage t))) false)))\n"
       "(println \"::CHECK\" check-result)\n"
       (when (seq tests)
         (str "(def test-result (try (let [nses '" (pr-str (mapv symbol tests)) "]\n"
              "  (apply require nses)\n"
              "  (binding [clojure.test/*test-out* (java.io.StringWriter.)] (select-keys (apply clojure.test/run-tests nses) [:pass :fail :error])))\n"
              "  (catch Throwable t {:load-error (str (.getMessage t))})))\n"
              "(println \"::TESTS\" (pr-str test-result))\n"))
       "(shutdown-agents)\n"))

(defn run-check!
  "Writes `text` as the item's file in the worker's project copy, runs the item's check and
   regression tests in a fresh JVM, restores the pristine file. Returns {:pass :check :tests}."
  [worker classpath item text]
  (let [dir (project-dir worker)
        f (str dir "/" (:file item))
        pristine (slurp (str base-dir "/" (:file item)))
        script (str dir "/.check.clj")]
    (try
      (spit f text)
      (spit script (check-script item))
      (spit (str dir "/.check_body.clj") (:check item))
      (sb/chown! worker dir)
      (let [{:keys [out timed-out?]} (sb/exec! {:worker worker :dir dir :timeout-s 120
                                                 :cmd (str "java -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xmx1g -cp " classpath " clojure.main .check.clj")})
            check (some-> (re-find #"(?m)^::CHECK (true|false)" out) second (= "true"))
            tests (some->> (re-find #"(?m)^::TESTS (.*)$" out) second (edn/read-string))
            tests-ok? (or (empty? (:tests item))
                          (and tests (not (:load-error tests)) (zero? (+ (:fail tests 0) (:error tests 0))) (pos? (:pass tests 0))))]
        {:pass (boolean (and check tests-ok? (not timed-out?)))
         :check check :tests tests :timed-out timed-out?
         :detail (when-not (and check tests-ok?) (subs out (max 0 (- (count out) 600))))})
      (finally
        (spit f pristine)
        (fs/delete-if-exists script)
        (fs/delete-if-exists (str dir "/.check_body.clj"))))))

(defn apply-solution [item text]
  (reduce (fn [t {:keys [old new]}]
            (let [r (exact-replace t old new)]
              (if (:error r) (throw (ex-info (str "solution step does not apply: " (:error r)) {:old old})) (:text r))))
          text
          (:solution item)))

(defn validate! [items]
  (let [cp (prepare-worker! 130)
        rs (doall
            (for [item items
                  :let [text (slurp (str base-dir "/" (:file item)))
                        before (run-check! 130 cp item text)
                        solved (try (apply-solution item text) (catch Exception e {:error (ex-message e)}))
                        after (when (string? solved) (run-check! 130 cp item solved))
                        ok (and (not (:pass before)) (:pass after) (nil? (repair/check solved (:file item))))]]
              (do (println (format "%-34s %s  before=%s after=%s %s" (:id item) (if ok "OK  " "FAIL")
                                   (pr-str (select-keys before [:check :tests])) (pr-str (select-keys after [:check :tests]))
                                   (or (:error solved) "")))
                  (when (and after (not (:pass after))) (println (:detail after)))
                  ok)))]
    (println (count (filter true? rs)) "/" (count rs) "items valid")
    (every? true? rs)))

;; ------------------------------------------------------------------ trials

(defn- parse-args [s]
  (try (json/parse-string s true) (catch Exception _ nil)))

(def one-response-note
  "You have this one response: make every tool call the change needs now; you will not see the results and cannot continue afterwards.")

(defn run-trial! [{:keys [worker classpath item iface-id variant-id one-response? context position]}]
  (let [iface (get interfaces iface-id)
        text (slurp (str base-dir "/" (:file item)))
        tools (mapv (fn [t] {:type "function" :function t}) (:tools iface))
        resp (llm/chat (merge {:messages [{:role "system" :content (cond-> system-prompt one-response? (str " " one-response-note))}
                                          {:role "user" :content (user-prompt item text iface {:context context :position position})}]
                               :tools tools
                               :tool_choice "required"
                               :max_tokens 16384}
                              (get variants variant-id)))
        calls (->> (get-in resp [:message :tool_calls])
                   (map (fn [c] {:name (get-in c [:function :name]) :args (parse-args (get-in c [:function :arguments]))})))
        calls ((or (:order iface) identity) calls)
        base {:item (:id item) :kind (:kind item) :file (:file item) :iface iface-id :variant variant-id
              :usage (:usage resp) :wall-ms (Math/round (double (or (:wall-ms resp) 0)))
              :finish (:finish resp) :calls (count calls)
              :arg-chars (reduce + (map #(count (get-in % [:function :arguments] "")) (get-in resp [:message :tool_calls])))
              :file-chars (count text)
              :one-response (boolean one-response?)
              :context context :context-position (when context (or position "before"))
              ;; the calls as the model made them, for reading failures afterwards
              :tool-calls (mapv (fn [c] {:name (get-in c [:function :name]) :arguments (get-in c [:function :arguments])})
                                (get-in resp [:message :tool_calls]))}]
    (cond
      (:error resp) (assoc base :outcome :llm-error :pass-raw false :pass-repaired false :error (:error resp))
      (empty? calls) (assoc base :outcome :no-call :pass-raw false :pass-repaired false)
      :else
      (let [applied (reduce (fn [{:keys [text] :as acc} {:keys [args]}]
                              (let [r (if (map? args) ((:apply iface) text (:file item) args) {:error :bad-args})]
                                (if (:error r)
                                  (reduced (assoc acc :error (:error r) :detail (:detail r)))
                                  (-> acc (assoc :text (:text r)) (update :tool-repaired #(or % (:repaired? r)))))))
                            {:text text}
                            calls)]
        (if (:error applied)
          (assoc base :outcome :apply-failed :apply-error (:error applied) :detail (some-> (:detail applied) (subs 0 (min 300 (count (:detail applied)))))
                 :pass-raw false :pass-repaired false)
          (let [new-text (:text applied)
                unchanged? (= new-text text)
                err (repair/check new-text (:file item))
                fix (when err (repair/repair new-text (:file item)))
                final (cond (nil? err) new-text
                            (= :repaired (:status fix)) (:text fix))
                result (when (and final (not unchanged?)) (run-check! worker classpath item final))
                pass? (boolean (:pass result))
                ;; an edit counts as raw-correct only if no repair was involved anywhere
                needed-repair? (boolean (or err (:tool-repaired applied)))]
            (assoc base
                   :outcome (cond unchanged? :no-change
                                  (and err (nil? final)) :unreadable
                                  pass? :pass
                                  :else :wrong)
                   :reads (nil? err)
                   :read-error (some-> err :message (subs 0 (min 120 (count (:message err)))))
                   :repair-used needed-repair?
                   :pass-raw (and pass? (not needed-repair?))
                   :pass-repaired pass?
                   :check (select-keys result [:check :tests])
                   :diff-chars (Math/abs (- (count new-text) (count text))))))))))

(defn run! [{:keys [exp items ifaces variants-sel reps workers one-response? worker-base context position]
             :or {worker-base 131}}]
  (let [out-file (str results-root "/" exp "/trials.jsonl")
        done (if (fs/exists? out-file)
               (with-open [r (io/reader out-file)]
                 (set (map #(let [m (json/parse-string % true)] [(:item m) (:iface m) (:variant m) (:rep m)]) (line-seq r))))
               #{})
        jobs (shuffle (for [rep (range 1 (inc reps)) item items iface ifaces v variants-sel
                            :when (not (done [(:id item) iface v rep]))]
                        {:item item :iface-id iface :variant-id v :rep rep :one-response? one-response?
                         :context context :position position}))
        queue (java.util.concurrent.LinkedBlockingQueue. ^java.util.Collection (vec jobs))
        lock (Object.)
        n (atom 0)]
    (fs/create-dirs (fs/parent out-file))
    (println (format "[%s] %d trials (%d items × %d interfaces × %d variants × %d reps), %d workers"
                     exp (count jobs) (count items) (count ifaces) (count variants-sel) reps workers))
    (clojure.core/run! deref
          (doall (for [w (range worker-base (+ worker-base workers))]
                   (future
                     (let [cp (prepare-worker! w)]
                       (loop []
                         (when-let [job (.poll queue)]
                           (let [r (try (assoc (run-trial! (assoc job :worker w :classpath cp)) :rep (:rep job))
                                        (catch Throwable t {:item (:id (:item job)) :iface (:iface-id job) :variant (:variant-id job)
                                                            :rep (:rep job) :outcome :harness-error :pass-raw false :pass-repaired false
                                                            :error (str t)}))]
                             (locking lock
                               (spit out-file (str (json/generate-string r) "\n") :append true)
                               (when (zero? (mod (swap! n inc) 20)) (println "  " @n "/" (count jobs)))))
                           (recur))))))))
    (println "done")))

(defn summary [exp]
  (let [rows (with-open [r (io/reader (str results-root "/" exp "/trials.jsonl"))]
               (mapv #(json/parse-string % true) (line-seq r)))
        pct (fn [k n] (if (zero? n) 0.0 (* 100.0 (/ k n))))]
    (println (format "%-6s %-6s %4s %7s %7s %14s %8s %8s %8s %9s  %s" "iface" "effort" "n" "raw%" "+repair" "95% CI(+rep)" "out-tok" "think" "secs" "applyfail" "outcomes"))
    (doseq [[[iface v] rs] (sort-by key (group-by (juxt :iface :variant) rows))
            :let [n (count rs)
                  raw (count (filter :pass-raw rs))
                  rep (count (filter :pass-repaired rs))
                  [lo hi] (report/wilson rep n)]]
      (println (format "%-6s %-6s %4d %6.1f%% %6.1f%% %6.1f–%-6.1f %8.0f %8.0f %8.1f %9d  %s"
                       iface v n (pct raw n) (pct rep n) lo hi
                       (report/mean (keep #(get-in % [:usage :completion]) rs))
                       (report/mean (keep #(get-in % [:usage :reasoning]) rs))
                       (/ (report/mean (keep :wall-ms rs)) 1000.0)
                       (count (filter #(= "apply-failed" (name (or (:outcome %) ""))) rs))
                       (pr-str (into (sorted-map) (frequencies (map (comp name :outcome) rs)))))))
    (println "\napply errors:")
    (doseq [[[iface v] rs] (sort-by key (group-by (juxt :iface :variant) (filter :apply-error rows)))]
      (println (format "  %-6s %-6s %s" iface v (pr-str (frequencies (map :apply-error rs))))))
    (println "\nby edit kind (pass with repair / n):")
    (let [ifaces (sort (distinct (map :iface rows)))]
      (println (format "  %-16s %s" "kind" (str/join " " (map #(format "%-9s" %) ifaces))))
      (doseq [[kind rs] (sort-by key (group-by :kind rows))]
        (println (format "  %-16s %s" (str kind)
                         (str/join " " (for [i ifaces :let [x (filter #(= i (:iface %)) rs)]]
                                         (format "%3d/%-5d" (count (filter :pass-repaired x)) (count x))))))))))

(defn -main [cmd & args]
  (let [opts (apply hash-map args)
        items (load-items (get opts "--items"))]
    (case cmd
      "validate" (when-not (validate! items) (System/exit 1))
      "run" (run! {:exp (get opts "--exp")
                   :items items
                   :ifaces (str/split (get opts "--ifaces" "write,edit,form,sexp,patch,lines") #",")
                   :variants-sel (str/split (get opts "--variants" "none,high") #",")
                   :reps (parse-long (get opts "--reps" "1"))
                   :workers (parse-long (get opts "--workers" "3"))
                   :worker-base (parse-long (get opts "--worker-base" "131"))
                   :one-response? (= "true" (get opts "--one-response"))
                   :context (#{"src" "all"} (get opts "--context"))
                   :position (#{"before" "after"} (get opts "--context-position"))})
      "summary" (summary (get opts "--exp")))
    (shutdown-agents)))
