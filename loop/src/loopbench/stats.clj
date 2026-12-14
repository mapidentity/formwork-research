(ns loopbench.stats
  "The statistics of PROTOCOL.md section 8.3 and of the sample-size calculation (PILOT.md §6), in
   plain Clojure (no numerical libraries on the research machine): the two-stage bootstrap of the
   factorial contrasts, a one-sample t-test on task-level differences, and power by simulation.")

;; ------------------------------------------------------------------ distributions

(defn- betacf
  "Continued fraction of the incomplete beta function (Numerical Recipes, 2nd ed., 6.4)."
  [a b x]
  (let [eps 3e-14 fpmin 1e-300
        qab (+ a b) qap (+ a 1) qam (- a 1)
        d0 (let [d (- 1 (/ (* qab x) qap))] (if (< (abs d) fpmin) fpmin d))]
    (loop [m 1 c 1.0 d (/ 1.0 d0) h (/ 1.0 d0)]
      (if (> m 300)
        h
        (let [m2 (* 2 m)
              aa (/ (* m (- b m) x) (* (+ qam m2) (+ a m2)))
              d1 (let [d (+ 1 (* aa d))] (/ 1.0 (if (< (abs d) fpmin) fpmin d)))
              c1 (let [c (+ 1 (/ aa c))] (if (< (abs c) fpmin) fpmin c))
              h1 (* h d1 c1)
              aa2 (- (/ (* (+ a m) (+ qab m) x) (* (+ a m2) (+ qap m2))))
              d2 (let [d (+ 1 (* aa2 d1))] (/ 1.0 (if (< (abs d) fpmin) fpmin d)))
              c2 (let [c (+ 1 (/ aa2 c1))] (if (< (abs c) fpmin) fpmin c))
              del (* d2 c2)
              h2 (* h1 del)]
          (if (< (abs (- del 1.0)) eps) h2 (recur (inc m) c2 d2 h2)))))))

(defn- log-gamma [x]
  ;; Lanczos approximation
  (let [g 7 cs [0.99999999999980993 676.5203681218851 -1259.1392167224028 771.32342877765313
                -176.61502916214059 12.507343278686905 -0.13857109526572012
                9.9843695780195716e-6 1.5056327351493116e-7]]
    (if (< x 0.5)
      (- (Math/log (/ Math/PI (Math/sin (* Math/PI x)))) (log-gamma (- 1 x)))
      (let [x (- x 1)
            a (reduce + (first cs) (map-indexed (fn [i c] (/ c (+ x i 1))) (rest cs)))
            t (+ x g 0.5)]
        (+ (* 0.5 (Math/log (* 2 Math/PI))) (* (+ x 0.5) (Math/log t)) (- t) (Math/log a))))))

(defn- inc-beta
  "The regularized incomplete beta function I_x(a, b)."
  [a b x]
  (cond (<= x 0) 0.0 (>= x 1) 1.0
        :else (let [bt (Math/exp (+ (- (log-gamma (+ a b)) (log-gamma a) (log-gamma b))
                                    (* a (Math/log x)) (* b (Math/log (- 1 x)))))]
                (if (< x (/ (+ a 1) (+ a b 2)))
                  (/ (* bt (betacf a b x)) a)
                  (- 1 (/ (* bt (betacf b a (- 1 x))) b))))))

(defn t-cdf
  "P(T <= t) for Student's t with `df` degrees of freedom."
  [t df]
  (let [x (/ df (+ df (* t t))) tail (* 0.5 (inc-beta (/ df 2.0) 0.5 x))]
    (if (pos? t) (- 1 tail) tail)))

(defn t-quantile
  "The t value with P(T <= t) = p (bisection)."
  [p df]
  (loop [lo -60.0 hi 60.0 i 0]
    (let [mid (/ (+ lo hi) 2)]
      (if (or (> i 200) (< (- hi lo) 1e-10)) mid
          (if (< (t-cdf mid df) p) (recur mid hi (inc i)) (recur lo mid (inc i)))))))

(defn normal-quantile [p] (t-quantile p 1e6))

;; ------------------------------------------------------------------ summaries

(defn mean [xs] (let [xs (remove nil? xs)] (when (seq xs) (/ (reduce + 0.0 xs) (count xs)))))
(defn sd [xs]
  (let [xs (vec (remove nil? xs)) n (count xs) m (mean xs)]
    (when (> n 1) (Math/sqrt (/ (reduce + (map #(let [d (- % m)] (* d d)) xs)) (dec n))))))

(defn one-sample-t
  "Mean, its 95% interval and the two-sided p of the hypothesis mean = 0, for task-level values."
  [xs]
  (let [xs (vec (remove nil? xs)) n (count xs) m (mean xs) s (sd xs)]
    (when (and (> n 1) s)
      (let [se (/ s (Math/sqrt n)) df (dec n) q (t-quantile 0.975 df)]
        {:n n :mean m :lo (- m (* q se)) :hi (+ m (* q se))
         :p (if (zero? se) (if (zero? m) 1.0 0.0) (* 2 (- 1 (t-cdf (abs (/ m se)) df))))}))))

;; ------------------------------------------------------------------ the factorial contrasts

(def contrasts
  "Each contrast of the arm cell means of one task."
  {:attached (fn [{:strs [A B C D]}] (- (/ (+ C D) 2) (/ (+ A B) 2)))
   :loader (fn [{:strs [A B C D]}] (- (/ (+ B D) 2) (/ (+ A C) 2)))
   :interaction (fn [{:strs [A B C D]}] (- (- D C) (- B A)))})

(defn- cells
  "{task {arm [values]}} from rows, for outcome `f` (nil values dropped)."
  [rows f]
  (reduce (fn [m r] (if-some [v (f r)] (update-in m [(:task r) (:arm r)] (fnil conj []) (double v)) m)) {} rows))

(defn- task-contrast [k arms]
  (when (every? #(seq (get arms %)) ["A" "B" "C" "D"])
    ((contrasts k) (into {} (for [[a vs] arms] [a (mean vs)])))))

(defn estimate
  "The contrast `k` (:attached, :loader, :interaction) of outcome `f` over tasks, each task weighing
   the same, with a two-stage bootstrap interval (tasks, then runs within each task-arm cell)."
  [rows f k & [{:keys [n seed] :or {n 10000 seed 20261214}}]]
  (let [cs (cells rows f)
        tasks (vec (filter #(task-contrast k (get cs %)) (keys cs)))
        point (mean (map #(task-contrast k (get cs %)) tasks))
        rnd (java.util.Random. (long seed))
        pick (fn [v] (v (.nextInt rnd (count v))))
        boots (when (> (count tasks) 1)
                (vec (sort (for [_ (range n)]
                             (mean (for [_ tasks
                                         :let [t (pick tasks)
                                               arms (into {} (for [[a vs] (get cs t)]
                                                               [a (vec (repeatedly (count vs) #(pick vs)))]))]]
                                     (task-contrast k arms)))))))]
    {:contrast k :tasks (count tasks) :estimate point
     :lo (some-> boots (nth (int (* 0.025 n)))) :hi (some-> boots (nth (int (* 0.975 n))))
     :t-test (one-sample-t (map #(task-contrast k (get cs %)) tasks))}))

;; ------------------------------------------------------------------ variance components

(defn components
  "From pilot rows, for outcome `f`: the within-cell SD (between repetitions of one task and arm,
   pooled) and the between-task SD of contrast `k` beyond what the within-cell noise explains."
  [rows f k]
  (let [cs (cells rows f)
        within (let [ds (for [[_ arms] cs [_ vs] arms :when (> (count vs) 1)
                              :let [m (mean vs)] v vs] (- v m))
                     dfs (reduce + (for [[_ arms] cs [_ vs] arms :when (> (count vs) 1)] (dec (count vs))))]
                 (when (pos? dfs) (Math/sqrt (/ (reduce + (map #(* % %) ds)) dfs))))
        per-task (keep #(task-contrast k (val %)) cs)
        reps (mean (for [[_ arms] cs [_ vs] arms] (count vs)))
        ;; the variance of a task's contrast from the within-cell noise alone:
        ;; attached/loader: two means of 2r runs each -> sw^2 (1/(2r) + 1/(2r)) = sw^2/r
        ;; interaction: four means of r runs -> 4 sw^2/r
        noise (when (and within reps) (* within within (/ (if (= k :interaction) 4 1) reps)))
        total (some-> (sd per-task) (#(* % %)))
        between (when (and total noise) (Math/sqrt (max 0.0 (- total noise))))]
    {:within-sd within :between-sd between :per-task-sd (sd per-task) :tasks (count per-task) :reps reps}))

;; ------------------------------------------------------------------ power and sizes

(defn tasks-needed
  "Tasks needed for a one-sided test (non-inferiority, or superiority at `alpha`) of a mean
   task-level difference `delta` (the true difference minus the margin, in the outcome's units),
   with between-task SD `sb`, within-cell SD `sw`, `r` repetitions per cell, and the contrast's
   noise factor (1 for main effects, 4 for the interaction). Iterates the t quantiles."
  [{:keys [delta sb sw r alpha power factor] :or {alpha 0.05 power 0.8 factor 1}}]
  (let [var (+ (* sb sb) (/ (* factor sw sw) r))]
    (loop [n 3]
      (let [df (dec n)
            need (/ (* var (Math/pow (+ (t-quantile (- 1 alpha) df) (t-quantile power df)) 2)) (* delta delta))]
        (if (or (>= n need) (> n 1000)) n (recur (inc n)))))))

(defn- logit [p] (Math/log (/ p (- 1 p))))
(defn- expit [x] (/ 1.0 (+ 1.0 (Math/exp (- x)))))

(defn power-binary
  "Power, by simulation, of the two-sided one-sample t-test on task-level attached contrasts of a
   binary outcome: tasks with intercepts N(logit p0, sd-task) on the logit scale, the attached
   effect `effect` (a difference in probability at p0) varying by task with SD `sd-slope`
   (logit scale), `r` runs per cell, `sims` simulated experiments, at level `alpha`."
  [{:keys [tasks r p0 effect sd-task sd-slope alpha sims seed]
    :or {alpha 0.05 sims 2000 seed 1 sd-slope 0.5}}]
  (let [rnd (java.util.Random. (long seed))
        beta (- (logit (min 0.995 (+ p0 effect))) (logit p0))
        hits (count
              (filter true?
                      (for [_ (range sims)]
                        (let [ds (for [_ (range tasks)]
                                   (let [u (* sd-task (.nextGaussian rnd))
                                         b (+ beta (* sd-slope (.nextGaussian rnd)))
                                         rate (fn [att] (expit (+ (logit p0) u (* att b))))
                                         run (fn [p] (if (< (.nextDouble rnd) p) 1.0 0.0))
                                         cell (fn [att] (mean (repeatedly r #(run (rate att)))))]
                                     ;; arms A, B (att 0) and C, D (att 1); the loader effect is 0 here
                                     (- (/ (+ (cell 1) (cell 1)) 2) (/ (+ (cell 0) (cell 0)) 2))))
                              t (one-sample-t ds)]
                          (boolean (and t (< (:p t) alpha)))))))]
    (/ (double hits) sims)))

(defn mde
  "The smallest true difference (or non-inferiority margin, with a true difference of 0) that a
   one-sided test at `alpha` detects with `power`, over `n` tasks whose task-level contrast has
   variance `var`."
  [{:keys [n var alpha power] :or {power 0.8}}]
  (* (Math/sqrt (/ var n)) (+ (t-quantile (- 1 alpha) (dec n)) (t-quantile power (dec n)))))
