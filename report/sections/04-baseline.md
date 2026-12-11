## 4. Baseline: what the model does with conventional tools, and what goes wrong

### 4.1 What the model knows without tools

Two single-request probes establish what the model brings before any tool is involved (journal E01, E03).

**Writing a function** (161 HumanEval problems translated to Clojure; hidden tests in a fresh JVM). The published prompts needed repair first: 71 of the 161 are not readable Clojure because their docstrings contain unescaped quotes, which penalises a model for copying the prompt faithfully.

| Reasoning effort | Pass | 95% interval | Output tokens per problem | Unreadable | Compile error | Runtime exception | Wrong value |
|---|---|---|---|---|---|---|---|
| none | 62.1% | 54–69 | 250 | 11 | 4 | 15 | 28 |
| low | 80.1% | 73–86 | 584 | 1 | 3 | 7 | 20 |
| high (default) | 82.6% | 76–88 | 942 | 2 | 3 | 6 | 15 |

**Predicting what code evaluates to** (130 small expressions in 17 categories; the expected values come from a REPL, not from a person).

| Reasoning effort | Correct | 95% interval | Output tokens per item | No answer within 8,192 tokens |
|---|---|---|---|---|
| none | 43.8% | 36–52 | 125 | 0 |
| low | 70.8% | 62–78 | 825 | 9 |
| high | 77.7% | 70–84 | 1,279 | 15 |

Three things follow for the design.

- **Most single-shot failures are not syntax.** With thinking on, about 1% of the functions do not read; roughly 80% of the failures are wrong values or runtime exceptions that no static check sees (clj-kondo flags 6 of the 32 failing `low` solutions). What finds them is running the code.
- **The model is a poor Clojure interpreter and an expensive one.** Without thinking it mispredicts more than half of the expressions; with thinking it still misses or never answers a quarter, and the unanswered items are not hard — one of them is `[(conj nil 1) (assoc nil :a 1) (get nil :a) (count nil) (first nil)]`, on which the model once produced 27,000 characters of self-doubt. Three quarters of all output tokens at `high` went into such runaway reasoning about facts an evaluator settles in milliseconds.
- **Passing code hides a latent defect**: 15 of the 129 passing `low` solutions call `clojure.string` functions without requiring the namespace and pass only because the test JVM has it loaded. clj-kondo reports every one of them.

### 4.2 The agentic baseline

The baseline is the configuration `conv`: four tools (`read`, `bash`, `edit` by exact text, `write`), a generic prompt, default reasoning effort — what a minimal general-purpose coding harness gives a model. Eight standalone tasks, six runs each: 24 from the first experiment (E02: 22 passed) and 24 from the `conv` arm of the ablation two hours later (E08: 20 passed), pooled here.

| Task | Passed | Turns | Output tokens | Compute s: mean (median) | of which tools | Ended by a limit |
|---|---|---|---|---|---|---|
| st-01 lazy import (lazy I/O) | 5 / 6 | 8.2 | 3,102 | 17 (16) | 15% | 0 |
| st-02 cache once (concurrency) | 3 / 6 | 24.2 | 12,863 | 246 (213) | 73% | 1 |
| st-03 retry macro | 6 / 6 | 17.7 | 7,258 | 41 (38) | 16% | 0 |
| st-04 lazy streams | 5 / 6 | 33.2 | 17,666 | 382 (438) | 77% | 3 |
| st-05 debugging | 6 / 6 | 12.2 | 3,468 | 24 (22) | 30% | 0 |
| st-06 namespace rename | 6 / 6 | 8.2 | 1,640 | 10 (8) | 24% | 0 |
| st-07 simplify imperative code | 6 / 6 | 8.8 | 2,375 | 15 (14) | 22% | 0 |
| st-08 feature in nested code | 5 / 6 | 29.8 | 12,983 | 73 (80) | 16% | 1 |
| **all** | **42 / 48 = 88%** (75–94) | 17.8 | 7,669 (median 4,818) | 101 (29) | 63% | 5 |

[M] The model usually succeeds on projects of this size. What differs between runs is cost, and cost is skewed: the mean compute time is 101 seconds, the median 29. Twenty shell commands that ran for more than a minute — test runs and scripts that hang on an infinite sequence or a deadlock until a timeout — hold 78% of all tool time. Three tasks (concurrency, lazy sequences, the feature inside nested code) take 61% of the turns and 71% of the output tokens.

**Where the turns go.** Every turn is attributed to the state the agent was in when it produced it (Section 3.5).

| State | Turns | Share | Output tokens | Share | Runs affected | Episodes | Turns per episode: median, 90th percentile, longest |
|---|---|---|---|---|---|---|---|
| building (reading, writing, verifying; nothing known to be broken) | 444 | 52.1% | 198,417 | 53.9% | 48 | | |
| the task's own failing tests (debugging task) | 59 | 6.9% | 18,073 | 4.9% | 6 | | |
| repairing a **file that does not read** | 111 | 13.0% | 53,480 | 14.5% | 16 | 24 | 4, 10, 18 |
| repairing a compile error | 67 | 7.9% | 24,724 | 6.7% | 11 | 15 | 3, 10, 14 |
| repairing a runtime exception | 94 | 11.0% | 45,843 | 12.5% | 25 | 48 | 2, 3, 4 |
| repairing a failing test | 78 | 9.1% | 27,595 | 7.5% | 23 | 32 | 2, 5, 11 |

[M] A fifth of all turns (20.9%) and of all output tokens (21.2%) repair errors a parser or a compiler reports. Runtime exceptions are more frequent but cheap: two turns, never more than four. Unreadable files are the expensive class: seven of 24 episodes last longer than five turns, the longest 18, and both runs that ended with an unreadable file failed.

**How the model works** [M] (48 runs, 853 turns, 949 tool calls):

- It reads before it writes, briefly: 2.1 turns before the first change, 2.8 file reads per run, no repeated reads.
- It changes files 7.9 times per run; **15% of the changes go through the shell** (heredocs, `sed -i`, scripts), in 19 of the 48 runs.
- It runs the tests 4.2 times and other code 2.6 times per run, each in a new process (median 1.3 and 0.5 seconds: start-up time is not a relevant cost). **74% of the test runs are piped through `head` or `tail`**.
- A turn that only edits followed by a turn that only verifies occurs 2.9 times per run — **16% of all turns**; the model never edits and verifies in one turn, and only 11% of its turns contain more than one call.
- It verifies before it finishes: none of the 43 runs that ended on their own ended without a passing test run after the last change, and it stops 1.1 turns after that run.
- Context is not a constraint here: the largest prompt of a run averages 12,800 tokens (maximum 35,800 of 109,000 available).
- Runaway reasoning, the dominant cost in the single-request probe, is rare with tools at hand: median 17 thinking tokens per response, 3 of 853 responses with 4,000 or more.
- Tool calling itself works: no malformed call, two calls refused for a path outside the project, twelve exact-text edits whose old text did not match (0.25 per run).

### 4.3 Failure taxonomy

The 25 categories of the brief, with what the baseline shows for each. "Events" are tool results of that class; "turns" are the turns spent while that error was the latest unresolved one (a symptom view: one mistake can show up as several classes, and a turn is counted once). Prevention: **T** deterministic tooling, **C** context or prompt, **M** the model itself (more reasoning, or training).

| # | Category | Observed [M] | Cost [M] | Origin | Preventable by | Worth addressing [J] |
|---|---|---|---|---|---|---|
| 1 | Insufficient Clojure knowledge | single request: 17% of functions fail, 22% of evaluation predictions wrong (4.1); in runs: 10 events (unresolved name 8, misused special form 2) | 25 turns (2.9%) | model | T in part (names are checked statically; evaluation answers what a form does), M | through tooling, yes |
| 2 | Poor idiom understanding | passing runs add 0.24 style findings per run; one real gap: the concurrency idiom (below, 24) | small except st-02 | model | C, M | targeted only (7.5) |
| 3 | Incorrect reasoning | failing tests after a change: 38 events in 22 runs; 4 of the 6 failed runs end with wrong behaviour, not with broken syntax | 77 turns (9.0%) | model | not preventable; T makes each round cheaper | as quality of feedback |
| 4 | Incorrect API assumptions | wrong argument count 11 events in 4 runs (`compare-and-set!` with four arguments in two of them); wrong type or shape 13 events in 8 runs (the same events as in 6 and 8) | 41 turns (4.8%) | model | T (arity is a static fact; evaluation) | yes |
| 5 | Hallucinated library functions | none in the baseline's 48 runs — every unresolved name was the run's own local, a missing import or refer, or `thrown?` used outside `is`. In the runs with static checks (7.1): `thread` (4 runs), `with-redefs` referred from `clojure.test` (2), invented `clojure.test` reporter functions (1) | one turn each where checked | model | T | comes free with 4 |
| 6 | Misunderstanding data structures | type or shape errors 13 events in 8 runs, nil where a value was expected 2 | 24 turns (2.8%) | model | T (evaluate instead of predicting) | yes |
| 7 | Lazy sequences | the lazy-sequence task is the most expensive (33 turns; 3 of 6 runs end at the turn limit); an infinite sequence printed by a failing assertion hangs the test run: 9 hangs or timeouts, 3 heap exhaustions | 78% of all tool time is in 20 commands longer than a minute | model (semantics); tools (unbounded printing, no stall detection) | T for the hang; M for the semantics | the hang, yes |
| 8 | Arities | wrong arity 11 events in 4 runs; `recur` with the wrong argument count or outside tail position 14 events in 4 runs | 56 turns (6.6%) | model | T (both are static findings) | yes |
| 9 | Namespace references | 2 events (`pprint` and `ExceptionInfo` used without refer or import); the rename task passes 6 of 6 in 8 turns. Latent: 15 of 129 passing single-request solutions use `clojure.string` without requiring it | few turns | model | T | free with the linter |
| 10 | **Unbalanced delimiters** | 30 events in 13 of 48 runs, 27 of them in project files; episodes last 4 turns at the median, 18 at worst; 2 runs end with an unreadable file | **88 turns (10.3%), 12.0% of output tokens**; with the other reader errors (an unclosed string, an invalid token: 12 events in 4 runs, 23 turns) 111 turns (13.0%) and 14.5% — the row "file that does not read" of 4.2; both such runs failed | model, amplified by tools: found only at the next load, reported at the end of the file | T (repair when the file is written) | yes — the largest single removable cost |
| 11 | Incorrectly nested but balanced | 4 final files read but their nesting contradicts their indentation (3 of those runs passed, 1 failed) | not separable | model | T in part: detectable from indentation, not safely rewritable | a note, not a rewrite |
| 12 | Incorrect structural edits | no structural tool in the baseline; exact-text edits did not match 12 times in 9 runs | 13 turns (1.5%) | interface | T (tolerant matching, better message) | low (7.4) |
| 13 | Lost comments or metadata | not observed: 0 comment lines lost; in 80 whole-file rewrites of files with 159 lines on average none of 9,824 lines outside the requested change was altered (7.3) | — | — | — | no |
| 14 | Incorrect tool selection | 15% of file changes through the shell; 74% of test runs piped through `head`/`tail`; scratch code as shell one-liners (1.6 per run) | indirect: see 19 | model habit | T (checks must see shell writes; a test report that needs no shaping) | yes, as a design constraint |
| 15 | Invalid tool parameters | 0 malformed calls of 949; 2 refused (path outside the project) | — | — | — | no |
| 16 | Unnecessary file reads | 2.8 reads per run; 0 identical repeats; a file just written is re-read 0.02 times per run | — | — | — | no |
| 17 | Excessive context consumption | largest prompt 12,800 tokens on average, 35,800 at most, of 109,000; tool results 13,600 characters per run (35% test output, 31% reads) | none here | — | — | not on small projects (7.7 for the larger one) |
| 18 | Repeated tool calls | 0.08 identical calls per run | — | — | — | no |
| 19 | Failure to understand tool results | the message was cut off by the model's own `head`/`tail` 7 times in 5 runs; reader errors name the end of the file, not the mistake (10) | 9 turns (1.1%) plus the long episodes of 10 | tools (message quality), model (output shaping) | T (complete, condensed reports) | yes |
| 20 | Failure to recover from errors | 15 of 119 repair episodes last longer than 5 turns (7 unreadable file, 5 compile error, 3 failing test); 5 runs end at a limit, 3 of them failed | the tail of the cost distribution | model and feedback | T for the two static classes | yes |
| 21 | Stale REPL state | cannot occur: every command starts a new process (6.8 test or code runs per run) | — | — | a requirement for REPL tools (7.1), not a model failure | as a requirement |
| 22 | Insufficient test coverage | 3 of 48 runs end with the visible tests green and the hidden tests failing; the model does write tests (+17 lines per run) — for the cases it thought of | 3 failed runs | model (requirement missed) | C in part; not T | open (hypothesis, Section 11) |
| 23 | Premature task completion | not observed as "stops without verifying" (0 of 43); what occurs is 22 | — | — | — | no |
| 24 | Unnecessary architectural complexity | passing runs add 11.2 source lines where the references add 8.6; outliers: concurrency (+30 against +5: hand-written compare-and-set loops where a `delay` in the atom suffices) and lazy streams (+38 against +19) | the two most expensive tasks | model (idiom not known) | C, M | targeted |
| 25 | Non-idiomatic translation of imperative patterns | not observed: on the task that asks for it, all 6 runs remove the 17 state forms and 8 loops as the reference does; single-request solutions use mutable state in 0–2% of cases (7.5) | — | — | — | no |

[J] Read by column: fourteen of the 25 categories are absent for this model (5, 13, 15, 16, 18, 21, 23, 25), not binding at this project size (17) or small (1, 2, 9, 11, 12). Four are the model's own reasoning or knowledge, which a tool can make cheaper to exercise and context can supplement, but not replace (3, 22, 24 and the semantic part of 7). The costly remainder — **10, 8, 4, 6, 19, 20, 14 and the hang in 7** — has one property in common: a deterministic program knows the answer the model spends turns finding out.

### 4.4 The failed runs, read one by one

| Run | Ended | What happened [M] |
|---|---|---|
| E02 st-04 r2 | turn limit | an 18-turn spiral over an unreadable file (counting parentheses by hand and with `awk`, each fix moving the imbalance); the file is unreadable at the end |
| E02 st-02 r3 | turn limit | 11 turns repairing an unreadable file, 10 repairing compile errors; 16 hidden assertions fail |
| E08 st-08 r3 | turn limit | 21 of 40 turns repairing an unreadable test file; unreadable at the end |
| E08 st-02 r1 | finished | the visible tests pass; under the hidden concurrency test the solution blocks until the 240-second limit |
| E08 st-02 r3 | finished | the visible tests pass; the loader runs twice under contention (one hidden assertion) |
| E08 st-01 r3 | finished | to make its own test pass the run **rewrote the bundled fixture file**; the hidden test expects the original three users |

Three failures are delimiter spirals — a tooling problem. Two are concurrency semantics the visible tests did not exercise, one is a decision no tool forbade. Section 7.1 lists the failures of the arms with tooling: none of them is a delimiter spiral.

### 4.5 What the baseline says about what to build

[J] Three sinks, in the order of what they cost:

1. **Errors a program can see** (20.9% of turns: unreadable files, compile errors; plus arity and name errors that surface as runtime exceptions). They are found late — at the next test run, a turn or more after the edit — and reported badly. The remedy is to check every change when it is made, whoever makes it (15% of the changes do not go through the edit tool), repair what can be repaired safely, and say precisely what cannot.
2. **Feedback plumbing** (the 16% of turns that only run a verification after an edit; 78% of tool time in hanging commands; reports cut off by the model's own `tail`). None of it needs intelligence. The remedy is a test run that starts by itself, is bounded, cannot hang, and reports failures completely in a few lines.
3. **Semantic mistakes** (runtime exceptions and failing tests, 20.1% of turns, and the failures that remain once the first sink is closed). Here the model has to reason; a tool can only make the question cheap to ask — evaluation in a running process instead of prediction (4.1).

What the baseline does *not* ask for is as informative: nothing in it calls for a larger tool set, a structural editor, retrieval, or protection against lost comments or malformed tool calls. Section 5 turns the first two sinks into a design; Section 7 measures how much of each the design removes.
