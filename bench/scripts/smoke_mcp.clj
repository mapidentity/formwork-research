;; Smoke test of the clojure-mcp integration (bench.tools.mcp; configs cmcp-repl and cmcp-full).
;; No model is involved: the script plays the agent loop and calls the tools itself, through
;; bench.agent/call-tool, with the same JSON arguments a model would send.
;;
;; For each of the two configurations it materialises the task st-08-rules-operators on a test
;; worker, runs the configuration's :init (nREPL + clojure-mcp as the worker's user), prints
;; the tool list with sizes and the system prompt, calls tools, runs :done and checks that no
;; process and no file is left behind. A last part kills and freezes the processes to show
;; that this ends in ordinary failed tool results.
;;
;; Usage (as root, in /workspace/bench; takes about two minutes):
;;   bb scripts/smoke_mcp.clj [--worker 30] [--only cmcp-repl|cmcp-full|faults]
;;   bb scripts/smoke_mcp.clj --snapshot [--worker 30]
;;       records what the server reports (tools/list, instructions) for both profiles in
;;       resources/clojure_mcp/; needed once per clojure-mcp version, the configurations are
;;       built from these files and every :init compares them with the running server
(require '[babashka.fs :as fs]
         '[babashka.process :as p]
         '[bench.agent :as agent]          ; only call-tool and tool-schemas; no request is made
         '[bench.configs :as configs]
         '[bench.sandbox :as sb]
         '[bench.task :as task]
         '[bench.tools.mcp :as mcp]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(def cli (loop [m {} [a & more] *command-line-args*]
           (cond (nil? a) m
                 (= "--snapshot" a) (recur (assoc m :snapshot true) more)
                 (str/starts-with? a "--") (recur (assoc m (keyword (subs a 2)) (first more)) (rest more))
                 :else (recur m more))))

(def worker (parse-long (or (:worker cli) "30")))
(def task-id "st-08-rules-operators")
(def failures (atom []))

(defn check [label ok? & [detail]]
  (println (str (if ok? "  PASS  " "  FAIL  ") label (when (and detail (not ok?)) (str "  -- " detail))))
  (when-not ok? (swap! failures conj label))
  ok?)

(defn sh [& args]
  (str/trim (:out (apply p/shell {:out :string :err :string :continue true} args))))

(defn user-processes [] (sh "ps" "-u" (sb/user worker) "-o" "pid=,pgid=,etime=,args=" "--cols" "140"))
(defn home-entries [] (set (map fs/file-name (fs/list-dir (sb/home worker)))))
(defn tmp-entries [] (sh "find" "/tmp" "-xdev" "-mindepth" "1" "-maxdepth" "1" "-user" (sb/user worker)))

(defn shorten [text limit]
  (if (<= (count text) limit)
    text
    (let [head (quot (* 2 limit) 3) tail (- limit head)]
      (str (subs text 0 head) "\n  [... " (- (count text) limit) " characters not shown ...]\n"
           (subs text (- (count text) tail))))))

(defn caller
  "Returns (fn [tool args & {:keys [show]}]) that calls a tool the way the agent loop does and
   prints the call and its result."
  [config ctx]
  (let [by-name (into {} (map (juxt :name identity)) (:tools config))]
    (fn [tool args & {:keys [show] :or {show 1500}}]
      (let [r (agent/call-tool by-name ctx {:function {:name tool :arguments (json/generate-string args)}})
            text (str (:text r))]
        (println (str "\n>>> " tool " " (shorten (json/generate-string args) 500)))
        (println (format "<<< %s, %.0f ms, %d chars, meta %s" (if (:error? r) "ERROR" "ok") (double (:ms r))
                         (count text) (pr-str (:meta r))))
        (println (shorten text show))
        r))))

(def started (atom nil))   ; the context of the configuration that was started last

(defn start-config!
  "What bench.run/run-one! does before the agent starts."
  [config-id & [init]]
  (let [config (configs/get-config config-id)
        t (first (task/select-tasks {:ids task-id}))
        _ (sb/kill-all! worker)
        _ (sb/clean-home! worker)
        ws (task/materialize! t worker)
        _ (sb/user-deps! worker nil)
        base {:home (home-entries) :tmp (tmp-entries)}
        ctx (merge {:ws ws :worker worker :task t :state (atom {})} (:ctx config))
        t0 (System/nanoTime)
        ctx ((or init (:init config)) ctx)
        _ (reset! started ctx)
        init-ms (/ (- (System/nanoTime) t0) 1e6)
        system ((:system config) {:ws ws :tools (:tools config) :task t})]
    {:config config :ctx ctx :ws ws :task t :base base :init-ms init-ms :system system}))

(defn prompt-checks
  "The system prompt has the parts of the existing prompts and ends with the server's instructions."
  [{:keys [config system ws task]} profile]
  (let [instr (mcp/instructions profile)
        tools (:tools config)
        names (set (map :name tools))
        mcp? #(= :clojure-mcp (:source %))
        mcp-lines (set (for [x tools :when (mcp? x)] (str "- " (:name x) ": " (mcp/summary (:description x)))))
        guidelines (second (re-find #"(?s)\nGuidelines:\n(.*?)\n\n" system))]
    (check "the system prompt ends with the server's instructions, verbatim"
           (and (seq instr) (str/ends-with? system (str "\n\n" instr))))
    (check "every guideline line about a tool is about a tool of this configuration"
           (and guidelines (every? names (map second (re-seq #"(?m)^- Use (\S+) " guidelines))))
           (str guidelines))
    (check "every clojure-mcp tool is in the tool list of the prompt"
           (every? (set (str/split-lines system)) mcp-lines))
    (when-let [own (seq (remove mcp? tools))]
      (check "without the clojure-mcp tool lines and the instructions it is the prompt of configuration conv"
             (= (str/trimr (str ((:system (configs/get-config "conv")) {:ws ws :tools own :task task}) "\n\n" instr))
                (str/trimr (str/join "\n" (remove mcp-lines (str/split-lines system)))))))))

(defn finish!
  "The configuration's :done, then the checks for leftovers."
  [{:keys [config ctx ws base]}]
  (println "\n--- :done")
  (let [t0 (System/nanoTime)
        _ ((:done config) ctx)
        ms (/ (- (System/nanoTime) t0) 1e6)
        status (:out (sb/exec! {:worker worker :dir ws :cmd "git status --short --ignored"}))]
    (println (format ":done took %.0f ms" ms))
    (check "no process of the worker's user is left" (str/blank? (user-processes)) (user-processes))
    (check ".nrepl-port removed" (not (fs/exists? (fs/path ws ".nrepl-port"))))
    (check ".clojure-mcp/ removed from the workspace" (not (fs/exists? (fs/path ws ".clojure-mcp"))))
    (check "home directory as before :init" (= (:home base) (home-entries))
           (pr-str (sort (home-entries))))
    (let [left (remove str/blank? (str/split-lines (tmp-entries)))
          ours (filter #(re-find #"/(nrepl|hsperfdata_)[^/]*$" %) left)]
      (check "nothing of the two JVMs left in /tmp" (empty? ours) (str/join " " ours))
      (when-let [other (seq (remove (set ours) left))]
        ;; e.g. clojure.main's error report of a failed `clojure -M:test`; bench.sandbox/kill-all!
        ;; removes such files when the run is evaluated
        (println "  note: left in /tmp by commands run through the tools:" (str/join " " other))))
    (println "git status --short --ignored in the workspace after :done:")
    (println (str/trimr status))))

(defn sizes [config system profile]
  (println (format "\n%-26s %-12s %12s %12s" "tool" "from" "description" "input schema"))
  (doseq [t (:tools config)]
    (println (format "%-26s %-12s %12d %12d" (:name t) (if (= :clojure-mcp (:source t)) "clojure-mcp" "harness")
                     (count (:description t)) (count (json/generate-string (:parameters t))))))
  (let [tools (:tools config)
        mcp-tools (filter #(= :clojure-mcp (:source %)) tools)
        chars (fn [ts] (+ (reduce + (map (comp count :description) ts))
                          (reduce + (map #(count (json/generate-string (:parameters %))) ts))))]
    (println (format "%d tools; descriptions + input schemas: %d chars (clojure-mcp tools: %d)"
                     (count tools) (chars tools) (chars mcp-tools)))
    (println (format "tools as sent with every request (JSON of bench.agent/tool-schemas): %d chars"
                     (count (json/generate-string (agent/tool-schemas tools)))))
    (println (format "server instructions: %d chars; system prompt: %d chars"
                     (count (mcp/instructions profile)) (count system)))
    (println "writing tools with :modifies-path? true:" (pr-str (mapv :name (filter :modifies-path? mcp-tools))))))

(defn banner [s] (println (str "\n" (apply str (repeat 100 "=")) "\n" s "\n" (apply str (repeat 100 "=")))))
(defn section [s] (println (str "\n--- " s)))

(defn eval-calls
  "The clojure_eval calls that are the same for both configurations."
  [call]
  (section "clojure_eval: first call, then 20 more for the latency")
  (call "clojure_eval" {:code "(+ 1 2)"})
  (let [by-ms (sort (for [_ (range 20)]
                      (let [t0 (System/nanoTime)]
                        (with-out-str (call "clojure_eval" {:code "(+ 1 2)"}))
                        (/ (- (System/nanoTime) t0) 1e6))))]
    (println (format "\nclojure_eval \"(+ 1 2)\", 20 further calls: min %.0f ms, median %.0f ms, max %.0f ms"
                     (first by-ms) (nth by-ms 10) (last by-ms))))

  (section "clojure_eval with a project namespace")
  (call "clojure_eval" {:code "(require '[rules.engine :as engine] :reload)\n(engine/evaluate {:user {:age 21}} [:and [:>= [:user :age] 18] [:exists [:user :name]]])"})
  (let [r (call "clojure_eval" {:code "(println \"printed\")\n(engine/explain {:user {:age 21}} [:>= [:user :age] 18])"})]
    (check "non-ASCII text arrives intact" (str/includes? (:text r) "✓ user.age >= 18 (actual: 21)")))
  (let [r (call "clojure_eval" {:code "(require 'rules.engine-test 'clojure.test)\n(clojure.test/run-tests 'rules.engine-test)"})]
    (check "the project's :test alias is on the REPL's classpath" (str/includes? (:text r) ":fail 0")))

  (section "clojure_eval: errors")
  (call "clojure_eval" {:code "(/ 1 0)"})
  (call "clojure_eval" {:code "(engine/no-such-fn 1)"})
  (call "clojure_eval" {:code "(engine/evaluate {} [:wat])"})
  (call "clojure_eval" {:code "(defn unbalanced [x]\n  (let [y (inc x)]\n    (* y 2"})
  (call "clojure_eval" {:code "(unbalanced 1)"})

  (section "clojure_eval: long and infinite output")
  (call "clojure_eval" {:code "(range)" :timeout_ms 5000} :show 260)
  (call "clojure_eval" {:code "(doseq [i (range)] (println i))" :timeout_ms 2000} :show 600)
  (Thread/sleep 1000)
  (call "clojure_eval" {:code "(loop [i 0] (recur (inc i)))" :timeout_ms 2000})
  (Thread/sleep 1000)
  (call "clojure_eval" {:code ":still-alive"})
  (section "clojure_eval: a call sent immediately after a timed-out one (several tool calls in one turn)")
  (call "clojure_eval" {:code "(Thread/sleep 60000)" :timeout_ms 1500})
  (call "clojure_eval" {:code ":sent-right-after-the-timeout" :timeout_ms 4000})
  (call "clojure_eval" {:code ":next-one"}))

;; ------------------------------------------------------------------------------- cmcp-repl

(defn smoke-repl []
  (banner "cmcp-repl: conventional tools + clojure-mcp :repl profile")
  (let [{:keys [config ctx ws init-ms system] :as run} (start-config! "cmcp-repl")
        call (caller config ctx)
        conn (:mcp ctx)]
    (println (format ":init took %.0f ms; nREPL up after %.0f ms, clojure-mcp ready %.0f ms later"
                     init-ms (:nrepl-ms (:timing @conn)) (:server-ms (:timing @conn))))
    (println "nREPL:      " (str/join " " (get-in @conn [:nrepl :child :cmd])))
    (println "clojure-mcp:" (str/join " " (get-in @conn [:server :child :cmd])))
    (println "server:     " (pr-str (get-in @conn [:server :info])))
    (check "the server reports exactly the snapshot the configuration was built from" (nil? (mcp/snapshot-problem conn)))
    (sizes config system :repl)
    (section "system prompt")
    (println system)
    (println)
    (prompt-checks run :repl)

    (eval-calls call)

    (section "list_nrepl_ports")
    (call "list_nrepl_ports" {:explanation "Which REPLs are there?"})

    (section "harness read, then a harness edit that leaves describe unclosed")
    (call "read" {:path "src/rules/engine.clj" :offset 73 :limit 10})
    (call "edit" {:path "src/rules/engine.clj"
                  :oldText "      :exists (str p \" exists\"))))"
                  :newText "      :between (str p \" between \" (first args) \" and \" (second args))\n      :exists (str p \" exists\")"})
    (call "clojure_eval" {:code "(require 'rules.engine :reload)"})
    (section "paren_repair")
    (call "paren_repair" {:file_path (str ws "/src/rules/engine.clj")})
    (call "clojure_eval" {:code "(require 'rules.engine :reload)\n(rules.engine/describe [:between [:user :age] 18 65])"})
    (call "paren_repair" {:file_path "src/rules/engine.clj"})
    (call "paren_repair" {:file_path "AGENTS.md"})
    (call "write" {:path "src/rules/tangle.clj" :content "(ns rules.tangle)\n\n(defn a [x]\n  (str \"never closed x))\n"})
    (call "paren_repair" {:file_path "src/rules/tangle.clj"})

    (section "harness bash next to the REPL")
    (call "bash" {:command "clojure -M:test 2>&1 | tail -4; ls -a"})
    (finish! run)))

;; ------------------------------------------------------------------------------- cmcp-full

(defn smoke-full []
  (banner "cmcp-full: clojure-mcp tools only")
  (let [{:keys [config ctx ws init-ms system] :as run} (start-config! "cmcp-full")
        call (caller config ctx)
        conn (:mcp ctx)
        f (str ws "/src/rules/engine.clj")]
    (println (format ":init took %.0f ms; nREPL up after %.0f ms, clojure-mcp ready %.0f ms later"
                     init-ms (:nrepl-ms (:timing @conn)) (:server-ms (:timing @conn))))
    (println "nREPL:      " (str/join " " (get-in @conn [:nrepl :child :cmd])))
    (println "clojure-mcp:" (str/join " " (get-in @conn [:server :child :cmd])))
    (println "extra environment of clojure-mcp:" (pr-str (:server-env @conn)))
    (check "the server reports exactly the snapshot the configuration was built from" (nil? (mcp/snapshot-problem conn)))
    (sizes config system :full)
    (section "system prompt")
    (println system)
    (println)
    (prompt-checks run :full)

    (eval-calls call)

    (section "an edit before the file was read")
    (call "clojure_edit" {:file_path f :form_identifier "path-str" :form_type "defn-" :operation "replace"
                          :content "(defn- path-str [path]\n  (str/join \".\" (map str path)))"})

    (section "read_file")
    (call "read_file" {:path "src/rules/engine.clj"} :show 2500)
    (call "read_file" {:path f :name_pattern "describe|path-str"} :show 2500)
    (call "read_file" {:path f :collapsed false :line_offset 72 :limit 12})
    (call "read_file" {:path "/etc/passwd"})

    (section "clojure_edit: replace one function")
    (call "clojure_edit" {:file_path f :form_identifier "describe" :form_type "defn" :operation "replace"
                          :content (str "(defn describe\n"
                                        "  \"Returns a one-line description of a leaf rule, e.g. \\\"user.age >= 18\\\".\"\n"
                                        "  [[op path & args]]\n"
                                        "  (let [p (path-str path)]\n"
                                        "    (case op\n"
                                        "      := (str p \" = \" (pr-str (first args)))\n"
                                        "      :!= (str p \" != \" (pr-str (first args)))\n"
                                        "      (:> :>= :< :<=) (str p \" \" (name op) \" \" (first args))\n"
                                        "      :between (str p \" between \" (first args) \" and \" (second args))\n"
                                        "      :matches (str p \" matches /\" (first args) \"/\")\n"
                                        "      :exists (str p \" exists\"))))")})
    (call "clojure_eval" {:code "(require 'rules.engine :reload)\n(rules.engine/describe [:between [:user :age] 18 65])"})

    (section "clojure_edit: content with unbalanced parentheses")
    (call "clojure_edit" {:file_path f :form_identifier "path-str" :form_type "defn-" :operation "replace"
                          :content "(defn- path-str\n  [path]\n  (str/join \".\" (map #(if (keyword? %) (name %) (str %))) path)))"})
    (call "clojure_edit" {:file_path f :form_identifier "path-str" :form_type "defn-" :operation "replace"
                          :content "(defn- path-str\n  \"Dotted form of a path.\"\n  [path]\n  (str/join \".\" (map #(if (keyword? %) (name %) (str %)) path)"})
    (call "clojure_edit" {:file_path f :form_identifier "path-str" :form_type "defn-" :operation "replace"
                          :content "(defn- path-str\n  \"Dotted form of a path.\n  [path]\n  (str/join \".\" (map str path)))"})
    (call "clojure_edit" {:file_path f :form_identifier "no-such-fn" :form_type "defn" :operation "replace"
                          :content "(defn no-such-fn [] nil)"})

    (section "file_edit: replacement text with unbalanced parentheses")
    (call "file_edit" {:file_path f
                       :old_string "      :exists (str p \" exists\"))))"
                       :new_string "      :exists (str p \" is present\")"})
    (call "clojure_eval" {:code "(require 'rules.engine :reload)\n(rules.engine/describe [:exists [:user :name]])"})
    (section "file_edit: replacement text that loses a string quote")
    (call "file_edit" {:file_path f
                       :old_string "(str p \" is present\")"
                       :new_string "(str p \" exists)"})
    (call "clojure_eval" {:code "(require 'rules.engine :reload)"})
    (call "file_edit" {:file_path f
                       :old_string "(str p \" exists)"
                       :new_string "(str p \" exists\")"})
    (call "clojure_eval" {:code "(require 'rules.engine :reload)\n(rules.engine/describe [:exists [:user :name]])"})
    (call "file_edit" {:file_path f :old_string "(str p \" was never there\")" :new_string "x"})

    (section "clojure_edit_replace_sexp and file_write")
    (call "clojure_edit_replace_sexp" {:file_path f :match_form "(str p \" exists\")" :new_form "(str p \" exists\" \"\")"})
    (call "clojure_edit_replace_sexp" {:file_path f :match_form "(str p \" exists\" \"\")" :new_form "(str p \" exists\""})
    (call "file_write" {:file_path (str ws "/src/rules/extra.clj")
                        :content "(ns rules.extra)\n\n(defn twice [x]\n      (* 2 x)\n\n(defn thrice [x] (* 3 x))\n"})

    (section "bash; a file broken from outside; paren_repair")
    (call "bash" {:command "clojure -M:test 2>&1 | tail -4"})
    (call "bash" {:command "cat /etc/hostname"})
    (call "bash" {:command "ls src > /dev/null && echo listed"})
    (call "bash" {:command "ls src 2>/dev/null | wc -l; exit 3"})
    (let [r (call "bash" {:command "seq 1 5000"} :show 160)]
      (println "  (the command printed 23893 characters; the result has" (count (:text r)) ")"))
    (call "bash" {:command "printf '(ns rules.tangle)\\n\\n(defn a [x]\\n  (let [y (inc x)]\\n    (* y 2))\\n\\n(defn b [x]\\n  (if (pos? x)\\n    :pos\\n    :neg))\\n\\n(defn c [] [1 2 3)\\n' > src/rules/tangle.clj"})
    (call "clojure_eval" {:code "(require 'rules.tangle :reload)"})
    (call "read_file" {:path "src/rules/tangle.clj"})
    (call "read_file" {:path "src/rules/tangle.clj" :collapsed false})
    (call "clojure_edit" {:file_path "src/rules/tangle.clj" :form_identifier "c" :form_type "defn" :operation "replace"
                          :content "(defn c [] [1 2 3])"})
    (call "paren_repair" {:file_path (str ws "/src/rules/tangle.clj")})
    (call "clojure_eval" {:code "(require 'rules.tangle :reload)\n[(rules.tangle/a 1) (rules.tangle/b 1) (rules.tangle/c)]"})
    (call "paren_repair" {:file_path "src/rules/tangle.clj"})

    (section "the other tools, one call each")
    (call "grep" {:pattern "defn-? " :include "*.clj"})
    (call "glob_files" {:pattern "**/*.clj"})
    (call "clojure_inspect_project" {:explanation "overview"} :show 900)
    (call "list_nrepl_ports" {:explanation "Which REPLs are there?"})
    (call "deps_list" {})
    (call "deps_grep" {:pattern "defn join" :library "org.clojure/clojure" :type "clj"})
    (call "deps_read" {:file_path (str (sb/home worker) "/.m2/repository/org/clojure/clojure/1.12.3/clojure-1.12.3.jar:clojure/string.clj")
                       :offset 8 :limit 4})
    (call "scratch_pad" {:op "set_path" :path ["tasks"] :value [{:task "add operators" :done false}] :explanation "plan"})
    (call "scratch_pad" {:op "get_path" :path ["tasks"] :explanation "read back"})
    (println "\nduring the run: clojure-mcp's files in the workspace:"
             (pr-str (sort (map #(str (fs/relativize ws %)) (fs/glob ws ".clojure-mcp/**" {:hidden true})))))
    (finish! run)))

;; ------------------------------------------------------------------------------- faults

(defn smoke-faults []
  (banner "faults: dead and unresponsive processes (cmcp-repl, harness limit per call lowered to 5 s)")
  (let [{:keys [config ctx] :as run} (start-config! "cmcp-repl" (mcp/init :repl {:call-timeout-s 5}))
        call (caller config ctx)
        conn (:mcp ctx)
        kill! (fn [sig k] (p/shell {:continue true} "kill" (str "-" sig) (str (get-in @conn [k :child :pid]))))]
    (call "clojure_eval" {:code "(def answer 42)"})
    (section "the clojure-mcp process is killed between two calls")
    (kill! "KILL" :server) (Thread/sleep 300)
    (let [r (call "clojure_eval" {:code "answer"})]
      (check "the call fails with a normal tool result" (and (:error? r) (= :server-gone (get-in r [:meta :mcp-failure])))))
    (let [r (call "clojure_eval" {:code "answer"})]
      (check "the next call works, REPL state kept" (and (not (:error? r)) (str/includes? (:text r) "=> 42"))))
    (section "the nREPL process is killed between two calls")
    (kill! "KILL" :nrepl) (Thread/sleep 300)
    (let [r (call "clojure_eval" {:code "answer"})]
      (check "the call fails with a normal tool result" (and (:error? r) (= :nrepl-gone (get-in r [:meta :mcp-failure])))))
    (let [r (call "clojure_eval" {:code "(def answer 43) answer"})]
      (check "the next call works on a new REPL" (and (not (:error? r)) (str/includes? (:text r) "=> 43"))))
    (section "the REPL process exits during an evaluation")
    (call "clojure_eval" {:code "(System/exit 0)"})
    (let [r (call "clojure_eval" {:code "(+ 1 1)"})]
      (check "the call after it fails with a normal tool result" (:error? r)))
    (let [r (call "clojure_eval" {:code "(+ 1 1)"})]
      (check "the next call works" (and (not (:error? r)) (str/includes? (:text r) "=> 2"))))
    (section "clojure-mcp does not answer (process frozen with SIGSTOP)")
    (kill! "STOP" :server)
    (let [t0 (System/nanoTime)
          r (call "paren_repair" {:file_path "src/rules/engine.clj"})
          s (/ (- (System/nanoTime) t0) 1e9)]
      (check "the call fails with a normal tool result" (and (:error? r) (= :timeout (get-in r [:meta :mcp-failure]))))
      (check "and returns soon after the limit" (< s 25) (format "%.1f s" s)))
    (let [r (call "clojure_eval" {:code "(+ 2 2)"})]
      (check "the next call works" (and (not (:error? r)) (str/includes? (:text r) "=> 4"))))
    (println "restarts in this session:" (:restarts @conn))
    (finish! run)
    (section "a call after :done")
    (let [r (call "clojure_eval" {:code "(+ 1 1)"})]
      (check "fails with a normal tool result" (and (:error? r) (= :stopped (get-in r [:meta :mcp-failure])))))))

;; ------------------------------------------------------------------------------- main

(sb/ensure-user! worker)

(if (:snapshot cli)
  (let [t (first (task/select-tasks {:ids task-id}))]
    (doseq [profile [:repl :full]]
      (let [ws (task/materialize! t worker)
            conn (mcp/start! {:ws ws :worker worker} profile)]
        (try
          (println (name profile) "->" (mcp/write-snapshot! conn) (str "(" (count (:tools @conn)) " tools)"))
          (finally (mcp/stop! conn))))))
  (let [only (:only cli)
        part (fn [id f]
               (when (contains? #{nil id} only)
                 (try (f)
                      (catch Exception e
                        (check (str id " ran to its end") false (str (class e) ": " (ex-message e))))
                      ;; whatever happened, nothing of the configuration keeps running
                      (finally (some-> @started mcp/stop!)))))]
    (println "worker" worker "(" (sb/user worker) "), task" task-id ", clojure-mcp" (pr-str mcp/coord))
    (part "cmcp-repl" smoke-repl)
    (part "cmcp-full" smoke-full)
    (part "faults" smoke-faults)
    (banner (if (empty? @failures)
              "smoke test passed"
              (str "smoke test FAILED: " (str/join "; " @failures))))
    (when (seq @failures) (System/exit 1))))
