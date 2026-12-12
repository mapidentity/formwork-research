(ns bench.tools.mcp
  "clojure-mcp (bhauman/clojure-mcp, release v0.7.0) as a tool provider for the harness.

   The harness plays the MCP host. For every run it starts, as the sandbox user and with the
   workspace as working directory,

     1. an nREPL server with the project's classpath (including the :test alias), and
     2. the clojure-mcp server (stdio transport), connected to that nREPL port,

   and talks JSON-RPC 2.0 to the server over its stdin/stdout: `initialize`,
   `notifications/initialized`, `tools/list`, `tools/call`, one JSON message per line, as the
   MCP stdio transport specifies.

   The agent sees the server's tools unchanged: name, description and input schema are the
   server's, a tool result is the server's text content. Because a configuration is static
   data (`bench.configs`) while the tool list is only known once a server runs, the tool
   definitions are kept as snapshots taken from a live server (resources/clojure_mcp/*.json,
   written by `write-snapshot!`) and every start checks that the running server reports exactly
   the snapshot; a difference aborts the run.

   Nothing of clojure-mcp ever runs as root: root only downloads the dependencies into the
   shared caches (`prefetch!`, `clojure -P`). clojure-mcp is run from the pinned git tag via
   tools.deps, never from a local checkout.

   Profiles
     :repl  `:config-profile :repl` - clojure_eval, list_nrepl_ports, paren_repair
            (what the clojure-mcp README recommends today, next to the host's own tools)
     :full  no profile - the classic full toolkit, minus the sub-agent tools that need model
            API keys (`excluded-agent-tools`)"
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [bench.paths :as paths]
            [bench.sandbox :as sb]
            [bench.tools.core :as core]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

;; ---------------------------------------------------------------- what is run

(def lib 'io.github.bhauman/clojure-mcp)

(def coord
  "The pinned release. :git/sha is the commit the annotated tag v0.7.0 points to
   (`git ls-remote https://github.com/bhauman/clojure-mcp.git 'refs/tags/v0.7.0*'`)."
  {:git/tag "v0.7.0" :git/sha "bbb0a9f37fd5423d62a66d0b7efaf724993a4e64"})

(def support-dir (str sb/cache-root "/clojure-mcp"))

(def config-file
  "The server's project configuration, kept outside the workspace and empty: clojure-mcp's
   defaults apply (file tools confined to the project directory, cljfmt on, write guard on).
   Passing it as :config-file also makes the server ignore a .clojure-mcp/config.edn inside
   the workspace."
  (str support-dir "/config.edn"))

(def lib-dir (str sb/gitlibs-dir "/libs/" lib "/" (:git/sha coord)))

(def snapshot-dir (paths/path "bench/resources/clojure_mcp"))

(def excluded-agent-tools
  "Tools of the full toolkit that cannot work in the benchmark: each one is an LLM sub-agent
   that calls a model API with ANTHROPIC_API_KEY / OPENAI_API_KEY / GEMINI_API_KEY, and the
   sandbox has no such key (and must not have one)."
  [:dispatch_agent :architect :code_critique :clojure_edit_agent])

(def profiles
  {:repl {:server-args [":config-profile" ":repl"]}
   :full {:server-args [":remove-tools" (pr-str excluded-agent-tools)]
          ;; deps_list / deps_grep / deps_read only recognise jars below ~/.m2/repository
          :home-maven-repo? true}})

(def default-opts
  {:call-timeout-s 180        ; how long the harness waits for the answer to one tool call
   :max-call-timeout-s 330    ; upper bound when a call asks for a longer server-side timeout
   :startup-timeout-s 120     ; for each of the two processes
   :nrepl-aliases [:test]     ; project aliases on the REPL's classpath
   ;; On Java 21+ nREPL can only stop a running evaluation when its JVMTI agent may attach to
   ;; its own JVM (nREPL docs, "Interrupts"); clojure_eval's timeout relies on that.
   :nrepl-jvm-opts ["-Djdk.attach.allowAttachSelf"]
   :restart? true             ; restart dead / unresponsive processes (the failing call still fails)
   :max-restarts 5})

(def server-deps
  "`clojure -Sdeps <this> -T:bench/cmcp start ...` is `clojure -Tmcp start ...` of the README
   with the tool coordinate given inline instead of in ~/.clojure/tools/mcp.edn."
  {:aliases {:bench/cmcp {:replace-deps {lib coord}
                          :ns-default 'clojure-mcp.main}}})

(defonce ^:private nrepl-version* (atom nil))

(defn nrepl-version
  "The nREPL version clojure-mcp itself depends on, read from the deps.edn of the pinned tag."
  []
  (or @nrepl-version*
      (let [f (str lib-dir "/deps.edn")
            v (when (fs/exists? f)
                (get-in (edn/read-string (slurp f)) [:deps 'nrepl/nrepl :mvn/version]))]
        (when-not v
          (throw (ex-info (str "Cannot read clojure-mcp's nREPL version from " f
                               " (run bench.tools.mcp/prefetch! first)") {})))
        (reset! nrepl-version* v))))

(defn nrepl-deps [jvm-opts]
  {:aliases {:bench/nrepl (cond-> {:extra-deps {'nrepl/nrepl {:mvn/version (nrepl-version)}}
                                   :main-opts ["-m" "nrepl.cmdline"]}
                            (seq jvm-opts) (assoc :jvm-opts (vec jvm-opts)))}})

(defn- edn-str [x]
  (binding [*print-namespace-maps* false] (pr-str x)))

(defn nrepl-cmd
  "The project's own classpath plus the project aliases in :nrepl-aliases plus nREPL. The extra
   alias comes last so that its :main-opts win over those of the project's :test alias (a test
   runner)."
  [{:keys [nrepl-aliases nrepl-jvm-opts]}]
  ["clojure" "-Sdeps" (edn-str (nrepl-deps nrepl-jvm-opts))
   (str "-M" (str/join (map str nrepl-aliases)) ":bench/nrepl")])

(defn server-cmd [profile port]
  (into ["clojure" "-Sdeps" (edn-str server-deps) "-T:bench/cmcp" "start"
         ":port" (str port)
         ":config-file" (pr-str config-file)]
        (:server-args (or (profiles profile)
                          (throw (ex-info (str "Unknown clojure-mcp profile: " profile) {}))))))

;; ---------------------------------------------------------------- dependency download (root)

(defonce ^:private prefetch-lock (Object.))

(defn- prefetch-marker [] (str support-dir "/prefetched.edn"))

(defn- root-clojure!
  "Runs the Clojure CLI as root with the shared caches. Only used with -P (download, cache the
   classpath, execute nothing)."
  [& args]
  (let [dir (str support-dir "/prefetch")
        _ (fs/create-dirs dir)
        r (apply p/shell {:dir dir :out :string :err :string :continue true
                          :extra-env {"GITLIBS" sb/gitlibs-dir}}
                 "flock" (str support-dir "/.lock") "clojure" args)]
    (when-not (zero? (:exit r))
      (throw (ex-info (str "Dependency download failed: clojure " (str/join " " args) "\n" (:out r) (:err r)) {})))
    r))

(defn prefetch!
  "As root: downloads clojure-mcp at the pinned tag, its dependencies and nREPL into the shared
   caches the sandbox users read from, and writes the (empty) server configuration."
  []
  (locking prefetch-lock
    (fs/create-dirs support-dir)
    (root-clojure! "-Sdeps" (edn-str (assoc server-deps :mvn/local-repo sb/m2-dir)) "-P" "-T:bench/cmcp")
    (root-clojure! "-Sdeps" (edn-str {:mvn/local-repo sb/m2-dir
                                      :deps {'nrepl/nrepl {:mvn/version (nrepl-version)}}})
                   "-P")
    (spit config-file "{}\n")
    (spit (prefetch-marker) (pr-str {:lib lib :coord coord :nrepl (nrepl-version)}))
    (doseq [d [sb/m2-dir sb/gitlibs-dir support-dir]]
      (p/shell {:out :string :err :string :continue true} "chmod" "-R" "a+rX" d))
    {:lib lib :coord coord :nrepl (nrepl-version)}))

(defn ensure-prefetched! []
  (locking prefetch-lock
    (let [have (try (edn/read-string (slurp (prefetch-marker))) (catch Exception _ nil))]
      (when-not (and (= coord (:coord have)) (fs/exists? lib-dir) (fs/exists? config-file))
        (prefetch!)))))

;; ---------------------------------------------------------------- child processes

(defn- now-ms [] (/ (System/nanoTime) 1e6))

(defn- daemon! [f]
  (doto (Thread. ^Runnable f) (.setDaemon true) (.start)))

(def ^:private tail-chars 8000)

(defn- drain!
  "Reads a stream to its end, keeping only the last few thousand characters (diagnostics).
   A child whose output nobody reads blocks as soon as the pipe is full."
  [in tail]
  (daemon!
   (fn []
     (try
       (let [buf (byte-array 8192)]
         (loop []
           (let [n (.read ^java.io.InputStream in buf)]
             (when (pos? n)
               (swap! tail (fn [s]
                             (let [s (str s (String. buf 0 n "UTF-8"))]
                               (if (> (count s) tail-chars) (subs s (- (count s) tail-chars)) s))))
               (recur)))))
       (catch Exception _ nil)))))

(defn- spawn!
  "Starts `cmd` as the worker's user in `dir`, as leader of a new session and process group
   (setsid does not fork here, so the child's pid is the group id): everything the child
   starts can be killed with it."
  [worker dir cmd {:keys [env] :as opts}]
  (let [u (sb/user worker)
        env (merge (sb/env-for worker) env)
        proc (apply p/process (merge {:dir (str dir) :shutdown p/destroy-tree}
                                     (dissoc opts :env)
                                     {:env env})
                    "setsid" "setpriv" "--reuid" u "--regid" u "--init-groups" cmd)]
    {:proc proc :pid (.pid (:proc proc)) :user u :cmd (vec cmd) :env env}))

(defn- alive? [child]
  (boolean (and child (p/alive? (:proc child)))))

(defn- group-running? [{:keys [pid user]}]
  (zero? (:exit (p/shell {:out :string :err :string :continue true} "pgrep" "-g" (str pid) "-u" user))))

(defn- signal-group! [{:keys [pid user]} sig]
  ;; -g and -u must both match: only processes of this worker's user are ever signalled
  (p/shell {:out :string :err :string :continue true} "pkill" (str "-" sig) "-g" (str pid) "-u" user))

(defn- kill-child!
  "Terminates the child and everything in its process group: TERM, then KILL after 3 s."
  [child]
  (when child
    (let [wait (fn [ms] (loop [left ms]
                          (when (and (pos? left) (group-running? child))
                            (Thread/sleep 100)
                            (recur (- left 100)))))]
      (signal-group! child "TERM")
      (wait 3000)
      (when (group-running? child)
        (signal-group! child "KILL")
        (wait 3000))
      (try (p/destroy-tree (:proc child)) (catch Exception _ nil))
      (doseq [k [:in :out :err]]
        (try (some-> (get (:proc child) k) (.close)) (catch Exception _ nil)))
      (not (group-running? child)))))

;; ---------------------------------------------------------------- JSON-RPC 2.0 over stdio

(defn- note! [client entry]
  (swap! (:notes client) (fn [v] (vec (take-last 50 (conj v entry))))))

(defn- send!
  "Writes one message as one line. Returns false (and marks the client dead) when the server's
   stdin is gone."
  [{:keys [writer lock dead]} msg]
  (locking lock
    (try
      (.write ^java.io.Writer writer (str (json/generate-string msg) "\n"))
      (.flush ^java.io.Writer writer)
      true
      (catch Exception e
        (compare-and-set! dead nil (str "writing to the server failed: " (ex-message e)))
        false))))

(defn- handle-line! [{:keys [pending] :as client} line]
  (let [msg (try (json/parse-string line true) (catch Exception _ nil))]
    (cond
      (not (map? msg))
      (when-not (str/blank? line)
        (note! client {:non-json (subs line 0 (min 300 (count line)))}))

      ;; a response to one of our requests
      (and (contains? msg :id) (not (:method msg)))
      (when (number? (:id msg))
        (let [id (long (:id msg))]
          (when-let [pr (get @pending id)]
            (swap! pending dissoc id)
            (deliver pr (if (contains? msg :error) {:error (:error msg)} {:result (:result msg)})))))

      ;; a request from the server: this client offers no capabilities
      (contains? msg :id)
      (send! client (if (= "ping" (:method msg))
                      {:jsonrpc "2.0" :id (:id msg) :result {}}
                      {:jsonrpc "2.0" :id (:id msg)
                       :error {:code -32601 :message (str "Method not found: " (:method msg))}}))

      :else
      (note! client {:notification (:method msg)}))))

(defn- client!
  "Attaches a JSON-RPC client to a child process that speaks MCP on stdin/stdout."
  [child]
  (let [proc (:proc child)
        client {:child child
                :writer (io/writer (:in proc) :encoding "UTF-8")
                :pending (atom {})
                :ids (atom 0)
                :dead (atom nil)
                :err-tail (atom "")
                :notes (atom [])
                :lock (Object.)}]
    (drain! (:err proc) (:err-tail client))
    (daemon!
     (fn []
       (try
         (with-open [r (io/reader (:out proc) :encoding "UTF-8")]
           (loop []
             (when-let [line (.readLine ^java.io.BufferedReader r)]
               (handle-line! client line)
               (recur))))
         (catch Exception _ nil))
       (compare-and-set! (:dead client) nil "the server closed its output")
       (doseq [[_ pr] @(:pending client)] (deliver pr {:dead true}))))
    client))

(defn request!
  "Sends a request and waits for its response. Never throws and never waits longer than
   `timeout-ms`. Returns {:result m} | {:error {:code n :message s}} | {:timeout true} |
   {:dead true}."
  [{:keys [child pending ids dead] :as client} method params timeout-ms]
  (if @dead
    {:dead true}
    (let [id (long (swap! ids inc))
          pr (promise)
          t0 (now-ms)]
      (swap! pending assoc id pr)
      (if-not (send! client (cond-> {:jsonrpc "2.0" :id id :method method} params (assoc :params params)))
        (do (swap! pending dissoc id) {:dead true})
        (loop []
          (let [left (- timeout-ms (- (now-ms) t0))
                r (deref pr (max 1 (min 500 (long left))) ::waiting)]
            (cond
              (not= ::waiting r) r

              (or @dead (not (alive? child)))
              ;; the reader thread may still be delivering the last lines
              (let [r (deref pr 500 ::waiting)]
                (swap! pending dissoc id)
                (if (= ::waiting r) {:dead true} r))

              (<= left 0)
              (do (swap! pending dissoc id)
                  (send! client {:jsonrpc "2.0" :method "notifications/cancelled"
                                 :params {:requestId id :reason "timeout"}})
                  {:timeout true})

              :else (recur))))))))

(def protocol-version "2025-06-18")

(defn- handshake! [client timeout-ms]
  (let [r (request! client "initialize"
                    {:protocolVersion protocol-version
                     :capabilities {}
                     :clientInfo {:name "bench-harness" :version "1"}}
                    timeout-ms)]
    (when (:result r)
      (send! client {:jsonrpc "2.0" :method "notifications/initialized"}))
    r))

(defn- list-tools! [client timeout-ms]
  (loop [cursor nil, acc []]
    (let [r (request! client "tools/list" (if cursor {:cursor cursor} {}) timeout-ms)]
      (if-let [res (:result r)]
        (let [acc (into acc (:tools res))]
          (if-let [c (:nextCursor res)] (recur c acc) {:tools acc}))
        r))))

(defn- describe-failure [r]
  (cond (:timeout r) "no answer in time"
        (:dead r) "the process exited"
        (:error r) (str "error " (get-in r [:error :code]) ": " (get-in r [:error :message]))
        :else (pr-str r)))

;; ---------------------------------------------------------------- starting and stopping

(defn- tail-of [s]
  (let [s (str/trim (str s))]
    (if (str/blank? s) "(no output)" s)))

(defn- start-nrepl!
  "Starts the project's nREPL server and waits for the .nrepl-port file it writes into the
   workspace. Returns {:child :port :out-tail :ms} or {:error text}."
  [{:keys [ws worker opts]}]
  (let [port-file (str (fs/path ws ".nrepl-port"))
        _ (fs/delete-if-exists port-file)
        t0 (now-ms)
        child (spawn! worker ws (nrepl-cmd opts) {:err :out})
        out-tail (atom "")
        limit (* 1000 (:startup-timeout-s opts))]
    (try (.close (:in (:proc child))) (catch Exception _ nil))
    (drain! (:out (:proc child)) out-tail)
    (loop []
      (let [port (try (parse-long (str/trim (slurp port-file))) (catch Exception _ nil))]
        (cond
          port {:child child :port port :out-tail out-tail :ms (- (now-ms) t0)}

          (not (alive? child))
          (do (Thread/sleep 200)
              (kill-child! child)
              {:error (str "The nREPL server exited during startup:\n" (tail-of @out-tail))})

          (> (- (now-ms) t0) limit)
          (do (kill-child! child)
              {:error (str "The nREPL server did not start within " (:startup-timeout-s opts) " seconds:\n"
                           (tail-of @out-tail))})

          :else (do (Thread/sleep 50) (recur)))))))

(defn- start-server!
  "Starts clojure-mcp connected to `port`, completes the MCP handshake and fetches the tool
   list. Returns {:child :client :info :instructions :tools :ms} or {:error text}."
  [{:keys [ws worker profile opts server-env]} port]
  (let [t0 (now-ms)
        child (spawn! worker ws (server-cmd profile port) {:env server-env})
        client (client! child)
        limit (* 1000 (:startup-timeout-s opts))
        fail (fn [what r]
               (kill-child! child)
               {:error (str "clojure-mcp " what ": " (describe-failure r) "\n" (tail-of @(:err-tail client)))})
        init (handshake! client limit)]
    (if-not (:result init)
      (fail "did not complete the MCP handshake" init)
      (let [t1 (now-ms)
            listed (list-tools! client limit)]
        (if-not (:tools listed)
          (fail "did not list its tools" listed)
          {:child child
           :client client
           :info (select-keys (:result init) [:protocolVersion :serverInfo :capabilities])
           :instructions (:instructions (:result init))
           :tools (:tools listed)
           :ms (- (now-ms) t0)
           :handshake-ms (- t1 t0)})))))

(def ^:private clj-config-name ".clojure-cmcp")

(defn- sq [s] (str "'" (str/replace (str s) "'" "'\\''") "'"))

(defn- as-user!
  "File housekeeping in the worker's home and workspace is done as the worker's user, never as
   root: these directories are writable by code the model runs."
  [worker cmd]
  (sb/exec! {:worker worker :dir (sb/home worker) :cmd cmd :timeout-s 60}))

(defn- remove-server-files!
  "Removes what nREPL and clojure-mcp leave behind: the port file, clojure-mcp's own
   directories in the workspace (scratch pad) and in the user's home (downloaded sources),
   what `prepare-home!` created, and the JVMs' entries in /tmp (nREPL unpacks its native
   agent there when it has to stop a thread)."
  [{:keys [ws worker keep-dot-dir?]}]
  (as-user! worker
            (str "rm -f " (sq (str ws "/.nrepl-port")) "; "
                 (when-not keep-dot-dir? (str "rm -rf " (sq (str ws "/.clojure-mcp")) "; "))
                 "rm -rf .clojure-mcp " clj-config-name "; "
                 "if [ \"$(readlink .m2/repository)\" = " (sq sb/m2-dir) " ]; then rm -f .m2/repository; rmdir .m2; fi; "
                 "find /tmp -xdev -mindepth 1 -maxdepth 1 -user \"$USER\" \\( -name 'nrepl*' -o -name 'hsperfdata_*' \\)"
                 " -exec rm -rf {} + 2>/dev/null; true")))

(defn- prepare-home!
  "clojure-mcp's deps_list, deps_grep and deps_read recognise a dependency only by a jar path
   below ~/.m2/repository, Maven's default location, while the sandbox users take their jars
   from the shared read-only repository (:mvn/local-repo in ~/.clojure/deps.edn). For a
   profile with these tools, ~/.m2/repository is made a link to the shared repository and the
   server process gets a Clojure CLI user configuration (CLJ_CONFIG) without :mvn/local-repo,
   so that the `clojure -Spath` the tools run names the same jars by their conventional path.
   Returns the extra environment of the server process."
  [{:keys [worker profile]}]
  (when (:home-maven-repo? (profiles profile))
    (let [r (as-user! worker
                      (str "rm -rf .m2 " clj-config-name " && mkdir .m2 " clj-config-name
                           " && ln -s " (sq sb/m2-dir) " .m2/repository"
                           " && echo '{}' > " clj-config-name "/deps.edn"))]
      (when-not (zero? (:exit r))
        (throw (ex-info (str "Cannot prepare " (sb/home worker) " for clojure-mcp: " (:out r)) {})))
      {"CLJ_CONFIG" (str (sb/home worker) "/" clj-config-name)})))

(defn- stop-processes! [conn]
  (let [{:keys [server nrepl]} @conn
        a (kill-child! (:child server))
        b (kill-child! (:child nrepl))]
    (swap! conn dissoc :server :nrepl)
    (and (not= false a) (not= false b))))

(defn- start-server-into! [conn port]
  (let [s (start-server! @conn port)]
    (if (:error s)
      s
      (do (swap! conn assoc :server s) s))))

(defn- start-all!
  "nREPL first, then the server. On failure nothing is left running."
  [conn]
  (let [n (start-nrepl! @conn)]
    (if (:error n)
      n
      (do (swap! conn assoc :nrepl n)
          (let [s (start-server-into! conn (:port n))]
            (when (:error s) (stop-processes! conn))
            s)))))

(defn start!
  "Starts nREPL and clojure-mcp for a workspace. Returns a connection (an atom); throws when
   one of the two cannot be started. `ctx` needs :ws and :worker."
  ([ctx profile] (start! ctx profile nil))
  ([{:keys [ws worker]} profile opts]
   (ensure-prefetched!)
   (let [conn (atom {:ws (str ws) :worker worker :profile profile
                     :opts (merge default-opts opts)
                     :keep-dot-dir? (fs/exists? (fs/path ws ".clojure-mcp"))
                     :restarts 0
                     :lock (Object.)})
         _ (remove-server-files! @conn)
         _ (swap! conn assoc :server-env (prepare-home! @conn))
         t0 (now-ms)
         r (start-all! conn)]
     (when (:error r)
       (remove-server-files! @conn)
       (throw (ex-info (:error r) {:profile profile :ws (str ws)})))
     (swap! conn assoc
            :tools (:tools r)
            :instructions (:instructions r)
            :timing {:nrepl-ms (get-in @conn [:nrepl :ms])
                     :server-ms (:ms r)
                     :handshake-ms (:handshake-ms r)
                     :total-ms (- (now-ms) t0)})
     conn)))

(defn conn-of [x]
  (if (map? x) (:mcp x) x))

(defn stop!
  "Kills both processes (and whatever they started) and removes their files from the
   workspace. Accepts a run context or a connection; safe to call twice. Returns true when no
   process of the two groups is left."
  [ctx-or-conn]
  (when-let [conn (conn-of ctx-or-conn)]
    (let [lock (:lock @conn)]       ; one lock object per connection, created in start!
      (locking lock
        (swap! conn assoc :stopped? true)
        (let [clean? (stop-processes! conn)]
          (remove-server-files! @conn)
          clean?)))))

;; ---------------------------------------------------------------- snapshots of the tool list

(defn- signature
  "What the model sees of a tool."
  [tools]
  (mapv #(select-keys % [:name :description :inputSchema]) tools))

(defn snapshot-file [profile]
  (str snapshot-dir "/" (name profile) ".json"))

(defn load-snapshot
  "The recorded server answers for a profile, or nil when there is none for the pinned release."
  [profile]
  (let [f (snapshot-file profile)
        s (try (json/parse-string (slurp f) true) (catch Exception _ nil))]
    (when (= (:git/sha coord) (get-in s [:clojure-mcp :sha]))
      s)))

(defn write-snapshot!
  "Records what a running server reports (tools/list and the instructions of `initialize`)."
  [conn]
  (let [{:keys [profile tools instructions server]} @conn
        f (snapshot-file profile)]
    (fs/create-dirs snapshot-dir)
    (spit f (json/generate-string
             {:clojure-mcp {:lib (str lib) :tag (:git/tag coord) :sha (:git/sha coord)}
              :profile (name profile)
              :server-args (:server-args (profiles profile))
              :server-info (get-in server [:info :serverInfo])
              :protocol-version (get-in server [:info :protocolVersion])
              :instructions instructions
              :tools (mapv #(select-keys % [:name :description :inputSchema :annotations]) tools)}
             {:pretty true}))
    f))

(defn snapshot-problem
  "nil when the running server reports exactly the snapshot, else a description of the
   difference."
  [conn]
  (let [{:keys [profile tools instructions]} @conn
        snap (load-snapshot profile)
        live (signature tools)
        want (signature (:tools snap))]
    (cond
      (nil? snap)
      (str "No tool snapshot for clojure-mcp " (:git/tag coord) ", profile " (name profile) " ("
           (snapshot-file profile) "). Create it with: bb scripts/smoke_mcp.clj --snapshot")

      (not= (mapv :name want) (mapv :name live))
      (str "clojure-mcp reports other tools than the snapshot: " (pr-str (mapv :name live))
           " instead of " (pr-str (mapv :name want)))

      (not= want live)
      (str "clojure-mcp reports other tool definitions than the snapshot for: "
           (str/join ", " (keep (fn [[a b]] (when (not= a b) (:name a))) (map vector want live))))

      (not= (:instructions snap) instructions)
      "clojure-mcp reports other instructions than the snapshot")))

(defn instructions
  "The `instructions` of the server's initialize result (what an MCP host gives to the model)."
  [profile]
  (:instructions (load-snapshot profile)))

(defn summary
  "First sentence of a tool description on one line, for the tool list of the system prompt.
   For the harness's own single-line descriptions this is what bench.configs/generic-system
   prints; the server's descriptions are long and span lines."
  [description]
  (-> (str description)
      (str/split #"\.(\s|$)" 2)
      first
      (str/replace #"\s+" " ")
      str/trim))

;; ---------------------------------------------------------------- tool calls

(def ^:private server-timeouts
  "Tools with a timeout of their own: the harness has to wait a little longer than the server.
   clojure_eval gives up 60 s after its eval timeout (clojure-mcp.tools.eval.deadline)."
  {"bash" {:default-ms 180000 :grace-ms 15000}
   "clojure_eval" {:default-ms 20000 :grace-ms 75000}})

(defn call-timeout-ms [opts tool-name args]
  (let [{:keys [default-ms grace-ms]} (server-timeouts tool-name)
        asked (when (number? (:timeout_ms args)) (:timeout_ms args))
        own (or asked default-ms)
        base (* 1000 (:call-timeout-s opts))]
    (long (if own
            (min (max base (+ own (or grace-ms 75000)))
                 (max base (* 1000 (:max-call-timeout-s opts))))
            base))))

(def edit-tools
  "The server's tools that change files."
  #{"file_write" "file_edit" "clojure_edit" "clojure_edit_replace_sexp" "paren_repair"})

(defn- edit-kind [tool-name args]
  (case tool-name
    "file_write" :write
    "file_edit" :replace
    "clojure_edit" (if (= "replace" (:operation args)) :replace-form :insert-form)
    "clojure_edit_replace_sexp" :replace-sexp
    "paren_repair" :paren-repair))

(defn edit-failure
  "Classifies the error text of an editing tool, with the keywords of bench.tools.core and
   bench.tools.structural where the cause is the same."
  [text]
  (let [t (str text)]
    (condp re-find t
      #"modified since last read" :stale-read
      #"outside the allowed directories" :outside-project
      #"File not found|File does not exist|does not exist" :no-file
      #"String to replace not found|Could not find form|Failed to (replace|before|after) form" :no-match
      #"Found \d+ matches" :ambiguous
      #"No changes to make" :no-op
      #"Delimiter errors detected|Invalid Clojure code in" :new-code-unreadable
      #"Could not repair" :repair-failed
      #"Error parsing source" :file-unreadable
      #"Missing required parameter|is required|Empty old_string|must have a Clojure extension|Not a Clojure file|Invalid operation|is not supported|can not be a blank|must contain at least one" :bad-args
      #"^MCP error" :protocol-error
      :other)))

(defn- rel-path [ctx path]
  (when (and (string? path) (seq path))
    (try (core/rel ctx (core/resolve-path ctx path))
         (catch Exception _ path))))

(defn- result-meta
  "Instrumentation in the vocabulary of bench.tools.core and bench.tools.repl, so that the
   existing reports count edits, failed edits, file reads, shell calls and evaluations of
   clojure-mcp tools as well. `failure` is set when the call failed in the harness (server
   gone, no answer) and not in the tool."
  [ctx tool-name args text error? failure]
  (cond-> {:mcp true}
    failure
    (assoc :mcp-failure failure)

    (edit-tools tool-name)
    (merge {:edit true :edit-kind (edit-kind tool-name args) :file (rel-path ctx (:file_path args))}
           (when-let [c (or (:content args) (:new_string args) (:new_form args))] {:new-chars (count c)})
           (when-let [c (or (:old_string args) (:match_form args))] {:old-chars (count c)})
           (when error? {:edit-failed (if failure :server-failure (edit-failure text))}))

    (= "bash" tool-name)
    (merge {:bash true :out-chars (count text)
            :timed-out (boolean (re-find #"(?m)^Exit code: .*operation timed out" text))}
           (when-let [[_ n] (re-find #"(?m)^Exit code: (-?\d+)" text)] {:exit (parse-long n)}))

    (and (= "read_file" tool-name) (not error?))
    (assoc :read-file (rel-path ctx (:path args)))

    (= "clojure_eval" tool-name)
    (merge {:repl true}
           (when (and error? (not failure))
             (if (str/starts-with? text "Eval timed out")
               {:timed-out true}
               {:eval-error (or (second (re-find #"(?m)^class (\S+)\s*$" text)) true)})))))

(defn- content-text
  "The text content of a tool result; several parts are joined with newlines."
  [content]
  (str/join "\n"
            (for [{:keys [type text resource mimeType]} content]
              (cond
                (= "text" type) (str text)
                (and (= "resource" type) (:text resource)) (str (:text resource))
                :else (str "[" type " content" (when mimeType (str ", " mimeType)) " not shown]")))))

(defn- up?
  [{:keys [nrepl server]}]
  {:nrepl? (alive? (:child nrepl))
   :server? (and (alive? (:child server)) (nil? @(:dead (:client server))))})

(defn- recover!
  "Called when a process is gone or the server does not answer. Returns the text of the failed
   tool result. Restarts what is needed, unless that is switched off or used up."
  [conn reason detail]
  (let [{:keys [opts restarts]} @conn
        {:keys [nrepl?]} (up? @conn)
        all? (or (not nrepl?) (= :timeout reason))
        what (case reason
               :nrepl-gone "The project's nREPL server process was no longer running (it exited or was killed)."
               :server-gone "The clojure-mcp server process was no longer running (it exited or was killed)."
               :died "The clojure-mcp server process exited while handling this call."
               :timeout (str "The clojure-mcp server did not answer within " detail
                             " seconds, the harness limit for this call."))
        skipped (when (#{:nrepl-gone :server-gone} reason) " This call was not executed.")]
    (if-not (and (:restart? opts) (< restarts (:max-restarts opts)))
      (do (stop-processes! conn)
          (swap! conn assoc :gave-up? true)
          (str what " The clojure-mcp tools are not available for the rest of this session."))
      (do (swap! conn update :restarts inc)
          (let [port (get-in @conn [:nrepl :port])
                r (if all?
                    (do (stop-processes! conn) (start-all! conn))
                    (do (kill-child! (get-in @conn [:server :child]))
                        (swap! conn dissoc :server)
                        (start-server-into! conn port)))
                problem (or (:error r)
                            (when (not= (signature (:tools r)) (signature (:tools @conn)))
                              "the restarted server reports a different tool list"))]
            (if problem
              (do (stop-processes! conn)
                  (str what " Restarting failed: " problem skipped))
              (str what
                   (if all?
                     " A new nREPL server and a new clojure-mcp server have been started; definitions made in the previous REPL are gone."
                     " It has been restarted and uses the same nREPL server as before.")
                   skipped)))))))

(defn call-tool!
  "Calls a tool of the server and returns a harness tool result. The server's text is passed
   through unchanged; `isError` makes it a failed result. A dead or silent server never blocks
   the harness: the call fails with a description of what happened."
  [ctx tool-name args]
  (let [conn (conn-of ctx)
        lock (some-> conn deref :lock)]   ; calls of one session never overlap; stop! waits for a running call
    (if (nil? conn)
      (core/fail "The clojure-mcp server was not started for this session." {:mcp true :mcp-failure :not-started})
      (locking lock
        (let [{:keys [stopped? gave-up? nrepl server opts]} @conn
              {:keys [nrepl? server?]} (up? @conn)
              failed (fn [text failure] (core/fail text (result-meta ctx tool-name args text true failure)))]
          (cond
            (or stopped? gave-up?)
            (failed "The clojure-mcp server is not running." :stopped)

            (not nrepl?)
            (failed (recover! conn :nrepl-gone nil) (if nrepl :nrepl-gone :not-running))

            (not server?)
            (failed (recover! conn :server-gone nil) (if server :server-gone :not-running))

            :else
            (let [timeout-ms (call-timeout-ms opts tool-name args)
                  r (request! (:client server) "tools/call" {:name tool-name :arguments (or args {})} timeout-ms)]
              (cond
                (:result r)
                (let [res (:result r)
                      text (content-text (:content res))
                      error? (boolean (:isError res))]
                  ((if error? core/fail core/ok) text (result-meta ctx tool-name args text error? nil)))

                (:error r)
                (failed (str "MCP error " (get-in r [:error :code]) ": " (get-in r [:error :message]))
                        :protocol-error)

                (:timeout r)
                (update (failed (recover! conn :timeout (quot timeout-ms 1000)) :timeout)
                        :meta assoc :timed-out true)

                :else
                (update (failed (recover! conn :died nil) :died)
                        :meta assoc :died true)))))))))

;; ---------------------------------------------------------------- harness tools and config hooks

(defn- harness-tool [{:keys [name description inputSchema annotations]}]
  (cond-> {:name name
           :description (or description "")
           :parameters inputSchema
           :source :clojure-mcp
           :annotations annotations
           :handler (fn [ctx args] (call-tool! ctx name args))}
    ;; bench.agent/pending-edit-flags reads the :path argument only, so the flag is set only
    ;; for a file-changing tool whose argument has that name (none in clojure-mcp v0.7.0:
    ;; they all take file_path)
    (and (edit-tools name) (contains? (:properties inputSchema) :path))
    (assoc :modifies-path? true)))

(defn tools
  "The server's tools as harness tools, exactly as recorded from the running server. Empty when
   no snapshot exists yet; `init` then refuses to start."
  [profile]
  (mapv harness-tool (:tools (load-snapshot profile))))

(defn init
  "Config :init hook: starts nREPL and clojure-mcp for the run and puts the connection into
   the context (:mcp). Throws - before the agent sees anything - when a process cannot be
   started or the server reports anything else than the snapshot the configuration was built
   from."
  ([profile] (init profile nil))
  ([profile opts]
   (fn [ctx]
     (let [conn (start! ctx profile opts)]
       (when-let [problem (snapshot-problem conn)]
         (stop! conn)
         (throw (ex-info problem {:profile profile})))
       (assoc ctx :mcp conn)))))

(defn done
  "Config :done hook."
  [ctx]
  (stop! ctx))
