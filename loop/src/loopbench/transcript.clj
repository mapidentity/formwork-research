(ns loopbench.transcript
  "Blinded transcripts for the judged codes (analysis/rubric.md, layer 2): a run's messages and
   tool calls in order, with tool names that identify an arm replaced by neutral labels and
   formwork's loader notes and evaluation load lines replaced by markers. Each transcript is named
   by a code; the key from code to run is written apart from the transcripts."
  (:require [babashka.fs :as fs]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [loopbench.env :as env]
            [loopbench.metrics :as metrics]))

(def ^:private tool-labels {"clj_attached_eval" "observe-app" "clj_eval" "scratch-repl" "clj_test" "run-tests"})

(defn- neutral
  "Text with arm-identifying names and formwork's loader feedback hidden."
  [s]
  (-> (str s)
      (str/replace #"clj_attached_eval" "observe-app")
      (str/replace #"clj_eval" "scratch-repl")
      (str/replace #"(?m)^.*(The project's running application \(|The project's loader has not reported|A process of the project \(pid|The project's application that reported on|Loads of it are no longer reported to you|running application has your version of them is not known).*$"
                   "[loader note]")
      (str/replace (re-pattern (str "(?m)" (subs (str metrics/load-label-re) 4) ".*$")) ";; [load line]")))

(defn- cut [s n] (let [s (str s)] (if (> (count s) n) (str (subs s 0 n) " …[cut " (- (count s) n) " characters]") s)))

(defn- text-parts [content kind]
  (cond (string? content) (when (= kind "text") content)
        (sequential? content) (str/join "\n" (keep #(when (= kind (:type %)) (or (:text %) (:thinking %))) content))
        :else nil))

(defn render
  "The blinded transcript of the run in `dir` as markdown."
  [dir]
  (let [r (edn/read-string (slurp (str dir "/record.edn")))
        t0 (:t-prompt r 0)
        evs (->> (str/split-lines (slurp (str dir "/events.jsonl")))
                 (keep #(try (json/parse-string % true) (catch Exception _ nil)))
                 (filter #(>= (:t % 0) t0)))
        lines (for [e evs
                    :let [m (:message e)]
                    :when (or (#{"tool_execution_start" "tool_execution_end"} (:type e))
                              (and (= "message_end" (:type e)) (#{"assistant" "user" "custom"} (:role m))))]
                (case (:type e)
                  "tool_execution_start" (str "**call** `" (get tool-labels (:toolName e) (:toolName e)) "`\n```\n"
                                              (neutral (cut (json/generate-string (:args e) {:pretty true}) 3000)) "\n```")
                  "tool_execution_end" (str "**result**" (when (:isError e) " (error)") "\n```\n"
                                            (neutral (cut (text-parts (get-in e [:result :content]) "text") 3000)) "\n```")
                  "message_end" (case (:role m)
                                  "user" (str "### developer\n\n" (text-parts (:content m) "text"))
                                  "custom" (str "### attached to the developer's message\n\n" (neutral (text-parts (:content m) "text")))
                                  "assistant" (let [th (text-parts (:content m) "thinking")
                                                    tx (text-parts (:content m) "text")]
                                                (str "### agent\n\n"
                                                     (when (seq th) (str "> (thinking) " (str/replace (neutral (cut th 4000)) "\n" "\n> ") "\n\n"))
                                                     (neutral tx))))))]
    (str "# Transcript\n\nTask: " (:task r) " (" (name (:category r)) ")\n\n"
         "Checks: " (pr-str (:levels r)) "\n\n" (str/join "\n\n" lines) "\n")))

(defn write-all!
  "Blinded transcripts of every agent run of experiment `exp` into results/<exp>/blind/, named by
   a random code; the key goes to results/<exp>/blind-key.edn (keep it from the coders)."
  [exp seed]
  (let [base (str env/results-dir "/" exp)
        dirs (sort (for [f (fs/glob base "**/record.edn")
                         :let [d (str (fs/parent f))]
                         :when (and (fs/exists? (str d "/events.jsonl"))
                                    (:arm (edn/read-string (slurp (str f)))))]
                     d))
        rnd (java.util.Random. (long seed))
        codes (distinct (repeatedly #(format "%06d" (.nextInt rnd 1000000))))
        key (zipmap (take (count dirs) codes) (map #(str (fs/relativize base %)) dirs))]
    (fs/create-dirs (str base "/blind"))
    (doseq [[code rel] key]
      (spit (str base "/blind/" code ".md") (render (str base "/" rel))))
    (spit (str base "/blind-key.edn") (pr-str (into (sorted-map) key)))
    ;; the coding sheet: one row per transcript, the judged codes empty (analysis/rubric.md)
    (spit (str base "/blind/coding-sheet.csv")
          (str "code,task,coder,R1-hypothesis-first,R2-discriminating,R3-speculative-edits,R4-misread-evidence,"
               "R5-recovery,R6-calibrated-completion,R7-runtime-contribution,arm-guess,note\n"
               (str/join "\n" (for [[code rel] (sort key)] (str code "," (first (str/split rel #"/")) ",,,,,,,,,,")))
               "\n"))
    (count key)))

(defn -main [exp & [seed]]
  (println (write-all! exp (parse-long (or seed "1"))) "transcripts"))
