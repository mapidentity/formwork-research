(ns sales.transform
  "Derives region and revenue for parsed sales.")

(def regions
  "Country code -> sales region."
  {"NL" :emea, "DE" :emea, "FR" :emea, "GB" :emea
   "US" :amer, "CA" :amer, "BR" :amer
   "JP" :apac, "AU" :apac})

(defn region-of
  "Returns the sales region for a country code such as \"NL\", or :other when the
   country is not assigned to a region."
  [country]
  (get regions country :other))

(defn enrich
  "Adds :region and :revenue (quantity × unit price) to a sale."
  [sale]
  (assoc sale
         :region (region-of (:country sale))
         :revenue (* (:quantity sale) (:unit-price sale))))
