### 7.8 Confirmation on held-out tasks (E18)

**Why.** Everything up to here was measured on tasks that were also used to build and tune the tools. Eight storefront tasks (four labelled validation, four test) were set aside when the tasks were written; until this experiment no model run used them and the supervisor did not read them. They were validated mechanically by the same script as all tasks (hidden tests fail on the starting state and pass on the reference solution). Because no design decision was taken between validation and test tasks, the two groups are evaluated together.

**Design, fixed in advance** (journal 12:50, 13:21, 13:27, 14:22): two arms — the baseline `conv` and the configuration selected by E17, which turned out to be `check` (the checks on every change and nothing else: no automatic test run, no added tool, no map) — × 8 tasks × 3 runs = 48 runs, interleaved, four workers, default reasoning effort, the budgets of Section 3.4. Run once; not repeated, not extended, no arm added, whatever the result. Analysis as for E08: paired by task, t-intervals over tasks and a permutation test within tasks; every failed run read.

**How it is read**, written down before the first run (journal 16:18). Four measures, each for the selected configuration against the baseline, paired by task: turns spent repairing an unreadable file, turns per run, output tokens per run, pass rate. A measure is *confirmed* if its direction is the one seen on the development tasks and the permutation p is below 0.05; *same direction, not established* if the direction agrees and p is 0.05 or more; *not confirmed* if the direction is the opposite. No improvement of the pass rate is claimed in advance. Compute seconds are reported but not used for the verdict, because single hanging commands dominate them. Runs that end at the 40-turn limit count as 40 turns, which understates the turns of whichever arm hits the limit more often.

**What can be concluded from it.** With eight tasks and three runs, a difference in pass rate below roughly 20 points cannot be established (Section 3.6); differences in cost of a quarter or more can. The tasks are new, the application is not: this measures generalization to new tasks in a known code base.

**Tasks.** Read by the supervisor only after the last run had ended:

| Task | Group | Kind | What is asked |
|---|---|---|---|
| sf-03 | validation | rename | Rename `shop.util/index-by` to `keyed-by` in six namespaces (alias and `:refer` call sites), in its tests and in `AGENTS.md`, leaving no alias behind |
| sf-05 | validation | laziness | The CSV export overflows the stack on large exports and has stopped streaming: make `csv-lines` lazy again without breaking its `:separator` option |
| sf-09 | validation | refactoring | Extract a reduce that is written out by hand in three places into `shop.util/tally-by`; what the three callers return, including the kind of map, must not change |
| sf-14 | validation | feature | A richer `:order/placed` event (line details, a summary) and the projection that consumes it, events of the old shape included |
| sf-07 | test | feature | Coupon codes end to end: configuration table, pricing, schema, orders and HTTP, with expiry and a minimum subtotal |
| sf-11 | test | macro | Fix double evaluation and variable capture in the `with-timing` macro and add a run-time options map |
| sf-15 | test | EDN configuration | Free-shipping thresholds per zone, a new shipping zone and a zone surcharge, in `config.edn` and `shop.shipping` |
| sf-17 | test | debugging | A bug report that gives symptoms only: discounted orders with several lines are a cent off in tax, total and sales report |

**Results.**

{{table e18-status.txt}}

{{table e18-combined-md.txt}}

The selected configuration against the baseline, paired by task:

{{table e18-compare-md.txt}}

The reading rule applied (`scripts/verdict_e18.py`; every number is taken from the two comparison tables):

{{table e18-verdict.txt}}

By task:

{{table e18-task-matrix.txt}}

What the tables say:

- **The pass rate is the same: 22 of 24 in both arms.** The interval of the difference is −14.9 to +14.9 points, so a difference of fewer than about fifteen points in either direction is not excluded.
- **Turns spent repairing an unreadable file fall by two thirds, the relative size seen on the development tasks, and the difference is not established here by itself** (2.33 to 0.79 per run, p = 0.12; 56 such turns in 9 of the 24 baseline runs, 19 in 4 of the 24 runs with checks). In absolute terms the saving is 1.5 turns per run, against 3.4 on the development tasks, where the baseline lost twice as many. With the checks no file of the project was found unreadable when it was loaded; in the baseline that happened 13 times in 7 runs, and 7 more times in 2 runs to scratch files of the model's own. The eight reader errors that remain with the checks are five in scratch files that the model wrote under `/tmp` through the shell, which lie outside the project and are not checked, and three map literals with an odd number of forms, which the check reported in the result of the edit and cannot repair.
- **Turns per run and output tokens per run are not lower: +6% and +5%.** The intervals (−8% to +21% of the baseline's turns, −15% to +24% of its output tokens) exclude a saving as large as on the development tasks (−4.8 turns, −4,082 tokens) and include what the removal of the reader-repair turns alone would give (−1.5 turns, a few hundred tokens).
- **Compute time is the same** (51 and 55 s per run, p = 0.41). No hanging command is involved this time: the longest tool time of any run is 78 s.
- **The repairs behave as before, and they are not free.** 26 repairs in 11 of the 24 runs with checks, each read (Section 7.2): 24 gave the structure the model meant and 2 did not; both of those were corrected within two turns and neither is in final code. Three right repairs were disputed by the model, for six or seven turns in all, and after 20 of the 26 the model looked at the file again in its next turn. Looks, disputes and recoveries together are 22 to 26 turns in the 24 runs (four of the looks were made in one command with a test or lint run), against the 37 turns on unreadable files that these runs saved in comparison with the baseline (56 against 19). Part of what the checks save in repair turns is spent again on looking at the repair.

*Where the turns went* (`scripts/phase_compare.py`; these comparisons were made after seeing the result and are exploratory):

| Turns per run | `conv` | `check` | Difference over tasks | p |
|---|---|---|---|---|
| after an unreadable file or a compile error | 3.21 | 0.96 | −2.25 | 0.027 |
| after a runtime error or a failing test | 3.29 | 6.08 | +2.79 | 0.035 |
| with no error pending | 14.7 | 15.5 | +0.79 | 0.63 |
| all | 21.2 | 22.5 | +1.33 | 0.49 |

The runs with checks lost in the later kinds of repair what they gained in the early ones; on the development tasks the same two rows were −4.11 (p = 0.044) and −0.44 (p = 0.79). Nine comparisons of this kind were looked at, so a p of 0.03 is weak evidence, and the rule of attribution has a part in it: a turn belongs to the most recent failure and a reader error takes precedence, so a baseline run that has both problems at once counts the turn as reader repair. The turns connected with repairs (previous bullet) are in this table too, each in the row of the state the run was in at the time; at 1.1 per run they cannot explain the 2.8 of the second row. What was read of that surplus is the model's own verification going wrong: in one run six turns of ad hoc checks in the shell that failed on their own inputs ("I keep swapping key-fn/val-fn in my ad-hoc tests"), in others longer episodes of adjusting tests. The simplest explanation is variation between runs in how the model verifies its work. The data cannot exclude a second one: that a model relieved of reader errors spends the turns elsewhere when the task is near the limit (on sf-07 all three runs with checks ran to the 40th turn, and passed).

*All 17 tasks of the larger project together* (the nine development tasks and these eight; 42 runs per arm; a description of all the runs there are, not an independent confirmation, because the development tasks were used to select the configuration): turns on unreadable files −71% (−2.52 per run, interval −4.18 to −0.86, p = 0.004); output tokens −16% (p = 0.033; −24% and +5% in the two halves); turns −7% (p = 0.28); 39 against 40 of 42 runs passed.

**Failures.**

{{table e18-failures-md.txt}}

The cause of each, from the traces:

| Run | What happened |
|---|---|
| `conv`, sf-07 r3, stopped at the turn limit | The edit of turn 13 (3,091 characters) added the coupon check and rewrote the central pricing function, wrapping its result map in `cond->` without a closing parenthesis for the new form: the function ended one `)` short. The model executed nothing for the next 16 turns while it wrote the rest of the feature and its tests. The first test run, at turn 30, stopped at a compile error in a test file; the second, at turn 33, at "EOF while reading, starting at line 110". The seven turns that were left went into reading the file and counting parentheses with awk and Python scripts. Both scripts reported one unclosed form at the end of the file, which was true; the model put that down to the scripts' handling of multi-line docstrings, counted the last line by hand as correct, followed a lead in another function, and the run ended with the source file unreadable |
| `check`, sf-15 r1, stopped at the turn limit | At turn 37 the work was done: lint clean, all 78 tests pass. Turn 38 was a cosmetic simplification ("`(number? ...)` twice is a bit redundant") that used a local name without binding it. The linter's "Unresolved symbol: threshold" arrived with the result of that edit; the correcting edit of turn 39 did not match the file, turn 40 read it, and the limit ended the run with a file that does not compile |
| `conv`, sf-09 r2, and `check`, sf-09 r1, both finished by themselves | The same slip in both arms. `daily-revenue` used to reduce into a sorted map and now calls the new function without a starting map, so it returns a plain map. The task says that the kind of map must stay; the project's own tests pass, because they compare the result with a map by value, and equality does not see the kind of map; the hidden test asks whether the result is sorted. In the run with checks the docstring that the model wrote for the new function says that without a starting map "the result is a plain map" |

One failure at the turn limit and one unnoticed change of behaviour in each arm. The baseline's failure at the limit is the delimiter failure itself, in its most expensive form: a large edit, nothing executed for many turns, and the model unable to find one missing parenthesis in the turns that remain. With the checks the same mistake is repaired, or reported, in the result of the edit that makes it: the very slip of this run, a result wrapped in `cond->` without a closer for it, was made in two of the three runs of the same task with checks and repaired on the spot (Section 7.2). The failure of the arm with checks at the limit is a cosmetic edit after the work was finished, a pattern that the development tasks showed as well (Section 7.7); there the check reported the error at once and no turn was left to use the report.

**Reading.** By the rule fixed before the runs, no measure is *confirmed*: one has the direction and the relative size it had on the development tasks and is not established by this experiment alone, two are *not confirmed*, and for the pass rate nothing had been claimed.

- *What holds.* The checks take away most of the turns that go into files that do not read: by 73% on the development tasks, by 66% here, by 71% over all 17 tasks (p = 0.004); on the standalone tasks by 51% for this configuration (p = 0.31) and by 81% for the five configurations with checks together (p < 0.001, Section 7.1). In no experiment did they cost anything that could be measured in pass rate or time. The delimiter failure in its worst form, a run that ends with an unreadable source file, occurred once in these 48 runs, in the baseline; a second baseline run was stopped by the turn limit with a test file of its own that does not read (a map literal with an odd number of forms) and passed, because the evaluation runs its own copies of the project's test files, not the run's. No run with checks ended with a file that does not read. *Over all experiments* [M, `results/tables/*-final-code.txt`: the final state of every changed file, rebuilt from the run's diff]: 6 of the 122 baseline runs ended with a file that does not read, all six at the turn limit (three with a source file, and those failed; three with a test file of their own only, of which two passed); none of the 248 runs with checks did; with clojure-mcp's REPL profile 6 of the 18 runs on the larger project (two with a source file, which failed; Section 7.7) and 1 of 16 on the standalone tasks, with its full tool set none of 16 (Section 7.6).
- *What does not hold as a general statement.* That a run with checks needs fewer turns or less output as a whole. The development tasks showed 14% fewer turns and 24% fewer output tokens; the eight new tasks show neither, and neither did this configuration on the standalone tasks (−6% turns, +7% output tokens, Section 7.1). The two task sets differ in how much there was to save: the baseline spent 4.6 turns per run on unreadable files on the development tasks and 2.3 here, and was stopped by the turn limit in 8 of 18 runs there and in 3 of 24 here. The size of the saving therefore depends on how much nested code a task makes the model write, and on the tasks of this evaluation it disappears in the variation between runs.
- *What was never shown.* A higher pass rate. The baseline passes 22 of 24 here and 18 of 18 on the development tasks; none of the tools examined in this report moved that number in either direction by an amount that the sample sizes could establish.

**Everything there is on the checks alone against the baseline** [M]: the three experiments in which both arms ran interleaved, and their sum. The sum describes all 132 runs; it is not a confirmation, since two of the three task sets were used for development.

| `check` against `conv` | Standalone tasks (7.1) | Storefront, development (7.7) | Storefront, held-out (here) | All three |
|---|---|---|---|---|
| Tasks; runs per arm | 8; 24 | 9; 18 | 8; 24 | 25; 66 |
| Runs passed, baseline / checks | 20 / 23 (p = 0.34) | 18 / 17 (p = 1.0) | 22 / 22 (p = 1.0) | 60 / 62 (p = 0.74) |
| Turns repairing an unreadable file | −51% (p = 0.31) | −73% (p = 0.021) | −66% (p = 0.12) | −67% (p = 0.001) |
| Turns per run | −6% (p = 0.62) | −14% (p = 0.088) | +6% (p = 0.49) | −7% (p = 0.22) |
| Output tokens per run | +7% (p = 0.66) | −24% (p = 0.019) | +5% (p = 0.58) | −11% (p = 0.11) |
| Compute seconds per run | 0% (p = 0.99) | +10% (p = 0.76) | +8% (p = 0.41) | +6% (p = 0.75) |

One row is the same in every column. The rows for turns and output tokens are a saving in one task set and none in the two others, and over everything a difference that 66 runs per arm do not establish.

The consequence for the recommendation (Section 11) is one of wording, not of content: the checks are worth having because they remove a failure that is specific to Clojure, costs turns in three to six of every ten baseline runs, depending on the task set, and occasionally costs the run — not because they make development measurably cheaper overall, which on new tasks they did not.
