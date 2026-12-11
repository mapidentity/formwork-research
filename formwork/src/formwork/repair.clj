(ns formwork.repair
  "Delimiter checking and conservative, deterministic repair.

   `check` answers: does this text read as Clojure, and if not, where exactly is the problem?
   `repair` fixes unbalanced closing delimiters by inferring them from indentation
   (formwork.infer) — but only when the text does not read at all, and only by rewriting
   closing delimiters at the ends of lines. Code that already reads is never changed."
  (:require [clojure.string :as str]
            [edamame.core :as e]
            [formwork.infer :as infer]))

(def ^:private reader-opts
  {:all true
   :read-cond :allow
   :readers (fn [_tag] identity)   ; unknown tagged literals are fine
   :auto-resolve name
   ;; keep `sym distinct from 'sym, as the real reader does (#{'require `require} is valid)
   :syntax-quote {:resolve-symbol (fn [sym] (if (namespace sym) sym (symbol "syntax-quoted" (name sym))))}})

(defn- platforms
  "Reader-conditional feature sets to read with. Every branch is scanned for balanced
   delimiters whichever platform is selected, so one platform is enough for delimiter errors."
  [filename]
  (case (some-> filename str (str/split #"\.") last str/lower-case)
    "cljs" [#{:cljs}]
    "bb" [#{:bb :clj}]
    "cljd" [#{:cljd}]
    [#{:clj}]))

(defn- error-map [ex]
  (let [d (ex-data ex)
        msg (str (ex-message ex))]
    (if (= :edamame/error (:type d))
      (cond-> {:kind (if (or (contains? d :edamame/opened-delimiter)
                             (contains? d :edamame/expected-delimiter)
                             (re-find #"(?i)unmatched delimiter|EOF while reading" msg))
                       :delimiter
                       :syntax)
               :message msg
               :row (:row d)
               :col (:col d)}
        (:edamame/opened-delimiter d)
        (assoc :opened (merge {:delimiter (:edamame/opened-delimiter d)}
                              (select-keys (:edamame/opened-delimiter-loc d) [:row :col])))
        (:edamame/expected-delimiter d)
        (assoc :expected (:edamame/expected-delimiter d)))
      {:kind :syntax :message msg})))

(defn- foreign-literal-hint
  "Character literals written the way other languages write them - `'['`, `'('`, `'\"'` - are
   read by Clojure as a quote followed by an opening delimiter, so the reader reports a
   delimiter error somewhere else entirely. Balancing delimiters would hide the real mistake."
  [text]
  (when-let [m (re-find #"'([\[\](){}\"])'" text)]
    (str "`" (first m) "` is not a character literal in Clojure; characters are written with a "
         "backslash: `\\" (second m) "`")))

(defn check
  "Returns nil when `text` reads as Clojure/EDN. Otherwise a map
     {:kind    :delimiter | :syntax
      :message reader message
      :row :col              position of the error (1-based)
      :opened {:delimiter \"(\" :row r :col c}   for delimiter errors: the form left open
      :expected \")\"
      :hint    likely real cause, when the reader's message is misleading}
   `filename` (optional) selects the reader-conditional platforms by extension."
  ([text] (check text nil))
  ([text filename]
   (some (fn [features]
           (try
             (e/parse-string-all text (assoc reader-opts :features features))
             nil
             (catch clojure.lang.ExceptionInfo ex
               (let [hint (foreign-literal-hint text)]
                 (cond-> (error-map ex) hint (assoc :hint hint))))
             (catch Exception ex
               {:kind :syntax :message (or (ex-message ex) (str (class ex)))})))
         (platforms filename))))

(defn describe
  "One-line human/model readable description of a `check` result."
  [{:keys [kind message row col opened hint]}]
  (str (if (= :delimiter kind) "unbalanced delimiters: " "syntax error: ")
       (first (str/split-lines (str message)))
       (when (and row col (not (re-find #"\[at line|at \[" (str message))))
         (str " at " row ":" col))
       (when (and opened (:row opened) (not (str/includes? (str message) "to match")))
         (str " (`" (:delimiter opened) "` opened at " (:row opened) ":" (:col opened) " is never closed)"))
       (when hint (str ". Likely cause: " hint))))

;; ---------------------------------------------------------------------------------------
;; Block-scoped repair.
;;
;; Inferring closers from indentation over a whole file would also "fix" healthy forms whose
;; indentation happens to disagree with their (valid) delimiters — silently changing their
;; meaning. We therefore work per top-level block: a block that reads on its own is kept
;; byte-for-byte; only blocks that do not read are re-inferred (see formwork.infer).

(defn- analysed-blocks [text filename]
  (mapv (fn [b]
          (let [reads? (nil? (check (:text b) filename))]
            (assoc b :reads? reads? :inferred (infer/infer (:text b)))))
        (infer/blocks text)))

(defn- describe-change [{:keys [line added removed]}]
  (str "line " line ": "
       (str/join ", " (remove nil? [(when removed (str "removed `" removed "`"))
                                    (when added (str "added `" added "`"))]))))

(defn repair
  "Tries to repair `text` when it has a delimiter error.

   Returns one of
     {:status :ok}                                        text already reads; nothing done
     {:status :repaired :text fixed
      :changes [{:line 12 :added \")\"} {:line 20 :removed \"]\" :added \")\"}]
      :summary \"line 12: added `)`; line 20: removed `]`, added `)`\"
      :blocks [{:line n} ..]}                              top-level blocks that were re-inferred
     {:status :failed :error <check result> :why keyword}  not repairable deterministically

   A repair is accepted only if the original has a delimiter error, every block that does
   not read can be re-inferred from its indentation by rewriting closing delimiters at line
   ends only, no block needs changes on more than `max-lines-per-block` lines (default 2:
   one miscounted run of closers, or one closer in the wrong place), and the result reads.
   Disagreement between indentation and delimiters in many places means something else is
   wrong - a broken string or character literal, pasted text, stale indentation - and
   balancing would only hide it."
  ([text] (repair text nil))
  ([text filename] (repair text filename nil))
  ([text filename {:keys [max-lines-per-block] :or {max-lines-per-block 2}}]
   (let [err (check text filename)
         fail (fn [why] {:status :failed :error err :why why})]
     (cond
       (nil? err) {:status :ok}
       (not= :delimiter (:kind err)) (fail :not-a-delimiter-error)
       (:hint err) (fail :foreign-literal)
       :else
       (let [bs (analysed-blocks text filename)
             broken (remove :reads? bs)
             fixed (apply str (map #(if (:reads? %) (:text %) (get-in % [:inferred :text])) bs))]
         (cond
           (empty? broken) (fail :no-broken-block)
           (some #(:error (:inferred %)) broken) (fail (:error (:inferred (first (filter #(:error (:inferred %)) broken)))))
           (some #(> (count (:changes (:inferred %))) max-lines-per-block) broken) (fail :too-many-lines)
           (= fixed text) (fail :no-change)
           (some? (check fixed filename)) (fail :still-unreadable)
           :else
           (let [changes (vec (for [b broken, c (:changes (:inferred b))]
                                (update c :line + (:line b) 1)))]
             {:status :repaired
              :text fixed
              :blocks (mapv #(hash-map :line (inc (:line %))) broken)
              :changes changes
              :summary (str/join "; " (map describe-change changes))})))))))

;; ---------------------------------------------------------------------------------------
;; Indentation mismatches in text that reads.

(defn- clip [s n] (let [s (str/trim (str s))] (if (> (count s) n) (str (subs s 0 n) "…") s)))

(defn- mismatch
  "Describes the first disagreement in a block. `lines` are the block's lines, `base` its
   0-based first line."
  [lines base {:keys [line trail-line closed reopened]}]
  (when line
    (let [n (fn [l] (+ base l 1))
          src (fn [l] (clip (nth lines l "") 60))
          form (fn [o] (str "`" (clip (subs (nth lines (:line o) "") (min (:col o) (count (nth lines (:line o) "")))) 40) "`"
                            " (line " (n (:line o)) ")"))]
      (cond
        (seq reopened)
        {:line (n line)
         :key [:inside (src line)]
         :text (str "line " (n line) " `" (src line) "` is indented as part of " (form (first reopened))
                    ", but the delimiters end that form on line " (n trail-line) ".")}
        (seq closed)
        {:line (n line)
         :key [:after (src line)]
         :text (str "line " (n line) " `" (src line) "` is indented as if " (form (peek closed))
                    " had ended before it, but by the delimiters it is still inside that form.")}))))

(defn indentation-mismatches
  "For text that reads: places where the indentation implies a different nesting than the
   delimiters. In freshly written code this usually means a form ended up inside or outside
   the wrong parent - the kind of mistake that still compiles. One entry per top-level block:
   [{:line n :range \"line n\" :key stable-identity :text description}]."
  ([text] (indentation-mismatches text nil))
  ([text filename]
   (when (nil? (check text filename))
     (vec (for [b (infer/blocks text)
                :let [r (infer/infer (:text b))]
                :when (and (not (:error r)) (:changed? r))
                :let [m (mismatch (str/split-lines (:text b)) (:line b) (first (:reasons r)))]
                :when m]
            (assoc m :range (str "line " (:line m))))))))
