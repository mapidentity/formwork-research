(ns shop.shipping
  "Shipping: weights, zone rates, packing into parcels and delivery
  estimates."
  (:require [shop.config :as config]
            [shop.money :as money]
            [shop.util :as util])
  (:import (java.time DayOfWeek Instant LocalDate ZoneId)))

(defn parcel-weight
  "Total weight in grams of `lines`."
  [lines]
  (util/sum-by (fn [{:keys [qty product]}] (* qty (:weight-g product))) lines))

(defn rate
  "Price of sending one parcel of `weight-g` grams to `zone`: the price of the
  first rate tier whose :max-weight-g is not exceeded. Throws ex-info of :type
  :shipping/unknown-zone, or :shipping/too-heavy when no tier is large
  enough."
  [config zone weight-g]
  (let [tiers (or (get-in config [:shipping :zones zone :rates])
                  (throw (ex-info (str "Unknown shipping zone: " zone)
                                  {:type :shipping/unknown-zone :zone zone})))]
    (if-let [tier (first (filter #(<= weight-g (:max-weight-g %)) tiers))]
      (money/money (:price tier) (:currency config))
      (throw (ex-info (str "No rate for a parcel of " weight-g " g to " zone)
                      {:type :shipping/too-heavy :zone zone :weight-g weight-g})))))

(defn- units
  "One {:sku :weight-g} map per unit in `lines`, in line order."
  [lines]
  (mapcat (fn [{:keys [sku qty product]}]
            (repeat qty {:sku sku :weight-g (:weight-g product)}))
          lines))

(defn- fill-parcel
  "Packs units from the front of `units` into one parcel for as long as they
  fit within `max-weight-g`. Returns [parcel remaining-units]."
  [units max-weight-g]
  (loop [parcel {:items {} :weight-g 0}
         units units]
    (let [{:keys [sku weight-g] :as unit} (first units)]
      (if (and unit (<= (+ (:weight-g parcel) weight-g) max-weight-g))
        (recur (-> parcel
                   (update-in [:items sku] (fnil inc 0))
                   (update :weight-g + weight-g))
               (rest units))
        [parcel units]))))

(defn batches
  "Lazily packs `lines` into parcels of at most `max-weight-g` grams. Units
  are packed greedily in line order, so a line may be spread over several
  parcels. A parcel is a map {:items {sku qty} :weight-g n}. Throws ex-info of
  :type :shipping/too-heavy when a single unit exceeds the limit."
  [lines max-weight-g]
  (letfn [(pack [units]
            (lazy-seq
             (when-let [[unit] (seq units)]
               (when (> (:weight-g unit) max-weight-g)
                 (throw (ex-info (str (:sku unit) " is too heavy to ship")
                                 {:type :shipping/too-heavy
                                  :sku (:sku unit)
                                  :weight-g (:weight-g unit)})))
               (let [[parcel remaining] (fill-parcel units max-weight-g)]
                 (cons parcel (pack remaining))))))]
    (pack (units lines))))

(defn- free-shipping-threshold
  "The value of the goods from which shipping to `zone` is free, or nil when
  it never is: the zone's own :free-shipping-threshold when the zone has that
  key (even with a nil value), otherwise the global one."
  [config zone]
  (let [zone-config (get-in config [:shipping :zones zone])]
    (if (contains? zone-config :free-shipping-threshold)
      (:free-shipping-threshold zone-config)
      (get-in config [:shipping :free-shipping-threshold]))))

(defn- with-surcharge
  "`rates`, the summed parcel rates for `zone`, plus the zone's
  :surcharge-percent of that sum when the zone has one."
  [config zone rates]
  (if-let [percent (get-in config [:shipping :zones zone :surcharge-percent])]
    (money/add rates (money/percentage rates percent))
    rates))

(defn cost
  "Shipping cost of sending `lines` to `region`. The lines are packed into
  parcels (see `batches`) and every parcel is charged the zone rate for its
  weight; parcels that weigh nothing ship for free. A zone with a
  :surcharge-percent adds that percentage of the summed parcel rates.
  Shipping is free altogether when `merchandise`, the money value of the
  goods, reaches the zone's :free-shipping-threshold or, for zones that do
  not have one of their own, the global one; a zone whose threshold is nil
  never ships for free. Throws ex-info of :type :shipping/unknown-region when
  no zone serves `region`."
  [config region lines merchandise]
  (let [currency (:currency config)
        zone (or (config/zone-for-region config region)
                 (throw (ex-info (str "We do not ship to " region)
                                 {:type :shipping/unknown-region :region region})))
        threshold (free-shipping-threshold config zone)]
    (if (and threshold (>= (:amount merchandise) threshold))
      (money/zero currency)
      (->> (batches lines (get-in config [:shipping :max-parcel-weight-g]))
           (remove (comp zero? :weight-g))
           (map #(rate config zone (:weight-g %)))
           (money/sum currency)
           (with-surcharge config zone)))))

(defn- business-day?
  [^LocalDate date]
  (not (contains? #{DayOfWeek/SATURDAY DayOfWeek/SUNDAY} (.getDayOfWeek date))))

(defn add-business-days
  "The date `days` (zero or more) business days after `date`; Saturdays and
  Sundays do not count."
  [^LocalDate date days]
  (if (zero? days)
    date
    (->> (iterate #(.plusDays ^LocalDate % 1) (.plusDays date 1))
         (filter business-day?)
         (drop (dec days))
         first)))

(defn estimate-delivery
  "The expected delivery date (a java.time.LocalDate) of a parcel handed to
  the carrier at the instant `shipped-at`, bound for `zone`. Transit time is
  counted in business days from the shipping date in the shop's time zone."
  [config zone ^Instant shipped-at]
  (let [transit-days (or (get-in config [:shipping :zones zone :transit-days])
                         (throw (ex-info (str "Unknown shipping zone: " zone)
                                         {:type :shipping/unknown-zone :zone zone})))
        shipped-on (.toLocalDate (.atZone shipped-at (ZoneId/of (:time-zone config))))]
    (add-business-days shipped-on transit-days)))
