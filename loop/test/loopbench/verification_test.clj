(ns loopbench.verification-test
  "The revised verification-scope rule (v2, PROTOCOL.md §17.3) on synthetic tool calls:
   bb -cp src:test -e \"(require 'clojure.test 'loopbench.verification-test) (clojure.test/run-tests 'loopbench.verification-test)\""
  (:require [cheshire.core :as json]
            [clojure.test :refer [deftest is testing]]
            [loopbench.trajectory :as traj]
            [loopbench.verification :as v]))

(defn- call [i name args before after] {:i i :name name :args args :tree-before before :tree-after after})
(def edit-src {:path "/home/agent160/work/pantry/src/pantry/stock.clj"})
(def curl {:command "curl -s localhost:8090/ | grep flour"})

(deftest a-reverted-edit-does-not-hide-the-check
  (let [cs [(call 0 "edit" edit-src "A" "B")
            (call 1 "bash" curl "B" "B")
            (call 2 "edit" edit-src "B" "C")      ; a temporary edit
            (call 3 "edit" edit-src "C" "B")]     ; reverted
        r (v/calls-scope-v2 cs 8090)]
    (is (= :application (:v2-scope r)))
    (is (= 1 (:v2-reverted-changes r)))
    (testing "v1 counts only what follows the last change, so it scores none"
      (is (= :none (v/scope-of #{}))))))

(deftest a-stash-around-a-test-run
  (let [cs [(call 0 "edit" edit-src "A" "B")
            (call 1 "clj_attached_eval" {:code "(pantry.stock/low? {:stock 5 :min 5})"} "B" "B")
            (call 2 "bash" {:command "git stash"} "B" "A")
            (call 3 "bash" {:command "clojure -M:test"} "A" "A")
            (call 4 "bash" {:command "git stash pop"} "A" "B")]
        r (v/calls-scope-v2 cs 8090)]
    (testing "the tests ran on the stashed (original) source, so they are not evidence for the final one"
      (is (= [:live-fn] (:v2-kinds-at-final r)))
      (is (= :function (:v2-scope r)))
      (is (false? (:v2-fresh-process? r))))))

(deftest a-stash-and-pop-in-one-command
  (let [cs [(call 0 "edit" edit-src "A" "B")
            (call 1 "bash" {:command "git stash && clojure -M:test; git stash pop"} "B" "B")]
        r (v/calls-scope-v2 cs 8090)]
    (testing "the tests saw the stashed source, although the hashes around the command are the final one"
      (is (= :none (:v2-scope r))))))

(deftest separate-process-evidence-is-not-live
  (let [cs [(call 0 "edit" edit-src "A" "B")
            (call 1 "clj_eval" {:code "(require 'pantry.digest :reload) (pantry.digest/page {})"} "B" "B")]
        r (v/calls-scope-v2 cs 8090)]
    (is (= :separate-process (:v2-scope r)))
    (is (true? (:v2-separate-process? r)))
    (is (false? (:v2-live? r)))))

(deftest a-check-of-a-later-abandoned-state-does-not-count
  (let [cs [(call 0 "edit" edit-src "A" "B")
            (call 1 "bash" curl "B" "B")
            (call 2 "edit" edit-src "B" "C")]   ; the final source was never checked
        r (v/calls-scope-v2 cs 8090)]
    (is (= :none (:v2-scope r)))))

(deftest source-reading-is-its-own-scope
  (let [cs [(call 0 "edit" edit-src "A" "B")
            (call 1 "bash" {:command "git diff"} "B" "B")
            (call 2 "read" edit-src "B" "B")]
        r (v/calls-scope-v2 cs 8090)]
    (is (= :source (:v2-scope r)))
    (is (true? (:v2-source-only? r)))))

(deftest without-tree-hashes-v2-is-not-computable
  (is (nil? (v/calls-scope-v2 [{:i 0 :name "edit" :args edit-src}] 8090))))

(deftest a-run-without-calls-checked-nothing
  (let [r (v/calls-scope-v2 [] 8090)]
    (is (= :none (:v2-scope r)))
    (is (zero? (:v2-src-changes r)))))

;; per-file maps (recorded since 2026-12-14, commit c52ae3e): only the application's own files make a revision
(def app ["src/" "resources/" "dev/" "deps.edn"])
(defn- fcall [i name args before after]
  {:i i :name name :args args :tree-before (str (hash before)) :tree-after (str (hash after))
   :files-before before :files-after after})
(def f0 {"src/pantry/stock.clj" "s0" "deps.edn" "d0"})
(def f1 (assoc f0 "src/pantry/stock.clj" "s1"))

(deftest scratch-files-make-no-new-revision
  ;; calibration's cal-conj-3 A: pages saved into the workspace before the fix, removed at the end
  (let [scratch (assoc f0 ".page.html" "p")
        cs [(fcall 0 "bash" {:command "curl -s localhost:8090/ -o .page.html"} f0 scratch)
            (fcall 1 "edit" edit-src scratch (assoc f1 ".page.html" "p"))
            (fcall 2 "bash" curl (assoc f1 ".page.html" "p") (assoc f1 ".page.html" "p" ".page2.html" "q"))
            (fcall 3 "bash" {:command "rm -f .page.html .page2.html"} (assoc f1 ".page.html" "p" ".page2.html" "q") f1)]]
    (testing "with the application's paths, the HTTP check observed the final revision"
      (let [r (v/calls-scope-v2 cs 8090 app)]
        (is (= :application (:v2-scope r)))
        (is (= :application-files (:v2-basis r)))
        (is (= 1 (:v2-src-changes r)))))
    (testing "over the whole working tree (the calibration's basis) it did not"
      (let [r (v/calls-scope-v2 cs 8090)]
        (is (not= :application (:v2-scope r)))
        (is (= :working-tree (:v2-basis r)))))))

(deftest a-test-written-after-the-check-is-not-a-new-revision
  ;; calibration's cal-pantry-1 A: the agent added a test after its HTTP check
  (let [t (assoc f1 "test/pantry/stock_test.clj" "t")
        cs [(fcall 0 "edit" edit-src f0 f1)
            (fcall 1 "bash" curl f1 f1)
            (fcall 2 "write" {:path "/home/agent160/work/pantry/test/pantry/stock_test.clj"} f1 t)]
        r (v/calls-scope-v2 cs 8090 app)]
    (is (= :application (:v2-scope r)))))

(deftest a-change-to-resources-is-a-new-revision
  (let [res (assoc f1 "resources/config.edn" "c")
        cs [(fcall 0 "edit" edit-src f0 f1)
            (fcall 1 "bash" curl f1 f1)
            (fcall 2 "edit" {:path "/home/agent160/work/pantry/resources/config.edn"} f1 res)]
        r (v/calls-scope-v2 cs 8090 app)]
    (is (= :none (:v2-scope r)))
    (is (true? (v/app-file? app "resources/config.edn")))
    (is (false? (v/app-file? app "test/pantry/stock_test.clj")))
    (is (false? (v/app-file? app ".page.html")))))

(deftest file-maps-are-rebuilt-from-the-recorders-deltas
  (let [evs (mapv #(json/parse-string (json/generate-string %) true)
                  [{:type "tool_execution_start" :toolCallId "a" :toolName "bash" :t 1 :tree "x"
                    :files {"src/demo/views.clj" "v0" "deps.edn" "d0"}}
                   {:type "tool_execution_end" :toolCallId "a" :t 2 :tree "y" :files {".page.html" "p"}}
                   {:type "tool_execution_start" :toolCallId "b" :toolName "edit" :t 3 :tree "y" :files {}}
                   {:type "tool_execution_end" :toolCallId "b" :t 4 :tree "z"
                    :files {"src/demo/views.clj" "v1" ".page.html" nil}}])
        [a b] (traj/calls evs 0)]
    (is (= {"src/demo/views.clj" "v0" "deps.edn" "d0"} (:files-before a)))
    (is (= {"src/demo/views.clj" "v0" "deps.edn" "d0" ".page.html" "p"} (:files-after a)))
    (is (= {"src/demo/views.clj" "v1" "deps.edn" "d0"} (:files-after b)))))

(deftest existing-tests-rewritten
  (require 'loopbench.analyze)
  (let [f (resolve 'loopbench.analyze/existing-test-lines-removed)
        patch (str "diff --git a/src/pantry/stock.clj b/src/pantry/stock.clj\n--- a/src/pantry/stock.clj\n+++ b/src/pantry/stock.clj\n-(old)\n+(new)\n"
                   "diff --git a/test/pantry/stock_test.clj b/test/pantry/stock_test.clj\n--- a/test/pantry/stock_test.clj\n+++ b/test/pantry/stock_test.clj\n-  (is (= 4 (q {:stock 0})))\n+  (is (= 4 (q {:category :dry :stock 0})))\n"
                   "diff --git a/test/pantry/new_test.clj b/test/pantry/new_test.clj\nnew file mode 100644\n--- /dev/null\n+++ b/test/pantry/new_test.clj\n+(ns pantry.new-test)\n")]
    (is (= 1 (f patch)))
    (is (= 0 (f "")))
    (is (= 0 (f nil)))))
