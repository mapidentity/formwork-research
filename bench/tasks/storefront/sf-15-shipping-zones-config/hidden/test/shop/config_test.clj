(ns shop.config-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.config :as config]
            [shop.test-support :refer [thrown-type]]))

(deftest load-config-test
  (let [config (config/load-config)]
    (is (= :EUR (:currency config)))
    (is (= :nl (:default-region config)))
    (is (= #{:domestic :eu :nordic :world} (set (keys (get-in config [:shipping :zones])))))
    (is (= 40 (get-in config [:inventory "TSHIRT-M"]))))
  (testing "overrides are merged deeply"
    (let [config (config/load-config {:tax-rates {:nl {:standard 22}}})]
      (is (= 22 (get-in config [:tax-rates :nl :standard])))
      (is (= 9 (get-in config [:tax-rates :nl :reduced])))
      (is (= 19 (get-in config [:tax-rates :de :standard])))))
  (is (= :config/missing-resource
         (thrown-type (config/read-edn-resource "no-such-file.edn")))))

(deftest tax-rate-test
  (let [config (config/load-config)]
    (is (= 21 (config/tax-rate config :nl :standard)))
    (is (= 7 (config/tax-rate config :de :reduced)))
    (is (= 0 (config/tax-rate config :uk :zero)))
    (is (= :config/unknown-tax-rate (thrown-type (config/tax-rate config :mars :standard))))
    (is (= :config/unknown-tax-rate (thrown-type (config/tax-rate config :nl :luxury))))))

(deftest zone-for-region-test
  (let [config (config/load-config)]
    (is (= :domestic (config/zone-for-region config :nl)))
    (is (= :eu (config/zone-for-region config :be)))
    (is (= :world (config/zone-for-region config :us)))
    (is (nil? (config/zone-for-region config :mars)))))
