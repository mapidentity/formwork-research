(ns user
  "REPL conveniences for development: (start!) starts the application and the file
  watcher, (stop!) stops both. dev/ is on the classpath only under the :dev alias.")

(defn start!
  "Start the application and the watcher that loads changed source files."
  []
  ((requiring-resolve 'pantry.system/start!))
  ((requiring-resolve 'watcher/start!)))

(defn stop!
  "Stop the watcher and the application."
  []
  ((requiring-resolve 'watcher/stop!))
  ((requiring-resolve 'pantry.system/stop!)))
