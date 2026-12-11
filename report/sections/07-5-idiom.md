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

All 405 answers of the design are recorded (512 requests, counting the second requests of the two-request variants; 56 answers of `low` date from 14:31–14:40, everything else from 19:08 to 19:32), and one control replicate of `low` (81 requests) was added when the first numbers were seen. The first table is the one to read first: it compares the identical plain request across the five runs that contain it, and each variant with the plain request of its own batch.

{{table e14-plain-replicates.txt}}

{{pre e14-idiom-stats.txt}}

In the next table the reference of the paired comparisons is the control replicate, and `e14-idiom/…/low` is the earlier run of the same request.

{{pre e14-idiom-metrics.txt}}

**Reading.** [M] unless marked.

- *The interventions change the code as intended.* Measured on the problems both solved, against the plain request of the same batch (the control of the first table): the seven lines of guidance give 0.34 fewer explicit loops per solution, 1.5 fewer lines, 0.7 less nesting and 0.23 fewer linter findings; the five before/after pairs 0.9 fewer lines and 0.9 less nesting; the linter's findings handed back remove the findings (0.40 fewer per solution; 2% of passing solutions still have one, against 30%) and change nothing else; the review request gives 0.44 fewer loops, 2.0 fewer lines and 0.25 fewer findings (every interval excludes zero). Two runs of the plain request do not differ from each other in any of these measures.
- *What they cost in tokens.* The two plain runs took 456 and 516 output tokens per problem. With the before/after pairs it is 482, with the seven lines of guidance 615 (more reasoning), each plus 1,000 characters of prompt. The linter loop needs a second request for a third of the answers (26 of 81) and 538 tokens per problem in all. The review request, made for every answer, takes about four times the output (1,894 per problem).
- *What they cost in correct solutions is not established — and the comparison this experiment was designed around would have given a wrong answer.* Against `low`, as designed, the four variants solve 57, 59, 61 and 61 of 81 problems against 70 (p = 0.011, 0.027, 0.064, 0.093). But the identical plain request, where it occurs again in the same half hour, solved 62 and 59 (the first answers of the two-request variants) and 64 (a control replicate run afterwards, its reading rule fixed before it ran; journal 19:31). Against that control the variants lose 17 problems and gain 10 (guidance; p = 0.25), 14 and 9 (examples; 0.40), 12 and 9 (linter; 0.66), 16 and 13 (review; 0.71). All four are three to seven problems below the control; none of the differences can be told from chance.
- *The second requests break about as much as they mend.* The linter's suggestions changed 26 answers, breaking 2 and mending 1; the review changed 67, breaking 11 and mending 13.
- *The same request, run five times, solved 71, 70, 62, 59 and 64 of 81 problems.* The first two runs (09:20; about 14:35 and 19:08) differ from the three made between 19:16 and 19:38 by 8.8 problems (within-problem permutation, p = 0.003; the split is by time, but it was made after seeing the numbers, and only the control was a prediction). The answers differ, not the grading: every answer is run in a fresh JVM, the difference is spread over many problems, and the one problem solved in both early runs and in none of the late ones was failed by three different programs (two of them with the same mistake). The request itself was the same (the same number of prompt tokens for every problem in all five runs), the answers did not differ in the length of their reasoning, and the server reported the same settings as in the morning (model file type, context, slot, sampling defaults; a reading of 20:00 is stored in `results/logs/server-props-check.json`). No cause was found.

[J] On single functions, guidance in the prompt does shift this model toward shorter, flatter, less loop-driven code, and a linter loop removes exactly what the linter flags, each at a modest cost in tokens; a review round costs four times the output for a similar shift. Whether any of them costs correct solutions is open, with a suspicion that points in that direction (all four below their control). The lasting result of E14 is about method: pass rates of single requests from runs made at different times differed by eleven points between the early and the late runs of an identical request, and by fifteen between the highest and the lowest single run, so only variants run side by side can be compared, and several earlier comparisons in Section 7.3 were not (Section 12).

#### What follows [J]

- No general idiom machinery is justified by these numbers: on small functions the linter finds one nit in every third solution, on project tasks one in every fourth run, and most are a matter of library choice.
- What would pay is narrow: the few constructs whose absence makes a task large and fragile (`delay` for once-only computation, composing sequence functions instead of rolling a `lazy-seq` by hand). Whether a line of context at the right moment produces them is the first untested hypothesis of the roadmap (Section 11).
- A style linter's findings could ride on tool results like the other notes. On single functions, handing them back removed them (2% of passing solutions with a finding against 30%) with a second request for a third of the answers and no measurable change in solved problems (E14). It was not added to the configurations measured in 7.1, so no claim about its effect in agent runs is made.
