(ns formwork.legacy.parinferish-repair
  "The first implementation of block-scoped repair, built on parinferish's indent mode.
   Kept only so that benchmarks can compare it with formwork.infer: parinferish also moves
   closing delimiters that sit in the middle of a line (`(let [[a b] c` followed by a line
   indented one column deeper becomes `(let [[a b c ...]]`), which changes what code means."
  (:require [clojure.string :as str]
            [formwork.repair :refer [check]]
            [parinferish.core :as par]))

(def ^:private closers #{")" "]" "}"})

;; ---------------------------------------------------------------------------------------
;; Block-scoped repair.
;;
;; Parinfer's indent mode re-derives every closing delimiter from indentation. Run over a
;; whole file it also "fixes" healthy forms whose indentation happens to disagree with their
;; (valid) delimiters — silently changing their meaning. We therefore work per top-level
;; block: a block that reads on its own is kept byte-for-byte; only blocks that do not read
;; are rewritten.

(defn- leaves
  "Leaf tokens of a parinferish node as [text action] pairs."
  [node]
  (if (= :collection (first node))
    (mapcat leaves (rest node))
    [[(apply str (rest node)) (:action (meta node))]]))

(defn- starts-block?
  "A top-level node begins a new block unless it is whitespace, a comment, or a stray
   delimiter that parinfer wants to drop (which belongs to the form before it)."
  [node]
  (let [m (meta node)]
    (not (or (:whitespace? m)
             (= :comment (first node))
             (= :remove (:action m))))))

(defn- leaf-changes
  "Inserted and removed delimiters as [{:offset <lines below the block's first line>
   :added \")\" :removed \"]\"}], one entry per affected line. A repair never adds or removes
   a line break, so line numbers are the same before and after."
  [ls]
  (->> (reduce (fn [{:keys [line] :as acc} [text action]]
                 (case action
                   :insert (update-in acc [:changes line :added] str text)
                   :remove (update-in acc [:changes line :removed] str text)
                   (assoc acc :line (+ line (count (re-seq #"\n" text))))))
               {:line 0 :changes (sorted-map)}
               ls)
       :changes
       (mapv (fn [[offset m]] (assoc m :offset offset)))))

(defn- block-texts [nodes]
  (let [ls (mapcat leaves nodes)]
    {:original (apply str (map first (remove #(= :insert (second %)) ls)))
     :inferred (apply str (map first (remove #(= :remove (second %)) ls)))
     :closers-only? (every? (fn [[text action]] (or (nil? action) (closers text))) ls)
     :changes (leaf-changes ls)}))

(defn- group-blocks [nodes]
  (reduce (fn [groups node]
            (if (or (empty? groups) (starts-block? node))
              (conj groups [node])
              (update groups (dec (count groups)) conj node)))
          []
          nodes))

(defn- blocks
  "Top-level blocks of `text` as parinfer's indent mode sees them, each with its :original
   text, the text :inferred from indentation, the 1-based :line it starts on and whether it
   :reads? on its own."
  [text filename]
  (when-let [parsed (try (par/parse text {:mode :indent}) (catch Exception _ nil))]
    (when-not (:error? (meta parsed))
      (loop [groups (group-blocks parsed), line 1, acc []]
        (if-let [group (first groups)]
          (let [{:keys [original] :as b} (block-texts group)]
            (recur (rest groups)
                   (+ line (count (re-seq #"\n" original)))
                   (conj acc (assoc b :line line :reads? (nil? (check original filename))))))
          acc)))))

(defn- line-range [{:keys [line original]}]
  (let [n (count (re-seq #"\n" (str/trimr original)))]
    (if (zero? n) (str "line " line) (str "lines " line "–" (+ line n)))))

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
     {:status :failed :error <check result>}              not repairable deterministically

   A repair is accepted only if the original has a delimiter error, the result reads, only
   blocks that did not read were changed, the only changes are closing delimiters, and no
   block needs changes on more than `max-lines-per-block` lines (default 2: one miscounted
   run of closers, or one closer in the wrong place). Disagreement between indentation and
   delimiters in many places means something else is wrong - a broken string or character
   literal, pasted text - and balancing would only hide it."
  ([text] (repair text nil))
  ([text filename] (repair text filename nil))
  ([text filename {:keys [max-lines-per-block] :or {max-lines-per-block 2}}]
   (let [err (check text filename)]
     (cond
       (nil? err) {:status :ok}
       (not= :delimiter (:kind err)) {:status :failed :error err}
       (:hint err) {:status :failed :error err}
       :else
       (let [bs (blocks text filename)
             broken (remove :reads? bs)
             fixed (apply str (map #(if (:reads? %) (:original %) (:inferred %)) bs))]
         (if (and (seq bs)
                  (= text (apply str (map :original bs)))   ; tokenizer round-trips the input
                  (seq broken)
                  (every? :closers-only? broken)
                  (every? #(<= (count (:changes %)) max-lines-per-block) broken)
                  (not= fixed text)
                  (nil? (check fixed filename)))
           (let [changes (vec (for [b broken, c (:changes b)]
                                (-> c (assoc :line (+ (:line b) (:offset c))) (dissoc :offset))))]
             {:status :repaired
              :text fixed
              :blocks (mapv #(select-keys % [:line]) broken)
              :changes changes
              :summary (str/join "; " (map describe-change changes))})
           {:status :failed :error err}))))))

(defn indentation-mismatches
  "For text that reads: top-level blocks whose indentation implies a different nesting than
   their delimiters. In freshly generated code this almost always means a form ended up
   inside or outside the wrong parent. Returns [{:line n :range <text such as: lines 3–6>}]."
  ([text] (indentation-mismatches text nil))
  ([text filename]
   (when (nil? (check text filename))
     (->> (blocks text filename)
          (filter #(and (:reads? %) (not= (:original %) (:inferred %)) (:closers-only? %)))
          (mapv (fn [b] {:line (:line b) :range (line-range b)}))))))
