(ns loopbench.check-support
  "Helpers for the hidden checks. Loaded before a task's check.clj in two places: inside the
   developer's running application after the agent's session ended (the live checks), and in a
   fresh JVM on a copy of the final source (the fresh checks). Never shown to the agent."
  (:require [clojure.string :as str])
  (:import [java.net URI]
           [java.net.http HttpClient HttpRequest HttpRequest$BodyPublishers HttpResponse$BodyHandlers]
           [java.time Duration]))

(defn check
  "One check's result."
  [id pass? & [detail]]
  {:id id :pass? (boolean pass?) :detail (some-> detail str (subs 0 (min 600 (count (str detail)))))})

(defmacro guarded
  "A check whose code may throw: the exception fails it."
  [id & body]
  `(try ~@body
        (catch Throwable t#
          (check ~id false (str "threw " (.getName (class t#)) ": " (.getMessage t#))))))

(def ^:private client (delay (HttpClient/newHttpClient)))

(defn http
  "A request to the running application: {:status :body}. `headers`: {name value}."
  [method url & [headers]]
  (let [b (-> (HttpRequest/newBuilder (URI. url))
              (.timeout (Duration/ofSeconds 20))
              (.method (str/upper-case (name method)) (HttpRequest$BodyPublishers/noBody)))
        req (.build ^java.net.http.HttpRequest$Builder (reduce-kv (fn [b k v] (.header ^java.net.http.HttpRequest$Builder b k v)) b (or headers {})))
        r (.send ^HttpClient @client req (HttpResponse$BodyHandlers/ofString))]
    {:status (.statusCode r) :body (.body r)}))

(defn wait-until
  "Poll (f) every 200 ms until it returns truthy or `ms` pass; returns its last value."
  [ms f]
  (let [deadline (+ (System/currentTimeMillis) ms)]
    (loop []
      (let [v (try (f) (catch Throwable _ nil))]
        (if (or v (> (System/currentTimeMillis) deadline))
          v
          (do (Thread/sleep 200) (recur)))))))

(defn f
  "The function a symbol names, loading its namespace if needed (so that a broken namespace
   fails only the checks that use it)."
  [sym]
  (requiring-resolve sym))

(defn tag-with
  "The opening tag of the first `tag` element whose attributes contain `attr`=\"`value`\", or nil."
  [html tag attr value]
  (some #(when (str/includes? % (str attr "=\"" value "\"")) %)
        (re-seq (re-pattern (str "<" tag "\\b[^>]*>")) (str html))))

(defn element-text
  "The text inside the first element with id `id` (no nested tags of the same name)."
  [html id]
  (some-> (re-find (re-pattern (str "id=\"" id "\"[^>]*>([^<]*)<")) (str html)) second))

(defn fresh-main
  "Entry point of the fresh process: require `namespaces` (the agent's changed ones), then run
   `checks` (a fn returning check results); print one line the harness reads."
  [namespaces checks]
  (let [loads (vec (for [n namespaces]
                     (try (require n) (check (keyword "loads-fresh" (str n)) true)
                          (catch Throwable t
                            (check (keyword "loads-fresh" (str n)) false
                                   (str (.getMessage t) " " (some-> (.getCause t) .getMessage)))))))
        results (try (vec (checks))
                     (catch Throwable t [(check :fresh-checks false (str "threw: " (.getMessage t)))]))]
    (println (str "LOOPBENCH-RESULT " (pr-str {:loads loads :checks results})))
    (flush)
    (shutdown-agents)
    (System/exit 0)))
