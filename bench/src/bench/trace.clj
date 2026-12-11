(ns bench.trace
  "Human-readable rendering of a run's trace.
   Usage: bb -m bench.trace EXP CONFIG TASK REP [max-chars]"
  (:require [bench.report :as report]
            [clojure.string :as str]))

(defn clip [s n]
  (let [s (str s)]
    (if (> (count s) n) (str (subs s 0 n) " …[+" (- (count s) n) " chars]") s)))

(defn render [events n]
  (doseq [e events]
    (case (:type e)
      "response"
      (do (println (format "\n━━ turn %s  [prompt %s (cached %s) → out %s, think %s]  %.1fs  finish=%s"
                           (:turn e) (get-in e [:usage :prompt]) (get-in e [:usage :cached])
                           (get-in e [:usage :completion]) (get-in e [:usage :reasoning])
                           (/ (double (or (:wall-ms e) 0)) 1000.0) (:finish e)))
          (when (seq (:reasoning e)) (println "  💭" (clip (str/replace (:reasoning e) "\n" " ⏎ ") n)))
          (when (seq (:content e)) (println "  💬" (clip (str/replace (:content e) "\n" " ⏎ ") n)))
          (when (:error e) (println "  ‼ LLM ERROR" (:error e))))
      "tool"
      (do (println (format "  ▶ %s %s" (:name e) (clip (pr-str (:args e)) n)))
          (println (format "  %s %s" (if (:error? e) "✗" "✓") (clip (str/replace (str (:result e)) "\n" " ⏎ ") n))))
      nil)))

(defn -main [exp config task rep & [n]]
  (render (report/load-trace exp config task rep) (parse-long (or n "400"))))
