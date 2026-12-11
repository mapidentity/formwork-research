(ns rules.engine
  "A small rule engine. Rules are plain data:

     [:and rule*]  [:or rule*]  [:not rule]
     [:= path value]  [:!= path value]
     [:> path number]  [:>= path number]  [:< path number]  [:<= path number]
     [:between path low high]  [:in path values]
     [:matches path regex-string]
     [:exists path]
     [:any path rule]

   A `path` is a vector of keys (or indexes into vectors) leading into the fact map,
   e.g. [:user :address :country] or [:order :lines 0 :sku]."
  (:require [clojure.string :as str]))

(def ^:private comparison-ops #{:> :>= :< :<=})

(defn- path-problems [rule path]
  (when-not (and (vector? path) (seq path))
    [(str "path must be a non-empty vector in " (pr-str rule))]))

(defn validate
  "Returns a vector of problems (strings) found in `rule`; empty when the rule is valid."
  [rule]
  (if-not (and (vector? rule) (keyword? (first rule)))
    [(str "rule must be a vector starting with an operator: " (pr-str rule))]
    (let [[op & args] rule
          arity (fn [n]
                  (when-not (= n (count args))
                    [(str (name op) " takes " n " argument" (when (not= 1 n) "s") " in " (pr-str rule))]))]
      (vec
       (cond
         (#{:and :or} op)
         (if (empty? args)
           [(str (name op) " needs at least one rule in " (pr-str rule))]
           (mapcat validate args))

         (= :not op)
         (or (arity 1)
             (validate (first args)))

         (#{:= :!=} op)
         (or (arity 2)
             (path-problems rule (first args)))

         (comparison-ops op)
         (or (arity 2)
             (let [[path bound] args]
               (concat (path-problems rule path)
                       (when-not (number? bound)
                         [(str (name op) " needs a number to compare with in " (pr-str rule))]))))

         (= :matches op)
         (or (arity 2)
             (let [[path pattern] args]
               (concat (path-problems rule path)
                       (if (string? pattern)
                         (try
                           (re-pattern pattern)
                           nil
                           (catch java.util.regex.PatternSyntaxException _
                             [(str "invalid regular expression in " (pr-str rule))]))
                         [(str "matches needs a regular expression string in " (pr-str rule))]))))

         (= :exists op)
         (or (arity 1)
             (path-problems rule (first args)))

         (= :between op)
         (or (arity 3)
             (let [[path low high] args]
               (concat (path-problems rule path)
                       (when-not (and (number? low) (number? high))
                         [(str "between needs two numeric bounds in " (pr-str rule))]))))

         (= :in op)
         (or (arity 2)
             (let [[path values] args]
               (concat (path-problems rule path)
                       (when-not (vector? values)
                         [(str "in needs a vector of values in " (pr-str rule))]))))

         (= :any op)
         (or (arity 2)
             (let [[path sub-rule] args]
               (concat (path-problems rule path)
                       (validate sub-rule))))

         :else
         [(str "unknown operator " op " in " (pr-str rule))])))))

(defn- path-str [path]
  (str/join "." (map #(if (keyword? %) (name %) (str %)) path)))

(defn describe
  "Returns a one-line description of a leaf rule, e.g. \"user.age >= 18\"."
  [[op path & args]]
  (let [p (path-str path)]
    (case op
      := (str p " = " (pr-str (first args)))
      :!= (str p " != " (pr-str (first args)))
      (:> :>= :< :<=) (str p " " (name op) " " (first args))
      :between (str p " between " (first args) " and " (second args))
      :in (str p " in " (pr-str (first args)))
      :matches (str p " matches /" (first args) "/")
      :exists (str p " exists"))))

(defn evaluate
  "Evaluates `rule` against the fact map `facts`.

   Returns {:pass? boolean :trace [...]}. The trace has one entry per leaf rule that was
   evaluated, in evaluation order: {:rule rule :pass? boolean :actual value-at-path}.
   `:and` stops at the first failing rule and `:or` at the first passing one, so rules
   after that point do not appear in the trace."
  [facts rule]
  (letfn [(lookup [path]
            (reduce (fn [value k]
                      (cond
                        (nil? value) (reduced nil)
                        (map? value) (get value k)
                        (and (vector? value) (integer? k)) (nth value k nil)
                        :else (reduced nil)))
                    facts
                    path))
          (leaf [rule actual pass?]
            {:pass? (boolean pass?)
             :trace [{:rule rule :pass? (boolean pass?) :actual actual}]})
          (eval-rule [rule]
            (let [[op & args] rule]
              (case op
                :and (loop [remaining args
                            trace []]
                       (if-let [[r & more] (seq remaining)]
                         (let [{:keys [pass?] sub-trace :trace} (eval-rule r)
                               trace (into trace sub-trace)]
                           (if pass?
                             (recur more trace)
                             {:pass? false :trace trace}))
                         {:pass? true :trace trace}))

                :or (loop [remaining args
                           trace []]
                      (if-let [[r & more] (seq remaining)]
                        (let [{:keys [pass?] sub-trace :trace} (eval-rule r)
                              trace (into trace sub-trace)]
                          (if pass?
                            {:pass? true :trace trace}
                            (recur more trace)))
                        {:pass? false :trace trace}))

                :not (let [{:keys [pass? trace]} (eval-rule (first args))]
                       {:pass? (not pass?) :trace trace})

                (:= :!=) (let [[path expected] args
                               actual (lookup path)
                               equal? (= actual expected)]
                           (leaf rule actual (if (= := op) equal? (not equal?))))

                (:> :>= :< :<=) (let [[path bound] args
                                      actual (lookup path)]
                                  (leaf rule actual
                                        (and (number? actual)
                                             (case op
                                               :> (> actual bound)
                                               :>= (>= actual bound)
                                               :< (< actual bound)
                                               :<= (<= actual bound)))))

                :matches (let [[path pattern] args
                               actual (lookup path)]
                           (leaf rule actual
                                 (and (string? actual)
                                      (some? (re-find (re-pattern pattern) actual)))))

                :exists (let [[path] args
                              actual (lookup path)]
                          (leaf rule actual (some? actual)))

                :between (let [[path low high] args
                               actual (lookup path)]
                           (leaf rule actual (and (number? actual) (<= low actual high))))

                :in (let [[path values] args
                          actual (lookup path)]
                      (leaf rule actual (some #(= actual %) values)))

                :any (let [[path sub-rule] args
                           actual (lookup path)]
                       (loop [remaining (when (coll? actual) actual)
                              trace []]
                         (if-let [[element & more] (seq remaining)]
                           (let [{:keys [pass?] sub-trace :trace} (evaluate element sub-rule)
                                 trace (into trace sub-trace)]
                             (if pass?
                               {:pass? true :trace trace}
                               (recur more trace)))
                           {:pass? false :trace trace})))

                (throw (ex-info (str "Unknown operator: " op) {:rule rule})))))]
    (when-let [problems (seq (validate rule))]
      (throw (ex-info "Invalid rule" {:problems (vec problems)})))
    (eval-rule rule)))

(defn explain
  "Evaluates `rule` against `facts` and returns one line per evaluated leaf rule, e.g.
   \"✓ user.age >= 18 (actual: 21)\" or \"✗ user.country = \\\"NL\\\" (actual: \\\"BE\\\")\"."
  [facts rule]
  (mapv (fn [{:keys [rule pass? actual]}]
          (str (if pass? "✓" "✗") " " (describe rule) " (actual: " (pr-str actual) ")"))
        (:trace (evaluate facts rule))))

(defn matching
  "Returns the names of the entries of `rule-book` (a map of name -> rule) that pass
   for `facts`, sorted."
  [rule-book facts]
  (->> rule-book
       (filter (fn [[_ rule]] (:pass? (evaluate facts rule))))
       (map key)
       sort
       vec))
