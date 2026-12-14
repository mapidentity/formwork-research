(ns loopbench.developer-test
  "Model-free tests of the simulated developer's policy (PROTOCOL.md section 6.3, fix F4).
   Run: bb -cp src:../bench/src:test -m loopbench.developer-test"
  (:require [clojure.test :refer [deftest is testing run-tests]]
            [loopbench.developer :as dev]))

(deftest asks-question
  (testing "the last paragraph asks the developer something"
    (is (dev/asks-question? "I found two possible causes.\n\nShould I change the config default as well?"))
    (is (dev/asks-question? "Done with the fix.\n\nWould you like me to add a test? Or leave it as is?"))
    (is (dev/asks-question? "Which profile does production use?\n"))
    (is (dev/asks-question? "Summary below.\n\n**Do you want me to restart the app?**")))
  (testing "question marks that are not questions to the developer (the pilot's cases)"
    (is (not (dev/asks-question? "- `?tag=spicy` shows all three spicy recipes ✓")))
    (is (not (dev/asks-question? "The key is `:prices-include-vat?` in both files.")))
    (is (not (dev/asks-question? "```clojure\n(if (config/setting :prices-include-vat?) price)\n```")))
    (is (not (dev/asks-question? "and `/?tag=spicy` still returns 200. Since there is no cache, the counts can't go stale.")))
    (is (not (dev/asks-question? "Fixed. The running app now lists basil first."))))
  (testing "only the last paragraph counts"
    (is (not (dev/asks-question? "Was the cache stale? Yes: the defonce held old counts.\n\nFixed and verified live.")))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'loopbench.developer-test)]
    (System/exit (if (zero? (+ fail error)) 0 1))))
