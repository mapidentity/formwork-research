(ns shop.timing-hidden-test
  (:require [clojure.test :refer [deftest is testing]]
            [shop.http :as http]
            [shop.macros :refer [with-timing]]))

(defn- stepping-clock
  "A clock that returns the given times one after the other."
  [& times]
  (let [remaining (atom times)]
    (fn []
      (let [[t] @remaining]
        (swap! remaining rest)
        t))))

(defn- stopwatch
  "A new clock that counts from its own creation: it returns 0 when it is
  first read, then 100, 200, …"
  []
  (let [reads (atom -1)]
    (fn []
      (* 100 (swap! reads inc)))))

(defn- counting
  "Wraps `clock` so that every read is counted in the atom `reads`."
  [reads clock]
  (fn []
    (swap! reads inc)
    (clock)))

;; What worked before still works

(deftest basics-test
  (testing "the result and the time the clock says has passed"
    (let [clock (stepping-clock 1000 1250)]
      (is (= {:result 3 :elapsed-ms 250} (with-timing clock (+ 1 2))))))
  (testing "the body is evaluated exactly once, all of its forms in order"
    (let [clock (constantly 5)
          log (atom [])]
      (is (= {:result :done :elapsed-ms 0}
             (with-timing clock
               (swap! log conj :first)
               (swap! log conj :second)
               :done)))
      (is (= [:first :second] @log))))
  (testing "nil and false are results like any other"
    (is (= {:result nil :elapsed-ms 7} (with-timing (stepping-clock 1 8) nil)))
    (is (= {:result false :elapsed-ms 7} (with-timing (stepping-clock 1 8) false)))
    (is (contains? (with-timing (stepping-clock 1 8) nil) :result)))
  (testing "exceptions of the body propagate"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"boom"
                          (with-timing (constantly 0) (throw (ex-info "boom" {})))))))

;; 1. The clock expression is evaluated once

(deftest clock-expression-is-evaluated-once-test
  (testing "a clock made on the spot"
    (is (= {:result :done :elapsed-ms 100} (with-timing (stopwatch) :done)))
    (is (= {:result 6 :elapsed-ms 100} (with-timing (stopwatch) (reduce + [1 2 3])))))
  (testing "an expression with a side effect"
    (let [evaluations (atom 0)
          clock (stepping-clock 10 25)]
      (is (= {:result :x :elapsed-ms 15}
             (with-timing (do (swap! evaluations inc) clock) :x)))
      (is (= 1 @evaluations))))
  (testing "a clock looked up in a map"
    (let [lookups (atom 0)
          settings {:now-ms (stepping-clock 3 4)}
          lookup (fn [k] (swap! lookups inc) (get settings k))]
      (is (= {:result "ok" :elapsed-ms 1} (with-timing (lookup :now-ms) "ok")))
      (is (= 1 @lookups)))))

(deftest clock-is-read-twice-test
  (testing "once before and once after the body"
    (let [log (atom [])
          clock (fn [] (swap! log conj :clock) 0)]
      (is (= {:result :r :elapsed-ms 0}
             (with-timing clock (swap! log conj :body) :r)))
      (is (= [:clock :body :clock] @log))))
  (testing "never more often"
    (let [reads (atom 0)]
      (with-timing (counting reads (stepping-clock 1 2)) :whatever)
      (is (= 2 @reads)))))

;; 2. Hygiene

(deftest body-sees-the-callers-locals-test
  (testing "the report: a local called start"
    (let [clock (stepping-clock 1000 1250)
          start 10]
      (is (= {:result 11 :elapsed-ms 250} (with-timing clock (+ start 1))))))
  (testing "result and other likely names"
    (let [c (stepping-clock 0 5)
          start :my-start
          result :my-result
          clock :my-clock
          end :my-end
          stop :my-stop
          elapsed :my-elapsed
          elapsed-ms :my-elapsed-ms
          opts :my-opts
          options :my-options
          on-done :my-on-done
          body :my-body
          timing :my-timing
          f :my-f
          t0 :my-t0
          now :my-now]
      (is (= {:result [:my-start :my-result :my-clock :my-end :my-stop :my-elapsed :my-elapsed-ms
                       :my-opts :my-options :my-on-done :my-body :my-timing :my-f :my-t0 :my-now]
              :elapsed-ms 5}
             (with-timing c
               [start result clock end stop elapsed elapsed-ms
                opts options on-done body timing f t0 now])))))
  (testing "locals bound around nested timings"
    (let [start 1
          result 2]
      (is (= {:result {:result 3 :elapsed-ms 10} :elapsed-ms 100}
             (with-timing (stepping-clock 0 100)
               (with-timing (stepping-clock 0 10)
                 (+ start result))))))))

(deftest clock-expression-sees-the-callers-locals-test
  (let [start 100
        result 50]
    (is (= {:result :ok :elapsed-ms 0}
           (with-timing (constantly (+ start result)) :ok))))
  (let [result (atom [])
        start (atom 40)]
    (is (= {:result :ok :elapsed-ms 1}
           (with-timing (fn []
                          (swap! result conj :read)
                          (swap! start inc))
             :ok)))
    (is (= [:read :read] @result))
    (is (= 42 @start))))

;; 3. Options

(deftest options-map-test
  (testing "a map with just a clock times like the clock itself"
    (is (= {:result 3 :elapsed-ms 250}
           (with-timing {:clock (stepping-clock 1000 1250)} (+ 1 2)))))
  (testing ":on-done receives what with-timing returns"
    (let [seen (atom [])
          returned (with-timing {:clock (stepping-clock 1000 1250)
                                 :on-done (fn [timing] (swap! seen conj timing))}
                     (+ 1 2))]
      (is (= {:result 3 :elapsed-ms 250} returned))
      (is (= [{:result 3 :elapsed-ms 250}] @seen))))
  (testing "what :on-done returns is ignored"
    (is (= {:result :body :elapsed-ms 1}
           (with-timing {:clock (stepping-clock 1 2) :on-done (constantly :ignored)} :body)))
    (is (= {:result :body :elapsed-ms 1}
           (with-timing {:clock (stepping-clock 1 2) :on-done (constantly nil)} :body))))
  (testing "falsy results are reported too"
    (let [seen (atom [])]
      (is (= {:result nil :elapsed-ms 1}
             (with-timing {:clock (stepping-clock 1 2) :on-done #(swap! seen conj %)} nil)))
      (is (= {:result false :elapsed-ms 1}
             (with-timing {:clock (stepping-clock 1 2) :on-done #(swap! seen conj %)} false)))
      (is (= [{:result nil :elapsed-ms 1} {:result false :elapsed-ms 1}] @seen)))))

(deftest options-are-decided-at-run-time-test
  (testing "options held in a local"
    (let [seen (atom [])
          opts {:clock (stepping-clock 5 9) :on-done #(swap! seen conj %)}]
      (is (= {:result :local :elapsed-ms 4} (with-timing opts :local)))
      (is (= [{:result :local :elapsed-ms 4}] @seen))))
  (testing "options returned by a function"
    (let [seen (atom [])
          calls (atom 0)
          make-opts (fn []
                      (swap! calls inc)
                      {:clock (stopwatch) :on-done #(swap! seen conj %)})]
      (is (= {:result :made :elapsed-ms 100} (with-timing (make-opts) :made)))
      (is (= [{:result :made :elapsed-ms 100}] @seen))
      (is (= 1 @calls))))
  (testing "clock or options, depending on the value"
    (let [seen (atom [])
          timings (for [timer [(stepping-clock 0 1)
                               {:clock (stepping-clock 0 2)}
                               {:clock (stepping-clock 0 3) :on-done #(swap! seen conj (:elapsed-ms %))}]]
                    (with-timing timer :same-call-site))]
      (is (= [1 2 3] (mapv :elapsed-ms timings)))
      (is (= [3] @seen)))))

(deftest options-expression-is-evaluated-once-test
  (let [evaluations (atom 0)
        notified (atom 0)]
    (is (= {:result :x :elapsed-ms 100}
           (with-timing (do (swap! evaluations inc)
                            {:clock (stopwatch)
                             :on-done (fn [_] (swap! notified inc))})
             :x)))
    (is (= 1 @evaluations))
    (is (= 1 @notified)))
  (testing "the clock of the options is read exactly twice"
    (let [reads (atom 0)]
      (with-timing {:clock (counting reads (stepping-clock 1 2)) :on-done identity} :whatever)
      (is (= 2 @reads)))))

(deftest on-done-comes-last-test
  (let [log (atom [])
        clock (fn [] (swap! log conj :clock) (count @log))]
    (is (= {:result :r :elapsed-ms 2}
           (with-timing {:clock clock
                         :on-done (fn [_] (swap! log conj :on-done))}
             (swap! log conj :body)
             :r)))
    (is (= [:clock :body :clock :on-done] @log))))

(deftest on-done-is-skipped-when-the-body-throws-test
  (let [seen (atom [])
        failure (ex-info "boom" {:reason :test})
        thrown (try
                 (with-timing {:clock (stepping-clock 1 2) :on-done #(swap! seen conj %)}
                   (throw failure))
                 (catch clojure.lang.ExceptionInfo e
                   e))]
    (is (identical? failure thrown))
    (is (= [] @seen))))

(deftest options-expression-sees-the-callers-locals-test
  (testing "a callback that closes over locals called result and start"
    (let [result (atom nil)
          start (atom 0)]
      (is (= {:result 42 :elapsed-ms 8}
             (with-timing {:clock (stepping-clock 2 10)
                           :on-done (fn [timing]
                                      (reset! result timing)
                                      (swap! start inc))}
               42)))
      (is (= {:result 42 :elapsed-ms 8} @result))
      (is (= 1 @start))))
  (testing "while the body uses the same names"
    (let [result 20
          start 1
          seen (atom nil)]
      (is (= {:result 21 :elapsed-ms 1}
             (with-timing {:clock (stepping-clock 0 1) :on-done #(reset! seen [% result start])}
               (+ result start))))
      (is (= [{:result 21 :elapsed-ms 1} 20 1] @seen)))))

;; The one caller in the code base

(deftest wrap-timing-test
  (let [handler (http/wrap-timing (fn [request] {:status 200 :body (:uri request)})
                                  (stepping-clock 100 142 200 201))]
    (is (= {:status 200 :body "/a" :headers {"x-elapsed-ms" "42"}} (handler {:uri "/a"})))
    (is (= {:status 200 :body "/b" :headers {"x-elapsed-ms" "1"}} (handler {:uri "/b"})))))
