### 7.5 Idiomatic code

The brief expects un-idiomatic output from a model trained mostly on other languages — imperative translation, mutable state, explicit loops, needless abstraction — and asks which strategy corrects it. Two questions were therefore kept apart: *how* un-idiomatic is this model's code, and what do interventions change.

**Measures.** No judge was used; everything below is mechanical and reproducible, and blind to what such measures cannot see (naming, decomposition, whether an abstraction earns its place). Per solution: findings of splint 1.26.0, a linter for idiom and style (two rules left out: one the dataset's naming forces, one a matter of taste on Clojure 1.12); forms that mutate state (`atom`, `swap!`, `volatile!`, transients, …); explicit loop forms (`loop`, `recur`, `dotimes`, `while`); lines of code. For project tasks each measure is a *change* against the starting repository and is compared with the same change made by the reference solution (`bench/scripts/idiom.clj`, `idiom_oneshot.clj`).

#### How idiomatic is the code without any intervention?

**Single functions** (E01c: the 161 problems of E01, passing solutions only) [M]:

| Thinking | Passing | splint findings per solution | Solutions with a finding | with an explicit loop | with mutable state | Lines |
|---|---|---|---|---|---|---|
| off | 100 | 0.33 | 28% | 16% | 1% | 15.5 |
| low | 129 | 0.38 | 26% | 24% | 2% | 18.6 |
| high (default) | 133 | 0.38 | 28% | 25% | 0% | 20.0 |

Three rules account for most findings: `(apply str …)` where `clojure.string/join` is meant, `Math/abs` instead of `clojure.math`, and `(apply str (reverse …))`. Mutable state occurs in 0–2 of 100–133 solutions. A quarter of the solutions contain an explicit loop, and more thinking produces more loops and longer code, not fewer.

**Project tasks** (the 148 passing runs of E02, E08 and E08b; means per run, change against the starting point) [M]:

| Task | Passing runs | Source lines: model | reference | State forms: model | reference | Loop forms: model | reference | New splint findings: model | reference |
|---|---|---|---|---|---|---|---|---|---|
| st-01 lazy import | 18 | +7.0 | +5 | +0.4 | 0 | +0.1 | 0 | 0.17 | 0 |
| st-02 cache (concurrency) | 13 | **+39.0** | **+5** | +2.4 | +1 | +1.5 | 0 | 1.54 | 1 |
| st-03 retry macro | 21 | +16.8 | +16 | 0 | 0 | 0 | +2 | 0.14 | 0 |
| st-04 lazy sequences | 15 | **+37.6** | **+19** | 0 | 0 | +1.6 | +2 | 0.33 | 0 |
| st-05 debugging | 21 | +2.5 | −5 | 0 | 0 | 0 | 0 | 0 | 0 |
| st-07 simplify | 20 | −32.5 | −35 | −17.0 | −17 | −8.0 | −8 | 0.20 | 0 |
| st-08 feature in nested code | 19 | +45.8 | +38 | 0 | 0 | +2.0 | +2 | 0 | 0 |

(The rename task is left out: it moves code and adds none.) The task that asks for a simplification is the clearest case: an imperative log analyser with 17 state forms and 8 loops. Every one of the 20 passing runs removed all 17 and all 8, as the reference does, in 32.5 lines fewer against the reference's 35, and fixed 15.9 of the 16 splint findings the original carried. Asked for idiomatic code, the model writes it.

New splint findings: 0.24 per passing run, in 24 of 148 runs; the reference solutions introduce 0.09. The rules: catching `Throwable` (12; the reference for the cache task does it too), `let` followed by `if` or `when` on the bound name where `if-let`/`when-let` would do (12), and a handful of single cases. The rate is the same with and without tooling (0.24 in the 42 passing baseline runs, 0.24 in the 106 passing runs of the tooling arms).

Where the model's code is larger than the reference, it is on two tasks, and for a reason that is not style: on the concurrency task all 13 passing solutions are more than twice the size of the reference, because 20 of 21 runs built a single-flight protocol by hand where the reference stores a `delay` in the atom (Section 8.3); on the lazy-sequence task the model hand-rolls every function as a `lazy-seq` step function, including the moving average, which the reference writes in one line with `partition` and `map` (2 of 21 runs used `partition`). These are also the two tasks that carry 14 of the 20 failures. What that looks like, from a passing baseline run of the lazy-sequence task (left) and the reference (right) — the same function, both correct and lazy:

```clojure
;; the model                                             ;; the reference
(defn moving-average [n coll]                            (defn moving-average [n coll]
  {:pre [(pos? n)]}                                        (map #(/ (reduce + %) n)
  ((fn step [buf sum xs]                                        (partition n 1 coll)))
     (lazy-seq
       (when (seq xs)
         (let [x     (first xs)
               buf'  (if (= n (count buf)) (conj (vec (rest buf)) x) (conj buf x))
               sum'  (if (= n (count buf)) (- (+ sum x) (first buf)) (+ sum x))]
           (if (= n (count buf'))
             (cons (/ sum' n) (step buf' sum' (rest xs)))
             (step buf' sum' (rest xs)))))))
   [] 0 coll))
```

So the idiom problem that the measurements show is not "Java in parentheses" — it is **not knowing the small library construct that makes the problem disappear**, and it costs correctness as well as lines.

#### Which intervention changes the code? (E14)

**Design.** The first 81 problems of the repaired HumanEval-Clojure set (Section 3.3), one request each at low reasoning effort, in five variants:

| Variant | What is added |
|---|---|
| `low` | nothing (the comparison) |
| `low+skill` | seven lines on idiomatic Clojure in the system prompt, of the kind a skill or a project's agent instructions carry (1.1k characters) |
| `low+examples` | five before/after pairs in the system prompt (1.0k characters) |
| `low+lint` | a second request that hands back splint's findings on the first answer, with the suggested form — only when there are findings |
| `low+review` | a second request asking the model to review its answer for simplicity and idiom, for every problem |

Measured per variant: hidden tests passed; for the passing solutions splint findings, explicit loops, lines and nesting; output tokens including the second request. The comparison that matters is paired by problem (McNemar's exact test on pass; the share of passing solutions with at least one finding).

*The tables below are generated from whatever had been recorded when this report was built; the status table of Appendix C says how many of the 405 requests of the design that is. A variant with fewer than 81 problems is incomplete, and no reading is given for it.*

{{pre e14-idiom-stats.txt}}

{{pre e14-idiom-metrics.txt}}

⟨E14: reading — what each intervention changes in findings, loops and lines, what it costs in tokens and in passes.⟩

#### What follows [J]

- No general idiom machinery is justified by these numbers: on small functions the linter finds one nit in every third solution, on project tasks one in every fourth run, and most are a matter of library choice.
- What would pay is narrow: the few constructs whose absence makes a task large and fragile (`delay` for once-only computation, composing sequence functions instead of rolling a `lazy-seq` by hand). Whether a line of context at the right moment produces them is the first untested hypothesis of the roadmap (Section 11).
- A style linter's findings could ride on tool results like the other notes. ⟨E14 says what that buys and costs.⟩ It was not added to the configurations measured in 7.1, so no claim about its effect in agent runs is made.
