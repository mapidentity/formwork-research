;; Scripted check: how the form-level tools treat the hard cases of structural editing
;; (metadata, multiple arities, reader conditionals, discarded forms, multimethods, protocols,
;; records, custom defining forms, syntax quote, strings and comments). Output is read by a person.
;;   bb -cp src:resources test/scenarios/hard_cases.clj
(require '[formwork.forms :as forms] '[formwork.repair :as repair] '[clojure.string :as str])
(def text (str/join "\n"
  ["(ns demo.core"
   "  (:require [clojure.string :as str]))"
   ""
   ";; a comment that belongs to f"
   "(defn ^:private f"
   "  \"doc\""
   "  ([x] (f x 1))"
   "  ([x y] (+ x y)))"
   ""
   "#?(:clj (defn platform [] :clj)"
   "   :cljs (defn platform [] :cljs))"
   ""
   "#_(defn discarded [] 1)"
   ""
   "(defmulti area :shape)"
   "(defmethod area :circle [{:keys [r]}] (* 3 r r))"
   "(defmethod area :square [{:keys [s]}] (* s s))"
   ""
   "(defprotocol Store (put! [this k v]))"
   "(extend-protocol Store"
   "  clojure.lang.Atom"
   "  (put! [this k v] (swap! this assoc k v)))"
   ""
   "(defrecord Mem [state]"
   "  Store"
   "  (put! [this k v] (swap! state assoc k v)))"
   ""
   "(defroute home \"/\" [] {:status 200})"
   ""
   "(def table `(~@(map inc [1 2]) '(a b)))"
   ""
   "(comment (f 1))"
   ""]))
(println "--- index")
(doseq [x (forms/index text)] (println (format "%-16s id=%-22s lines %d-%d" (:kind x) (pr-str (:id x)) (:start-line x) (:end-line x))))
(println "--- replace a multi-arity private defn by name; comment and metadata of others untouched?")
(let [r (forms/replace-form text "f" "(defn ^:private f\n  \"doc\"\n  ([x] (f x 2))\n  ([x y] (* x y)))")]
  (println (keys r))
  (println (subs (str (or (:text r) r)) 0 (min 230 (count (str (or (:text r) r)))))))
(println "--- replace defmethod by dispatch value")
(let [r (forms/replace-form text "area :square" "(defmethod area :square [{:keys [s]}] (* s s 1))")]
  (println (select-keys r [:error :status]) (some? (:text r)) (when (:text r) (re-find #"\(defmethod area :square.*" (:text r)))))
(println "--- replace by ambiguous name `area`")
(println (dissoc (forms/replace-form text "area" "(defmulti area :kind)") :text))
(println "--- replace-sexp inside a syntax-quoted form and with different whitespace")
(let [r (forms/replace-sexp text "(map inc   [1 2])" "(map dec [1 2])" {})]
  (println (dissoc r :text) (when (:text r) (re-find #"\(def table.*" (:text r)))))
(println "--- replace-sexp: match that exists in a comment and in a string only")
(let [t2 "(defn g [] \"(f 1)\") ; (f 1)\n(defn h [] (f 1))\n"
      r (forms/replace-sexp t2 "(f 1)" "(f 2)" {})]
  (println (dissoc r :text) (pr-str (:text r))))
(println "--- reader conditional form: can it be addressed?")
(println (dissoc (forms/replace-form text "platform" "(defn platform [] :x)") :text))
