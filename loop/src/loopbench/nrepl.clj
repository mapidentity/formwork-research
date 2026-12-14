(ns loopbench.nrepl
  "A minimal nREPL client for the harness: the simulated developer's own client (starting the
   application, as the developer's editor would) and the experimenter's live checks after a run.
   Neither goes through formwork, so formwork records nothing of them."
  (:require [bencode.core :as b]
            [clojure.string :as str])
  (:import [java.net Socket InetSocketAddress]
           [java.io PushbackInputStream]))

(defn- ->str [v] (if (bytes? v) (String. ^bytes v "UTF-8") v))

(defn- read-msg [in]
  (let [m (b/read-bencode in)]
    (into {} (map (fn [[k v]] [(keyword (->str k))
                               (if (sequential? v) (mapv ->str v) (->str v))]))
          m)))

(defn eval!
  "Evaluate `code` in a new nREPL session on 127.0.0.1:`port` and close the session.
   Returns {:values [..] :out str :err str :ex str-or-nil :status #{..} :ms n}."
  ([port code] (eval! port code {}))
  ([port code {:keys [timeout-ms ns] :or {timeout-ms 60000}}]
   (let [t0 (System/nanoTime)]
     (with-open [s (doto (Socket.)
                     (.connect (InetSocketAddress. "127.0.0.1" (int port)) 5000)
                     (.setSoTimeout (int timeout-ms)))]
       (let [out (.getOutputStream s)
             in (PushbackInputStream. (.getInputStream s))
             send! (fn [m] (b/write-bencode out m) (.flush out))]
         (send! {"op" "clone" "id" "c"})
         (let [session (:new-session (read-msg in))]
           (send! (cond-> {"op" "eval" "code" code "session" session "id" "e"}
                    ns (assoc "ns" ns)))
           (loop [acc {:values [] :out "" :err "" :ex nil :status #{}}]
             (let [m (read-msg in)
                   acc (cond-> acc
                         (:value m) (update :values conj (:value m))
                         (:out m) (update :out str (:out m))
                         (:err m) (update :err str (:err m))
                         (:ex m) (assoc :ex (:ex m)))
                   status (set (:status m))]
               (if (and (= "e" (:id m)) (contains? status "done"))
                 (do (send! {"op" "close" "session" session "id" "x"})
                     ;; wait for the server's answer, or it logs the closed socket as an error
                     (loop [] (let [m (read-msg in)] (when-not (= "x" (:id m)) (recur))))
                     (assoc acc :status status :ms (long (/ (- (System/nanoTime) t0) 1e6))))
                 (recur acc))))))))))

(defn value
  "The last value of evaluating `code`, read as EDN-ish text (a string), or throws with the error."
  [port code & [opts]]
  (let [r (eval! port code opts)]
    (when (or (:ex r) (contains? (:status r) "eval-error"))
      (throw (ex-info (str "evaluation failed: " (str/trim (str (:err r)))) r)))
    (peek (:values r))))
