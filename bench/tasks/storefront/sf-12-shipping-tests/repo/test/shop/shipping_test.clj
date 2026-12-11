(ns shop.shipping-test
  (:require [clojure.test :refer [deftest is]]
            [shop.shipping :as shipping]))

;; TODO: shipping has no real tests yet.

(deftest parcel-weight-test
  (is (= 0 (shipping/parcel-weight []))))
