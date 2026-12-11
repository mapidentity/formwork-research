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
          q (quot n d)
          twice-rem (* 2 (abs (rem n d)))]
      (long (cond
              (< twice-rem d) q
              (neg? n) (dec q)
              :else (inc q))))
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
  [m ratios]
  (let [rs (vec ratios)
        n (count rs)
        total (atom 0)
        i (atom 0)]
    (while (< @i n)
      (reset! total (+ @total (nth rs @i)))
      (swap! i inc))
    (if (not (pos? @total))
      (throw (ex-info "Ratios must add up to a positive number"
                      {:type :money/invalid-ratios :ratios ratios}))
      (let [negative (if (< (:amount m) 0) true false)
            amount (if negative (- 0 (:amount m)) (:amount m))
            parts (atom [])
            rests (atom [])
            given (atom 0)]
        ;; first pass: the whole units of every part, and what is left of it
        (reset! i 0)
        (while (< @i n)
          (let [share (* amount (nth rs @i))]
            (swap! parts conj (quot share @total))
            (swap! rests conj (rem share @total))
            (reset! given (+ @given (quot share @total))))
          (swap! i inc))
        ;; second pass: hand out the remaining units one at a time
        (loop [left (- amount @given)]
          (if (> left 0)
            (let [best (atom -1)]
              (loop [j 0]
                (if (< j n)
                  (do
                    (if (not (nil? (nth @rests j)))
                      (if (= @best -1)
                        (reset! best j)
                        (if (> (nth @rests j) (nth @rests @best))
                          (reset! best j)
                          nil))
                      nil)
                    (recur (+ j 1)))
                  nil))
              (swap! parts assoc @best (+ (nth @parts @best) 1))
              (swap! rests assoc @best nil)
              (recur (- left 1)))
            nil))
        ;; third pass: build the result and put the sign back
        (let [result (atom [])]
          (reset! i 0)
          (while (< @i n)
            (if negative
              (swap! result conj {:amount (- 0 (nth @parts @i)) :currency (:currency m)})
              (swap! result conj {:amount (nth @parts @i) :currency (:currency m)}))
            (swap! i inc))
          @result)))))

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
