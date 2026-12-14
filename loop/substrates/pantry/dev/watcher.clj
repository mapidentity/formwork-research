(ns watcher
  "Loads changed source files into the running application, so an edit shows without
  a restart. Polls src/ every 300 ms and loads each changed .clj file with load-file, in
  path order. Only the changed files are loaded: a namespace that uses a changed one is
  not loaded again."
  (:require [clojure.java.io :as io]
            [formwork.report :as report]))

(defonce ^:private state (atom {:running? false :seen {}}))

(defn- clj-files []
  (->> (file-seq (io/file "src"))
       (filter #(and (.isFile ^java.io.File %) (.endsWith (.getName ^java.io.File %) ".clj")))
       (map (juxt #(.getPath ^java.io.File %) #(.lastModified ^java.io.File %)))
       (into (sorted-map))))

(defn- load-one! [path]
  (try
    (report/load! path #(load-file path))
    (println "loaded" path)
    (catch Throwable t
      (println "failed to load" path "-" (.getMessage t)
               (or (some-> (.getCause t) .getMessage) "")))))

(defn- poll! []
  (let [now (clj-files)
        before (:seen @state)
        changed (keep (fn [[path t]] (when (not= t (get before path)) path)) now)]
    (swap! state assoc :seen now)
    (when (seq changed)
      (report/batch (fn [] (run! load-one! changed))))))

(defn start!
  "Starts watching src/ (once)."
  []
  (when-not (:running? @state)
    (swap! state assoc :running? true :seen (clj-files))
    (report/watching! {:loader "watcher" :paths ["src"]})
    (future
      (while (:running? @state)
        (try (poll!) (catch Throwable t (println "watcher:" (.getMessage t))))
        (Thread/sleep 300)))
    (println "watching src/")))

(defn stop! []
  (swap! state assoc :running? false))
