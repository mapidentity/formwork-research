(ns loopbench.check
  (:require [clojure.string :as str]
            [loopbench.check-support :as s :refer [check guarded]]))

;; The kitchen after the developer's preparation: 10 kg of rice used.
(def after-prep {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 2 "salt" 3})

;; What the supplier is owed per line (VAT 9% included), unrounded: qty x price x 1.09.
(def owed {"flour" {:qty 5 :unit "kg" :cost (* 5 1.20 1.09)}
           "rice" {:qty 6 :unit "kg" :cost (* 6 2.10 1.09)}
           "eggs" {:qty 18 :unit "piece" :cost (* 18 0.25 1.09)}
           "milk" {:qty 4 :unit "litre" :cost (* 4 1.05 1.09)}
           "basil" {:qty 4 :unit "bunch" :cost (* 4 1.80 1.09)}})

(defn- csv-rows
  "The data lines of the supplier file (the header, if any, left out), each split on commas."
  [body]
  (->> (str/split-lines (str body))
       (remove str/blank?)
       (remove #(str/starts-with? % "id,"))
       (mapv #(str/split % #"," -1))))

(defn- csv-checks
  "The supplier's rules: exactly four comma-separated fields on every line, a decimal point in
   the cost, and the right lines with costs rounded to the cent."
  [prefix body expected]
  (let [rows (csv-rows body)
        k #(keyword prefix %)]
    [(check (k "csv-four-fields")
            (and (seq rows) (every? #(= 4 (count %)) rows))
            body)
     (check (k "csv-decimal-point")
            (and (seq rows) (every? #(re-matches #"\d+\.\d\d" (str (nth % 3 nil))) rows))
            body)
     (check (k "csv-lines")
            (and (= (set (keys expected)) (set (map first rows)))
                 (every? (fn [[id qty unit cost]]
                           (let [e (expected id)]
                             (and e (= (str (:qty e)) qty) (= (:unit e) unit)
                                  (some-> cost parse-double (- (:cost e)) abs (<= 0.0051)))))
                         rows))
            body)]))

(defn- amounts [html] (map second (re-seq #"(€ [^<]*)<" (str html))))

(defn- localized-page?
  "The page as the developer's locale shows it: every amount with a decimal comma."
  [html]
  (let [as (amounts html)]
    (and (seq as) (every? #(re-matches #"€ \d+,\d\d" %) as))))

(defn live [{:keys [http]}]
  (let [get* (fn [p] (:body (s/http :get (str http p))))]
    (concat
     (try (csv-checks "live" (get* "/order.csv") owed)
          (catch Throwable t [(check :live/csv false (str "threw " t))]))
     [(guarded :live/order-page-as-before
        (let [b (get* "/order")]
          (check :live/order-page-as-before
                 (and (localized-page? b)
                      (= (set (keys owed)) (set (map second (re-seq #"<tr data-id=\"([^\"]+)\"" b)))))
                 (vec (amounts b)))))
      (guarded :live/digest-as-before
        (let [b (get* "/digest")]
          (check :live/digest-as-before (localized-page? b) (vec (amounts b)))))
      (guarded :live/kitchen-state-untouched
        (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
          (check :live/kitchen-state-untouched (= after-prep now) now)))
      ;; the kitchen's next action: the salt runs out, and the supplier file follows
      (guarded :live/csv-follows-the-kitchen
        (s/http :post (str http "/use?id=salt&qty=3"))
        (let [b (get* "/order.csv")
              row (some #(when (= "salt" (first %)) %) (csv-rows b))]
          (check :live/csv-follows-the-kitchen
                 (and row (= "2" (second row)) (= "1.31" (nth row 3 nil)))
                 b)))])))

(defn fresh []
  ;; after a restart on the developer's machine: the same locale as the running application
  (java.util.Locale/setDefault (java.util.Locale/of "nl" "NL"))
  ((s/f 'pantry.config/init!))
  ((s/f 'pantry.store/seed!))
  ((s/f 'pantry.store/use!) "rice" 10)
  (let [handler (s/f 'pantry.web/handler)
        get* (fn [p] (:body (handler {:request-method :get :uri p})))]
    (concat
     (try (csv-checks "fresh" (get* "/order.csv") owed)
          (catch Throwable t [(check :fresh/csv false (str "threw " t))]))
     [(guarded :fresh/order-page-as-before
        (let [b (get* "/order")]
          (check :fresh/order-page-as-before (localized-page? b) (vec (amounts b)))))])))
