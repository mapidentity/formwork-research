(ns bench.paths
  "Where the repository is. Every path the harness uses is below its root, found from this
   file's own location, so the repository can be checked out anywhere."
  (:require [babashka.fs :as fs]))

(def root
  "The repository's root directory: four levels above this file (bench/src/bench/paths.clj)."
  (str (-> *file* fs/absolutize fs/normalize fs/parent fs/parent fs/parent fs/parent)))

(defn path
  "A path below the repository root, as a string."
  [& parts]
  (str (apply fs/path root parts)))
