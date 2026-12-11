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

⟨E17 results: reading of the tables above.⟩

**The map.** `auto-repl+map` against `auto-repl`, which differ only in the map:

{{table e17-compare-map-md.txt}}

⟨E17 map: turns before the first change, calls that look, reading.⟩

**clojure-mcp's REPL profile.** `cmcp-repl` against `auto-repl` (the comparison with the baseline is in the table of differences above):

{{table e17-compare-cmcp2-md.txt}}

*One slip, three runs.* On the audit-trail task (sf-06) the model tends to write the new namespace's `ns` form with a docstring and nothing else, and to add the requires afterwards. In three runs the requires ended up behind the parenthesis that already closed the form. In the `auto` arm (run 2, turn 5) the result of that edit read: "Unbalanced delimiters were fixed automatically to match the indentation — line 4: removed `)`. That line now reads: `without a trace."`", followed by the report that all tests pass; the model read the file once and went on to finish. In both `cmcp-repl` runs the change was accepted in silence (in one of them it was made by a `perl` substitution that repaired a missing quote); when the tests were next run, at turn 14 in both, the loader answered `ClassNotFoundException: shop.inventory` — the `(:require …)` line had become a form of its own, and a vector containing the symbol `shop.inventory` was being evaluated — and neither run found the cause in the 26 turns it had left. The repair tool that this arm offers was not called in either run: the model did not suspect a delimiter. In four further runs of the arms with checks the first version of the file lacked the require altogether, and the linter's "Unresolved namespace inventory. Are you missing a require?" arrived in the result of the write that created it.

⟨E17 clojure-mcp: how often its three tools were called and in how many runs; where tests were run; delimiter-repair turns; reading.⟩

**Failures.** Every failed run was read. The facts:

{{table e17-failures-md.txt}}

What each failed run shows, from its trace (⟨E17 failures: list complete up to run 72 of 108; add later failures and the summary by cause⟩):

| Run | What happened | Kind |
|---|---|---|
| sf-16, `auto-repl`, run 1 | The rewritten allocation drops the sign of negative amounts. The model did write a differential test against the original in the REPL, but the test could not fail: its comparison function compared one vector with nothing, its random sign was never negative, and the one negative example it printed (−100 split three ways as 34, 33, 33) went unremarked. The visible tests have no negative case. | semantic; a self-made check that checks nothing |
| sf-04, `check`, run 2 | Twenty-six turns, 822 s of tool time: race-reproduction scripts written under `/tmp` hang (shell commands of 300 s and 240 s). When the compute budget ended, the first half of the fix was in place and the reservation over several items was untouched. | budget lost to hanging commands; the stall watchdog covers test runs only |
| sf-06, `auto`, run 1 | The task specifies `(audited-store inner {:clock f})`; the model implemented `(audited-store inner clock)` and wrote its own tests to match. | a stated requirement missed; own tests confirm the misreading |
| sf-06, `auto-repl`, run 1 | The task asks for a vector of pairs from `low-stock`; the model's docstring says "vector", its code returns the lazy sequence of `sort-by`, and its tests compare with `=`, which holds between a vector and a sequence with the same elements. | a stated requirement missed; Clojure's sequence equality hides it from the model's tests |
| sf-06, `cmcp-repl`, run 1 | The new namespace's docstring was written without its closing quote and with a closing parenthesis after it. The model repaired the quote with a `perl` substitution, which left the parenthesis: the `ns` form now ended after the docstring, and the loader reported `ClassNotFoundException: shop.inventory` at the `(:require …)` line, which had become a form of its own. Twenty-seven turns of experiments under `/tmp` followed, ending at the turn limit with a wrong theory; `paren_repair` was never called, and nothing else in this arm checks a file after a change. | one stray delimiter, not reported where it was made |
| sf-06, `cmcp-repl`, run 2 | The same end by another route: the `ns` form was first written with a docstring only, and the requires were then added *after* its closing parenthesis by an exact-text edit. Same loader message at turn 14, same 26 turns of bisection, same turn limit; `paren_repair` not called. | one stray delimiter, not reported where it was made |
| sf-10, `cmcp-repl`, run 2 | Thirty-four turns exploring the schema library in the REPL and in its unpacked jar under `/tmp`; the first edit came at turn 35 of 40, and the run ended with code that does not compile. | exploration without a budget |

**Selection.** The rule as applied by `scripts/select_e18.py`:

{{pre e17-select.txt}}

⟨E17 selection: one sentence.⟩

**Reading.** ⟨E17 reading.⟩
