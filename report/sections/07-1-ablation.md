## 7. Experiments

### 7.1 What each layer adds: the ablation on the standalone tasks (E08, E08b)

**Question.** Starting from the conventional baseline, what does each layer of the design add: checks on every change (`check`); a persistent REPL with an evaluation tool and a test tool (`repl`); tools that edit by form (`full`); a test run that starts by itself after the changes of a turn (`auto`, `auto-repl`)?

**Design.** Eight standalone tasks × three runs × six configurations = 144 runs at default reasoning effort. `conv`, `check`, `repl` and `full` ran interleaved in one experiment; `auto` and `auto-repl` in a second one that started fifteen minutes later and ran alongside. Two earlier versions of the tools had been stopped after 13 and 56 runs for defects found by reading traces — a repair note the model could not verify and therefore distrusted, checks that judged intermediate states of a multi-edit turn, and one wrong repair by the inference library then in use (Section 7.2); their data are not used here. The experiment was paused once; its two halves ran on two versions of the code that differ in the implementation of the repair, not in what the model sees (Appendix A.5).

**Results** [M]

| Configuration | Passed | 95% interval | Turns | Output tokens: mean (median) | Compute s: mean (median) | of which tools | Passes per compute hour | Ended by a limit |
|---|---|---|---|---|---|---|---|---|
| `conv` | 20 / 24 | 64–93 | 17.7 | 7,230 (4,097) | 101 (27) | 65% | 30 | 1 |
| `check` | 23 / 24 | 80–99 | 16.6 | 7,749 (4,325) | 101 (25) | 61% | 34 | 1 |
| `repl` | 21 / 24 | 69–96 | 15.2 | 6,177 (4,395) | 37 (26) | 19% | 86 | 0 |
| `full` | 20 / 24 | 64–93 | 13.8 | 6,092 (3,530) | 39 (20) | 25% | 76 | 1 |
| `auto` | 21 / 24 | 69–96 | 16.4 | 8,001 (3,268) | 154 (22) | 75% | 21 | 4 |
| `auto-repl` | 21 / 24 | 69–96 | 15.1 | 7,909 (4,778) | 50 (31) | 23% | 63 | 2 |

Differences against `conv`, paired by task. The p-values come from a permutation test within tasks; every 95% t-interval over the eight tasks includes zero.

| | `check` | `repl` | `full` | `auto` | `auto-repl` |
|---|---|---|---|---|---|
| Passed | p = 0.34 | 1.0 | 1.0 | 1.0 | 1.0 |
| Turns | −6%, p = 0.62 | −14%, 0.24 | −22%, 0.063 | −7%, 0.59 | −14%, 0.22 |
| Output tokens | +7%, 0.66 | −15%, 0.28 | −16%, 0.30 | +11%, 0.49 | +9%, 0.59 |
| Compute seconds | 0%, 0.99 | −64%, **0.003** | −61%, **0.002** | +52%, 0.26 | −50%, **0.039** |
| Tool seconds | −6%, 0.92 | −89%, **0.006** | −85%, **0.001** | +74%, 0.29 | −82%, **0.047** |
| Turns repairing an unreadable file | −51%, 0.31 | −78%, 0.055 | −90%, **0.031** | −78%, 0.059 | −98%, **0.009** |

All five arms with tooling share the checks. Pooled against the 48 baseline runs of Section 4 (a comparison made after the fact, not a registered one):

| | Baseline (48 runs) | Five arms with checks (120 runs) | Difference | p |
|---|---|---|---|---|
| Passed | 87.5% | 88.3% | | 1.0 |
| Turns per run | 17.8 | 15.4 | −13% | 0.051 |
| Output tokens per run | 7,669 | 7,185 | −6% | 0.49 |
| **Turns repairing an unreadable file, per run** | **2.31** (16 of 48 runs) | **0.43** (15 of 120 runs) | **−81%** | **< 0.001** |
| Runs that ended with clj-kondo errors in the code | 2 | 0 | | |

**Where unreadable code still occurred.** In the baseline, 27 of 30 reader errors are project files found unreadable when they were next loaded. With checks, 31 such events remain in 15 of 120 runs, and they are of other kinds:

| Where | Events (runs) | |
|---|---|---|
| an edit left a project file unreadable in a way the repair does not touch | 16 (7) | reported in the result of that edit |
| scratch file outside the project | 7 (2) | not covered by the checks of the benchmark harness |
| code typed into a shell command (`clojure -e '…'`) | 4 (4) | cannot be repaired; the REPL arms repair code sent for evaluation |
| project file, found when loaded | 2 (2) | one loaded although just reported; one written and run in a single shell command |
| shell output without a location | 2 (2) | |

`auto-repl` had none of any kind in 24 runs.

**Where the time went.** The arms without a REPL spend their time on the two tasks whose code can block — a deadlock in the concurrency task, an infinite sequence in the lazy-sequence task:

| Compute s per run | concurrency (st-02) | lazy sequences (st-04) | the other six tasks |
|---|---|---|---|
| `conv` | 242 | 377 | 9–81 |
| `check` | 250 | 406 | 9–56 |
| `auto` | 746 | 323 | 12–60 |
| `repl` | 54 | 90 | 14–44 |

The medians over all runs are the same in every arm (20–31 s). What the REPL arms remove is the tail. In `conv`, 13 shell commands ran longer than 30 seconds — nine experiments typed as `clojure -e '…'`, four test runs — and hold 1,301 of the arm's 1,581 seconds of tool time; nine of them ended in a timeout, three were cut off after printing a single endless line, and two of the thirteen returned something the model could use. In `repl` the whole arm used 169 seconds of tool time and the longest call of any kind took 32 seconds: experiments go through an evaluation that has a deadline and is stopped with a report when it stalls.

**Tools the model has to choose** [M]. In `repl` the model started tests through `clj_test` 1.8 times per run and still through the shell 1.0 times; it used `clj_eval` in 14 of 24 runs. In `full` it used `clj_replace_form` in 8 of 24 runs (1.2 calls per run, next to 4.9 exact-text edits), `clj_insert_form` in 7 and `clj_outline` in 3. The share of changes made through the shell falls from 18–20% (`conv`, `check`, `auto`) to 7–9% where a REPL is offered.

**What the REPL was used for** [M]. 182 evaluations in the 72 runs of the three arms that offer `clj_eval`. They are small scripts, not single expressions (median 554 characters of code, 173 of result). By content (textual rules in `scripts/eval_usage.py`; the categories overlap): 43% define helpers or sample data in the REPL and use them; 32% only call project or core functions on sample values; 19% probe an exception; 14% are concurrency experiments with futures and promises. Looking things up is rare: documentation, metadata or source 8 calls, macro expansion 4, an explicit reload 5, tests run inside the REPL 3. The model uses the REPL the way it used `clojure -e` in the shell — to try code — and hardly as an instrument for inspecting the running system. What the tool adds is therefore mostly what it does unasked: 23 evaluations first reloaded a namespace that had changed on disk; 7 were stopped at their deadline, after which the REPL was restarted and said that its state was lost; 2 were stopped as stalled, with a report of what was waiting; 2 had their own delimiters repaired and 3 were refused as unreadable before anything ran. None of the 8 runs that ended green in the REPL and failed the hidden tests is a stale-state failure: each loads and fails the same way in a fresh JVM.

**What the automatic notes did** [M] (120 runs: 67 automatic repairs, 144 lint notes, 11 changes reported as unreadable and not repaired). The table shows what the model did in its next turn.

| After a turn with … | Turns | changed code | ran tests or code | looked (read, search) | answered |
|---|---|---|---|---|---|
| a change without any note | 324 | 39% | 49% | 8% | 2% |
| a lint note with an error | 106 | 60% | 8% | 25% | 0% |
| a repair note | 63 | 32% | 17% | 46% | 0% |
| an automatic test report: failures | 46 | 76% | 11% | 11% | 0% |
| an automatic test report: code does not load | 44 | 61% | 2% | 30% | 0% |
| an automatic test report: all pass | 146 | 43% | 35% | 12% | 8% |

A lint note replaces the run-to-find-out turn by a fix. A repair note is followed by a look at the file in nearly half of the cases: the model checks what was done to its text, which costs a turn where the baseline's median repair episode costs four. After a green automatic test report the model still runs something itself in a third of the cases.

**Automatic verification** [M]. In `auto` the tests ran by themselves 5.0 times per run (73 pass, 22 fail, 19 "does not load", 5 stopped) and added 1,300 characters of reports per run. The model's own test runs fall from 3.3 per run (`check`) to 1.4, and the edit-then-verify round trips from 2.7 to 1.3 per run. Turns, tokens and passes do not improve, and `auto` without a REPL has the worst tail: four runs ended by a limit (two of them passed). In one of them, on the concurrency task, the automatic run hit its one-minute deadline, reported the blocked threads correctly, and then — by its rule for slow test suites — switched itself off; the model went on with shell runs that hung without output and used up its compute budget (Section 8).

**What the layer costs in tool time** [M]. A check adds about 50 ms to an edit (median 61 ms per `edit` or `write` call in `check` against 10 ms in `conv`). An edit that also triggers the automatic test run takes 1.1 s at the median on these projects; on the larger project of Section 7.7, with its 76 tests, an automatic test run takes 2.3 s on average (433 of them in the 54 runs of the three arms that have it), and the automatic runs never switched themselves off for slowness there.

**Failures, all read** [M] — 18 of 144 runs:

| Kind | Runs |
|---|---|
| Delimiter spiral | `conv` st-08 (21 of 40 turns, file unreadable at the end). None in the arms with checks. |
| Concurrency (7) | `conv` 2, `repl` 2, `auto` 1, `auto-repl` 2 — hand-written single-flight schemes with promises and compare-and-set loops that block, run the loader twice or lose an exception under contention; the reference solution is a `delay` in the atom. |
| Lazy sequences, edge cases (5) | `check` 1 (`(when s …)` on a `rest` that is never nil: an endless tail of nils, and 13 turns of shell experiments under a 15-second limit, five of which ran into it), `full` 2 (nil keys), `repl` 1 (an invented precondition), `auto` 1 (realizes too much; turn limit). |
| Requirement missed (5) | `conv` 1 (rewrote the bundled fixture), `full` 2, `auto` 1, `auto-repl` 1 — duplicates within one input file, an empty trace for a new operator, a comparison of strings with `<`. |

Ten of the fourteen failures of the arms with checks ended on their own with the visible tests green. All eight runs whose last REPL test run was green and whose hidden tests failed load in a fresh JVM: none is a stale-state failure.

**Reading.**

- [M] No layer changes the pass rate or the output tokens measurably on these tasks. With 24 runs per arm only an effect of about 30 points could be seen, and the two halves of the experiment differ within an arm as much as the arms differ from each other (`repl`: 14 of 14, then 7 of 10; `full`: 7 of 10, then 13 of 14).
- [M] The checks remove what they were built to remove: four fifths of the turns spent on unreadable files, the baseline's largest removable cost, and every delimiter spiral. Total turns fall by about the same amount (2.4 per run, p = 0.051).
- [M] The REPL arms remove the hang: 85–89% of tool time, all of it on two tasks. The saving comes from bounded, watched execution; `auto`, which bounds only its own test runs, does not get it.
- [M] What remains is semantic — concurrency, laziness, requirements — and mostly invisible to the visible tests. Nothing in these arms addresses it.
- [J] Starting the tests automatically works mechanically and buys nothing here: on tasks this small the model's own verification is already reliable (it never finished without a green run in the baseline). Whether a larger project changes that is the question of Section 7.7.
- [J] Editing by form was used in 10 of the 24 runs that offered it and shows no advantage over exact-text edits with repair. With Section 7.4 this is the second measurement that does not support a structural editor for this model.

**Which arm goes on.** The rule fixed before the analysis: `auto-repl`, the most complete configuration, unless another arm has both more passes and fewer output tokens per run; among several such arms the one with the most passes. `check` has both (23 against 21; 7,749 against 7,909) and the most passes of all. The margins are inside the noise; the rule was written to prefer the simpler arm when nothing more complete does better, and that is what it did. `check` is therefore the tooling arm of the effort experiment (7.3) and a candidate, next to the automatic arms, on the larger project (7.7).
