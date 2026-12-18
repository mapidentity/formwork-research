;; Masked extracts for the model coders (CODING.md sections 3, 4 and 8). Written after the
;; confirmatory batch (2026-12-18), outside the frozen apparatus.
;;
;;   bb -cp loop/src:bench/src loop/analysis/coding_extracts.clj OUT-DIR KEY-FILE SEED RUN-DIR...
;;
;; It renders each run as loopbench.transcript/render does (the same events, order, clipping and
;; neutral tool labels), with the three differences CODING.md section 4 requires:
;; 1. no task id and no category. The frozen renderer prints "Task: <id> (<category>)";
;; 2. no check results. The frozen renderer prints the run's check levels, verified included;
;; 3. formwork's loader notes and evaluation load lines are left in. The frozen renderer replaces
;;    them with markers; section 4 leaves them in because they are the behaviour coded.
;; The extracts are named by random six-digit codes. The key, code to run directory, is written
;; apart, to KEY-FILE, which the coders never see.
(require '[babashka.fs :as fs] '[cheshire.core :as json] '[clojure.edn :as edn] '[clojure.string :as str])

(def tool-labels {"clj_attached_eval" "observe-app" "clj_eval" "scratch-repl" "clj_test" "run-tests"})

(defn neutral [s]
  (-> (str s)
      (str/replace #"clj_attached_eval" "observe-app")
      (str/replace #"clj_eval" "scratch-repl")))

(defn cut [s n] (let [s (str s)] (if (> (count s) n) (str (subs s 0 n) " …[cut " (- (count s) n) " characters]") s)))

(defn text-parts [content kind]
  (cond (string? content) (when (= kind "text") content)
        (sequential? content) (str/join "\n" (keep #(when (= kind (:type %)) (or (:text %) (:thinking %))) content))
        :else nil))

(defn render [dir]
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
    (str "# Transcript\n\n" (str/join "\n\n" lines) "\n")))

(let [[out key-file seed & dirs] *command-line-args*
      rnd (java.util.Random. (long (parse-long seed)))
      codes (distinct (repeatedly #(format "%06d" (.nextInt rnd 1000000))))
      ;; shuffle the order so that codes do not follow the run list
      shuffled (let [v (java.util.ArrayList. ^java.util.Collection (vec dirs))] (java.util.Collections/shuffle v rnd) (vec v))
      key (zipmap (take (count shuffled) codes) shuffled)]
  (fs/create-dirs out)
  (doseq [[code d] key]
    (spit (str out "/" code ".md") (render d)))
  (spit key-file (pr-str (into (sorted-map) key)))
  (println (count key) "extracts"))
