## 3. Method

### 3.1 Benchmark

Three kinds of material, all in `bench/`:

| | what | size | used for |
|---|---|---|---|
| Single-shot probes | MultiPL-E HumanEval-Clojure (repaired); own evaluation-prediction set generated from a REPL | 161; 130 | what the model knows without tools (Section 2) |
| **Agentic tasks, standalone** (`st-*`) | eight small projects (100–400 lines) with visible tests: lazy I/O, concurrency/state, macro, lazy sequences, debugging, namespace rename, idiomatic simplification, feature inside deeply nested code | 8, all development | iteration |
| **Agentic tasks, storefront** (`sf-*`) | one 15-namespace application (≈1,500 lines of source, 1,100 of tests; malli schemas, multimethods, protocols, macros, EDN configuration, an HTTP layer); each task injects a bug or removes a feature | 17: 9 development, 4 validation, 4 test | iteration on dev; **val and test were not looked at or run until the final evaluation** |
| Edit items | one file of the storefront + one precise change request + an executable check; ten kinds of change (add a clause, wrap, new binding, change arguments, deep literal, threading, several sites, test edit, new form, delete) | 40 | edit-interface comparison (Section 7.4) |

A task is a directory with the prompt, the initial repository, hidden tests and a reference solution. Rules the tasks obey (checked mechanically by `bench.run validate`): hidden tests fail on the initial state and pass with the reference solution; the prompt is the whole specification (hidden tests check only what it states or any reasonable reading implies); hidden tests *replace* same-named files, so edits to visible tests cannot make a wrong solution pass; nothing in the repository reveals the fix; tests are deterministic and offline. Each repository has a `deps.edn` with a `:test` alias and a two-line `AGENTS.md` saying how to run the tests — what a real project would give an agent.

A run **passes** when the test run is green on a fresh copy of the agent's final workspace, with the hidden tests laid over it, in a fresh JVM. That test run contains the hidden tests and any test file the run itself added; in one run of all experiments the hidden tests passed and a test file the model had added did not (E13, Section 7.6), and it counts as failed like the others.

Coverage of the brief's list of baseline tasks (§7), development tasks only (the held-out tasks are listed in 7.8):

| Kind of work | Where it is exercised |
|---|---|
| Understanding functions and data transformations | evaluation-prediction probe (130 expressions) |
| Implementing pure functions | HumanEval-Clojure (161) |
| Modifying existing functions, editing nested expressions | 40 edit items; st-08 (a feature inside deeply nested code) |
| Correcting bugs, debugging failing tests | st-01, st-05, sf-01, sf-08 |
| Namespace requirements, renaming | st-06 (a namespace and two functions across six files) |
| Refactoring, simplifying, writing idiomatic code | st-07, sf-16 |
| Writing tests | sf-12 (judged by the behaviour changes the suite catches) |
| Several namespaces | every storefront task; sf-02 across five layers |
| Macros | st-03 |
| Protocols and multimethods | sf-06, sf-02 |
| Lazy sequences | st-01, st-04 |
| Application state, concurrency | st-02, sf-04 |
| Schemas | sf-10 |

Not covered: ClojureScript, `.cljc`, tasks taken from the history of real repositories.

Task authorship: the standalone tasks and the storefront base were written by the supervisor; the storefront tasks and the edit items were written by sub-agents of the supervisor under these rules and validated mechanically (every reference solution passes, every initial state fails; for the edit items additionally 107 hand-written alternative edits: all 41 correct ones accepted, all 66 plausible mistakes rejected).

### 3.2 Harness and configurations

The harness (`bench/src/bench/agent.clj`, ≈200 lines of Babashka) is a plain tool-calling loop over the OpenAI-compatible endpoint: system prompt, task prompt, tools; every response and tool result is logged with token usage and server timings. It imitates the Pi coding agent's defaults (prompt style, four tools, their names and schemas) so that the baseline is the experience of a minimal general-purpose harness; Pi itself is a separate arm (Section 7.6).

A **configuration** fixes everything the model sees except the task. Each one adds one thing to its predecessor:

| id | adds | what the model sees differently |
|---|---|---|
| `conv` | — | `read`, `bash`, `edit` (exact text), `write`; generic prompt |
| `check` | automatic checks after every change to a Clojure file | nothing but tool *results*: same tools, same schemas, same prompt |
| `repl` | `clj_eval`, `clj_test` | two tools, two guideline lines |
| `full` | `clj_outline`, `clj_replace_form`, `clj_insert_form` | three tools, two guideline lines |
| `auto`, `auto-repl` | automatic test run after the last change of a turn, on top of `check` resp. `repl` | nothing but tool results |
| `cmcp-repl`, `cmcp-full` | the tools of clojure-mcp 0.7.0 (REPL profile next to the conventional tools; full default tool set instead of them) | that server's tools, descriptions and instructions |
| `pi`, `pi+formwork-next` | the Pi coding agent itself, without and with the extension built here | Pi's own prompt and tools |

Modifiers: `+map` (a generated project map in the system prompt), `@effort` (reasoning effort other than the default).

### 3.3 Sandbox

Each run executes as its own unprivileged Linux user with a private home (mode 700); file tools are confined to the workspace; all processes of the user are killed and its home is emptied between runs; the task directory (hidden tests, reference solutions) and all results are readable by root only; processes started for a run get an explicit minimal environment; the model's API key never enters the sandbox (the Pi arm reaches the model through a local proxy that adds the key). Dependencies come from a shared read-only cache. Limits of the isolation, stated plainly: the network is not isolated and `/tmp` is shared (no mount namespaces in this container); traces were searched for use of either.

Three hygiene defects were found during the work and closed before the affected data was used; for each, all existing traces were searched and none was affected: a REPL process that inherited the harness's environment, evaluation copies with hidden tests left in a worker's home, and two sub-agent scratch directories with hidden tests that were world-readable for about an hour (journal, "Method note — three hygiene defects").

### 3.4 Budgets and stopping rules

Per run: at most 40 turns; 15 minutes of *compute time* (server-side prompt and generation time plus tool time, as measured during the run); 100,000 prompt tokens; a 60-minute wall-clock safety net. Compute time rather than wall-clock time, because all runs queue for one model slot and wall-clock time measures the queue. Per tool call: 180 s default for shell commands, 30 s for evaluations (both adjustable by the model up to a cap).

Per experiment: fixed in advance as tasks × configurations × repetitions. Experiments were stopped early for two reasons only, never for their results: defects in the harness or tools (three times, all recorded), and capacity — when the measurement of what the single slot can serve (Section 2) showed that the programme did not fit into the time left, the slot was given to the two experiments that decide the recommendation (7.7, 7.8), one side experiment was left incomplete and five were reduced in advance (Appendix C; journal, 15:05).

### 3.5 Metrics

Per run: pass; outcome (finished, turn limit, compute limit, …); turns; prompt, cached, completion and reasoning tokens; compute seconds; tool calls by tool and by failure kind; diff size; clj-kondo findings before and after; and, from the trace, a **phase attribution**: every turn is assigned to the state the agent was in when it produced it — building, or repairing a reader error, a compile error, a runtime exception or a failing test — by classifying the tool results that preceded it. An error counts as unresolved until a test run passes or, for anything but failing tests, until code runs to its end without an error; tests that already fail before the agent's first change (the debugging task) are the task, not an error.

**Compute seconds** in the tables are generation time as the server reports it, plus tool time, plus the prompt-evaluation time the run would have needed with the server to itself (tokens added since its previous request × 0.1635 ms, the measured speed). The prompt time actually spent is not used: a conversation that loses the single slot to another one loses its cached prefix, so that figure measures the neighbours (the cached share of prompt tokens was 95% in the first experiment and 69% when four arms ran side by side). Means of compute time are carried by a few runs with hanging test runs; the tables therefore give medians next to means.

Post hoc, for every run: idiom and shape metrics of the final code against the starting point and against the reference solution (splint findings, state-mutating forms, explicit loops, lines of code; `bench/scripts/idiom.clj`).

### 3.6 Statistics

Tasks differ far more than configurations, so configurations are compared **paired by task** (`bench.compare`): per-task means over repetitions and their differences per task, with two readings. A paired t-interval over tasks says what to expect on other tasks like these; with eight tasks it is wide. A permutation test that reassigns the configuration labels at random *within each task* (5,000 draws) uses every run and says whether there is an effect on these tasks at all. Its p-values are themselves estimates: with 5,000 draws their standard error is about 0.003 at p = 0.05 and 0.004 at p = 0.1, so that 0.044 and 0.051 are not different results (independent recomputations with more draws came within two standard errors of every value they covered; the largest differences were 0.10 against 0.11 to 0.12 and 0.036 against 0.031). Pass rates carry Wilson intervals; paired binary outcomes (the single-shot and edit benchmarks) use exact McNemar tests. With 8–9 tasks and 2–3 repetitions, differences in pass rate below roughly 20 points cannot be established, and statements are worded accordingly; every failed run was read in full instead of being counted only.

**The analysis itself was checked.** Before any result was analysed, a reviewer that had not seen the conclusions was given the analysis scripts and a snapshot of the data and asked to recompute the main numbers independently. It confirmed the cost figures, the paired differences and the repair counts, and found fourteen defects — among them two counters that could only ever be zero, a rule that let `java -version` count as a successful verification, percentile-bootstrap intervals that were too narrow for eight tasks, and a "comments lost" measure that was vacuous because the task repositories contain almost no comments. All were fixed before the tables in this report were produced (journal, 14:08); the fixes changed several interim readings, most visibly the claim of significant cost differences between the arms of the ablation.

Configurations that are compared were run interleaved in one experiment (same code version, same server load) wherever possible; where an arm was added later this is stated. Every run records a hash of the harness and tool sources and the git commit.
