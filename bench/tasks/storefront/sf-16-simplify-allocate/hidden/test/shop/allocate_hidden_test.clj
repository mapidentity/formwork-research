(ns shop.allocate-hidden-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [shop.money :as money])
  (:import (clojure.lang LineNumberingPushbackReader)
           (java.util Random)))

(defn- eur [amount]
  {:amount amount :currency :EUR})

(defn- amounts
  "The amounts of the parts that `allocate` makes of `amount` EUR."
  [amount ratios]
  (mapv :amount (money/allocate (eur amount) ratios)))

;; Behaviour

(deftest no-unit-is-lost
  (is (= [34 33 33] (amounts 100 [1 1 1])))
  (is (= [34 34 33] (amounts 101 [1 1 1])))
  (is (= [667 333] (amounts 1000 [2 1])))
  (is (= [1234] (amounts 1234 [7])))
  (is (= [50 50] (amounts 100 [1 1])))
  (is (= [400 400] (amounts 800 [3999 3998])))
  (is (= [124 195 181] (amounts 500 [1850 2900 2685])))
  (testing "zero ratios get nothing, a zero amount gives zeros"
    (is (= [100 0] (amounts 100 [1 0])))
    (is (= [0 0 7] (amounts 7 [0 0 5])))
    (is (= [0 4 0 3 0 3] (amounts 10 [0 3 0 3 0 3])))
    (is (= [0 0 0] (amounts 0 [1 2 3])))))

(deftest leftover-units-go-to-the-largest-remainders
  (testing "one unit left"
    (is (= [17 33 50] (amounts 100 [1 2 3])))
    (is (= [14 29 57] (amounts 100 [1 2 4])) "the largest remainder is not the first part"))
  (testing "several units left"
    (is (= [43 43 14] (amounts 100 [3 3 1])))
    (is (= [1 1 3] (amounts 5 [1 2 4])))
    (is (= [2 1 2 1 2 2] (amounts 10 [7 5 9 4 8 6])))))

(deftest ties-go-to-the-earlier-parts
  (is (= [1 0] (amounts 1 [1 1])))
  (is (= [1 0 0 0] (amounts 1 [1 1 1 1])))
  (is (= [1 1 1 0] (amounts 3 [1 1 1 1])))
  (is (= [1 1 1 1 1 0 0] (amounts 5 [1 1 1 1 1 1 1])))
  (is (= [3 3 2 2] (amounts 10 [5 5 5 5])))
  (testing "among equal remainders only; a larger remainder still comes first"
    (is (= [1 1 2 1] (amounts 5 [2 2 3 2])))
    (is (= [0 1 1 0] (amounts 2 [1 2 2 1])))))

(deftest negative-amounts-mirror-positive-ones
  (is (= [-34 -33 -33] (amounts -100 [1 1 1])))
  (is (= [-34 -34 -33] (amounts -101 [1 1 1])))
  (is (= [-1 0] (amounts -1 [1 1])))
  (is (= [-1 -1 -3] (amounts -5 [1 2 4])))
  (is (= [-667 -333] (amounts -1000 [2 1])))
  (is (= [0 -7 0] (amounts -7 [0 3 0])))
  (doseq [amount [1 2 3 7 99 100 101 12345]
          ratios [[1 1 1] [3 2] [1 2 3 4] [5 0 5 1]]]
    (is (= (mapv - (amounts amount ratios)) (amounts (- amount) ratios))
        (str "-" amount " over " ratios))))

(deftest the-result-is-a-vector-of-money
  (let [parts (money/allocate (eur 100) [1 1 1])]
    (is (vector? parts))
    (is (= [{:amount 34 :currency :EUR} {:amount 33 :currency :EUR} {:amount 33 :currency :EUR}]
           parts)))
  (testing "the currency is kept"
    (is (= [{:amount 50 :currency :USD} {:amount 49 :currency :USD}]
           (money/allocate {:amount 99 :currency :USD} [1 1])))
    (is (= [{:amount -2 :currency :GBP} {:amount -1 :currency :GBP}]
           (money/allocate {:amount -3 :currency :GBP} [1 1]))))
  (testing "ratios may be any sequence"
    (is (= [34 33 33] (amounts 100 '(1 1 1))))
    (is (= [400 400] (amounts 800 (map :amount [(eur 3999) (eur 3998)]))))
    (is (vector? (money/allocate (eur 800) (map :amount [(eur 3999) (eur 3998)]))))
    (is (= [17 33 50] (amounts 100 (range 1 4))))))

(defn- failure
  "The [message data] of the ex-info thrown by allocating `amount` over `ratios`."
  [amount ratios]
  (try
    (money/allocate (eur amount) ratios)
    nil
    (catch clojure.lang.ExceptionInfo e
      [(ex-message e) (ex-data e)])))

(deftest ratios-that-do-not-add-up-to-a-positive-number
  (is (= ["Ratios must add up to a positive number" {:type :money/invalid-ratios :ratios [0 0]}]
         (failure 100 [0 0])))
  (is (= ["Ratios must add up to a positive number" {:type :money/invalid-ratios :ratios [0]}]
         (failure 100 [0])))
  (is (= ["Ratios must add up to a positive number" {:type :money/invalid-ratios :ratios []}]
         (failure 100 [])))
  (testing "whatever the amount"
    (is (= {:type :money/invalid-ratios :ratios [0 0 0]} (second (failure 0 [0 0 0]))))
    (is (= {:type :money/invalid-ratios :ratios [0 0 0]} (second (failure -5 [0 0 0]))))))

(defn- reference-allocate
  "The contract of shop.money/allocate, spelled out: the largest remainder
  method, earlier parts first on ties, negative amounts mirrored."
  [{:keys [amount currency]} ratios]
  (let [total (reduce + ratios)
        sign (if (neg? amount) -1 1)
        shares (mapv #(* (abs amount) %) ratios)
        bases (mapv #(quot % total) shares)
        leftover (- (abs amount) (reduce + bases))
        lucky (->> shares
                   (map-indexed (fn [i share] [i (rem share total)]))
                   (sort-by (fn [[i remainder]] [(- remainder) i]))
                   (take leftover)
                   (into #{} (map first)))]
    (vec (map-indexed (fn [i base]
                        {:amount (* sign (cond-> base (lucky i) inc)) :currency currency})
                      bases))))

(defn- random-cases
  "`n` reproducible [money ratios] pairs: up to `max-parts` ratios between 0 and
  `max-ratio` (never all zero) and an amount between -`max-amount` and
  `max-amount`."
  [seed n max-amount max-ratio max-parts]
  (let [random (Random. seed)
        between (fn [low high] (+ low (.nextInt random (inc (- high low)))))]
    (->> (repeatedly (fn []
                       [(eur (between (- max-amount) max-amount))
                        (vec (repeatedly (between 1 max-parts) #(between 0 max-ratio)))]))
         (filter (fn [[_ ratios]] (pos? (reduce + ratios))))
         (take n)
         doall)))

(deftest same-results-as-before-on-many-inputs
  (doseq [[label cases] [["small amounts, many ties" (random-cases 16 4000 25 3 6)]
                         ["everyday amounts" (random-cases 17 4000 100000 60 8)]
                         ["large amounts" (random-cases 18 2000 1000000000 100000 5)]]]
    (testing label
      (let [wrong (remove (fn [[m ratios]] (= (reference-allocate m ratios) (money/allocate m ratios)))
                          cases)]
        (is (= [] (map (fn [[m ratios]]
                         {:amount (:amount m)
                          :ratios ratios
                          :expected (mapv :amount (reference-allocate m ratios))
                          :actual (mapv :amount (money/allocate m ratios))})
                       (take 3 wrong))))
        (is (every? (fn [[m ratios]]
                      (= (:amount m) (reduce + (map :amount (money/allocate m ratios)))))
                    cases)
            "the parts add up to the amount")))))

;; The constraints on the rewritten code

(def ^:private source-file "src/shop/money.clj")

(def ^:private untouched-vars
  "What shop.money defines besides `allocate`; not part of the rewrite."
  '#{money zero assert-same-currency add subtract sum round-half-up multiply percentage
     amount-pattern parse format-money})

(defn- top-level-forms
  "The top-level forms of the source file as maps {:form :first-line :last-line}."
  []
  (binding [*ns* (the-ns 'shop.money)]
    (with-open [reader (LineNumberingPushbackReader. (io/reader source-file))]
      (loop [forms []]
        (let [form (read {:eof ::eof :read-cond :allow} reader)
              last-line (.getLineNumber reader)]
          (if (= ::eof form)
            forms
            (recur (conj forms {:form form
                                :first-line (or (:line (meta form)) last-line)
                                :last-line last-line}))))))))

(defn- head [form]
  (when (seq? form) (first form)))

(defn- defined-name [form]
  (when (seq? form) (second form)))

(defn- rewritten-forms
  "`allocate` and every top-level form that the namespace did not have before
  (the helpers introduced for it). Top-level (comment …) forms do not count."
  []
  (remove (fn [{:keys [form]}]
            (or (contains? '#{ns comment} (head form))
                (and (contains? '#{def defn defn-} (head form))
                     (contains? untouched-vars (defined-name form)))))
          (top-level-forms)))

(defn- qualified-symbols-in
  "All symbols in `form` as written, skipping nested (comment …) forms."
  [form]
  (->> (tree-seq coll? #(remove (fn [x] (= 'comment (head x))) %) form)
       (filter symbol?)
       set))

(defn- symbols-in
  "The simple names of all symbols in `form`, skipping nested (comment …) forms."
  [form]
  (into #{} (map (comp symbol name)) (qualified-symbols-in form)))

(def ^:private mutable-state
  '#{atom swap! reset! swap-vals! reset-vals! compare-and-set!
     volatile! vswap! vreset!
     ref ref-set alter commute ensure dosync
     agent send send-off
     transient persistent! conj! assoc! dissoc! disj! pop!
     with-local-vars var-set alter-var-root set!
     make-array object-array to-array into-array aclone aset
     boolean-array byte-array char-array short-array int-array long-array float-array double-array
     aset-boolean aset-byte aset-char aset-short aset-int aset-long aset-float aset-double})

(def ^:private loops-and-positions
  '#{loop recur while dotimes nth aget})

(def ^:private mutable-java-class
  #"(^|\.)(ArrayList|LinkedList|ArrayDeque|PriorityQueue|HashMap|LinkedHashMap|TreeMap|HashSet|LinkedHashSet|TreeSet|Vector|Stack|BitSet|StringBuilder|StringBuffer|Atomic\w+)\.?$")

(defn- mutable-java-class?
  "True when `sym` names one of the mutable JDK classes: `ArrayList`,
  `ArrayList.`, `java.util.ArrayList.` or `ArrayList/new`."
  [sym]
  (boolean (some #(re-find mutable-java-class %)
                 (remove nil? [(namespace sym) (name sym)]))))

(deftest allocate-is-still-there
  (is (some #(= 'allocate (defined-name (:form %))) (rewritten-forms)))
  (is (not (str/blank? (:doc (meta #'money/allocate)))) "allocate keeps a docstring"))

(deftest no-mutable-state
  (let [forms (map :form (rewritten-forms))
        symbols (into #{} (mapcat symbols-in) forms)]
    (doseq [sym (sort mutable-state)]
      (is (not (contains? symbols sym)) (str "`" sym "` is mutable state")))
    (is (= [] (sort (filter mutable-java-class? (mapcat qualified-symbols-in forms))))
        "no mutable Java objects")
    (testing "no def inside a function"
      (is (not-any? '#{def defn defn- defonce}
                    (mapcat #(symbols-in (when (seq? %) (rest %))) forms))))))

(deftest no-explicit-loops-or-positional-access
  (let [symbols (into #{} (mapcat (comp symbols-in :form)) (rewritten-forms))]
    (doseq [sym (sort loops-and-positions)]
      (is (not (contains? symbols sym)) (str "`" sym "` should not be needed")))))

(deftest at-most-forty-lines
  (let [sizes (map (fn [{:keys [form first-line last-line]}]
                     [(defined-name form) (inc (- last-line first-line))])
                   (rewritten-forms))]
    (is (<= (reduce + (map second sizes)) 40)
        (str "allocate and its helpers take " (pr-str sizes) " lines"))))
