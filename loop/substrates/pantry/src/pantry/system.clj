(ns pantry.system
  "Starting and stopping the application."
  (:require [org.httpkit.server :as http]
            [pantry.config :as config]
            [pantry.store :as store]
            [pantry.web :as web]))

(defonce ^{:doc "http-kit's stop function while the server runs."} server (atom nil))

(defn start!
  "Reads the settings, fills the pantry with the opening stock, and serves on the configured port."
  []
  (when-not @server
    (config/init!)
    (store/seed!)
    (reset! server (http/run-server #'web/handler {:ip "127.0.0.1" :port (config/setting :port)}))
    (println (str "pantry on http://127.0.0.1:" (config/setting :port)
                  (when-let [p (config/setting :profile)] (str " (profile " p ")"))))))

(defn stop! []
  (when-let [s @server] (s) (reset! server nil)))

(defn -main [& _]
  (start!)
  @(promise))
