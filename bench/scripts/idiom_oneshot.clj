(ns idiom-oneshot
  "Code-shape metrics for single-function solutions (bench.oneshot results). No model involved.

     bb scripts/idiom_oneshot.clj EXP/DATASET/VARIANT [EXP/DATASET/VARIANT ...] [--worker N]

   Per solution: does it read; splint findings (style/idiom rules of splint 1.26.0; run as the
   sandbox user); clj-kondo warnings; forms that create or mutate state; explicit loops; code
   lines; deepest nesting. Reported per variant, and as paired differences against the first
   variant on the problems both solved (so that shorter-because-wrong does not count).
   Output: a table, and results/<first EXP>/idiom-oneshot.edn."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [bench.paths :as paths]
            [bench.sandbox :as sb]
            [cheshire.core :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [edamame.core :as e]))

(def results-root (paths/path "results"))
(def splint-deps "{:deps {io.github.noahtheduke/splint {:mvn/version \"1.26.0\"}}}")
(def ignored-rules
  "`lint/prefer-method-values` asks for Clojure 1.12 method values; `naming/lisp-case` fires on
   the function names the datasets dictate (`has_close_elements`), not on a choice of the model."
  #{"lint/prefer-method-values" "naming/lisp-case"})
(def state-ops '#{atom swap! reset! volatile! vswap! vreset! set! aset swap-vals! reset-vals! compare-and-set!
                  transient persistent! conj! assoc! with-local-vars var-set})
(def loop-ops '#{loop recur dotimes while})

(defn- load-items [spec]
  (let [f (str (fs/path results-root spec "items.jsonl"))]
    (with-open [r (io/reader f)]
      (->> (line-seq r)
           (map #(json/parse-string % true))
           ;; the latest record per problem
           (reduce (fn [m r] (assoc m (:name r) r)) {})
           vals
           vec))))

(defn- forms [text]
  (try (e/parse-string-all text {:all true :auto-resolve (fn [x] (if (= :current x) 'user x))
                                 :readers (fn [_] identity) :features #{:clj} :read-cond :allow})
       (catch Exception _ nil)))

(defn- depth [x]
  (if (and (coll? x) (seq x))
    (inc (reduce max 0 (map depth (if (map? x) (mapcat identity x) x))))
    0))

(defn- count-ops [form]
  (let [acc (volatile! {:state 0 :loops 0})]
    ((fn walk [x]
       (cond
         (seq? x) (do (when (symbol? (first x))
                        (let [s (symbol (name (first x)))]
                          (cond (state-ops s) (vswap! acc update :state inc)
                                (loop-ops s) (vswap! acc update :loops inc))))
                      (run! walk x))
         (map? x) (run! walk (mapcat identity x))
         (coll? x) (run! walk x)))
     form)
    @acc))

(defn- code-lines [text]
  (count (remove #(re-matches #"\s*(;.*)?" %) (str/split-lines text))))

(defn- shape [code]
  (let [fs* (forms code)
        ops (reduce (partial merge-with +) {:state 0 :loops 0} (map count-ops fs*))]
    (assoc ops :reads (some? fs*) :loc (code-lines code) :depth (reduce max 0 (map depth fs*))
           :defs (count (filter #(and (seq? %) (#{'defn 'defn- 'def 'defmacro} (first %))) fs*)))))

(defn- safe-name [s] (str/replace (str s) #"[^A-Za-z0-9_]" "_"))

(defn- lint-all!
  "Writes every solution to <dir>/<variant index>/<problem>.clj and runs splint and clj-kondo
   once over the tree. Returns {[variant-index problem] {:splint {rule n} :kondo n}}."
  [worker specs items-by-spec]
  (let [dir (str (sb/home worker) "/idiom-oneshot")]
    (sb/ensure-user! worker)
    (sb/kill-all! worker)
    (sb/fresh-dir! worker dir)
    (doseq [[i spec] (map-indexed vector specs)
            it (get items-by-spec spec)
            :when (not (str/blank? (:code it)))]
      (let [f (fs/path dir (str "v" i) (str (safe-name (:name it)) ".clj"))]
        (fs/create-dirs (fs/parent f))
        (spit (str f) (:code it))))
    (sb/chown! worker dir)
    (let [r (sb/exec! {:worker worker :dir dir :timeout-s 900
                       :cmd (str "clojure -Sdeps '" splint-deps "' -M -m noahtheduke.splint --output json --no-summary -- . 2>&1")})
          diags (keep #(when (str/starts-with? % "{") (try (json/parse-string % true) (catch Exception _ nil)))
                      (str/split-lines (str (:out r))))
          ;; one clj-kondo run per variant and without a cache: the solutions of all variants
          ;; define the same vars in the same (default) namespace
          kfind (mapcat (fn [i]
                          (let [k (p/shell {:dir dir :out :string :err :string :continue true}
                                           "clj-kondo" "--lint" (str "v" i) "--cache" "false" "--config"
                                           "{:output {:format :json} :linters {:unused-value {:level :warning} :redefined-var {:level :off}}}")]
                            (try (:findings (json/parse-string (:out k) true)) (catch Exception _ []))))
                        (range (count specs)))
          key-of (fn [filename]
                   (when-let [[_ v n] (re-find #"v(\d+)/([^/]+)\.clj$" (str filename))]
                     [(parse-long v) n]))
          m (reduce (fn [m d]
                      (if-let [k (and (not (ignored-rules (:rule-name d))) (key-of (:filename d)))]
                        (update-in m [k :splint (:rule-name d)] (fnil inc 0))
                        m))
                    {} diags)]
      (when (empty? diags)
        (binding [*out* *err*] (println "note: splint returned no diagnostics:" (subs (str (:out r)) 0 (min 300 (count (str (:out r))))))))
      (sb/kill-all! worker)
      (fs/delete-tree dir)
      (reduce (fn [m f]
                (if-let [k (key-of (:filename f))]
                  (update-in m [k :kondo (:level f)] (fnil inc 0))
                  m))
              m kfind))))

(defn- mean [xs] (if (seq xs) (/ (reduce + 0.0 xs) (count xs)) 0.0))

(defn- bootstrap-ci [xs]
  (let [v (vec xs) n (count v) rng (java.util.Random. 42)
        ms (sort (repeatedly 4000 #(mean (repeatedly n (fn [] (nth v (.nextInt rng n)))))))]
    [(nth ms 100) (nth ms 3899)]))

(defn -main [& args]
  (let [specs (vec (remove #(str/starts-with? % "--") (remove #(re-matches #"\d+" %) args)))
        opts (into {} (map vec) (partition 2 (drop-while #(not (str/starts-with? % "--")) args)))
        worker (parse-long (get opts "--worker" "9"))
        items-by-spec (into {} (map (juxt identity load-items)) specs)
        lint (lint-all! worker specs items-by-spec)
        rows (vec (for [[i spec] (map-indexed vector specs)
                        it (get items-by-spec spec)
                        :let [code (str (:code it))
                              sh (if (str/blank? code) {:reads false :loc 0 :depth 0 :state 0 :loops 0 :defs 0} (shape code))
                              l (get lint [i (safe-name (:name it))])]]
                    (merge sh {:spec spec :name (:name it) :pass (boolean (:pass it))
                               :splint (reduce + 0 (vals (:splint l))) :splint-rules (:splint l)
                               :kondo-warn (get-in l [:kondo "warning"] 0) :kondo-err (get-in l [:kondo "error"] 0)
                               :out-tok (get-in it [:usage :completion] 0)})))
        by-spec (group-by :spec rows)
        metrics [[:splint "splint findings"] [:kondo-warn "kondo warnings"] [:state "state ops"]
                 [:loops "loop forms"] [:loc "code lines"] [:depth "max nesting"] [:defs "definitions"] [:out-tok "output tokens"]]]
    (println (format "%-44s %5s %6s %7s | %s" "variant" "n" "pass" "reads" "means over PASSING solutions: splint / kondo warn / state / loops / loc / depth / defs / out-tok   [share of passing solutions with ≥1 splint finding | loop | state op]"))
    (doseq [spec specs
            :let [rs (get by-spec spec) ok (filter :pass rs)
                  share (fn [k] (* 100.0 (/ (count (filter #(pos? (k %)) ok)) (max 1 (count ok)))))]]
      (println (format "%-44s %5d %5.1f%% %6.1f%% | %5.2f / %5.2f / %5.2f / %5.2f / %5.1f / %4.1f / %4.2f / %6.0f   [%4.1f%% | %4.1f%% | %4.1f%%]"
                       spec (count rs) (* 100.0 (/ (count ok) (max 1 (count rs))))
                       (* 100.0 (/ (count (filter :reads rs)) (max 1 (count rs))))
                       (mean (map :splint ok)) (mean (map :kondo-warn ok)) (mean (map :state ok)) (mean (map :loops ok))
                       (mean (map :loc ok)) (mean (map :depth ok)) (mean (map :defs ok)) (mean (map :out-tok ok))
                       (share :splint) (share :loops) (share :state))))
    (let [base (first specs)
          base-by-name (into {} (map (juxt :name identity)) (get by-spec base))]
      (doseq [spec (rest specs)
              :let [pairs (for [r (get by-spec spec)
                                :let [b (get base-by-name (:name r))]
                                :when (and b (:pass b) (:pass r))]
                            [b r])]]
        (println (format "\npaired vs %s on %d problems both solved (mean difference, 95%% bootstrap CI over problems; * = excludes 0):" base (count pairs)))
        (doseq [[k label] metrics
                :let [ds (map (fn [[b r]] (double (- (k r) (k b)))) pairs)
                      [lo hi] (if (seq ds) (bootstrap-ci ds) [0.0 0.0])]]
          (println (format "  %-18s %+8.2f [%+.2f, %+.2f] %s   (%s: %.2f)" label (mean ds) lo hi
                           (if (or (pos? lo) (neg? hi)) "*" " ") "reference mean" (mean (map (comp double k first) pairs)))))
        (let [both (for [r (get by-spec spec) :let [b (get base-by-name (:name r))] :when b] [(:pass b) (:pass r)])
              only-base (count (filter (fn [[b r]] (and b (not r))) both))
              only-this (count (filter (fn [[b r]] (and r (not b))) both))]
          (println (format "  pass: %d problems in common; solved only by reference %d, only by this variant %d" (count both) only-base only-this)))))
    (println "\nmost frequent splint rules in passing solutions:")
    (doseq [spec specs
            :let [freq (apply merge-with + (map :splint-rules (filter :pass (get by-spec spec))))]]
      (println (format "  %-44s %s" spec (str/join ", " (map (fn [[r n]] (str r " " n)) (take 8 (sort-by (comp - val) freq)))))))
    (let [out (str (fs/path results-root (first (str/split (first specs) #"/")) "idiom-oneshot.edn"))]
      (spit out (pr-str (mapv #(dissoc % :splint-rules) rows)))
      (println "\nwritten" (str (fs/relativize paths/root out))))))

(apply -main *command-line-args*)
