#!/usr/bin/env bb
;; Generates verified bug-fix tasks from a Clojure project that has tests, without a model.
;;
;;   bb training/mutants.clj --project DIR --out DIR [--max N] [--seed S] [--worker N]
;;                           [--test-cmd "clojure -M:test"] [--timeout 120] [--id-prefix mut]
;;                           [--base REF]
;;
;; A *fault* is one token replaced by a near neighbour (`<` by `<=`, `and` by `or`, `first` by
;; `last`, `inc` by `dec`, `0` by `1`, …) in a source file. A fault becomes a task only if the
;; project's own tests establish that it is a bug:
;;   * the unchanged project passes its tests;
;;   * with the fault the code still loads, and at least one test fails;
;; Faults the tests do not notice ("survived"), faults that stop the code from compiling and
;; faults that make the tests hang are discarded.
;;
;; Each kept fault is written in the benchmark's task format (bench/TASKS.md):
;;   <out>/<id>/task.edn, repo/<file with the fault>, hidden/<the project's tests>, solution/<original file>
;; with `:split :train` and the prompt "the tests fail - find the cause and fix it". By default
;; repo/ holds the whole project; with --base REF (a directory under the tasks root, such as
;; "_bases/storefront") it holds only the changed file and the task refers to the base.
;; Tests run as an unprivileged sandbox user (--worker, default 9), never as the caller.
(require '[babashka.classpath :as cp]
         '[babashka.fs :as fs]
         '[clojure.string :as str])

(def root (str (fs/parent (fs/parent (fs/absolutize *file*)))))
(cp/add-classpath (str root "/bench/src:" root "/formwork/src"))
(require '[bench.sandbox :as sb]
         '[bench.task :as task]
         '[formwork.infer :as infer])

(def neighbours
  "token -> replacements. Each pair is a fault a programmer plausibly makes and that keeps the
   code loadable in most contexts (same arity, same kind of value)."
  {"<" ["<="], "<=" ["<"], ">" [">="], ">=" [">"], "=" ["not="], "not=" ["="],
   "+" ["-"], "-" ["+"], "inc" ["dec"], "dec" ["inc"], "min" ["max"], "max" ["min"],
   "and" ["or"], "or" ["and"], "when" ["when-not"], "when-not" ["when"], "if" ["if-not"], "if-not" ["if"],
   "some" ["every?"], "every?" ["some"], "filter" ["remove"], "remove" ["filter"],
   "filterv" ["remove"], "true" ["false"], "false" ["true"],
   "first" ["last" "second"], "last" ["first"], "take" ["drop"], "drop" ["take"],
   "take-while" ["drop-while"], "drop-while" ["take-while"],
   "nil?" ["some?"], "some?" ["nil?"], "pos?" ["neg?"], "neg?" ["pos?"], "zero?" ["pos?"],
   "empty?" ["seq"], "seq" ["empty?"], "not-empty" ["empty?"], "even?" ["odd?"], "odd?" ["even?"],
   "0" ["1"], "1" ["0" "2"], "2" ["1"], "conj" ["disj"], "merge" ["merge-with +"],
   "sort-by" ["group-by"], "keys" ["vals"], "vals" ["keys"], "assoc" ["dissoc"], "contains?" ["get"]})

(defn- sites
  "Every place in `text` where a fault can be seeded: [{:start :end :line :from :to}].
   Tokens inside the ns form, strings and comments are not touched."
  [text]
  (let [toks (infer/lex text)
        ns-end (or (some (fn [[a b]] (when (and (= :open (:t a)) (= "ns" (subs text (:s b) (:e b)))
                                               (zero? (:col a)))
                                      ;; end of the top-level form that starts here
                                      (loop [ts (drop-while #(< (:s %) (:s a)) toks), depth 0]
                                        (when-let [t (first ts)]
                                          (let [d (case (:t t) :open (inc depth) :close (dec depth) depth)]
                                            (if (and (= :close (:t t)) (zero? d)) (:e t) (recur (rest ts) d)))))))
                           (partition 2 1 (remove #(#{:ws :nl :comment} (:t %)) toks)))
                   0)]
    (for [t toks
          :when (and (= :atom (:t t)) (>= (:s t) ns-end))
          :let [from (subs text (:s t) (:e t))]
          to (get neighbours from)]
      {:start (:s t) :end (:e t) :line (inc (:line t)) :from from :to to})))

(defn- run-tests [worker ws cmd timeout-s]
  (let [{:keys [out exit timed-out?]} (sb/exec! {:worker worker :dir ws :cmd cmd :timeout-s timeout-s})
        s (task/parse-test-summary out)]
    (cond timed-out? {:status :timeout}
          (re-find #"TEST STALLED|TEST TIMED OUT" out) {:status :timeout}
          (nil? s) {:status :load-error}
          (and (zero? (:failures s)) (zero? (:errors s)) (zero? exit)) {:status :pass :summary s}
          :else {:status :fail :summary s
                 :failing (vec (distinct (map second (re-seq #"(?m)^(?:FAIL|ERROR) in \(([^)]+)\)" out))))})))

(defn- write-task! [out-dir id project-name rel original mutated site result test-files project test-cmd base]
  (let [dir (fs/path out-dir id)]
    (fs/create-dirs (fs/path dir "repo"))
    (when-not base (fs/copy-tree project (fs/path dir "repo") {:replace-existing true}))
    (fs/create-dirs (fs/parent (fs/path dir "repo" rel)))
    (fs/create-dirs (fs/parent (fs/path dir "solution" rel)))
    (spit (str (fs/path dir "repo" rel)) mutated)
    (spit (str (fs/path dir "solution" rel)) original)
    (doseq [t test-files]
      (fs/create-dirs (fs/parent (fs/path dir "hidden" t)))
      (fs/copy (fs/path project t) (fs/path dir "hidden" t) {:replace-existing true}))
    (spit (str (fs/path dir "task.edn"))
          (str (pr-str (cond-> {:id id :tier :agentic :category :bugfix :split :train
                                :title (str "Seeded fault in " rel)
                                :project project-name
                                :prompt "The test suite of this project fails. Find the cause and fix it in the source code. Do not change the tests."
                                :eval {:cmd test-cmd :timeout-s 240}
                                :generated {:by "training/mutants.clj" :file rel :line (:line site)
                                            :from (:from site) :to (:to site)
                                            :failing-tests (:failing result) :summary (:summary result)}}
                         base (assoc :base base)))
               "\n"))))

(let [opts (apply hash-map *command-line-args*)
      project (some-> (get opts "--project") fs/absolutize str)
      out-dir (get opts "--out")
      worker (parse-long (get opts "--worker" "9"))
      max-n (parse-long (get opts "--max" "50"))
      seed (parse-long (get opts "--seed" "1"))
      test-cmd (get opts "--test-cmd" "clojure -M:test")
      timeout-s (parse-long (get opts "--timeout" "120"))
      prefix (get opts "--id-prefix" "mut")
      base (get opts "--base")]
  (when-not (and project out-dir) (println "usage: see the head of this file") (System/exit 1))
  (let [project-name (str (fs/file-name project))
        ws (str (sb/home worker) "/mutants/" project-name)
        _ (do (sb/ensure-user! worker) (sb/kill-all! worker) (sb/fresh-dir! worker ws)
              (fs/copy-tree project ws {:replace-existing true}) (sb/chown! worker ws))
        src-files (sort (map #(str (fs/relativize project %)) (fs/glob project "src/**.{clj,cljc}")))
        test-files (sort (map #(str (fs/relativize project %)) (fs/glob project "test/**.{clj,cljc,edn}")))
        baseline (run-tests worker ws test-cmd timeout-s)]
    (when-not (= :pass (:status baseline))
      (println "the unchanged project does not pass its tests:" (pr-str baseline)) (System/exit 2))
    (let [all (for [rel src-files
                    :let [text (slurp (str (fs/path project rel)))]
                    site (sites text)]
                (assoc site :rel rel))
          rng (java.util.Random. seed)
          chosen (take max-n (let [l (java.util.ArrayList. ^java.util.Collection (vec all))]
                               (java.util.Collections/shuffle l rng) (vec l)))
          counts (atom {})]
      (println (format "%s: %d source files, %d possible faults, trying %d; baseline %s"
                       project-name (count src-files) (count all) (count chosen) (pr-str (:summary baseline))))
      (doseq [[i site] (map-indexed vector chosen)
              :let [rel (:rel site)
                    original (slurp (str (fs/path project rel)))
                    mutated (str (subs original 0 (:start site)) (:to site) (subs original (:end site)))
                    target (str (fs/path ws rel))]]
        (spit target mutated)
        (let [result (run-tests worker ws test-cmd timeout-s)]
          (sb/kill-all! worker)
          (swap! counts update (:status result) (fnil inc 0))
          (when (= :fail (:status result))
            (write-task! out-dir (format "%s-%s-%03d" prefix project-name (inc i)) project-name rel original mutated
                         site result test-files project test-cmd base))
          (println (format "  %3d %-34s line %-4d %-10s -> %-12s %s" (inc i) rel (:line site) (:from site) (:to site)
                           (case (:status result)
                             :fail (str "task (" (count (:failing result)) " tests fail)")
                             :pass "survived" :load-error "does not load" :timeout "hangs"))))
        (spit target original))
      (println (format "kept %d tasks of %d faults tried: %s" (get @counts :fail 0) (count chosen) (pr-str @counts)))
      (sb/kill-all! worker)
      (fs/delete-tree (str (sb/home worker) "/mutants")))))
