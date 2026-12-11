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

⟨E17 clojure-mcp: how often its three tools were called and in how many runs; where tests were run; delimiter-repair turns; reading.⟩

**Failures.** Every failed run was read. The facts:

{{table e17-failures-md.txt}}

⟨E17 failures: the cause of each, from the traces.⟩

**Selection.** The rule as applied by `scripts/select_e18.py`:

{{pre e17-select.txt}}

⟨E17 selection: one sentence.⟩

**Reading.** ⟨E17 reading.⟩
