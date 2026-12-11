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
            [bench.sandbox :as sb]
            [bench.task :as task]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def datasets-root "/workspace/bench/datasets")
(def results-root "/workspace/results")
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

(def variants
  "name -> {:params request-params, :system optional system prompt}"
  {"none"  {:params {:reasoning_effort "none"}}
   "low"   {:params {:reasoning_effort "low"}}
   "high"  {:params {}}
   "xhigh" {:params {:reasoning_effort "xhigh"}}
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

(defn solve-one [{:keys [item variant worker]}]
  (let [{:keys [params system]} variant
        messages (cond-> [] system (conj {:role "system" :content system})
                         true (conj {:role "user" :content (user-prompt item)}))
        resp (llm/chat (merge {:messages messages :max_tokens 16384} params))
        reply (get-in resp [:message :content])
        code (llm/extract-code reply)
        fenced? (boolean (re-find #"```" (or reply "")))
        exec (if (or (:error resp) (str/blank? code))
               {:pass false :stage (if (:error resp) :llm-error :empty)}
               (execute! worker code (:tests item)))]
    (merge {:name (:name item)
            :usage (:usage resp) :wall-ms (Math/round (double (:wall-ms resp)))
            :finish (:finish resp) :fenced fenced?
            :code code
            :reasoning-chars (count (str (get-in resp [:message :reasoning_content])))
            :llm-error (:error resp)}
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
    (fs/copy "/workspace/bench/resources/oneshot_runner.clj" runner {:replace-existing true})
    (doseq [rep (range 1 (inc (parse-long (or reps "1"))))
            v (str/split (or variants "high") #",")]
      (let [f (run-variant! {:exp exp :dataset dataset :vname v :items items
                             :workers (parse-long (or workers "4")) :rep rep})]
        (println v (when (> rep 1) (str "r" rep)) (pr-str (summarize f)))))
    (shutdown-agents)))
