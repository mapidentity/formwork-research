(ns shop.pricing
  "Pricing of carts: subtotals, discounts, tax and the final quote.

  Catalog prices exclude tax. Discounts apply to the order as a whole: their
  combined value is spread over the lines in proportion to the line totals,
  and tax is calculated on what remains of each line."
  (:require [shop.cart :as cart]
            [shop.config :as config]
            [shop.money :as money]
            [shop.shipping :as shipping]
            [shop.util :as util]))

(defn subtotal
  "Sum of the line totals of `lines` in `currency`."
  [currency lines]
  (money/sum currency (map :line-total lines)))

(defmulti apply-discount
  "The amount of money `discount` takes off `lines`. Dispatches on
  :discount/type:

    {:discount/type :discount/percentage :percent 10}
    {:discount/type :discount/percentage :percent 10 :category :books}
    {:discount/type :discount/fixed :amount 500}
    {:discount/type :discount/bulk :sku \"CHOC-BAR\" :min-qty 10 :percent 20}"
  (fn [discount _currency _lines] (:discount/type discount)))

(defmethod apply-discount :discount/percentage
  [{:keys [percent category]} currency lines]
  (let [eligible (cond->> lines
                   category (filter #(= category (get-in % [:product :category]))))]
    (money/percentage (subtotal currency eligible) percent)))

(defmethod apply-discount :discount/fixed
  [{:keys [amount]} currency lines]
  (money/money (min amount (:amount (subtotal currency lines))) currency))

(defmethod apply-discount :discount/bulk
  [{:keys [sku min-qty percent]} currency lines]
  (let [{:keys [qty line-total]} (get (util/index-by :sku lines) sku)]
    (if (and qty (>= qty min-qty))
      (money/percentage line-total percent)
      (money/zero currency))))

(defmethod apply-discount :default
  [discount _currency _lines]
  (throw (ex-info (str "Unknown discount type: " (:discount/type discount))
                  {:type :pricing/unknown-discount :discount discount})))

(defn discount-total
  "Combined value of `discounts` on `lines`, capped at the subtotal."
  [discounts currency lines]
  (let [goods (subtotal currency lines)
        total (money/sum currency (map #(apply-discount % currency lines) discounts))]
    (if (> (:amount total) (:amount goods))
      goods
      total)))

(defn- with-net-totals
  "Spreads `discount` over `lines` in proportion to their line totals and adds
  the resulting :net-total to every line."
  [lines discount]
  (let [shares (if (pos? (:amount discount))
                 (money/allocate discount (map (comp :amount :line-total) lines))
                 (repeat (money/zero (:currency discount))))]
    (mapv (fn [line share]
            (assoc line :net-total (money/subtract (:line-total line) share)))
          lines
          shares)))

(defn tax
  "Tax due on `lines` in `region`. Every line is taxed on its :net-total (or
  its :line-total when no discount has been spread yet) at the rate of its
  product's tax class."
  [config region lines]
  (->> lines
       (map (fn [{:keys [product net-total line-total]}]
              (money/percentage (or net-total line-total)
                                (config/tax-rate config region (:tax-class product)))))
       (money/sum (:currency config))))

(defn coupon-discount
  "The discount map that the coupon `code` from the :coupons table of `config`
  gives on a cart with subtotal `goods` (money) at the instant `now`.

  Throws ex-info with the code under :coupon and a :type of :coupon/unknown
  when there is no such coupon, :coupon/expired when `now` is at or after the
  coupon's :expires-at, or :coupon/not-applicable (with the :min-subtotal)
  when `goods` is below the coupon's :min-subtotal. The conditions are checked
  in that order."
  [config code goods now]
  (let [{:keys [discount min-subtotal expires-at] :as coupon}
        (get-in config [:coupons code])]
    (cond
      (nil? coupon)
      (throw (ex-info (str "Unknown coupon: " code)
                      {:type :coupon/unknown :coupon code}))

      (and expires-at (>= (inst-ms now) (inst-ms expires-at)))
      (throw (ex-info (str "Coupon " code " has expired")
                      {:type :coupon/expired :coupon code}))

      (and min-subtotal (< (:amount goods) min-subtotal))
      (throw (ex-info (str "Coupon " code " needs a subtotal of at least "
                           (money/format-money (money/money min-subtotal (:currency goods))))
                      {:type :coupon/not-applicable
                       :coupon code
                       :min-subtotal min-subtotal}))

      :else
      discount)))

(defn quote-cart
  "Prices `cart` against `catalog`. Returns

    {:lines    the cart lines, each with a :net-total: the line total minus
               the line's share of the discount
     :subtotal sum of the line totals
     :discount combined value of the discounts
     :tax      tax on the net totals, at the rates of the region
     :shipping shipping cost
     :total    subtotal - discount + tax + shipping
     :coupon   the coupon code that was applied; absent without a coupon}

  Options: :region (defaults to the configured :default-region), :discounts
  (a seq of discount maps, see `apply-discount`), :coupon (a code from the
  :coupons table of `config`, whose discount is applied on top of :discounts)
  and :now (the java.time.Instant at which the coupon is checked; see
  `coupon-discount` for the errors)."
  ([config catalog cart]
   (quote-cart config catalog cart {}))
  ([config catalog cart {:keys [region discounts coupon now]}]
   (let [currency (:currency config)
         region (or region (:default-region config))
         lines (cart/lines catalog cart)
         goods (subtotal currency lines)
         discounts (cond-> (vec discounts)
                     coupon (conj (coupon-discount config coupon goods now)))
         discount (discount-total discounts currency lines)
         merchandise (money/subtract goods discount)
         net-lines (with-net-totals lines discount)
         tax-due (tax config region net-lines)
         shipping-cost (shipping/cost config region net-lines merchandise)]
     (cond-> {:lines net-lines
              :subtotal goods
              :discount discount
              :tax tax-due
              :shipping shipping-cost
              :total (money/add merchandise tax-due shipping-cost)}
       coupon (assoc :coupon coupon)))))
