;; Real Pi runs with formwork installed by `pi install` (not --extension), as a sandbox user.
;; Run as root from the repository root: bb --config bench/bb.edn formwork/test/harness/pi_harness.clj [OUT-DIR]
(require '[bench.paths :as paths]
         '[bench.pi :as pi]
         '[bench.sandbox :as sb]
         '[babashka.fs :as fs]
         '[babashka.process :as p]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(def worker 7)
(def pkg "/opt/formwork-pkg")
(def out-root (str (or (first *command-line-args*) "/tmp/formwork-harness") "/pi"))
(def u (sb/user worker))
(def h (sb/home worker))

(defn sh [& args]
  (let [r (apply p/shell {:out :string :err :string :continue true} args)]
    (when-not (zero? (:exit r)) (println "!" args (:err r)))
    r))

(defn as-user [dir cmd & [timeout-s]]
  (sb/exec! {:worker worker :dir dir :cmd cmd :timeout-s (or timeout-s 120)}))

;; ---- the package, as a user would have it: a checkout, root-owned, read-only for the user
(fs/delete-tree pkg)
(fs/create-dirs pkg)
;; the working tree (tracked and untracked, not ignored), so that uncommitted changes are tested
(sh "bash" "-c" (str "cd '" paths/root "' && git ls-files -co --exclude-standard package.json formwork .claude-plugin hooks"
                     " | tar -cf - -T - | tar -x -C " pkg))
(sh "chmod" "-R" "a+rX,go-w" pkg)

;; ---- a clean user with Pi configured for the proxy
(sb/ensure-user! worker)
(#'pi/reset-home! worker)
(#'pi/provision! worker {:base-url pi/default-base-url :extensions []})
(def models (pi/pi-models pi/default-base-url))
(def pi-cmd (str pi/node-bin " " pi/pi-cli))

(println "== pi install" pkg)
(println (:out (as-user h (str pi-cmd " install " pkg))))
(println (:out (as-user h (str pi-cmd " list"))))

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

(defn run! [label ws prompt]
  (let [out-dir (str out-root "/" label)]
    (fs/delete-tree out-dir)
    (fs/create-dirs out-dir)
    (let [r (#'pi/run-pi! {:worker worker :ws ws :prompt prompt :limit-s 600 :out-dir out-dir
                           :argv (pi/pi-argv {:provider (:provider models) :model (:model models) :ext-paths []})})
          events (slurp (str out-dir "/pi-events.jsonl"))]
      (println "==" label (select-keys r [:exit :timed-out :ms]))
      {:out-dir out-dir :events events :stderr (slurp (str out-dir "/pi-stderr.txt"))})))

(defn tool-results
  "The text of every tool result in the run, as the model received it."
  [events]
  (for [line (str/split-lines events)
        :let [e (try (json/parse-string line true) (catch Exception _ nil))]
        :when (and (= "message_end" (:type e)) (= "toolResult" (get-in e [:message :role])))]
    [(get-in e [:message :toolName])
     (str/join "\n" (keep :text (get-in e [:message :content])))]))

;; ---- a. defaults: diagnostics pushed into the result of the edit
(def a (project! "app-a" clj-files))
(def ra (run! "a-defaults" a
              (str "Create the file src/demo/extra.clj with exactly this content, using the write tool, "
                   "and then stop without doing anything else:\n\n(ns demo.extra)\n\n(defn twice [x]\n  (* 2 y))\n")))
(doseq [[tool text] (tool-results (:events ra))] (println "--" tool "\n" text))
(println "stderr:" (subs (:stderr ra) 0 (min 400 (count (:stderr ra)))))

;; ---- b. switched on in .formwork.edn: tests run after the agent's batch of edits
(def b (project! "app-b" (assoc clj-files ".formwork.edn" "{:verify {:auto :batch} :tools #{:eval :test}}\n")))
(def rb (run! "b-opt-in" b
              (str "In src/demo/stats.clj, change `average` so that it returns 0 for an empty collection. "
                   "Make that one edit with the edit tool and then stop; do not run any commands.")))
(doseq [[tool text] (tool-results (:events rb))] (println "--" tool "\n" text))

;; ---- c. not a Clojure project: formwork stays out of the way
(def c (project! "website" {"README.md" "# site\n"}))
(def rc (run! "c-not-clojure" c "Create a file notes.txt containing the word hello, then stop."))
(doseq [[tool text] (tool-results (:events rc))] (println "--" tool "\n" text))
(println "formwork state for the website:" (:out (as-user h "ls ~/.cache/formwork 2>/dev/null | grep -c website")))
(println "stderr:" (subs (:stderr rc) 0 (min 400 (count (:stderr rc)))))

;; ---- d. the opt-in tools are registered and work: the model is asked to use one
(def rd (run! "d-tools" b
              (str "Use the clj_eval tool to evaluate (require '[demo.stats :as s]) (s/average [2 4]) "
                   "and tell me the result. Do not use any other tool.")))
(doseq [[tool text] (tool-results (:events rd))] (println "--" tool "\n" text))
(println "stderr:" (subs (:stderr rd) 0 (min 400 (count (:stderr rd)))))
(as-user b "/opt/formwork-pkg/formwork/bin/formwork repl-stop")
