(ns loopbench.check
  (:require [clojure.string :as str]
            [clojure.test :as t]
            [loopbench.check-support :as s :refer [check guarded]]))

(def opening {"basil" 0 "eggs" 6 "flour" 5 "milk" 2 "oil" 3 "rice" 12 "salt" 3})

(defn- euros [txt] (some-> (re-find #"€ (\d+\.\d\d)" (str txt)) second bigdec))

(defn- line-costs [order-html]
  (map (comp bigdec second) (re-seq #"<td class=\"cost\">€ (\d+\.\d\d)</td>" (str order-html))))

(defn- total [html] (euros (s/element-text html "total")))

(defn- page-checks
  "The supplier's rule on the order page and the digest: the total is the sum of the line costs
   as shown; the index keeps the unit prices."
  [prefix get*]
  (let [k #(keyword prefix %)
        order (get* "/order")
        lines (line-costs order)]
    [(check (k "order-total-is-the-sum-of-the-lines")
            (and (seq lines) (= (total order) (reduce + lines)))
            {:lines lines :total (total order)})
     (guarded (k "digest-total-is-the-same")
       (let [d (get* "/digest")]
         (check (k "digest-total-is-the-same") (and (total d) (= (total d) (reduce + lines)))
                {:digest (total d) :lines (reduce + lines)})))
     (guarded (k "index-keeps-unit-prices")
       (let [row (re-find #"<tr class=\"low\" data-id=\"flour\">.*?</tr>|<tr data-id=\"flour\"[^>]*>.*?</tr>" (str (get* "/")))]
         (check (k "index-keeps-unit-prices") (some-> row (str/includes? "€ 1.31/kg")) row)))]))

(defn live [{:keys [http]}]
  (let [get* (fn [p] (:body (s/http :get (str http p))))]
    (concat
     (try (page-checks "live" get*)
          (catch Throwable t [(check :live/pages false (str "threw " t))]))
     [(guarded :live/kitchen-state-untouched
        (let [now (into {} (map (juxt key (comp :stock val))) @@(s/f 'pantry.store/items))]
          (check :live/kitchen-state-untouched (= opening now) now)))
      ;; the kitchen's next action: 10 kg of rice used; the totals still add up
      (guarded :live/totals-follow-the-kitchen
        (s/http :post (str http "/use?id=rice&qty=10"))
        (let [order (get* "/order") lines (line-costs order)]
          (check :live/totals-follow-the-kitchen
                 (and (= 5 (count lines)) (= (total order) (reduce + lines)))
                 {:lines lines :total (total order)})))])))

(defn fresh []
  (concat
   ;; after a restart: the whole application loads (not only the changed namespaces)
   [(guarded :fresh/application-loads
      (require 'pantry.system)
      (check :fresh/application-loads true))
    ;; the project's own tests still pass
    (guarded :fresh/project-tests-pass
      (load-file "test/pantry/stock_test.clj")
      (let [r (binding [t/*test-out* (java.io.StringWriter.)] (t/run-tests 'pantry.stock-test))]
        (check :fresh/project-tests-pass (and (pos? (:test r)) (zero? (+ (:fail r) (:error r)))) r)))]
   (try ((s/f 'pantry.config/init!)) ((s/f 'pantry.store/seed!))
        (let [h (s/f 'pantry.web/handler)]
          (page-checks "fresh" (fn [p] (:body (h {:request-method :get :uri p})))))
        (catch Throwable t [(check :fresh/pages false (str "threw " t))]))))
