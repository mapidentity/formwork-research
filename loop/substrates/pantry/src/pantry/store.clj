(ns pantry.store
  "The pantry's items, in memory: read from resources/pantry.edn when the system
  starts, then changed by the kitchen (POST /use, POST /deliver)."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]))

(defonce ^{:doc "id -> item, the current state."} items (atom (sorted-map)))

(defn opening-stock
  "The items as listed in resources/pantry.edn."
  []
  (edn/read-string (slurp (io/resource "pantry.edn"))))

(defn seed!
  "Starts from the opening stock."
  []
  (reset! items (into (sorted-map) (map (juxt :id identity)) (opening-stock))))

(defn all
  "All items, by id."
  []
  (vals @items))

(defn item [id] (get @items id))

(defn use!
  "Takes `qty` of an item out of the pantry. Never below zero."
  [id qty]
  (swap! items update-in [id :stock] #(max 0 (- % qty))))

(defn deliver!
  "Puts `qty` of an item into the pantry."
  [id qty]
  (swap! items update-in [id :stock] + qty))
