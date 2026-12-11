(ns shop.money
  "Monetary amounts as plain maps {:amount <long> :currency <keyword>}, where
  :amount counts minor units (cents).

  Arithmetic is exact. Operations that can yield a fraction of a minor unit
  round half away from zero."
  (:require [clojure.string :as str]))

(defn money
  "A money value of `amount` minor units in `currency`."
  [amount currency]
  {:amount amount :currency currency})

(defn zero
  "Zero in `currency`."
  [currency]
  (money 0 currency))

(defn- assert-same-currency
  [a b]
  (when (not= (:currency a) (:currency b))
    (throw (ex-info "Cannot combine amounts in different currencies"
                    {:type :money/currency-mismatch
                     :currencies [(:currency a) (:currency b)]}))))

(defn add
  "Adds money values of the same currency."
  ([a] a)
  ([a b]
   (assert-same-currency a b)
   (update a :amount + (:amount b)))
  ([a b & more]
   (reduce add (add a b) more)))

(defn subtract
  "Subtracts `b` from `a`; both must be in the same currency."
  [a b]
  (assert-same-currency a b)
  (update a :amount - (:amount b)))

(defn sum
  "The total of `amounts` in `currency`; zero when there are none."
  [currency amounts]
  (reduce add (zero currency) amounts))

(defn- round-half-up
  "Rounds a rational number to the nearest long, ties away from zero."
  [x]
  (if (ratio? x)
    (let [n (numerator x)
          d (denominator x)
          fraction (mod n d)
          floor (quot (- n fraction) d)]
      (long (if (< (* 2 fraction) d)
              floor
              (inc floor))))
    (long x)))

(defn multiply
  "Multiplies `m` by `factor` (any number), rounding half away from zero."
  [m factor]
  (update m :amount #(round-half-up (* % (rationalize factor)))))

(defn percentage
  "`percent` percent of `m`, e.g. (percentage m 21) for 21%."
  [m percent]
  (multiply m (/ (rationalize percent) 100)))

(defn allocate
  "Splits `m` into one part per ratio, proportional to `ratios` (non-negative
  integers), without losing a minor unit: every part is first rounded towards
  zero and the minor units left over go, one each, to the parts with the
  largest remainders (earlier parts first when remainders tie).

    (allocate (money 100 :EUR) [1 1 1]) ;=> amounts 34, 33 and 33"
  [{:keys [amount currency]} ratios]
  (let [total (reduce + ratios)]
    (when-not (pos? total)
      (throw (ex-info "Ratios must add up to a positive number"
                      {:type :money/invalid-ratios :ratios ratios})))
    (let [sign (if (neg? amount) -1 1)
          shares (mapv #(* (abs amount) %) ratios)
          bases (mapv #(quot % total) shares)
          leftover (- (abs amount) (reduce + bases))
          largest-first (fn [[_ a] [_ b]] (compare b a))
          lucky (->> shares
                     (map-indexed (fn [i share] [i (rem share total)]))
                     (into (sorted-set-by largest-first))
                     (take leftover)
                     (into #{} (map first)))]
      (vec (map-indexed (fn [i base]
                          (money (* sign (cond-> base (lucky i) inc)) currency))
                        bases)))))

(def ^:private amount-pattern
  #"(-)?(\d+)(?:\.(\d{1,2}))?\s+([A-Z]{3})")

(defn parse
  "Parses text such as \"12.34 EUR\", \"12 EUR\" or \"-0.5 USD\" into money.
  Returns nil when `s` is not an amount followed by a three-letter currency
  code."
  [s]
  (when-let [[_ minus units fraction currency]
             (and (string? s) (re-matches amount-pattern (str/trim s)))]
    (let [minor (+ (* 100 (Long/parseLong units))
                   (if fraction
                     (Long/parseLong (subs (str fraction "0") 0 2))
                     0))]
      (money (if minus (- minor) minor) (keyword currency)))))

(defn format-money
  "Formats `m` as text that `parse` reads back, e.g. \"12.34 EUR\"."
  [{:keys [amount currency]}]
  (format "%s%d.%02d %s"
          (if (neg? amount) "-" "")
          (quot (abs amount) 100)
          (rem (abs amount) 100)
          (name currency)))
