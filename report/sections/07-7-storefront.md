### 7.7 A larger project: the storefront development tasks (E17)

**Questions.** The eight standalone tasks are single-purpose projects of a few hundred lines. Three things cannot be learned from them: whether the effects of 7.1 carry over to a project in which the agent first has to find its way; whether handing it a map of the project saves that work; and what clojure-mcp's recommended profile does there. E17 also selects the configuration for the held-out evaluation (7.8).

**Set-up.** One application: 15 namespaces, about 1,500 lines of source and 1,100 of tests, malli schemas, multimethods, protocols, macros, EDN configuration, an HTTP layer; its 76 visible tests run in two to three seconds. Nine development tasks, each a branch of that application with a bug injected or a feature missing, with hidden tests:

| Task | Kind | What is asked |
|---|---|---|
| sf-01 | bug, two root causes | cent-level discrepancies in discount shares and in rounding of negative amounts |
| sf-02 | feature across layers | a new discount type through a multimethod, the quote, the order, the schema and HTTP |
| sf-04 | concurrency | overselling: check-then-act races in the stock store and in a reservation over several items |
| sf-06 | protocol | a decorator for stock stores with an audit trail, in a new namespace |
| sf-08 | debugging from a bug report | two HTTP requests that fail because of data-shape mismatches behind the HTTP layer |
| sf-10 | schemas | request schemas that depend on configuration, with exact error details |
| sf-12 | writing tests | a test suite for an untested namespace, judged by whether it catches small behaviour changes |
| sf-13 | feature | richer tag filtering in search, exposed through HTTP |
| sf-16 | simplification | rewrite a Java-flavoured allocation function idiomatically without changing any result |

Six arms × 9 tasks × 2 runs = 108 runs, interleaved, four workers, default reasoning effort, the budgets of Section 3.4:

| Arm | What it is |
|---|---|
| `conv` | the baseline |
| `check` | checks on every change (the arm selected on the standalone tasks) |
| `auto` | `check` plus the automatic test run; no added tool |
| `auto-repl` | `auto` plus `clj_eval` and `clj_test` |
| `auto-repl+map` | the same with a generated project map in the system prompt: one line per file with namespace, size and the names it defines (5.1k characters, about 1,500 tokens) |
| `cmcp-repl` | the conventional tools plus clojure-mcp's REPL profile (`clojure_eval`, `paren_repair`, `list_nrepl_ports`) with that server's own instructions |

Rules fixed before the experiment (journal 13:27 and 14:22): candidates for the held-out evaluation are the four tooling arms; the one with the highest pass count is selected, candidates within one pass of it are compared by output tokens per run, and if those are within 5% the simpler arm wins. `cmcp-repl` is a comparison, not a candidate.

**Results.**

{{table e17-status.txt}}

{{table e17-combined-md.txt}}

Differences from the baseline, paired by task. Percentages are relative to the baseline's mean; p is from the permutation test within tasks (Section 3.6); bold marks p < 0.05:

{{table e17-compare-md.txt}}

The four arms with checks pooled against the baseline. This comparison was added to the analysis plan when a third of the runs had been seen (journal 15:37) and is therefore secondary:

{{table e17-compare-tooling-md.txt}}

By task:

{{table e17-task-matrix.txt}}

[M] What the tables say:

- **Pass rate: no detectable difference, and no gain.** The baseline passed all 18 runs; the four arms with checks 68 of 72; `cmcp-repl` 15 of 18. The point estimate is against the arms with checks (−5.6 points, interval −12.5 to +1.4, p = 0.56). All seven failures are described below; none of the four in the arms with checks is syntactic.
- **Cost falls, and here it is what the model writes, not only what it does.** Output tokens per run are 22–26% lower in each arm with checks (p between 0.014 and 0.071) and 24% lower in the four pooled (p = 0.002; interval −7,571 to −558 tokens); turns are 14–24% lower by arm and 19% pooled (p = 0.004). On the standalone tasks turns fell by 13% and output tokens did not move (7.1): the effect is larger on these nine tasks. It was not found again on the eight held-out tasks of the same project (Section 7.8).
- **Where it comes from.** The baseline spends 4.6 turns per run making a file readable again — 83 of its 595 turns, in 11 of 18 runs, twice the figure of the standalone tasks (2.3). The arms with checks spend 1.2, 0.8, 0.3 and 0.1 (−73% to −98%; p from 0.021 to 0.001). Shorter conversations follow from that: the prompt tokens summed over a run fall by a third (719k to 461–492k) and the largest prompt by a fifth (31.9k to 25–26k tokens).
- **Compute seconds: not established.** The means are dominated by a few runs of the concurrency task in which shell commands hang until their time limit: the four runs with the most tool time are all on that task (822 s and 391 s in `check`, 569 s in the baseline, 232 s in `auto-repl+map`). `check` therefore comes out 10% above the baseline; the three arms with automatic test runs are 24–35% below (p = 0.067 for `auto-repl`, the lowest). Medians are 80–92 s in the arms with checks against 116 s.
- **The turn limit binds.** Eight of the 18 baseline runs were stopped by the limit of 40 turns (all of them passed), against 4, 4, 3 and 1 in the arms with checks and 11 in `cmcp-repl`. A run that would have gone on counts as 40, so the difference in turns is understated, and the baseline's pass rate depends on the hidden tests being satisfied by whatever state the limit found.
- **Among the arms with checks nothing can be told apart** in passes, turns or tokens. The turns spent on unreadable files fall in the order in which features are added (1.2, 0.8, 0.3, 0.1); no pairwise test was planned for that and none is reported.
- **Repairs.** The checks repaired delimiters 80 times in 46 of the 72 runs: 49 in test files, 16 in source files, 15 in code sent to the REPL. Every one was read against the model's text (Section 7.2): 72 gave the structure the model meant; 8 did not — most often after an edit that had deleted a line — and of those none is in a final diff, all eight runs passed, and the model had what it wanted back within one to three turns. Automatic verification never switched itself off for slowness (its test runs take 2.3 s on average here), and ran 7.5–8.4 times per run.

**The map.** `auto-repl+map` against `auto-repl`, which differ only in the map:

{{table e17-compare-map-md.txt}}

[M] The map shortens the search and changes how it is done: 4.4 turns before the first change instead of 6.1 (paired by task −1.7, p = 0.006; `scripts/explore_compare.py`), 6.9 calls instead of 8.5 (p = 0.074), and of those calls 4.6 are reads of a file with the read tool and 0.7 are looks through the shell (`ls`, `find`, `grep`, `cat`), against 2.3 and 3.2 without the map. Over the whole run the difference is inside the noise: turns −9% (p = 0.40), output tokens −2% (p = 0.87), all 18 runs passed against 16 (p = 0.50). It costs 1,500 tokens at the start of every prompt, which the prefix cache absorbs; the largest prompt grows by 4%.

[J] The map does what it is for, and on a project of 15 namespaces that is not much: the search phase is a fifth of a run. It is kept as an option. That its value grows with the size of the project is plausible and untested (Section 11.3).

**clojure-mcp's REPL profile.** `cmcp-repl` against `auto-repl` (the comparison with the baseline is in the table of differences above):

{{table e17-compare-cmcp2-md.txt}}

[M] Six of the 18 `cmcp-repl` runs ended with a file that does not read: two with an unreadable source file (the two failures on sf-06; one of them with an unreadable test file as well) and four with only a test file of their own unreadable, which passed because the evaluation brings its own test files; in the baseline it is one run of 18 (a test file), in the four arms with checks none of 72 (`results/tables/e17-final-code.txt`). All of these runs were stopped by the turn limit.

*One slip, four runs.* On the audit-trail task (sf-06) the model tends to write the new namespace's `ns` form with a docstring and nothing else, and to add the requires afterwards. In four runs the requires ended up behind the parenthesis that already closed the form. In the `auto` arm (run 2, turn 5) the result of that edit read: "Unbalanced delimiters were fixed automatically to match the indentation — line 4: removed `)`. That line now reads: `without a trace."`", followed by the report that all tests pass; the model read the file once and went on to finish. In the `auto-repl` arm (run 2) the same repair was made and the model did not believe it: it put the parenthesis back four times and spent about ten turns on the question before it accepted the repaired file (Section 7.2); that run passed too. In both `cmcp-repl` runs the change was accepted in silence (in one of them it was made by a `perl` substitution that repaired a missing quote); when the tests were next run, at turn 14 in both, the loader answered `ClassNotFoundException: shop.inventory` — the `(:require …)` line had become a form of its own, and a vector containing the symbol `shop.inventory` was being evaluated — and neither run found the cause in the 26 turns it had left. The repair tool that this arm offers was not called in either run: the model did not suspect a delimiter. The slip has a common origin: in eleven of the twelve runs of this task, over all arms, the first version of the new file has no `:require` at all. In the arms with checks the linter's "Unresolved namespace shop.inventory. Are you missing a require?" arrived in the result of the write that created the file in six of the eight runs.

[M] *The REPL is adopted, the repair tool is not.* `clojure_eval` was called 7.3 times per run, in 16 of 18 runs — as often as `clj_eval` in `auto-repl` (8.6, in 16 of 18). `paren_repair` was called three times, in 3 runs, each time on a file that had stopped reading and that read again afterwards; 7 runs had a project file with unbalanced delimiters when it was loaded (12 events), and in one of the three the model had met five reader errors over fourteen turns before it reached for the tool. Tests went through the shell (4.9 test runs per run, 91% of them piped through `head` or `tail`), since this profile has no test tool.

[M] *Against the baseline*: tool time is 73% lower (p = 0.011) and compute time 38% lower (p = 0.025) — code is evaluated in the running REPL, and the shell starts a JVM for something other than the tests 1.9 times per run instead of 4.3; output tokens are 18% lower (p = 0.079). Turns are the same (33.4 against 33.1), 11 of 18 runs end at the turn limit, and the turns spent on unreadable files are halved rather than removed (2.4 against 4.6, p = 0.26). Three runs failed (p = 0.17 against the baseline's none). *Against `auto-repl`*, which has the same kind of REPL plus the checks: 21% more turns (p = 0.022), 2.1 more turns per run on unreadable files (p = 0.023), 37% more prompt tokens; passes and output tokens do not differ.

[J] On this evidence clojure-mcp's REPL profile gives a model of this class a faster way to run code and leaves the delimiter problem half solved, because its solution is a tool the model must think of.

**Failures.** Every failed run was read. The facts:

{{table e17-failures-md.txt}}

What each failed run shows, from its trace:

| Run | What happened | Kind |
|---|---|---|
| sf-16, `auto-repl`, run 1 | The rewritten allocation drops the sign of negative amounts. The model did write a differential test against the original in the REPL, but the test could not fail: its comparison function compared one vector with nothing, its random sign was never negative, and the one negative example it printed (−100 split three ways as 34, 33, 33) went unremarked. The visible tests have no negative case. | semantic; a self-made check that checks nothing |
| sf-04, `check`, run 2 | Twenty-six turns, 822 s of tool time: race-reproduction scripts written under `/tmp` hang (shell commands of 300 s and 240 s). When the compute budget ended, the first half of the fix was in place and the reservation over several items was untouched. | budget lost to hanging commands; the stall watchdog covers test runs only |
| sf-06, `auto`, run 1 | The task specifies `(audited-store inner {:clock f})`; the model implemented `(audited-store inner clock)` and wrote its own tests to match. | a stated requirement missed; own tests confirm the misreading |
| sf-06, `auto-repl`, run 1 | The task asks for a vector of pairs from `low-stock`; the model's docstring says "vector", its code returns the lazy sequence of `sort-by`, and its tests compare with `=`, which holds between a vector and a sequence with the same elements. | a stated requirement missed; Clojure's sequence equality hides it from the model's tests |
| sf-06, `cmcp-repl`, run 1 | The new namespace's docstring was written without its closing quote and with a closing parenthesis after it. The model repaired the quote with a `perl` substitution, which left the parenthesis: the `ns` form now ended after the docstring, and the loader reported `ClassNotFoundException: shop.inventory` at the `(:require …)` line, which had become a form of its own. The 26 turns that were left went into experiments in the REPL and in scripts under `/tmp`, and ended at the turn limit with a wrong theory; `paren_repair` was never called, and nothing else in this arm checks a file after a change. | one stray delimiter, not reported where it was made |
| sf-06, `cmcp-repl`, run 2 | The same end by another route: the `ns` form was first written with a docstring only, and the requires were then added *after* its closing parenthesis by an exact-text edit. Same loader message at turn 14, same 26 turns of bisection, same turn limit; `paren_repair` not called. | one stray delimiter, not reported where it was made |
| sf-10, `cmcp-repl`, run 2 | Thirty-four turns exploring the schema library in the REPL and in its unpacked jar under `/tmp`; the first edit came at turn 35 of 40, and the run ended with code that does not compile. | exploration without a budget |

By cause: two stray delimiters that nothing reported (both `cmcp-repl`); two stated requirements missed, with the model's own tests agreeing with its misreading (`auto`, `auto-repl`); one semantic change that the visible tests do not cover and a self-made check that could not fail (`auto-repl`); one budget lost to hanging shell commands (`check`); one exploration that left no turns for the work (`cmcp-repl`). None is a defect of the harness or of a tool. In the three failures of the arms with automatic test runs the last test report the model saw, automatic or its own, was that all tests pass: the report is true and says nothing about what the tests do not check (Section 12.3).

**Selection.** The rule as applied by `scripts/select_e18.py`:

{{pre e17-select.txt}}

The rule selects `check`: `auto-repl+map` has one pass more and 2% fewer tokens, which is inside what the rule treats as a tie, and `check` is the simpler of the two. It is the arm the same rule selected on the standalone tasks.

**Reading.**

- [M] On these nine tasks the effect measured on the standalone tasks is there again and is larger: a fifth fewer turns and a quarter fewer output tokens, with the baseline's turn count cut off at the limit in eight runs of eighteen. These are the tasks on which the configuration was selected. On the held-out tasks the reduction of the turns on unreadable files appeared again and the saving in total turns and tokens did not (Section 7.8); what follows about cost is a statement about these nine tasks.
- [M] It is again a cost effect. With these tasks and this model the checks do not make more runs pass; the baseline passed all of them.
- [J] What decides it is the same thing as before: the baseline loses a seventh of its turns to files that do not read — 4.6 turns per run here against 2.3 on the standalone tasks, as files get longer and test files are edited repeatedly. Nothing else that was added on top — automatic test runs, a REPL, a project map — shows a further reduction that these 18 runs per arm can establish.
- [J] The failures that remain are of a different kind: requirements read wrongly and confirmed by the model's own tests, a behaviour the visible tests do not pin down, time lost to experiments that hang. The first two are untouched by any tool measured here; the third is what the watched REPL is for, and the selected arm does not have it.
- [J] The one comparison in which the same slip can be followed under different tools (the `ns` form above) shows the difference between help that arrives and help that is on offer more clearly than the averages do.
