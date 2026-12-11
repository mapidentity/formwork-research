(ns blog.plugins
  "Text filters that templates can refer to by keyword. Filters are resolved lazily so
   that plugins can register functions from namespaces that are not loaded yet.")

(def default-filters
  "Filter keyword -> fully qualified symbol of a one-argument function."
  {:slug 'blog.utils.string-helpers/slugify-str
   :title 'blog.utils.string-helpers/title-case
   :upper 'clojure.string/upper-case})

(defn resolve-filter
  "Returns the function registered under `k`, loading its namespace when necessary."
  [k]
  (if-let [sym (get default-filters k)]
    (requiring-resolve sym)
    (throw (ex-info (str "Unknown filter: " k) {:filter k}))))

(defn apply-filters
  "Applies the filters named by `ks` to `s`, left to right."
  [s ks]
  (reduce (fn [acc k] ((resolve-filter k) acc)) s ks))
