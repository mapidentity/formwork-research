(ns shop.config
  "Application configuration: resources/config.edn, optionally merged with
  overrides, and lookups into it."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [shop.util :as util]))

(defn read-edn-resource
  "Reads the EDN file `resource-name` from the classpath. Throws ex-info of
  :type :config/missing-resource when there is no such resource."
  [resource-name]
  (if-let [resource (io/resource resource-name)]
    (edn/read-string (slurp resource))
    (throw (ex-info (str "Resource not found: " resource-name)
                    {:type :config/missing-resource :resource resource-name}))))

(defn load-config
  "The configuration map, deep-merged with `overrides` when given."
  ([] (load-config {}))
  ([overrides]
   (util/deep-merge (read-edn-resource "config.edn") overrides)))

(defn tax-rate
  "Tax percentage for products of `tax-class` sold in `region`. Throws ex-info
  of :type :config/unknown-tax-rate when the combination is not configured."
  [config region tax-class]
  (or (get-in config [:tax-rates region tax-class])
      (throw (ex-info (str "No tax rate for " tax-class " in region " region)
                      {:type :config/unknown-tax-rate
                       :region region
                       :tax-class tax-class}))))

(defn zone-for-region
  "The shipping zone (a keyword) that serves `region`, or nil when no zone
  does."
  [config region]
  (some (fn [[zone {:keys [regions]}]]
          (when (contains? regions region) zone))
        (get-in config [:shipping :zones])))
