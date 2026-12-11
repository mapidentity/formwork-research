;; Real Claude Code runs (headless) with formwork installed as a plugin from a local marketplace,
;; as a sandbox user, against the local model through the key-injecting proxy. No Anthropic
;; account: a fresh HOME, a placeholder key, non-essential traffic off.
;; Run as root after pi_harness.clj (which writes /opt/formwork-pkg):
;;   bb --config bench/bb.edn formwork/test/harness/cc_harness.clj [OUT-DIR]
(require '[bench.pi :as pi]
         '[bench.sandbox :as sb]
         '[babashka.fs :as fs]
         '[babashka.process :as p]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(def worker 8)
(def pkg "/opt/formwork-pkg")
(def cc-dir "/opt/claude-code")
(def cc (str cc-dir "/claude"))
(def out-root (str (or (first *command-line-args*) "/tmp/formwork-harness") "/cc"))
(def h (sb/home worker))
(def model (:model (pi/pi-models pi/default-base-url)))

(when-not (fs/exists? cc)
  (fs/create-dirs cc-dir)
  (fs/copy (str (fs/real-path "/root/.local/bin/claude")) cc)
  (p/shell "chmod" "755" cc-dir cc))

(def cc-env
  {"ANTHROPIC_BASE_URL" "http://127.0.0.1:8089"
   "ANTHROPIC_API_KEY" pi/dummy-key
   "ANTHROPIC_MODEL" model
   "ANTHROPIC_DEFAULT_HAIKU_MODEL" model
   "ANTHROPIC_SMALL_FAST_MODEL" model
   "CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC" "1"
   "DISABLE_AUTOUPDATER" "1"
   "DISABLE_TELEMETRY" "1"})

(defn as-user [dir cmd & [timeout-s]]
  (sb/exec! {:worker worker :dir dir :cmd cmd :timeout-s (or timeout-s 300) :env cc-env}))

(sb/ensure-user! worker)
(#'pi/reset-home! worker)

(println "== plugin install")
(println (:out (as-user h (str cc " plugin marketplace add " pkg))))
(println (:out (as-user h (str cc " plugin install formwork@formwork"))))
(println (:out (as-user h (str cc " plugin list"))))

(defn project! [name files]
  (let [dir (str h "/" name)]
    (doseq [[rel content] files]
      (fs/create-dirs (fs/parent (fs/path dir rel)))
      (spit (str (fs/path dir rel)) content))
    (sb/chown! worker dir)
    dir))

(def clj-files
  {"bb.edn" "{:paths [\"src\"]\n :tasks {test {:extra-paths [\"test\"]\n               :task (do (require 'demo.stats-test) (clojure.test/run-tests 'demo.stats-test))}}}\n"
   "src/demo/stats.clj" "(ns demo.stats)\n\n(defn average [xs]\n  (/ (reduce + xs) (count xs)))\n"
   "test/demo/stats_test.clj" "(ns demo.stats-test\n  (:require [clojure.test :refer [deftest is]]\n            [demo.stats :as s]))\n\n(deftest average-test\n  (is (= 2 (s/average [1 2 3])))\n  (is (= 0 (s/average []))))\n"})

(defn run-cc! [label ws prompt]
  (let [out-dir (str out-root "/" label)
        _ (fs/delete-tree out-dir)
        _ (fs/create-dirs out-dir)
        r (as-user ws (str cc " -p " (pr-str prompt)
                           " --output-format stream-json --verbose --include-hook-events"
                           " --permission-mode acceptEdits --max-turns 6")
                   600)]
    (spit (str out-dir "/stream.jsonl") (:out r))
    (println "==" label {:exit (:exit r) :ms (long (:ms r))})
    (:out r)))

(defn hook-outputs
  "What formwork's hooks returned, from the hook events in the stream."
  [out]
  (for [line (str/split-lines out)
        :let [e (try (json/parse-string line true) (catch Exception _ nil))]
        :when (and e (str/includes? (str (:subtype e)) "hook"))]
    (select-keys e [:subtype :hook_event :hook_name :output :stdout :exit_code :outcome])))

(defn show [out]
  (doseq [o (hook-outputs out)] (prn o))
  (doseq [line (str/split-lines out)
          :let [e (try (json/parse-string line true) (catch Exception _ nil))]
          :when (= "result" (:type e))]
    (println "result:" (subs (str (:result e)) 0 (min 300 (count (str (:result e))))))))

;; a. defaults: diagnostics after a write
(def a (project! "app-a" clj-files))
(show (run-cc! "a-defaults" a
               (str "Create the file src/demo/extra.clj with exactly this content, using the Write tool, "
                    "and then stop without doing anything else:\n\n(ns demo.extra)\n\n(defn twice [x]\n  (* 2 y))\n")))

;; b. verification switched on: the Stop hook keeps the agent working while the tests fail
(def b (project! "app-b" (assoc clj-files ".formwork.edn" "{:verify {:auto :batch}}\n")))
(show (run-cc! "b-opt-in" b
               (str "In src/demo/stats.clj, change `average` so that it returns 0 for an empty collection. "
                    "Use the Edit tool, then stop; do not run any commands.")))
(println "b file now:\n" (slurp (str b "/src/demo/stats.clj")))

;; c. not a Clojure project
(def c (project! "website" {"README.md" "# site\n"}))
(show (run-cc! "c-not-clojure" c "Create a file notes.txt containing the word hello using the Write tool, then stop."))
(println "formwork state dirs:" (:out (as-user h "ls ~/.cache/formwork 2>/dev/null")))
