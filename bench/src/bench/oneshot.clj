(ns bench.oneshot
  "Single-shot function synthesis (no tools): the model gets a problem, replies once, and the
   reply is executed against tests in a fresh JVM. Measures raw Clojure competence and, in
   particular, how often generated code fails to read / compile / run / pass.

   Usage:
     bb -m bench.oneshot --exp NAME --dataset humaneval-clj --variants high,low,none [--limit N] [--workers N] [--reps N]

   Datasets are JSONL files in bench/datasets with {name, prompt, tests} (MultiPL-E layout:
   `prompt` is a function header + docstring to complete, `tests` a clojure.test script)."
  (:require [babashka.fs :as fs]
            [bench.llm :as llm]
            [bench.paths :as paths]
            [bench.sandbox :as sb]
            [bench.task :as task]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def datasets-root (paths/path "bench/datasets"))
(def results-root (paths/path "results"))
(def runner "/opt/clj-cache/oneshot_runner.clj")

(def clojure-cp
  (delay (str/join ":" (map str (concat (fs/glob sb/m2-dir "org/clojure/clojure/1.12.3/clojure-1.12.3.jar")
                                        (fs/glob sb/m2-dir "org/clojure/spec.alpha/*/spec.alpha-*.jar")
                                        (fs/glob sb/m2-dir "org/clojure/core.specs.alpha/*/core.specs.alpha-*.jar"))))))

(defn load-dataset [name]
  (with-open [r (io/reader (str datasets-root "/" name ".jsonl"))]
    (mapv #(json/parse-string % true) (line-seq r))))

;; ------------------------------------------------------------ prompt styles

(def completion-instruction
  "Complete the following Clojure function. Reply with the complete function definition (keeping the given name and parameters) in a single ```clojure code block. Helper definitions may go in the same block. Do not include tests or example calls.")

(defn user-prompt [item]
  (or (:user item)
      (str completion-instruction "\n\n```clojure\n" (str/trimr (:prompt item)) "\n```")))

;; ------------------------------------------------------------ idiom interventions (E14)

(def idiom-skill
  "A short statement of what idiomatic Clojure looks like, of the kind a skill or a project's
   agent instructions would carry."
  "Write idiomatic Clojure:
- Express iteration with sequence functions (`map`, `filter`, `keep`, `reduce`, `into`, `some`, `every?`, `partition`, `frequencies`, `group-by`, `iterate`, `take-while`) or transducers. Use `loop`/`recur` only when the computation really is not a map, filter or fold. No index arithmetic over collections.
- No atoms, volatiles or other mutable state for a local computation.
- Use what the core library and `clojure.string` already provide (`str/join`, `str/reverse`, `zero?`, `pos?`, `seq`, `not-empty`, `update`, `merge-with`, `mapv`, `filterv`, `max-key`, `sort-by`) instead of rebuilding it.
- `when` for a conditional without else; `cond`, `case` or `condp` instead of nested `if`.
- Destructure arguments; name intermediate values with `let`; thread a pipeline of three or more steps with `->` or `->>`.
- Small pure functions that transform data. No helper that is used once and adds nothing.
- The simplest code that is correct is the best code.")

(def idiom-examples
  "Curated before/after pairs."
  "Prefer the idiomatic form in each of these pairs.

Instead of
```clojure
(loop [xs xs, acc 0]
  (if (empty? xs) acc
      (recur (rest xs) (if (even? (first xs)) (+ acc (* (first xs) (first xs))) acc))))
```
write
```clojure
(transduce (comp (filter even?) (map #(* % %))) + 0 xs)
```

Instead of
```clojure
(let [counts (atom {})]
  (doseq [w words] (swap! counts update w (fnil inc 0)))
  @counts)
```
write
```clojure
(frequencies words)
```

Instead of
```clojure
(apply str (interpose \", \" (into [] (map name ks))))
```
write
```clojure
(str/join \", \" (map name ks))
```

Instead of
```clojure
(if (< n 0) :negative (if (= n 0) :zero (if (< n 10) :small :large)))
```
write
```clojure
(cond (neg? n) :negative (zero? n) :zero (< n 10) :small :else :large)
```

Instead of
```clojure
(loop [i 0, out []]
  (if (>= i (dec (count v))) out
      (recur (inc i) (conj out (- (nth v (inc i)) (nth v i))))))
```
write
```clojure
(mapv - (rest v) v)
```")

(def review-request
  "Review your solution the way an experienced Clojure developer would: can it be simpler or more idiomatic (sequence functions instead of explicit loops, no needless state, functions that the core library or clojure.string already provide)? Reply with the complete final code in a single ```clojure code block. If it is already good, repeat it unchanged. Do not change its behaviour.")

(def splint-deps "{:deps {io.github.noahtheduke/splint {:mvn/version \"1.26.0\"}}}")
(def splint-ignored #{"lint/prefer-method-values" "naming/lisp-case"})

(defn splint-findings
  "Idiom findings of splint for one candidate: [{:line :message :form :alt :rule}]."
  [worker code]
  (let [dir (str (sb/home worker) "/oneshot-lint")]
    (sb/fresh-dir! worker dir)
    (spit (str dir "/cand.clj") code)
    (sb/chown! worker dir)
    (let [r (sb/exec! {:worker worker :dir dir :timeout-s 120
                       :cmd (str "clojure -Sdeps '" splint-deps "' -M -m noahtheduke.splint --output json --no-summary -- cand.clj 2>&1")})]
      (->> (str/split-lines (str (:out r)))
           (keep #(when (str/starts-with? % "{") (try (json/parse-string % true) (catch Exception _ nil))))
           (remove #(splint-ignored (:rule-name %)))
           (mapv (fn [d] {:line (:line d) :message (:message d) :form (:form d) :alt (:alt d) :rule (:rule-name d)}))))))

(defn lint-request [findings]
  (str "A linter suggests more idiomatic forms for this code:\n"
       (str/join "\n" (for [{:keys [line message form alt]} findings]
                        (str "- line " line ": " message
                             (when (and form alt (< (+ (count form) (count alt)) 400))
                               (str "\n    " form "\n    → " alt)))))
       "\n\nApply the suggestions that are right and reply with the complete final code in a single ```clojure code block. Do not change its behaviour."))

(def variants
  "name -> {:params request-params, :system optional system prompt,
            :revise nil | :lint (a second request with splint's findings, when there are any)
                        | :review (a second request asking the model to review its solution)}"
  {"low+skill"    {:params {:reasoning_effort "low"} :system idiom-skill}
   "low+examples" {:params {:reasoning_effort "low"} :system idiom-examples}
   "low+lint"     {:params {:reasoning_effort "low"} :revise :lint}
   "low+review"   {:params {:reasoning_effort "low"} :revise :review}
   "none"  {:params {:reasoning_effort "none"}}
   "low"   {:params {:reasoning_effort "low"}}
   "high"  {:params {}}
   "xhigh" {:params {:reasoning_effort "xhigh"}}
   ;; sampling (E19). The server keeps its thinking-mode defaults (T 1.0, top_p 0.95) when
   ;; thinking is off; the model card recommends T 0.7, top_p 0.8, presence_penalty 1.5 there.
   "none+nt"  {:params {:reasoning_effort "none" :temperature 0.7 :top_p 0.8 :top_k 20 :presence_penalty 1.5}}
   "none+t07" {:params {:reasoning_effort "none" :temperature 0.7 :top_p 0.8 :top_k 20}}
   "low+t06"  {:params {:reasoning_effort "low" :temperature 0.6}}
   "none-t0" {:params {:reasoning_effort "none" :temperature 0}}
   "low-t0"  {:params {:reasoning_effort "low" :temperature 0}}
   "high-t0" {:params {:temperature 0}}})

;; ------------------------------------------------------------ execution

(defn execute!
  "Run candidate code + tests in a fresh JVM as the worker user."
  [worker code tests]
  (let [dir (str (sb/home worker) "/oneshot")]
    (sb/fresh-dir! worker dir)
    (spit (str dir "/cand.clj") code)
    (spit (str dir "/tests.clj") tests)
    (sb/chown! worker dir)
    (let [{:keys [exit out timed-out?]} (sb/exec! {:worker worker :dir dir :timeout-s 30
                                                   :cmd (str "java -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xmx1g -cp " @clojure-cp " clojure.main " runner " cand.clj tests.clj")})
          res (some->> (re-seq #"(?m)^::RESULT (.*)$" out) last second
                       (#(try (edn/read-string {:default (fn [_ v] v)} %) (catch Exception _ nil))))
          summary (task/parse-test-summary out)
          pass? (and (= :done (:stage res)) summary (pos? (:tests summary))
                     (zero? (:failures summary)) (zero? (:errors summary)))
          stage (cond
                  pass? :pass
                  timed-out? :timeout
                  (nil? res) :crash
                  (= :done (:stage res)) (if (and summary (pos? (:errors summary))) :test-error :test-fail)
                  :else (:stage res))]
      {:pass (boolean pass?) :stage stage :summary summary
       :error (when-not pass? (select-keys res [:class :phase :message]))
       :problems (when-not pass? (:problems res))
       :out-tail (when-not pass? (subs out (max 0 (- (count out) 1500))))})))

(def semantics-instruction
  "What does the following Clojure code evaluate to (the value of the last form)? Reply with only that value, written the way the Clojure REPL prints it. No explanation.")

(defn answer-candidates
  "What the model committed to first: a fenced block, else the whole reply, its first
   back-ticked span, or its first line (with markdown and lead-in phrases removed)."
  [reply]
  (let [a (str/trim (str (llm/extract-code reply)))
        tick (second (re-find #"`([^`]+)`" a))
        line1 (some-> (first (str/split-lines a))
                      (str/replace #"\*\*" "")
                      (str/replace #"^(?i)(?:the )?(?:answer|value|result)[^:`\[({]*?(?:is|:)\s*" "")
                      (str/replace #"^(?:;+\s*)?=>\s*" "")
                      (str/replace #"\.$" "")
                      str/trim)]
    (distinct (remove str/blank? [(str/replace a #"^(?:;+\s*)?=>\s*" "") tick line1]))))

(defn grade-semantics
  "Compares the model's answer with the expected value as EDN data (so formatting and
   map/set ordering do not matter)."
  [item reply]
  (let [read1 #(edn/read-string {:default (fn [t v] [t v])} %)
        expected (read1 (:expected item))
        cands (answer-candidates reply)
        parsed (map #(try (read1 %) (catch Exception _ ::unreadable)) cands)
        pass? (boolean (some #(= expected %) parsed))]
    {:pass pass?
     :stage (cond pass? :pass (every? #(= ::unreadable %) parsed) :unreadable :else :wrong)
     :answer (let [a (str/trim (str reply))] (subs a 0 (min 600 (count a))))}))

(defn solve-semantics [{:keys [item variant]}]
  (let [{:keys [params system]} variant
        messages (cond-> [] system (conj {:role "system" :content system})
                         true (conj {:role "user" :content (str semantics-instruction "\n\n```clojure\n" (:code item) "\n```")}))
        resp (llm/chat (merge {:messages messages :max_tokens 8192} params))
        reply (get-in resp [:message :content])]
    (merge {:name (:name item) :category (:category item)
            :usage (:usage resp) :wall-ms (Math/round (double (:wall-ms resp)))
            :finish (:finish resp) :fenced true :expected (:expected item)
            :llm-error (:error resp)}
           (if (or (:error resp) (str/blank? reply))
             {:pass false :stage (if (:error resp) :llm-error :empty)}
             (grade-semantics item reply)))))

(defn- revise
  "The second request of a two-pass variant. Returns nil when there is nothing to ask, else
   {:code final-code :usage usage-of-the-second-request :findings n :changed? bool}."
  [{:keys [params revise]} worker messages reply code]
  (let [findings (when (= :lint revise) (splint-findings worker code))
        request (case revise
                  :lint (when (seq findings) (lint-request findings))
                  :review review-request)]
    (when request
      (let [resp (llm/chat (merge {:messages (conj messages
                                                   {:role "assistant" :content reply}
                                                   {:role "user" :content request})
                                   :max_tokens 16384}
                                  params))
            reply2 (get-in resp [:message :content])
            code2 (when (and (not (:error resp)) (re-find #"```" (str reply2))) (llm/extract-code reply2))]
        {:code (if (str/blank? code2) code code2)
         :usage (:usage resp)
         :findings (count findings)
         :request request
         :changed? (and (not (str/blank? code2)) (not= (str/trim code2) (str/trim code)))}))))

(defn solve-one [{:keys [item variant worker]}]
  (let [{:keys [params system]} variant
        messages (cond-> [] system (conj {:role "system" :content system})
                         true (conj {:role "user" :content (user-prompt item)}))
        resp (llm/chat (merge {:messages messages :max_tokens 16384} params))
        reply (get-in resp [:message :content])
        code (llm/extract-code reply)
        fenced? (boolean (re-find #"```" (or reply "")))
        usable? (not (or (:error resp) (str/blank? code)))
        second-pass (when (and usable? (:revise variant)) (revise variant worker messages reply code))
        final (or (:code second-pass) code)
        ;; for two-pass variants: was the first answer correct? (tells whether revising broke or fixed it)
        first-exec (when (and second-pass (:changed? second-pass)) (execute! worker code (:tests item)))
        exec (if usable?
               (execute! worker final (:tests item))
               {:pass false :stage (if (:error resp) :llm-error :empty)})]
    (merge {:name (:name item)
            :usage (if second-pass (merge-with (fn [a b] (if (and (number? a) (number? b)) (+ a b) (or a b)))
                                               (:usage resp) (:usage second-pass))
                       (:usage resp))
            :wall-ms (Math/round (double (:wall-ms resp)))
            :finish (:finish resp) :fenced fenced?
            :code final
            :reasoning-chars (count (str (get-in resp [:message :reasoning_content])))
            :llm-error (:error resp)}
           (when (:revise variant)
             {:code1 code :usage1 (:usage resp)
              :revised (boolean second-pass) :changed (boolean (:changed? second-pass))
              :lint-findings (:findings second-pass)
              :pass1 (cond first-exec (boolean (:pass first-exec))
                           :else nil)})
           exec)))

(defn done-names [file]
  (if (fs/exists? file)
    (with-open [r (io/reader file)]
      (into #{} (map #(:name (json/parse-string % true))) (line-seq r)))
    #{}))

(defn run-variant! [{:keys [exp dataset vname variant-map items workers rep]}]
  (let [variant (or (get (or variant-map variants) vname) (throw (ex-info (str "unknown variant " vname) {})))
        dir (str (fs/path results-root exp dataset (str vname (when (> rep 1) (str "-r" rep)))))
        file (str dir "/items.jsonl")
        _ (fs/create-dirs dir)
        done (done-names file)
        todo (remove #(done (:name %)) items)
        queue (java.util.concurrent.LinkedBlockingQueue. ^java.util.Collection (vec todo))
        lock (Object.)
        n (atom 0)]
    (println (format "[%s/%s/%s] %d items (%d already done)" exp dataset vname (count todo) (count done)))
    ;; worker ids are offset so that a concurrently running agentic experiment (workers 1..N,
    ;; which kills all processes of its users between runs) cannot interfere
    (doseq [w (range 101 (+ 101 workers))] (sb/ensure-user! w))
    (run! deref
          (doall (for [w (range 101 (+ 101 workers))]
                   (future
                     (loop []
                       (when-let [item (.poll queue)]
                         (let [r (try (if (:expected item)
                                        (solve-semantics {:item item :variant variant})
                                        (solve-one {:item item :variant variant :worker w}))
                                      (catch Throwable e {:name (:name item) :pass false :stage :harness-error :error {:message (str e)}}))]
                           (locking lock
                             (spit file (str (json/generate-string r) "\n") :append true)
                             (when (zero? (mod (swap! n inc) 20)) (println "  " @n "/" (count todo)) (flush))))
                         (recur)))))))
    file))

(defn summarize [file]
  (with-open [r (io/reader file)]
    (let [rows (mapv #(json/parse-string % true) (line-seq r))
          n (count rows)
          sum (fn [f] (reduce + 0 (keep f rows)))]
      {:n n
       :pass (count (filter :pass rows))
       :pass-rate (when (pos? n) (/ (Math/round (* 1000.0 (/ (count (filter :pass rows)) n))) 10.0))
       :stages (into (sorted-map) (frequencies (map :stage rows)))
       :completion-tokens (sum #(get-in % [:usage :completion]))
       :reasoning-tokens (sum #(get-in % [:usage :reasoning]))
       :prompt-tokens (sum #(get-in % [:usage :prompt]))
       :llm-s (Math/round (/ (sum :wall-ms) 1000.0))
       :unfenced (count (remove :fenced rows))})))

(defn -main [& args]
  (let [opts (loop [m {} [a & more] args]
               (if a (recur (assoc m (keyword (subs a 2)) (first more)) (rest more)) m))
        {:keys [exp dataset variants limit workers reps]} opts
        items (cond->> (load-dataset dataset) limit (take (parse-long limit)))]
    (fs/copy (paths/path "bench/resources/oneshot_runner.clj") runner {:replace-existing true})
    (doseq [rep (range 1 (inc (parse-long (or reps "1"))))
            v (str/split (or variants "high") #",")]
      (let [f (run-variant! {:exp exp :dataset dataset :vname v :items items
                             :workers (parse-long (or workers "4")) :rep rep})]
        (println v (when (> rep 1) (str "r" rep)) (pr-str (summarize f)))))
    (shutdown-agents)))
