(ns formwork.repl
  "Client for the formwork REPL server (resources/formwork/repl_server.clj): a persistent
   project JVM that reloads changed namespaces safely before each evaluation."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def marker "::formwork ")

(def default-java-opts
  ["-XX:-OmitStackTraceInFastThrow" "-XX:+UseSerialGC" "-Xmx1g" "-Dclojure.main.report=stderr"])

(defn start!
  "Starts the project JVM. Options:
     :dir          project root (required)
     :classpath    classpath string (required)
     :server-file  path of repl_server.clj readable by the JVM's user (required)
     :cmd-prefix   command prefix, e.g. to run as another user (default none)
     :env          environment map (default: inherit)
     :java-opts    JVM options
     :startup-timeout-ms (default 60000)
   Returns a REPL handle; check (:ready? @(:state h))."
  [{:keys [dir classpath server-file cmd-prefix env java-opts startup-timeout-ms]
    :or {java-opts default-java-opts startup-timeout-ms 60000}}]
  (let [cmd (concat cmd-prefix ["java"] java-opts ["-cp" classpath "clojure.main" (str server-file) marker])
        proc (apply p/process (cond-> {:dir (str dir) :err :out :shutdown p/destroy-tree}
                                env (assoc :env env))
                    cmd)
        queue (java.util.concurrent.LinkedBlockingQueue.)
        reader (future
                 (try (with-open [r (io/reader (:out proc))]
                        (doseq [line (line-seq r)] (.put queue line)))
                      (catch Exception _ nil))
                 (.put queue ::eof))
        h {:proc proc :queue queue :reader reader :dir (str dir)
           :writer (io/writer (:in proc))
           :state (atom {:ready? false :dead? false})}]
    h))

(defn- await-response
  "Waits for the next protocol line. Returns {:response m :async [lines]} |
   {:timeout true :async [...]} | {:dead true :async [...]}."
  [{:keys [^java.util.concurrent.LinkedBlockingQueue queue]} timeout-ms]
  (let [deadline (+ (System/currentTimeMillis) timeout-ms)]
    (loop [async []]
      (let [remaining (- deadline (System/currentTimeMillis))
            line (when (pos? remaining) (.poll queue remaining java.util.concurrent.TimeUnit/MILLISECONDS))]
        (cond
          (nil? line) {:timeout true :async async}
          (= ::eof line) {:dead true :async async}
          (str/starts-with? line marker)
          {:response (edn/read-string {:default (fn [_ v] v)} (subs line (count marker))) :async async}
          :else (recur (conj async line)))))))

(defn stop! [{:keys [proc state]}]
  (swap! state assoc :dead? true)
  (try (p/destroy-tree proc) (catch Exception _ nil)))

(defn await-ready!
  [h timeout-ms]
  (let [r (await-response h timeout-ms)]
    (if (get-in r [:response :ready])
      (do (swap! (:state h) assoc :ready? true) r)
      (do (stop! h) r))))

(defn request!
  "Sends a request map and waits for its response. On timeout the JVM is killed (a tight
   loop cannot be interrupted reliably) and {:timeout true} is returned."
  [{:keys [^java.io.Writer writer state] :as h} req timeout-ms]
  (if (:dead? @state)
    {:dead true :async []}
    (try
      (.write writer (str (pr-str req) "\n"))
      (.flush writer)
      (let [r (await-response h timeout-ms)]
        (when (or (:timeout r) (:dead r)) (stop! h))
        r)
      (catch java.io.IOException _
        (stop! h)
        {:dead true :async []}))))

(defn alive? [h]
  (and h (not (:dead? @(:state h))) (p/alive? (:proc h))))

;; ------------------------------------------------------------------ result formatting

(defn format-refresh [{:keys [reloaded errors]}]
  (str/join "\n"
            (concat
             (when (seq reloaded)
               [(str ";; reloaded " (str/join ", " (take 8 reloaded))
                     (when (> (count reloaded) 8) (str " and " (- (count reloaded) 8) " more")))])
             (for [{:keys [ns message]} errors]
               (str ";; RELOAD FAILED for " ns " — it is not loaded until this is fixed:\n"
                    (str/join "\n" (map #(str ";;   " %) (str/split-lines (str message)))))))))

(defn format-error [{:keys [message data frames]}]
  (str/join "\n" (concat [(str message)]
                         (when data [(str "ex-data: " data)])
                         (map #(str "  at " %) frames))))

(defn format-eval
  "Renders an :eval response the way a REPL transcript reads."
  [{:keys [results out refresh]} async]
  (let [parts (concat
               (let [r (format-refresh refresh)] (when (seq r) [r]))
               (when (seq async) [(str/join "\n" (take-last 20 async))])
               (when (seq (str/trim (str out))) [(str/trimr out)])
               (for [r results]
                 (if (:error r)
                   (format-error (:error r))
                   (str "=> " (:value r)))))]
    (if (seq parts) (str/join "\n" parts) "(no forms evaluated)")))
