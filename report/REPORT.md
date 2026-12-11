# What a local model needs to write good Clojure: measurements, a prototype, a recommendation

*Research report (deliverable A of `RESEARCH.md`). Experimental subject: `Qwen4-35B-A3B`, 3-bit GGUF quantization, served by Unsloth Studio on one llama.cpp slot, reached with an inference-only key. All experiments were run on 2026-12-11. Evidence labels: [M] measured here, [J] judgment, [H] untested hypothesis.*

## Summary

**The question.** How can the intelligence, context, computation and correction that a model must supply to develop correct, simple, idiomatic Clojure be minimized, in particular for an open-weight model that runs locally?

**The answer in one paragraph.** For this model, what Clojure adds to the cost of development is not knowledge of the language and not the editing interface. It is a small set of questions with deterministic answers that the model has to answer by itself, turn after turn: do my delimiters balance, what did my edit break, do the tests still pass, why does this command not return. Answering them with ordinary Clojure tooling, in the results of the tools the model already uses, removed most of the turns that go into unreadable files in every experiment — half to three quarters with the checks alone, two thirds over all their runs — and the runs that end with unreadable code, without asking the model to learn anything. That is what this study establishes, and it is less than it first appeared to be: the model did not solve more tasks with any tool tried (it solves about nine in ten without), and the shorter, cheaper runs measured on the tasks used for development did not appear on eight held-out tasks. Making the model's interface more structural made things worse. What remains difficult is semantic — concurrency, laziness, requirements the visible tests do not check — and no tool measured here touches it.

**What was measured.** Every experiment of the plan ran to its design; five designs were reduced in advance when the single model slot proved to be the limit, and one follow-up was left incomplete (Appendix C). In all: 3,411 agent runs, single-function problems and edit trials, 13,002 model requests, 142 million prompt tokens, 6.2 million output tokens, and about nine hours of model time (the server's own timings for the traced agent runs, derived from token counts for the rest).

1. *Baseline* (Section 4). With the four conventional tools the model passes 42 of 48 runs on eight small projects. 13% of all turns go into making a file readable again after an edit — unbalanced delimiters in four cases of five — and another 8% into compile errors; twenty shell commands that hang hold 78% of all tool time; three of the six failed runs are delimiter spirals.
2. *Deterministic feedback* (Sections 5, 7.1). A check after every change — delimiter repair that is reported, only the new linter findings, bounded and condensed test runs — cut the turns spent on unreadable files by 81% (2.3 to 0.4 per run, p < 0.001) and total turns by 13% (p = 0.05) — 120 runs with the check pooled against the 48 baseline runs; with a watched REPL, compute time per run fell by 50–64% because hangs disappeared. The pass rate did not change measurably (20 to 23 of 24 in every configuration), nor did output tokens. These are the tasks on which the tools were developed (see item 9).
3. *Repair is safe when it is shown* (7.2). On 2,649 synthetic errors in closing delimiters the repair restored the original 2,648 times and was never wrong. In the agent runs 159 of 173 repairs gave the structure the model meant (63 of 67 on the small projects, 72 of 80 and 24 of 26 on the development and held-out tasks of the larger one). The fourteen others were not miscounted closers but slips elsewhere, most often an edit that deleted a line; none reached final code: every repair is reported with the lines it changed, and most of the wrong ones also showed at once in the linter or the tests. A repair is not free: the model looks at the file again after more than half of them, and four right repairs were disputed, one for ten turns.
4. *Structural editing as a model interface fails* (7.4). An expression-level replace applied in 31 of 80 requests, against 80 of 80 for the exact-text edit the model already knows; more thinking made it worse. Form-level tools offered next to text editing were used in 10 of 24 runs, with no measurable benefit.
5. *Help the model must choose is chosen inconsistently* (7.1, 7.6, 7.7). The effect above comes with no added tool. On the larger project the model used clojure-mcp's REPL in 16 of 18 runs and its delimiter-repair tool in 3 of the 7 runs that met a reader error; those runs took as many turns as the baseline, and 21% more than the arm in which the same kind of help arrives unasked (p = 0.022). On the standalone tasks the same profile changed nothing measurable (the repair tool was called in the five runs that needed it, after a test run had found the error). clojure-mcp's full tool set, whose editing tools check delimiters on every write, did keep every project file readable (turns attributed to reader errors −88%, p = 0.078, 16 runs) — the same mechanism, with the same effect — and nearly doubled the output tokens (+90%, p = 0.004). In Pi, an extension of 259 lines delivered the same notes (8 runs: every repair right, each of the two added tools used in half the runs); eight runs per arm measure no effect, and one of them showed a gap — an unclosed string is reported at once but not located, and cost 17 turns.
6. *Inference settings* (7.3). Thinking is worth 18 points on single functions; the default effort costs 61% more output than low effort for a gain that cannot be told from noise; the sampling variants tried (three on single functions, two on single edits) moved nothing measurable. With a whole project of 33k tokens placed in front of a single edit, 31 of 40 edits succeeded against 36 without it — not established as an effect, but the text to replace failed to match five times against none. In agent runs the setting matters less: low effort saves 15–25% of the output tokens and switching thinking off a third, the number of turns does not change, and passes fall from 43 of 48 to 26 and 25 of 32 (not established). Tooling does not stand in for thinking — with reduced effort the checks arm passed as often as the baseline — and the checks' effect on unreadable files is the same at every setting (−82% over the two reduced settings, p = 0.028).
7. *Context* (7.7, 7.9). With a generated one-page map of a 15-namespace project in its prompt the model starts changing code after 4.4 turns of looking instead of 6.1 (p = 0.006); over the whole run nothing measurable changes. Offline, the same kind of map names 79% of the definitions a task changes for 1,500 tokens; no retrieval method tried put all of them within 4,000 tokens for more than six of eight symptom-style tasks.
8. *Idiom* (7.5). Asked to simplify, the model removes state and loops as the reference solution does; a style linter finds one new nit in every fourth passing solution. Where the code is longer and more fragile than the reference, the cause is a missing concept (`delay` for once-only computation), not style. On single functions each of four interventions shifts the code in the direction it aims at — seven lines of guidance and a review request toward fewer loops and fewer lines, five before/after pairs toward shorter and flatter code, the linter's findings handed back by removing what they flag; none changed the number of solved problems measurably against a control of the same batch — and that control was needed: the identical request solved between 59 and 71 of 81 problems in five runs made at different times of the day.
9. *Larger project and held-out tasks* (7.7, 7.8). On nine development tasks in a project of 15 namespaces the four configurations with checks needed 19% fewer turns (p = 0.004) and 24% fewer output tokens (p = 0.002) than the baseline and spent 87% fewer turns on unreadable files; they passed 68 of 72 runs, the baseline 18 of 18. A rule fixed in advance selected the simplest of them, the checks alone, and it was run once against the baseline on eight tasks that had been set aside unread: both passed 22 of 24; turns on unreadable files fell by 66% (p = 0.12; 71% over all 17 tasks, p = 0.004); turns and output tokens did not fall (+6% and +5%, against −14% and −24% for the same configuration on the development tasks). The one failure of the baseline at the turn limit was a source file left one parenthesis short by a large edit, which the model could not locate in the seven turns it had left. So the removal of the delimiter work is found again on new tasks; the saving over the whole run is a result on the development tasks that the held-out tasks did not confirm.
10. *Fine-tuning* (Section 10) could not be tried (no training access). On the evidence it is not justified now: the syntactic costs are gone without it, the remaining failures are few and semantic, and the task pool is two orders of magnitude too small.

**What was built.** `formwork/`: a library and command-line tool of about 3,000 lines (Babashka, edamame, rewrite-clj, clj-kondo; no model calls), with a Pi extension, a hook command run inside Qwen Code, and an MCP server. `bench/`: tasks with hidden tests, a sandboxed runner, and the scripts behind every table. `training/`: a data pipeline for fine-tuning, verified up to the training step.

**What is recommended** (Section 11). Build the small, harness-neutral feedback layer — for the kind of work it removes, at no measured cost, not as a way to more solved tasks — and publish the benchmark with it; the held-out result shows why claims in this area need one. Do not build another harness, an expression-level structural editor for this class of model, retrieval infrastructure for projects of this size, or a fine-tuned model. Next, in this order: package it; repeat the measurements with other models, a second code base and more tasks; make the repair note explain itself, because the model re-reads the file after more than half of the repairs; bound everything the agent runs; then test two cheap hypotheses about the failures that remain (a line of context for `delay`, a completion check against the stated requirements).

**How far the evidence goes** (Section 12). One model in one quantization; small projects written for this study; two or three runs per task and configuration. Differences in cost of a quarter or more are detectable, differences in pass rate below about twenty points are not. Single-request results from different times of the day differed by up to fifteen points for an identical request (59 to 71 of 81 problems), for no cause that was found; within each agent experiment the arms ran interleaved, while the single-request experiments ran their variants one after another. Only one comparison was repeated on tasks that had played no part in development, and of the three findings it tested it found one again (in direction and size, without significance of its own) and two not; every other comparison in this report is a result on development tasks. No human reviewed the generated code. The supervisor that built the tools, wrote the tasks and wrote this report is itself an AI model.

**Where things are.** This report; `report/PROPOSAL.md` (the open-source product proposal); `journal/JOURNAL.md` (the chronological record with every decision and correction); `results/` (every request, response, tool result, diff and hidden-test output); Appendix A (how to reproduce each table).



## 1. The question and the approach

**Question.** How can the intelligence, context, computation and correction that an AI model must supply to develop correct, simple, idiomatic Clojure be minimized — in particular for an open-weight model that runs locally?

**Approach.** Treat the question as an engineering measurement problem, not a design exercise:

1. Establish what the model and its server actually do (Section 2).
2. Build a benchmark of Clojure development tasks with hidden tests, a sandbox, and a minimal agent harness whose every request, response and tool call is logged (Section 3).
3. Measure the baseline with the tools every general-purpose harness has — read, write, exact-text edit, shell — and attribute every turn of every run to what the agent was doing (Section 4). The attribution, not intuition, decides what to build.
4. Build the smallest intervention that removes the largest measured cost, evaluate it against the baseline under identical conditions, read the traces of every failure, and iterate (Sections 5 and 7).
5. Compare with the existing tools for the same purpose and with a real harness (Sections 6 and 7).
6. Hold tasks out, and evaluate the final configuration on them once (Section 7).

**Roles.** The experimental subject is the locally served model. The author of this report (an AI model of a different family, acting as supervisor) wrote the tasks, the harness and the tools, and analysed the results; it never wrote or repaired task solutions for the subject, and nothing from reference solutions or hidden tests entered the subject's context. Where sub-agents of the supervisor wrote tasks or integration code, their work was validated mechanically and is marked as such.

**Evidence labels.** **[M]** measured here; **[J]** engineering judgment; **[H]** hypothesis that was not tested; **[S]** speculation. Numbers without a label in tables are measurements. All raw data (requests, responses, tool results, diffs, hidden-test output) is in `results/`; the chronological record is `journal/JOURNAL.md`.

**What "minimize" means here.** The model's work is counted in three currencies, in this order of importance for a local deployment (Section 2 explains the order):

- *inference cycles* (turns): each is a round trip, re-reads the conversation and tends to trigger new reasoning;
- *output tokens* (including reasoning tokens): they cost ≈5 ms each on the measured server, 30 times more than an uncached input token;
- *input tokens / context*: cheap in time when the prefix is cached, but bounded, and a source of distraction.

Deterministic computation done by tools (parsing, linting, running tests) is counted too — as tool time inside "compute seconds" — but it is the currency we are willing to spend: a test run costs about a second of CPU and no model capacity.

**Where the brief's topics are treated.**

| topic | section |
|---|---|
| Clojure-specific opportunities | 5.6 (which properties of the language the design uses), 2 (what the model knows without tools) |
| Existing ecosystem and prior art | 6; measured comparison with clojure-mcp and Pi in 7.6 and 7.7 |
| Observed failure modes of the model | 4 (baseline and taxonomy), 8 (trajectories) |
| Structural editing | 7.4 (edit interfaces compared), 5.3 and 7.2 (delimiter repair) |
| Idiomatic Clojure | 7.5 |
| Deterministic tooling | 5 (design; 5.7 which work belongs to the model; 5.8 prototypes and what became of them), 7.1 (ablation), 7.2 |
| Tool interface | 7.4 (edit interfaces; the brief's list of interface questions), 7.1 (tools the model must choose) |
| Context engineering and retrieval | 7.9 (retrieval methods compared offline), 7.7 (a project map in agent runs), 7.3 (how much context an edit tolerates), 8 |
| REPL-driven development | 7.1 (what the REPL tools add), 5.2 |
| Inference optimization | 2, 7.3 |
| Model specialization | 10 |
| Harness integration | 6.5 (what harnesses let an extension do), 7.6, 9.2 (where each responsibility belongs), and the product proposal |
| Alternative architectures | 9 |
| Recommended architecture and roadmap | 11 |
| Risks and limitations | 12 |
| References | after 12; Appendix A reproduction, B defects found in existing software, C experiment index |


## 2. The experimental subject

All facts in this section were measured through the provided endpoint with the provided key [M]; details and raw probes are in journal entries E00 and E00b.

| | |
|---|---|
| Model | `unsloth/Qwen4-35B-A3B-GGUF`, quantization file `UD-Q3_K_XL` (Unsloth "dynamic" quantization; despite the name, the file's headers show no Q3_K tensors and about 4.3 bits per weight on average), text + vision |
| Server | Unsloth Studio (API version 2026.12.4), a FastAPI proxy in front of llama.cpp |
| Context | 109,824 tokens loaded (native 1,048,576); the supplied harness configuration declares 102,400 with at most 16,384 output tokens per response |
| Concurrency | **one slot**: requests are served strictly one after another |
| Speed | ≈205–230 output tokens/s in the first probe (median 218 over all traced responses of the study); prompt evaluation ≈2,000–5,900 tokens/s; time to first token ≈120 ms |
| Prefix cache | works, also across interleaved conversations; **disabled when a `seed` is sent** |
| Sampling defaults | temperature 1.0, top-k 20, top-p 0.95, min-p 0.05 |
| Reasoning | `reasoning_effort` none / low / high (default) / xhigh; reasoning text is returned separately and kept in context |
| Tool calls | native format with raw (not JSON-escaped) string parameters; parsed by the server into OpenAI `tool_calls` |
| Constrained output | JSON schema and GBNF grammars are accepted; a grammar collides with thinking (it is applied inside the reasoning block) |
| Access | **inference only**. Every management, training, adapter and metrics endpoint answers 403 |

Consequences for the method:

- **No fine-tuning experiments were possible** (no training endpoint, no GPU in the sandbox, no access to weights). Section 10 therefore assesses fine-tuning from the measured failure distribution and specifies a pipeline, as the brief asks for that case.
- **No seeds.** A seed disables the prefix cache, which would change the cost profile under study. Stochasticity is handled by repetitions and paired statistics.
- **One slot bounds the experimental capacity** at roughly 700k output tokens per hour regardless of the number of parallel workers. Experiments were sized in output tokens; what the whole programme used is in Appendix A.6.
- **Output tokens dominate latency.** A cached input token is nearly free and an uncached one costs ≈0.2–0.5 ms; an output token costs ≈4–5 ms. For this deployment the order of optimization targets is therefore: fewer inference cycles and output tokens first, input tokens second. The order would differ for a deployment that pays per input token or has no prefix cache.
- **The JSON-escaping failure class does not exist for this model family.** Code inside tool parameters is emitted raw. Results about edit formats elsewhere that are driven by escaping errors do not transfer.

What the model knows about Clojure without tools was measured in two probes (journal E01, E03):

| probe | effort none | low | high |
|---|---|---|---|
| Write one function (MultiPL-E HumanEval-Clojure, 161 problems, prompts repaired — see below), hidden tests pass | 62.1% | 80.1% | 82.6% |
| … generated code does not read (delimiters) | 6.8% | 0.6% | 1.2% |
| Predict what an expression evaluates to (130 expressions, 17 categories; ground truth from the REPL) | 43.8% | 70.8% | 77.7% |
| … no answer: reasoning ran into the 8,192-token limit | 0 | 9 | 15 |

- [M] Thinking is worth about 18 points when writing a function and 27–34 points when predicting evaluation; `high` over `low` buys little (not distinguishable at these sample sizes) for 55–61% more output tokens.
- [M] Even with thinking the model mispredicts or stalls on more than a fifth of small Clojure expressions (laziness, nil-punning, `partition` and `group-by` results, metadata, numeric edge cases). An evaluator answers these exactly in milliseconds.
- [M] **Runaway reasoning**: in 9–15 of 130 comprehension items the model reasoned until the token limit about facts as simple as `(conj nil 1)`; the same item re-asked succeeded in ≈150 tokens two times out of three. Those few items consumed 69–74% of all output tokens of the probe.
- [M] A dataset defect worth knowing: 71 of the 161 MultiPL-E HumanEval-Clojure prompts are not valid Clojure (unescaped double quotes inside the docstring). Scores on the unrepaired dataset understate a model's ability.
- [M] 80% of single-shot failures are logic errors that static analysis cannot see; clj-kondo flags about a fifth of the failing solutions, and also a latent defect in 8–12% of the *passing* ones (use of `clojure.string` without requiring it).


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


## 5. Design: deterministic help that arrives without being asked for

The prototype is called **formwork** (working name; `formwork/` in the repository). It is a small Clojure/Babashka library with a command-line interface; a Pi extension and an MCP server are thin adapters over the CLI. Everything in it is deterministic, and nothing in it calls a model.

### 5.1 Principles

Each principle below is the residue of a measurement or of a defect found in a trace; the evidence is in Sections 4, 7 and 8.

1. **Answers before questions.** After a change, the model's next questions are predictable: does it still read, does it still compile, do the tests still pass, what did I break. Whatever can answer them deterministically is run at once and its answer is appended to the result of the tool the model just used. Help that the model has to decide to call is called inconsistently — with a test tool on offer, between a fifth and a third of the test runs still went through the shell, and the form-editing tools were used in 10 of 24 runs (Section 7.1) — whereas help that rides on tool results always arrives, needs no tool schema and no prompt text, and works in any harness that lets a third party post-process tool results.
2. **Never silent.** Every automatic change to a file is reported with the changed lines *as they are now*. The model checks what was done to its text — even with the lines shown, its next action on a repaired file is a read in half of the cases — and in the four repairs that were not what it meant, the note is what let it notice in the next turn (Section 7.2).
3. **Indentation is the witness of intent; delimiters are the thing to fix.** The model keeps indentation right far more reliably than it counts closing delimiters. Repairs change closers only, only where the reader fails, only at line ends, and refuse when the evidence is ambiguous.
4. **Deltas, not states.** Report what *this change* introduced: new diagnostics, newly failing tests, tests that now pass. Pre-existing problems and unchanged failures are mentioned in one line or not at all.
5. **Judge finished thoughts.** When the model sends several edits to one file in one turn, the intermediate states are not checked; one check runs after the last edit, and the test run after the last tool call of the turn.
6. **Bounded output, complete signal.** Test reports are condensed to totals plus location, expected/actual and project stack frames per failing assertion; values are printed with length and depth limits (an infinite sequence in a failing assertion must not hang the run); a hang is stopped and replaced by a report of what each thread is waiting for.
7. **A fresh JVM for the truth, a persistent REPL for speed.** Test results that the model will rely on come from a fresh process; exploration happens in a REPL that reloads changed namespaces safely.
8. **No new habits required.** The core benefit must not depend on the model learning tool names: with the same four conventional tools and the same prompt, only the tool results differ.

### 5.2 Components

| component | what it does | where |
|---|---|---|
| Delimiter check and repair | reads the file (edamame); when it does not read, infers the closing delimiters of the affected top-level forms from indentation and rewrites only those; reports each changed line | `formwork.repair`, `formwork.infer` |
| Nesting note | for code that reads but whose indentation disagrees with its delimiters, says which line is indented as part of which form and where the delimiters end that form | `formwork.repair/indentation-mismatches` |
| Diagnostics delta | runs clj-kondo on the changed file with the project's analysis cache; keeps two tiers — *broken* (will not compile or run: unresolved symbol, wrong arity, …) and *suspicious* (very likely a bug: unused value, unused binding, misplaced docstring, …) — and reports only findings the change introduced | `formwork.lint`, `formwork.check` |
| Changes made through the shell | a snapshot of all Clojure files lets the same check run for files changed by `sed`, heredocs or scripts | `formwork.project` |
| Automatic verification | after the last change of a turn runs the project's tests in a fresh JVM and reports: all pass (one line) / newly failing and now passing tests with the details of failures not shown before / no change (one line) / does not load (compiler message) / hang report | `formwork.verify` |
| JVM guard | one entry in the user-level `deps.edn` puts a `user.clj` on the classpath of every Clojure JVM; when `clojure.test` gets loaded it abbreviates failure reports and starts a watchdog that stops a stalled test (no CPU use while the test thread waits without timeout on a promise, future, lock, latch or queue) with a per-thread report — for test runs started in any way, including `clojure -M:test` in a shell | `resources/formwork/guard/user.clj`, `test_guard.clj`, `hang.clj` |
| `clj_eval` | persistent project REPL: reloads changed namespaces and their loaded dependents in dependency order after removing their old definitions, refuses to evaluate on top of a namespace that failed to load, runs each evaluation on a watched thread with timeout and stall detection, limits output | `resources/formwork/repl_server.clj`, `formwork.repl` |
| `clj_test` | the project's own test command in a fresh JVM with the guard; condensed report | `formwork.testout` |
| `clj_outline`, `clj_replace_form`, `clj_insert_form`, `replace-sexp` | reading and editing by top-level form (addressed by name) or by expression (whitespace-insensitive match of complete forms); every edit goes through the same checks | `formwork.forms` |
| CLI | every capability as a plain command (`after-edit`, `after-command`, `verify`, `eval`, `test`, `outline`, `replace-form`, …, `guard on/off`, `mcp`) with text or JSON output and meaningful exit codes | `formwork.cli` |
| Pi extension | hooks on `tool_call`/`tool_result`/`message_end`: runs `after-edit`, `after-command` and `verify` at the right moments and appends their output; registers `clj_eval` and `clj_test` (optionally the form tools) | `adapters/pi/formwork-next.ts` (the version run in 7.6; `formwork.ts` is the earlier one without verification) |
| MCP server | the tools over stdio; since an MCP server cannot see the harness's own edits, the pending checks run before every tool call and their note is put in front of the result | `formwork.mcp` |

Size: about 2,350 lines of Clojure for the library and CLI, 640 lines that run inside the project's JVM, 260 lines of TypeScript for the Pi extension. Runtime dependencies: Babashka (which bundles edamame, rewrite-clj and cheshire), clj-kondo, a JVM with the Clojure CLI for the project itself. The full tool definitions (six tools) are 3.5k characters.

### 5.3 The repair engine

The engine applies one rule — *a line that starts at column x closes every form opened at or to the right of x on earlier lines* — but only to **trails**: the run of closing delimiters at the end of a line (including lines that hold nothing else). A closer in the middle of a line is never moved. This is the restriction parinfer itself makes and that a widely used Clojure port does not; the difference produced a wrong repair in a development run with the first version of the tool (Section 7.2).

The repair is refused, and the reader's message passed on unchanged, when: a mid-line closer does not match its opener; a top-level form ends in the middle of a line with code after it; an indented line lies outside every form; the form contains tabs or an unterminated string; a character-literal-like token from another language is present (`'['`, the cause of a balanced-but-wrong repair in an early experiment); more than two lines of one top-level form would change; or the result still does not read. Scope is the top-level forms that fail to read, never the whole file: healthy code whose formatting is unconventional is not touched.

Example of what the model sees after an `edit` that lost a parenthesis:

```
Successfully replaced text in src/rules/engine.clj.

Unbalanced delimiters were fixed automatically to match the indentation — line 206: added `)`. That line now reads:
206|             (lookup facts path))))
```

Accuracy is measured in Section 7.2, on synthetic damage with known ground truth and on the model's own errors: every repair made in a run is logged with the text the model produced, and all of them were read.

One known ambiguity remains: when the model wraps existing lines in a new form and does not re-indent them, the indentation says the new form ends at once. The repair then closes the new form on its first line. The note shows that line, and clj-kondo usually adds "missing body" or an unresolved symbol; nothing stronger was built because none of the 67 repairs in the evaluation runs on the standalone tasks was of this kind (Section 7.2).

And one blind spot: the repair trusts the indentation and only touches closers. A missing *opening* delimiter cannot be told from an extra closing one, a surplus opener is balanced instead of removed, and when a line of the text itself has gone missing the indentation of what is left is no longer the model's intention. The code then reads with a structure the model did not mean. This happened in 4 of those 67 repairs; in three of them the diagnostics appended to the same tool result named the real defect, the model noticed all four in its next turn, and none survived into a final file (Section 7.2).

### 5.4 What the model sees: examples from the runs

All excerpts are verbatim from traces of E08 and E08b (run and turn in brackets); each was appended to the result of the tool call that caused it.

A diagnostics delta — only what the edit introduced [`check` st-02 r2, turn 3]:

```
clj-kondo found 1 new problem in src/kv/cache.clj:
  58:18 error: Unresolved symbol: compare-and-swap
```

A file that does not read for a reason other than delimiters — nothing is repaired, the reader's message is passed on [`check` st-02 r2, turn 6]:

```
WARNING: this file does not read as Clojure — syntax error: Nested fn literals not allowed. at 49:39. Nothing in it can be loaded until this is fixed.
```

Code that reads but whose nesting contradicts its indentation — reported, never changed [`full` st-02 r1, turn 5]:

```
Check the nesting — the code reads, but indentation and delimiters disagree: line 65 `) "a should not block on b's in-flight load")` is indented as part of `(future (cache/fetch! c :a (fn [_] (rese…` (line 63), but the delimiters end that form on line 65.
```

Automatic verification after the last change of a turn (`auto` and above) — a first result with what changed since the previous run, code that does not load, nothing new, and done [`auto-repl` st-02 r3, turns 5 and 11; `auto` st-08 r3, turn 29; `auto-repl` st-01 r1, turn 3]:

```
Tests were run automatically after your changes: 0 failures, 3 errors in 1 of 3 tests (now passing: nil-values-are-cached, fetch-loads-once-per-key).

ERROR in (invalidate-and-inspect) (RT.java:577)
expected: (= #{:b :a} (cache/cached-keys c))
  actual: java.lang.IllegalArgumentException: Don't know how to create ISeq from: clojure.lang.Atom
    kv.cache$cached_keys.invokeStatic (cache.clj:55)
    …
```
```
Tests were run automatically after your changes, but the code does not load:
Syntax error (IllegalArgumentException) compiling recur at (kv/cache.clj:23:31).
Mismatched argument count to recur, expected: 1 args, got: 0
```
```
Tests were run automatically after your changes: no change - still 1 failure, 0 errors in 1 of 4 tests (validate-test).
```
```
Tests were run automatically after your changes: all 1 pass (3 assertions).
```

A hang, stopped after 20 seconds instead of at the tool's time limit, with what each thread is waiting for (any configuration with the guard; here a test run the model started itself through the shell) [`check` st-02 r2, turn 10]:

```
TEST STALLED in kv.cache-test/concurrent-fetch-runs-loader-once (running for 20 s): it waits for something that never happens - nothing in the JVM has used the CPU for 20 s. The run was stopped.
Threads inside project code:
  thread "main" - deref of a promise that nobody has delivered
      kv.cache-test/fn (cache_test.clj:27)
      kv.cache/run-loader! (cache.clj:30)
      kv.cache/run-loader! (cache.clj:24)
      kv.cache/fetch! (cache.clj:60)
```

### 5.5 What was deliberately not built

- **No model calls inside tools** (no sub-agents, no LLM-written summaries): they multiply load on the single model slot and make results harder to attribute.
- **No new edit format as the primary path.** The exact-text edit the model already uses lands most of the time (Section 7.4); the checks make its failures cheap. Form-level tools are offered as an option, not as a replacement.
- **No project-wide re-formatting, no automatic style fixes.** They enlarge diffs and change text the model has in its context.
- **No retrieval system.** On projects of the size studied the model finds what it needs with `grep` and a generated one-page map (Section 7.7); nothing suggested that embedding search would pay.
- **No constrained decoding.** Grammars collide with the model's reasoning phase on this server (Section 2), and with repair the turns spent on unreadable files fall to 0.4 per run (Section 7.1), which leaves little for a grammar to win.

### 5.6 Which properties of Clojure the design uses

| property of the language or its ecosystem | what it makes possible | used here |
|---|---|---|
| Code is a tree of delimited forms and is conventionally indented | structure is written down twice, in delimiters and in indentation: an unbalanced file can be repaired from the second witness, and a disagreement between the two can be detected in code that reads | repair and nesting note (5.3; measured in 7.2) |
| Top-level forms are small, named units | reading, editing and listing by definition name instead of by line range; an exact outline of a file costs milliseconds | `clj_outline`, `clj_replace_form`, `clj_insert_form` as an option (measured in 7.4) |
| A live image: REPL, vars, reloading | asking the runtime instead of simulating it — the model predicts the value of small expressions correctly in only 44–78% of cases (4.1) — and trying a function without starting a process | `clj_eval` with safe reload |
| The reader and the rewriter are libraries (edamame, rewrite-clj) and the syntax is small | lexer, repair, form addressing and layout-preserving edits in about 750 lines; results as data | throughout |
| Static analysis of names and arities needs no type system and no classpath | clj-kondo reports unresolved symbols, wrong arities and unused bindings for one file in milliseconds | lint delta after every change |
| `clojure.test` is ordinary functions and a multimethod | condensed failure reports, print limits and a watchdog can be installed from outside the project, for test runs started in any way | JVM guard |
| The JVM can be inspected from inside (thread states, CPU time per thread) | a hang is not only stopped but explained: which thread waits for what, at which line of project code | stall diagnosis |
| `ns` forms declare dependencies | exact reload order after a change; a project map of namespaces and vars without any index or embedding | reload; `+map` (7.7) |
| Immutable values and pure functions | speculative evaluation in the REPL is safe to repeat; small units are verifiable in isolation | relied on, not measured separately |
| Schemas and specs are data (malli, spec) | schema-aware checking and retrieval | not used [H] |
| Macros, code as data | macro expansion as an explanation in the REPL | available through `clj_eval`; not measured |
| Laziness | here a hazard: an infinite sequence in a failing assertion or a forgotten `doall` | handled by print limits and the watchdog (4.2) |

### 5.7 Which work belongs to the model, which to deterministic software

The brief asks for a rule and a classification (§13). The rule this study arrived at [J, from the measurements cited]:

> Give to deterministic software every question whose answer does not depend on intent — *does it read, does it resolve, does it pass, why does it not return* — and deliver the answer without waiting to be asked. Leave to the model what depends on intent — *what* to change and *how* — and let it say so in the cheapest form it masters, which for this model is plain text. Do not ask the model for well-formed structure as an *argument*; check structure in the *result*.

The operations the brief lists, classified by its five classes (1 fully deterministic; 2 deterministic with parameters from the model; 3 heuristic; 4 model-driven with deterministic validation; 5 fully model-driven):

| Operation | Class here | In the prototype | Evidence |
|---|---|---|---|
| Repairing delimiters | 3, with deterministic refusal rules | automatic, after every change, reported | 7.2; reader-repair turns −81% on the standalone tasks (7.1), −87% and −66% on the development and held-out tasks of the larger project (7.7, 7.8); a repair is followed by a look at the file in 56% of cases (8% after a change without one) |
| Detecting unresolved symbols, invalid arities, namespace mismatches | 1 | automatic: diagnostics delta | 124 wrong-arity and 66 unresolved-name findings in 120 runs; after such a note the next turn is a correction in 60% of cases (7.1) |
| Detecting unused bindings | 1 | automatic, as a warning | 87 findings; mostly not acted on (8.8) |
| Running tests | 1 | automatic after the last change of a turn (`auto`), or one call | the round trip to verify halves; total turns unchanged on small tasks (7.1) |
| Validating transformations | 1 | read check, diagnostics delta, test delta on every change | 7.1 |
| Inspecting runtime values, expanding macros | 2 (the model supplies the expression) | `clj_eval` with reload, deadline and stall report | used in 14 of 24 runs when offered; tool time −82 to −89% in the three arms that have it (7.1) |
| Finding dependencies | 1 | reload order; project map | 7.7 |
| Locating definitions, selecting context | 5 at this project size (the model's own `grep` and `read`), 3 as an aid (map) | optional outline and map | offline ranking 7.9; map arm 7.7 |
| Replacing expressions | 4: the model writes text, the result is validated | the harness's own edit tool plus the checks | exact text applied in 80 of 80 isolated requests, an expression-level tool in 31 of 80 (7.4) |
| Locating a form, replacing it, validating and linting in one call (the brief's combined operation) | 2 | `clj_replace_form`, optional | applied 36 of 36 times (replace 29, insert 7), used in 10 of 24 runs, no measurable gain over separate calls (7.1, 7.4) |
| Renaming symbols, moving definitions | 4 here (2 is possible with clojure-lsp) | not built | the rename task passed in all 21 runs, in every arm, with the conventional tools |
| Adding and removing namespace requirements | 4 | validated by the diagnostics delta | 10 unused-namespace notes in 8 runs |
| Extracting functions | 4–5 | not built | not examined |
| Finding references and callers | 1 | not built as a tool; the arity findings at call sites cover the case that cost turns | 76 wrong-arity findings on the project's own functions (8.3) |
| Selecting relevant tests | 3 | not built: the whole suite runs | roadmap; suites here take 1–3 s |
| Formatting | 1 | deliberately not applied | it changes text the model holds in its context [J] |
| Checking schemas | 1–2 | not built | [H] |
| Managing revisions and rollbacks | 1 | a snapshot for deltas only; an unreadable edit is kept and reported, not reverted | SWE-agent's revert gate was considered and not adopted: with repair, 11 changes in 120 runs were left unreadable and reported [J] |

Two answers to the brief's direct questions. *Can deterministic components eliminate whole inference cycles?* Yes where the cycle exists only to fetch a deterministic answer: the turns spent on unreadable files, and the turn that only runs the tests. The first kind is mostly removed in every experiment (half to three quarters of those turns with the checks alone), though the run as a whole became shorter only on the development tasks of the larger project: on the held-out tasks it did not, and a look at the repaired file took back part of the gain (7.2, 7.8). The second was no saving on small tasks, because the model spent the saved turns elsewhere (7.1). *Do combined operations beat separate low-level calls?* Not as tools the model must choose: the combined form edit was reliable and changed nothing measurable. Combination pays when it needs no choice — the check, the lint and the test run that ride on an ordinary edit.

### 5.8 Prototypes built, and what became of them

The brief lists prototypes worth trying and asks that those without sufficient value be discarded (§24). "Verified" says how the component was exercised; nothing is called working that was not run.

| Prototype | What was built | Verified by | Fate |
|---|---|---|---|
| Deterministic validation pipeline | the check on every change: repair, diagnostics delta, nesting notes | unit tests; repair benchmark (7.2); every agent run of the tooling arms | core |
| Compact tool-response formatter | condensed test reports; the test-run delta | unit tests; agent runs | core |
| Bounded execution | the guard for any test run of the user; deadline and stall report for evaluations | scripted scenarios (deadlock, spin, sleep); agent runs | core |
| REPL-aware debugging tool | `clj_eval`: a project REPL started on demand, changed namespaces reloaded first | scripted scenarios; agent runs (7.1) | optional tool |
| Automatic verification | the project's tests after the last change of a turn, reported as a delta | unit tests; agent runs (7.1, 7.7) | optional, off in the recommended default: on neither task set does it add a measurable benefit to the checks alone, and the selection rule picked the arm without it both times (7.1, 7.7). An automatic test run takes 2.3 s on average on the larger project (76–82 tests); it never had to switch itself off there |
| First repair engine (Indent Mode over the whole file, library port) | used in the first four experiments | repair benchmark: 39 wrong repairs in 2,649, and healthy files changed | **discarded**; kept in the benchmark as a comparison |
| Simplified structural editing interface; rewrite-clj-based transformation | outline, replace and insert by form name, expression replacement | unit tests; hard cases (7.4); agent runs (`full`, 7.1); edit benchmark (7.4) | form tools kept behind a switch, off by default: used in 10 of 24 runs, no measurable benefit. Expression replacement **discarded** as an agent interface |
| Context provider | a generated project map (one line per file: namespace, size, names), from the prototype's own outline | agent runs (7.7) | optional: 4.4 instead of 6.1 turns before the first change (p = 0.006); no measurable effect on the turns or tokens of a whole run at 15 namespaces |
| Retrieval | none built; five methods evaluated offline against the definitions that tasks change (7.9) | offline evaluation, no model | not built |
| Semantic symbol inspection; clojure-lsp adapter | not built | — | not built: names and `grep` sufficed at this size (7.9), and a language server adds a daemon to manage |
| Pi extension | two versions: checks only (214 lines); checks, verification and the two tools (259 lines) | scripted stub server; 8 runs with the model (7.6) | works: 51 notes delivered in 8 runs, all 8 repairs right, both tools used; too few runs to measure an effect |
| Hook adapter | one command for hook-based harnesses, with settings for Qwen Code and Claude Code | Qwen Code 0.29.9: scripted sessions for every note type and one session with the model; Claude Code: synthetic events only | kept; the Claude Code settings are marked unverified |
| MCP server | the optional tools over MCP, pending checks riding on the next call | scripted protocol session | experimental |
| Clojure MCP extension; Psi extension | not built; clojure-mcp was measured as it is (7.6, 7.7) | — | not built |
| Idiomatic Clojure skill | seven lines of guidance and five before/after pairs, as prompt variants | single-request experiment (7.5) | shifts style as intended (fewer loops, shorter, flatter code); effect on solved problems not distinguishable from the run-to-run spread; not part of any measured agent configuration |
| Benchmark execution framework | tasks, sandbox, runners, analysis (`bench/`) | task validation; every experiment of this report | deliverable |
| Training trajectory generator | selection and export of verified trajectories; repair episodes; tasks from seeded faults | run on this study's own data (Section 10) | kept as a pipeline |
| Unsloth fine-tuning pipeline | a training script following the vendor's recipe | **not executed** (no training access, no GPU) | specification only |


## 6. Prior art and what it leaves open

This section condenses four desk-research reports dated 2026-12-11: 01 (model and server), 02 (Clojure-specific AI tooling), 03 (agent harnesses) and 04 (research literature). A pointer such as "(02 §1.5)" names the report and its section. Reports 02 and 03 executed no code from the tools they describe: behaviour was read from source, tests and documentation at the stated commits, and 02's own measurements used only the sandbox's Babashka and clj-kondo (02 How to read this report; 03 header). Report 04 ran no experiment (04 header). Labels are used where the distinction matters: **[source]** behaviour the reports read from code or documentation; **[own run]** a measurement the reports made themselves; **[published]** a third-party number with a stated method, not re-run; **[author claim]** a statement by a tool's author; **[anecdote]** a practitioner report without a protocol. Model names are quoted as the reports give them; they call this project's experimental model "Qwen4-35B-A3B". Star counts are approximate (02 §11).

### 6.1 Landscape

**MCP servers with REPL and structural editing.** bhauman/clojure-mcp is a JVM MCP server attached to the project's nREPL (release 0.7.0, HEAD 2026-12-03, about 793 stars, EPL-2.0) (02 §11.1). Its full profile offers `clojure_edit` (a top-level form addressed by `form_type` and `form_identifier`; replace, insert before, insert after), `clojure_edit_replace_sexp`, a collapsed `read_file`, `file_edit`, `file_write`, `clojure_eval` and `paren_repair` (02 §1.3–1.5) [source]. Since release 0.6.0 (README change of 2026-10-03) the README recommends the three-tool `:repl` profile and calls the editing tools "in maintenance mode and on a long path to deprecation", because "Current frontier models (recent Claude models in particular) edit Clojure reliably with the built-in editors of Claude Code and Codex"; it keeps them for anyone "driving a model that does struggle with Clojure edits" (02 §1.1) [author claim]. The repository does not mention Ollama, Qwen, llama.cpp or local models (02 §9.1, App. B.1) [source]. kmetia/kmet-agent carries a Babashka port of the same editors (`clj_edit.clj`, 1,589 lines, EPL-2.0) (02 §6.8, §10.1) [source].

**Hook- and CLI-based approaches.** bhauman/clojure-mcp-light (v0.2.3, about 199 stars, EPL-2.0; README: "This is not an MCP.") consists of three Babashka programs: `clj-nrepl-eval`, `clj-paren-repair-claude-hook` and `clj-paren-repair` (02 §2.1) [source]. Its author now writes "I no longer run the paren repair hooks myself" and recommends the package mainly for `clj-nrepl-eval` (02 §2.1) [author claim]. licht1stein/brepl (v2.8.0, about 70 stars, MPL-2.0) pairs a CLI eval with Claude Code and ECA hooks that balance files with borkdude/parmezan and reload them (02 §6.2) [source]. nrepl/neorepl (0.6.0, created 2026-10-09, about 22 stars, EPL-1.0; "It's not at 1.0 yet") is an nREPL client delivered as CLI, MCP server and skill, with `eval`, `load`, `doc`, `source`, `where`, `refs`, `apropos`, `reload`, `test`, `retest`, `pst`, `interrupt` and `check [--fix]` (02 §6.2) [source]. Template packs (berzileux/clojure-ai-pack, JoinIn-AI/clojure-agent-starter) add a paren-repair hook and a clj-kondo hook that blocks on errors (02 §9.4) [source].

**Editor-integrated assistants.** editor-code-assistant/eca (0.178.0, about 1,069 stars, Apache-2.0) is an editor-neutral agent server with a headless `eca-cli`. Although written in Clojure, it ships no structural editing, paren balancing, clj-kondo, formatter, nREPL evaluation or Clojure idiom prompt (02 §3.4) [source]; its relevance is as a host whose hooks and modules can rewrite tool input and output and replace built-in tools (03 §6.3). BetterThanTomorrow/calva-backseat-driver (package version 0.0.51, about 67 stars, MIT) exposes eight tools, among them `clojure_edit_files`, `clojure_evaluate_code`, `clojure_load_file`, `clojure_balance_brackets`, `clojure_symbol_info` and `clojuredocs_info`, and returns a lint delta with every edit; "It cannot run headless without VS Code." (02 §6.1) [source].

**LSP-based setups.** clojure-lsp (release 2026.10.15, about 1,326 stars, MIT) has no MCP or agent interface, and its 66 refactorings are addressed by URI and 0-based position (02 §4.1, §9.5) [source]. It reaches agents through bridges such as oraios/serena (`find_symbol`, `replace_symbol_body`, `insert_after_symbol`, `rename_symbol`; application code GPL-3.0-or-later) and dazld/cclsp, through Claude Code LSP plugins, and through harnesses that append LSP diagnostics to edit results themselves: OpenCode V1 (error severity only, at most 20 per file) and crush (02 §4.1; 03 §3.5, §C.2) [source]. Cold starts of tens of seconds and 0.6–4 GB of memory are maintainers' figures, not measurements (02 §9.5).

**Guidance artifacts.** Skills, rules and agent files are the most numerous family: iwillig/clojure-skills and its successor iwillig/clojure-system-prompt (one always-loaded prompt instead of a skill library), just-sultanov/clojure-skills (eight skills and the only skill benchmark found), humorless/clj-native-agent, Backseat Driver's bundled skills, clojure-mcp's `LLM_CODE_STYLE.md` (02 §7.1, §9.7) [source]. They agree on a core (evaluate early, do not hand-balance delimiters, run a deterministic gate after each edit) and contradict each other on REPL-first versus file-first and on skills versus an always-loaded prompt (02 §9.7).

**Clojure-aware agents and harness packages.** hugoduncan/psi (pre-1.0) has `edit-clj`, a structure-matched replace built on rewrite-clj with "no delimiter repair and no formatting" (02 §5.1) [source]. The Pi packages pi-clojure and pi-clojure-mcp offer evaluation, port discovery and paren repair as model-invoked tools; "None intercepts Pi's own `edit`/`write` calls to repair or validate deterministically, although Pi's extension API permits it" (02 §5.2). A second generation, built in the second half of 2026 for cheaper and local models, adds deterministic gates instead of removing them: yogthos/dirge (Rust, GPL-3.0; "Built to keep weaker/cheaper models on the rails"), yogthos/samizdat (GPL-3.0, written in the Jolt dialect), jlt-commons/jolt-lsp (Jolt only), kmet-agent, and Blockether's vis with clj-parinferish (02 Executive summary, §6 headline findings, §6.3, §6.8, §11.1) [source].

**Other Lisps.** cl-ai-project/cl-mcp (Common Lisp, 4.0.0, MIT) is the one mature form-addressed implementation outside Clojure (`lisp-edit-form`, `lisp-patch-form`, `lisp-check-parens`, `lisp-read-file`); Gerbil Scheme's gerbil-mcp refuses plain text edits unless the whole result balances; "The Emacs Lisp ecosystem has no form-addressed edit tool at all" (02 §7.3.1, §11.1) [source]. masatoi/cl-harness contributes the only measured runs of form-level edit tools on local models of about 35B parameters (02 §11.2).

### 6.2 What is already solved, by whom

Cells restate behaviour the reports read from source. Column headers carry the default pointer; a cell adds one only where the fact comes from elsewhere. A bare "no" rests on the coverage tables in 02 §9.4 and §11.2; "n.f." means not found in the source reports. The last column repeats this project's component list and is not an assessment.

| Capability | clojure-mcp (02 §1) | clojure-mcp-light (02 §2) | ECA (02 §3; 03 §6) | clojure-lsp-based setups (02 §4; 03 §3.5) | Calva Backseat Driver (02 §6.1) | brepl + parmezan (02 §6.2) | neorepl (02 §6.2) | formwork (this project) |
|---|---|---|---|---|---|---|---|---|
| Delimiter repair after edits | yes, inside its own tools only: Parinfer Indent Mode on the input of `clojure_edit`, `clojure_edit_replace_sexp`, `file_edit`, `file_write`; `paren_repair` on call | yes: Claude Code hook on Write and Edit; whole text, Indent Mode; file restored if unfixable | no in core; hooks or modules could add it (02 §11.2) | n.f. | no automatic repair since v0.0.23: refusal plus `balanced-code` suggestion | yes: hooks run parmezan over the whole file, also for files changed through Bash | only on explicit call: `check --fix` | yes, after every edit: own indentation-based engine; closing delimiters at line ends only; only top-level forms that do not read; refuses ambiguous cases; reports changed lines |
| Lint / diagnostics after edits | no: clj-kondo removed 2025-11-13 | no | no; `eca__editor_diagnostics` only on request and with an editor attached | yes where the host forwards them: OpenCode V1 (errors only), crush, Serena, Claude Code LSP plugins | yes: `new-problems` / `resolved-problems` in the edit result, from clojure-lsp, wait up to 2 s | no | no | yes: clj-kondo delta appended to edit results |
| REPL evaluation | yes: `clojure_eval` | yes: `clj-nrepl-eval` CLI | no project REPL tool; via MCP or shell (02 §11.2) | no (02 §11.2) | yes: `clojure_evaluate_code`, through Calva | yes: CLI, new socket per call, no session | yes: `eval` as CLI command and MCP tool | yes: `clj_eval`, persistent project REPL |
| Namespace reload handling | no; the tool description says to use `:reload` (02 §1.6, §1.9) | no | no | no | partial: separate `clojure_load_file` | partial: `load-file` of every changed file after each tool call | on call: `reload` (optionally with tools.namespace), `load` | yes: safe reload of changed namespaces |
| Structural / form-level editing | yes: `clojure_edit`, `clojure_edit_replace_sexp`; maintenance mode | no | no: `eca__edit_file`, text match in four tiers | partial: Serena `replace_symbol_body`, `insert_after_symbol`; clojure-lsp refactorings by position | yes: `clojure_edit_files`, target given by line and first-line text, batched | no | no | yes: `clj_replace_form`, `clj_insert_form`, `replace_sexp` |
| Test running, output condensation | no | no | no | n.f. | no | partial: optional Stop hooks can run tests; condensation n.f. | partial: `test`, `retest`; `pst` without tooling frames | yes: `clj_test` (fresh JVM, condensed); JVM guard abbreviates clojure.test failure output, also for tests started through bash |
| Hang / timeout diagnostics | timeout (default 20 s), then nREPL `interrupt`; a wedged connection is abandoned after 60 s more (02 §1.6) | timeout (default 120 s), then interrupt (02 §2.3) | n.f. | n.f. | no eval timeout or interrupt found | no timeout on eval | timeout (MCP default 60 s), then interrupt | yes: timeouts; stall diagnostics reporting what each thread waits for; hanging tests stopped with a thread report |
| Automatic verification after edits | no: no lint, load or test run follows an edit (02 §1.9) | no: delimiter balance only (02 §2.5) | no in core | diagnostics only | lint delta only | partial: reload after every change; Stop hooks can require tests before the agent stops | no: every check is an explicit call | yes: project tests run after the last file-changing tool call of a turn; delta-style result appended |
| Project overview / context tools | full profile: collapsed `read_file`, `clojure_inspect_project`, `deps_grep`, `deps_read`; code indexer removed 2026-06 (02 §1.3, §1.7) | no | generic: `eca__directory_tree`, `eca__grep` | yes: Serena `get_symbols_overview`, `find_symbol`, `find_referencing_symbols` | partial: `clojure_symbol_info`, `clojure_repl_output_log` | no | partial, runtime only: `where`, `refs`, `apropos` | `clj_outline`; optional generated project map (measured, Section 7) |
| Docs / API lookup | partial: helper functions called through `clojure_eval` (`doc-symbol`, `source-symbol`, `find-symbols`); dedicated symbol tools removed 2025-11-12 (02 §1.6, §1.7) | no dedicated command | n.f. | partial: LSP `hover`; clojure-lsp's ClojureDocs request reads a mirror frozen since 2024-12 (02 §6.7) | yes: `clojure_symbol_info`, `clojuredocs_info` | n.f. | yes, for loaded code: `doc`, `source` (02 §9.5) | no dedicated tool; `doc`, `source`, `apropos`, `dir` are referred into the `clj_eval` namespace |
| Idiom guidance | prose: `LLM_CODE_STYLE.md`, edit-tool prompt (02 §1.8) | no | carriers only: path-scoped rules, skills, `AGENTS.md`; no Clojure idiom prompt (02 §3.4, §3.6.4) | custom linters possible; none delivered to agents (02 §9.7) | prose: bundled skills with numeric thresholds | skill only (02 §11.2) | skill only (02 §11.2) | none in the product; prompt, examples, linter feedback and a review pass were measured (Section 7) |

First, the table records existence, not effectiveness: under "Evidence with small / local models" 02 enters "none" for clojure-mcp, clojure-lsp, Backseat Driver, brepl and neorepl (02 §11.2). Second, the reports find no prior tool that joins the rows: "No tool for ordinary JVM Clojure, outside VS Code, composes *read check → safe repair → scoped format → lint delta → reload → focused tests* and returns one compact verdict in the edit result. Every piece exists separately" (02 §10.2). Third, one ECA detail on which the two desk reports disagreed was settled by reading the source (commit `c815a32a`, 2026-12-10): the exact-match tier of `eca__edit_file` replaces the *first* of several identical matches without a warning (`text_match.clj`: `try-exact-match` → `string/replace-first`; the test says "So it will replace first occurrence only, not detect ambiguity"); only the normalized, flexible and regex tiers refuse an ambiguous match.

### 6.3 How existing tools handle the delimiter problem

Three mechanisms are in use (02 §6.11, §9.3) [source]:

- *Indentation-driven* (Parinfer Indent Mode): indentation is trusted and closing delimiters are re-derived from it. clojure-mcp uses a Java port (`org.clojars.oakes/parinfer 0.4.0`), clojure-mcp-light uses `parinfer-rust` when it is on the PATH and parinferish 0.8.0 otherwise, Backseat Driver uses the npm `parinfer` package, and neorepl has its own implementation (02 §1.5, §2.2, §6.1, §6.2).
- *Reader-guided*: borkdude/parmezan (a 47-line core) re-reads with edamame and inserts the expected closer at the reader's error position, or deletes an unexpected one, until the text parses; indentation is ignored (02 §6.2, §6.11, §10.1).
- *Restricted repair, otherwise refusal*: dirge, samizdat with jolt-lsp, kmet-agent, and vis with clj-parinferish repair only where existing code cannot change parent, and otherwise refuse with positions (02 §9.3).

| Tool | Engine | What it may rewrite | When it runs | What the model is told | When it refuses | Source |
|---|---|---|---|---|---|---|
| clojure-mcp | edamame detection, Parinfer Indent Mode, accepted if the result re-parses | the whole text passed to the tool | inside `clojure_eval`, `clojure_edit`, `clojure_edit_replace_sexp`, `file_edit`, `file_write`; `paren_repair` on call | the unified diff of the edit; a separate repair notice is not described | "Delimiter errors detected in Clojure code and automatic repair failed." | 02 §1.4, §1.5 |
| clojure-mcp-light hook | edamame detection, Indent Mode (`parinfer-rust` or parinferish), accepted if it re-parses | whole `content` of a Write; whole file after an Edit | Claude Code `PreToolUse` (Write, through `updatedInput`) and `PostToolUse` (Edit, file rewritten in place); `MultiEdit` not handled | nothing on success; a reason only when the repair fails (checked in the hook source, see text) | Write denied; after an Edit the file is restored from backup and the call blocked | 02 §2.2, §9.4; 03 §11.3 |
| brepl + parmezan | reader-guided | the whole resulting file | Claude Code `PreToolUse` on Edit, Write and Bash; `PostToolUse` after every tool, changed files found by modification time | "Fixed brackets in ..." or "Error in ...: ..." | only when parmezan throws: "Syntax error in <file>: unable to auto-fix delimiter errors" | 02 §6.2, §6.11 |
| Calva Backseat Driver | Parinfer Indent Mode used as a checker | nothing (since v0.0.23) | on every eval, replace, insert, create and append input | error text plus a `balanced-code` suggestion to resubmit | "any input Parinfer would alter is rejected" | 02 §6.1, §6.11 |
| neorepl `check --fix` | own lexer plus indentation; inserts and deletes closers | "only touches the top-level forms that don't balance" | explicit call only (CLI or MCP `check`) | the check report; the skill adds: "Read the result: it trusts the indentation, so a line indented wrong ends up in the wrong form." | unterminated strings; tabs in the indentation of a form it would change | 02 §6.2, §6.11 |
| kmet-agent | parinferish as tokenizer, own closing rules | drops stray closers, closes unclosed openers at the end of their indentation block; "No existing delimiter or token is ever moved" | explicit `clojure_paren_repair`; before `clojure_eval`; hook around generic `write` and `edit` | veto text for `write`; delimiter report appended to `edit` | unparseable `write` is vetoed | 02 §6.8, §6.11 |
| vis-lang-clojure + clj-parinferish | Parinfer candidate plus full reader verdict | delimiters may only be added, on lines the call edited; other text and line count unchanged | after each edit block; before `repl_eval` | yes; each refusal has its own reason | everything outside those conditions | 02 §6.3, §6.11 |
| jolt-lsp `syntax` / samizdat | own reader-level `vet` | closers appended at a trailing truncation; trailing over-close trimmed; indentation used only if "EVERY change is an INSERTED DELIMITER" and the result reads | every agent-authored text; samizdat repairs only text wholly authored in the call | for example "auto-closed N unclosed delimiter(s) at a trailing truncation: appended `))`. If that placement is wrong, resend the corrected text." | mid-file imbalance, mismatched closer, unterminated string: refused with line and column | 02 §6.3, §9.3 |
| dirge write gate | tree-sitter parse, trailing-only repair | closers appended at end of file for a trailing truncation; trailing extra closers trimmed | every writer tool, before bytes reach disk | `Repaired {note}` / `Rejected {message}` | any case that could re-parent a top-level form; stands down if the file was already broken | 02 §6.3, §6.11 |
| cl-mcp `lisp-edit-form` (Common Lisp) | own Parinfer-like indent mode | the submitted form | inside the edit tool | "Repairs are never silent": `WARNING: …`, `Changed lines:`, `--- repaired form ---`; names forms moved to a different parent | `lisp-patch-form` "Does NOT auto-repair parentheses" | 02 §7.3 |
| formwork (this project) | own indentation-based inference | closing delimiters at line ends, in top-level forms that do not read | after every edit | always: which lines changed | ambiguous cases | Background |

**Limits by construction.** Indent Mode "yields *a* balanced reading consistent with the indentation"; if the indentation is wrong, the result is balanced, structurally different, and unnoticed by the pipeline (02 §1.5; stated there as a property of the algorithm, not measured). For the reader-guided approach, 02 ran four single-mistake cases through its own re-implementation, not parmezan's code: all four came out balanced but wrong, and two loaded without error (one defined `g` inside `f`, one turned an else-branch into a second body form); clj-kondo flagged all four, those two only as warnings ("inline def", "Missing else branch.") (02 App. A.2) [own run]. Parinfer itself was not run on these cases (02 App. B.2).

**Reported numbers.** The clojure-mcp-light author's hook log counts 829 Writes and Edits, 35 of them (4.2 %) with delimiter errors, all 35 "fixed"; 02 notes that "fixed" means the text re-parses and that model and period are not stated (02 §2.2) [author claim, self-reported log]. A code comment in brainyard-jolt says that "of 25 unbalanced bodies haiku wrote ... the code was indented right in nearly every one and a line's run of closers was one short, one long, or in the wrong order" (02 §9.3) [author claim, no protocol]. One user estimates that repair per top-level form "works arround 80% of the time" (02 §7.2.2) [anecdote]. No study measures how often a repair restores the intended structure (04 §10).

**Failure reports.** Backseat Driver added balancing before evaluation in v0.0.17 (2025-08-13) and withdrew silent use of repaired code in v0.0.23 (2025-10-25); its author wrote that "this leads to incorrect code and strange situations for the AI" (02 §6.1, §7.2.3; https://github.com/BetterThanTomorrow/calva-backseat-driver/issues/41) [author claim]. Its bundled skill and MCP instructions still say that the tool auto-balances (02 §6.1). Users report indentation-driven repair "slurping in several definitions, the thing now compiles but the vars don't exist" (xificurC, 2026-10) and a silently repairing eval tool that "really confuses Claude" (Berger, 2025-04-19) (02 §7.2.1) [anecdote]. samizdat's benchmark notes record that "A paren missing mid-file was closed at the end of the file, so the file loaded with `-main` nested inside another function and no error" (02 §6 headline findings, §9.3) [author claim]. The same pattern is documented for Emacs Lisp (efrit) and Gerbil Scheme (02 §7.3.1). Hooks also miss edits: a `PostToolUse` hook matching `Edit|Write` does not see files rewritten through `Bash` (03 §7.2), and on 2026-09-08 a user reported a model that "started writing mini Python programs to replace chunks of Clojure code in source files, instead of using its built-in file editing tools" (02 §7.2.1) [anecdote]. Repair offered as a separate tool was not called: "total failure. It never uses it" (Strömberg on Backseat Driver's first balancer; 02 §7.2.3) [anecdote].

**What the model is told.** For clojure-mcp-light the two desk reports disagreed (02: `additionalContext` "only on failure"; 03: "repair-and-report"), so the hook source was read for this section (`hook.clj` at commit `aa29071`, 2026-12-03): a repaired Write is passed on as `permissionDecision: allow` with `updatedInput` and no text for the model; a repaired Edit returns nothing; only a failed repair produces a reason ("Delimiter errors found and could not be auto-fixed"; after an Edit, "File was restored from backup to previous state"). A successful repair is therefore silent in both paths (02 §2.2, §9.4; 03 §11.3). 02's conclusion is that "Repair has to be visible ... Where the repair is silent, the file diverges from what the model believes it wrote", and it summarises the 2025–2026 trend as "repair only what cannot re-parent code, otherwise refuse with positions" (02 §9.3). The elements of this project's policy have precedents in that trend: scope by unbalanced top-level form (neorepl), line-end runs of closers only (brainyard-jolt), and reporting of changed lines (cl-mcp) (02 §6.11, §7.3).

### 6.4 Measured evidence in prior work

| Result | Source | Kind | Weight it can bear |
|---|---|---|---|
| Longtail-SWE, 13 hard Clojure tasks, 3 attempts each, shell-only scaffold: Opus 5.5 82.1 %, GPT 6.1 Sol 74.4 %, Qwen 3.8 27B 38.5 %, Qwen 3.6 27B 10.3 %; Clojure has the lowest mean pass@1 of 13 languages (48.1 %) | https://arxiv.org/abs/2611.10304, Table 2 (02 §8.0, §8.2.1, §8.6) | [published] | one task is 7.7 points; the hard split was selected against Qwen 3.8 27B; no Clojure tooling in the scaffold |
| Same trajectories re-analysed: 2,337 of 57,988 tool results (4.03 %) show a reader delimiter error; Qwen 3.8 27B 442 (4.68 %), in 37 of 39 attempts; Opus 5.5 9 (0.48 %), in 8 of 39; exact `replace` failed in 78 of 176 calls, line-range `edit` in 70 of 620 | https://huggingface.co/datasets/nebius/Longtail-SWE-trajectories (02 §8.4.1, §8.4.2, §9.2) | [own run] | regex-based; counts error messages, not distinct mistakes; more than half of the errors were outside repository files |
| MultiPL-E `humaneval-clj`: 71 of 161 prompts unreadable or invalid; the official 0.16 pass@1 of StarCoder2-15B and DeepSeek-Coder-V2-Lite-Base becomes 27.8 % and 29.3 % on the 90 intact prompts; reader-level failures in 4.3 % and 8.7 % of completions | https://github.com/nuprl/MultiPL-E (02 §8.0, §8.1, §8.2.1, §8.4.1) | [own run] on published data | completion mode, base models; this project's own check with the Clojure reader also finds 71 (journal, E01); upstream PR #182 counts 61 corrupted prompts; an earlier 23.85 for StarCoder2-15B, the only Clojure number 04 found, is unexplained (04 §6); no leaderboard reports Clojure |
| nibzard/clojure-llm, 558 MultiPL-E Clojure tasks in chat mode: Gemini 3.1 Pro 72.8 %, GPT-5.4 65.4 %; Qwen3-30B-A3B with LoRA 52.3 % pass@1 and 75.7 % best-of-8 on 111 held-out tasks | https://github.com/nibzard/clojure-llm (02 §8.2.1, §7.2.1) | [published], self-reported | single author, single runs; whole functions, no editing |
| Advent of Code 2025, days 1–5 in Clojure, 10 models in the `pi` harness: 9 completed all parts, 5 solved everything at the first try | https://benjamin-thomas.github.io/posts/aoc-2025-llm-benchmark-clojure/ (02 §8.2.1; 01 §4.6) | [published] | single run; older Qwen models, not Qwen4 |
| clojure-mcp-light hook log: 35 of 829 edits needed delimiter repair | bhauman/clojure-mcp-light README (02 §2.2) | [author claim], self-reported log | model and period unstated; success defined as re-parsing |
| clj-surgeon logs, 81 arm-runs with two blind judges: structural MCP tool used in 0 of 4 runs when merely available, 4 of 4 after one `AGENTS.md` sentence; when expected, 677 s against 367 s for native patches | realgenekim/clj-surgeon (02 §7.2.1, §9.1, §9.2) | [published], self-reported | hosted frontier models; 3–6 runs per arm |
| just-sultanov/clojure-skills: 46/66 runs passed without skills, 65/66 with them; local Qwen 3.8 27B alone 21/33 and 32/33 | just-sultanov/clojure-skills (02 §7.1, §9.7) | [published], self-reported | short single tasks; "A 3-run cell is a sample, not a rate" |
| cl-harness (Common Lisp): Qwen3.6-35B-A3B passed 9 of 9 fixtures when the harness built the edit call and 1 of 12 when the model built every call; Qwen4-35B-A3B completed 12 of 40 runs, with 59 of 118 form-level edit calls applied | masatoi/cl-harness (02 §7.3.1, §8.0, §9.1) | [published], self-reported | not Clojure; author's own fixtures; small n; not re-run |
| Aider polyglot leaderboard (225 Exercism exercises in six languages): Qwen2.5-Coder-32B `diff` 8.0 % pass with 71.6 % well-formed edits, `whole` 16.4 % with 99.6 %; a 2k default context cut well-formed edits from 90.2 % to 46.2 % | 03 §5.3; 04 §1 | [published] | separate submissions; 2024–2025 models; not about Clojure (02 §9.9) |
| Edit formats: search/replace against unified diff, exact match 0.68 against 0.23 for Qwen2.5-Coder-32B (arXiv:2510.12487); fine-tuned Qwen2.5-Coder-7B FullCode 57.07, FuncDiff 57.32, UniDiff 33.15 (arXiv:2604.27296); CODESTRUCT on SWE-bench Verified: GPT-5-nano 19.6 to 40.4, Qwen3-32B 14.8 to 16.0, Qwen3-8B 13.2 to 13.0 (arXiv:2604.05407) | 04 §1 | [published] | such studies are "overwhelmingly Python" (04 header); "no benchmark of any kind for Serena, JetBrains MCP or ast-grep based editing" |
| SWE-agent on SWE-bench Lite, GPT-4 Turbo: 18.0 % with the linting edit tool, 15.0 % with the edit tool without lint, 11.0 % shell only | arXiv:2405.15793 (04 §2) | [published] | a 2024-era model |
| Constrained decoding: validity 61.5 % to 100.0 % while answer accuracy fell 19.7 % to 11.0 % (0.5B–1.7B models, arXiv:2605.26128); PDDL: no syntax errors, 98 % of files semantically wrong (Qwen2.5-32B, arXiv:2505.14763) | 04 §3 | [published] | first study on models far smaller than the subject, second without an unconstrained baseline; "no study of constrained decoding for Clojure, Scheme, Racket or Common Lisp exists" |
| Feedback: a compiler raised compilation success by 5.3 to 79.4 points over 16 models from 135M to 70B (arXiv:2601.12146); repair success 57.9 % with test feedback, 49.2 % with compiler feedback, 63.6 % mixed (arXiv:2504.06939) | 04 §5 | [published] | benefit "diminishes after two or three iterations"; "No study compares a persistent-REPL agent with a file-and-test loop." |
| Qwen4-35B-A3B, vendor-reported: DeepSWE v1.1 61.8, Terminal-Bench 4.1 21.2 (the latter is the figure measured at the highest reasoning effort; 11.1 at the default, 01 §4.2) | 01 §4.1 | [published] by the vendor | hosted endpoints, not the GGUF; "No evaluation of Qwen4 on Clojure, any Lisp, or low-resource programming languages. Not found." (01 §4.5) |
| Audit of 93 Clojure projects: clj-kondo configuration in 20, a delimiter-repair hook in 2 | https://wal.sh/research/clojure-agent-environment/ (02 §9.9) | [published] | single survey |

Everything else about the Clojure tools is unmeasured. "No published comparison was found for clojure-mcp, clojure-mcp-light or Calva Backseat Driver (same tasks and model, tooling on and off)" (02 §8.4.3), and the survey in the last row concludes: "The tools are good and the evidence that they help is anecdote." (02 §9.9). The "99%" figures quoted for repair are "figures of speech, not counts" (02 §7.2.4). That frontier models no longer need delimiter help is an author and user statement (02 §1.1, §7.2.1); that local models still do rests on the trace counts above and on reports such as "The path from Qwen 3.6 → 3.8 → 4 has been literally paved with stray parens" (02 §7.2.1) [anecdote]. Report 04 adds that "Almost none of this evidence is about Clojure or any Lisp" and that "There is no quantitative study of delimiter errors for current models in any Lisp" (04 header, §6). The principle that help the model must choose to call is not called has the same standing in prior work: several anecdotes and the clj-surgeon count of 0 of 4 (02 §9.2).

### 6.5 Harness extension points relevant to integration

| Harness | (a) Post-process tool results | (b) Add tools | (c) Replace built-in edit tools | (d) Inject context | Source |
|---|---|---|---|---|---|
| Pi 1.9.1 | `tool_result` event (handler can replace the result content); `tool_call` event (`event.input` is mutable, or block) | `pi.registerTool` (TypeScript, in-process); MCP since 0.99.0, default exposure `codemode`, direct with `"exposure": "direct"` | yes: registering a tool named `edit` or `write` "replaces the built-in without a warning" | `before_agent_start`, `context`, `before_provider_request`, `promptGuidelines`; `AGENTS.md`, skills | 03 §1.5, §1.8, §C.2 |
| OpenCode V1 1.19.6 / V2 2.5.1 | V1: plugin `tool.execute.after` (mutable `output.output`) and `tool.execute.before` (mutable `output.args`); V1 appends LSP errors itself. V2: `ctx.tool.hook` on `execute.before` and `execute.after`; no LSP | V1: `.opencode/tools/*.ts`, MCP direct. V2: `Plugin.define` with `ctx.tool.transform`; MCP behind `execute` unless `codemode: false` | V1: a custom tool with a built-in's name "takes precedence". V2: n.f. | V1: `experimental.chat.system.transform`, `experimental.chat.messages.transform`. V2: `ctx.session.hook("context")`. Both: `AGENTS.md`, skills | 03 §3.4, §3.5, §C.2 |
| Aider 0.86 | none; instead a built-in loop: tree-sitter lint after edits ("catches unbalanced delimiters out of the box"), `--lint-cmd`, `--test-cmd` with `--auto-test`, up to 3 reflections | none (no tools, no MCP) | no; only a choice among built-in edit formats (`--edit-format`) | `--read` files, repo map | 03 §5.2, §5.5, §C.2 |
| Qwen Code 0.29.9 | `PostToolUse` hook: `additionalContext` (appended) or `decision: "block"`; `PreToolUse` `updatedInput` "replaces the tool's entire input" | `tools.discoveryCommand` / `tools.callCommand`; MCP deferred behind `tool_search` unless `"alwaysLoadTools": true` | no replacement mechanism recorded; built-ins can be excluded (`--exclude-tools`, `--core-tools`) | `SessionStart`, `UserPromptSubmit` hooks; `QWEN.md`, `AGENTS.md`, skills | 03 §4.5, §4.6, §C.2 |
| ECA 0.178 | hook `postToolCall`: `replacedOutput` or `additionalContext`; `preToolCall` `updatedInput`; module events `:tool/before-call`, `:tool/after-call` | `customTools` (shell command templates); module `:tools`; MCP direct | yes: a module tool declared with `:replaces` takes over a built-in | `:llm/before-request`, `:chat/started`, path-scoped rules, `AGENTS.md`, skills | 03 §6.3, §C.2; 02 §3.6 |
| Claude Code-style hooks (Claude Code 2.1; same wire format in Qwen Code and Codex CLI) | `PostToolUse`: `updatedToolOutput` ("only changes what Claude sees. The tool has already run") or `additionalContext`; `PreToolUse` `updatedInput`. Codex replaces output for MCP tools only | no custom tools without MCP (or a CLI in a plugin's `bin/`); MCP deferred by tool search unless `ENABLE_TOOL_SEARCH=false` or `"alwaysLoad": true` | no; built-ins can only be restricted (`--tools`, `--disallowedTools`) | `SessionStart`, `UserPromptSubmit`, `PostToolBatch`, `Stop` hooks; `CLAUDE.md`, skills | 03 Executive summary, §7.2, §7.5, §C.2 |
| MCP server (any host) | no: "MCP cannot intercept built-in tools" | yes, its own tools only | no | n.f. beyond its own tool descriptions and results | 03 §11.1 |

Report 03 installed and ran nothing: every mechanism above is taken from documentation or source, and for Claude Code, which is closed source, from documentation only (03 header, §7). By default MCP tools sit behind an indirection in Pi, OpenCode V2, Qwen Code and Claude Code, and each needs a setting to expose them directly (03 §C.2). Hooks bound to edit tools do not see shell writes, and Claude Code's `FileChanged` hooks "have no decision control" (03 §7.2). Among mainstream harnesses, "None ... validates the *result* of an edit syntactically before writing" (03 §C.1); the closest precedent is SWE-agent's lint gate, which lints before and after an edit, keeps only new errors, reverts the file, and tells the model "Your changes have NOT been applied" (03 §9). Report 03 gives the same advice as 02: "Always tell the model what happened — silent rewrites make its picture of the file drift" (03 §11.3).

### 6.6 Gaps

The list below is what the desk research found missing. This project's own runs of clojure-mcp 0.7.0 and of the Pi coding agent with the subject model — the measured counterpart to gaps 2 and 3 — are in Sections 7.6 and 7.7; the repair-accuracy measurements answering gap 1 are in Section 7.2. The table after the list says what was done here about each gap.

1. **Repair accuracy is unmeasured.** "How often does parinfer-style repair restore the intended structure, and how often does it silently produce valid code with different meaning? Unstudied." (04 §10); the one published count, 35 of 35 repaired, defines success as re-parsing (02 §2.2).
2. **No comparison with and without Clojure tooling.** No published comparison on the same tasks and model exists for clojure-mcp, clojure-mcp-light or Backseat Driver (02 §8.4.3, quoted in 6.4).
3. **No evidence for small local models.** "no evaluation of any kind was found for structural edit tools, repair policies or post-edit validation on a locally hosted model" (02 §9.9), and nothing on Clojure exists for Qwen4 (01 §4.5); the nearest data are Common Lisp fixtures (02 §7.3.1).
4. **Repair is silent or optional in the best-known tools.** clojure-mcp returns only a diff (02 §1.4), the clojure-mcp-light hook adds context only on failure (02 §9.4), and pi-clojure and neorepl offer repair only as something the model must call (02 §5.2, §6.2).
5. **Lint results are not part of edit results outside VS Code.** "No harness or edit tool examined calls clj-kondo itself as part of the edit result" (02 §9.4); Backseat Driver's delta depends on VS Code and clojure-lsp, and OpenCode V1 forwards error-level diagnostics only (02 §6.1; 03 §3.5).
6. **No composed post-edit pipeline.** Read check, repair, scoped format, lint delta, reload and focused tests exist only as separate pieces (02 §10.2, quoted in 6.2).
7. **Edits are not tied to reloads.** "Missing: the link from an edit to a reload and a targeted check" (02 §10.2); brepl's `load-file` after each change is the exception, and one user reports stale code after a failed reload "giving LLMs a false sense of success" (02 §9.4, §7.2.1).
8. **Hang handling stops at timeout and interrupt.** The eval tools described either interrupt after a timeout (clojure-mcp, `clj-nrepl-eval`, neorepl) or have none (brepl, Backseat Driver) (02 §1.6, §2.3, §6.1, §6.2); a keyword search of reports 02–04 finds no tool that reports thread states or deadlocks, which is absence of evidence rather than a finding the reports state.
9. **Nothing covers tests started through the shell.** Test support is bound to dedicated commands (neorepl `test` and `retest`, nextdoc/ai-tools' filtered stack traces, brepl Stop hooks) (02 §6.2, §9.6), while the Longtail-SWE tasks run their tests through plain shell commands (02 §8.3); no mechanism that condenses or guards such runs is described (absence, as in gap 8).
10. **Validation bound to one edit tool is bypassed.** "Validation has to follow changed files, not one edit tool" (02 §9.4): in the Longtail-SWE traces Qwen 3.8 27B issued 1,508 heredoc or script writes against 134 edit-command calls (02 §9.2) [own run], and only brepl and samizdat track changed files (02 §9.4).
11. **No note for code that reads but is nested against its indentation.** The structural checks 02 lists (no nested definition, definitions at column one, top-level form count) come from other projects and Lisps (02 §9.3); Backseat Driver rejects any input Parinfer would alter (02 §6.11) and cl-mcp names forms its repair moved (02 §7.3), but a report of this kind for Clojure code that reads is not described (absence).
12. **Idiom rules are not fed back.** Rules with suggested rewrites exist (Splint, clj-kondo opt-in linters) "but no agent tool feeds them back to the model" (02 §10.2); for measuring idiomaticity, "Nothing exists for Clojure" (04 §8).
13. **No Clojure edit benchmark and no harness-built edit mode.** "What does not exist is an edit benchmark for Clojure", and "every Clojure edit tool expects the model to construct the full call" (02 §10.2).
14. **Open design questions without data.** Whether a first-class REPL tool or a CLI is used more readily has "two opposite claims and no data" (02 §9.6); "No study compares a persistent-REPL agent with a file-and-test loop" (04 §5); constrained decoding has not been studied for any Lisp (04 §3).

**What this project did about them.**

| Gap | Here | Where |
|---|---|---|
| 1 Repair accuracy | measured: synthetic damage with known ground truth, wrong repairs counted separately from refusals; every repair in the agent runs logged and read | 7.2 |
| 2 With and without tooling | measured on the same tasks and model: an ablation of the layers, clojure-mcp in two profiles, Pi with and without an extension, held-out tasks | 7.1, 7.6–7.8 |
| 3 Small local models | every experiment here | — |
| 4 Silent or optional repair | repair runs on every change and reports each changed line as it now reads | 5.3 |
| 5 Lint results in edit results | a diagnostics delta on every change; what the model does after a note was measured | 5.2, 7.1 |
| 6 Composed pipeline | read check, repair, lint delta, test delta in one step; reload before evaluation; scoped formatting deliberately left out | 5.2, 5.5 |
| 7 Edits tied to reloads | evaluation reloads changed namespaces and their dependents first and refuses to run on a namespace that failed to load; no stale-state failure in the runs | 5.2, 7.1 |
| 8 Hang handling | a watchdog that stops a stalled test or evaluation and reports what each thread waits for | 5.2, 5.4 |
| 9 Tests started through the shell | a guard on the classpath of every test JVM of the user | 5.2 |
| 10 Validation bound to one edit tool | a snapshot of the files, checked after every shell command; 15–20% of the changes in the runs came through the shell | 5.2, 4.2 |
| 11 Nesting against indentation | a note, never a change | 5.2, 5.4 |
| 12 Idiom rules fed back | tested in single requests only | 7.5 |
| 13 Edit benchmark | 40 items × six interfaces; a harness-built edit mode was not built | 7.4 |
| 14 Open questions | REPL tool against shell: usage measured; persistent REPL against file-and-test loop: compared as arms; constrained decoding: not studied (it collides with thinking on this server) | 7.1, 2 |

### 6.7 Reuse candidates

| Component | Use | Licence and form as recorded | Caveats recorded |
|---|---|---|---|
| clj-kondo | lint gate; analysis data for outline, definitions, callers | EPL-1.0; native binary, also a Babashka pod (02 §6.7, §11.1) | exit code 3 means any error-level finding; structural damage often appears only as a warning; 7–9 ms per file and 0.5–1.9 s per source tree [own run] (02 §9.4, App. A.1) |
| edamame | reader with delimiter diagnostics | bundled in Babashka; EPL-1.0 (Maven metadata of the copy in the sandbox) (02 §10.1) | the `:edamame/opened-delimiter` test does not cover odd-arity maps, `::`, duplicate set keys or broken regexes, and treats an unterminated string as a delimiter error [own run] (02 §1.5) |
| rewrite-clj | layout-preserving parse and zippers | bundled in Babashka; used by clojure-mcp (1.1.47), Psi and `clj-replace.bb`; MIT (Maven metadata of the copy in the sandbox) (02 §1.4, §5.1, §6.2, §10.1) | forms whose `sexpr` throws (reader conditionals, `#_`) cannot be matched by value (02 §5.1); value matching dropped comments and metadata in clj-native-agent (02 §7.2.3) |
| Parinfer variants | Indent Mode repair | Java port `org.clojars.oakes/parinfer 0.4.0`, npm `parinfer`, parinferish 0.8.0 (pure Clojure; "Public Domain" per its Maven metadata), `parinfer-rust` (binary); licences of the Java and npm ports and of `parinfer-rust` not recorded; clj-parinferish: MIT, JVM (02 §1.5, §2.2, §6.3) | trusts indentation; parinferish is not among Babashka's built-ins and loads from source (02 §6 headline findings, App. A.1); clj-parinferish's speed claims are its author's (02 §6.3) |
| parmezan | reader-guided repair | MIT per README, no licence file; 47 lines (02 §11.1, App. B.2) | ignores indentation; balanced-but-wrong results in 02's four cases (re-implementation) (02 App. A.2) |
| neorepl `repair.clj` | repair scoped to unbalanced top-level forms | EPL-1.0; Babashka; no dependencies (02 §10.1, §11.2) | project two months old; trusts indentation |
| kmet-agent `clj_edit.clj` | form edit, s-expression replace, repair | EPL-2.0; Babashka; needs parinferish and cljfmt (02 §10.1) | no published evaluation (02 §11.2) |
| clojure-mcp-light `delimiter_repair.clj`, `cljfmt_scope.clj` | repair wrapper; formatting of changed top-level forms only | EPL-2.0 (02 §2.5) | 02 calls its repair policy the older "always Parinfer" one (02 §11.2) |
| nREPL and clients | REPL transport | nrepl/nrepl 1.8.0, licence not recorded; Babashka ≥ 1.13.221 bundles its client namespaces; neorepl EPL-1.0; `clj-nrepl-eval` EPL-2.0 (02 §6.2, §9.6, §10.1) | unreleased nREPL changes (#512 sessions closed with the connection, #501 output quotas, #517 stop at first exception) affect CLI-per-call designs (02 §9.6) |
| tools.namespace, clj-reload | reload of changed namespaces | not assessed: usage mentions only (neorepl `reload --with tools.namespace`; clj-reload as a project helper in guidance files); licences not covered by the source reports (02 §6.2, §7.1) | nextdoc/ai-tools uses its own tools.namespace tracker so that it "never mutates the REPL's global refresh-dirs" (02 §6.2) |
| nextdoc/ai-tools | test runs with filtered stack frames, exit codes 0/1/2 | README says EPL-1.0, no LICENSE file; Babashka tasks (02 §10.1) | reached only through its own task (`bb nrepl:test`) (02 §6.2) |
| cljfmt, zprint | formatting | cljfmt 0.16.6 EPL-1.0; zprint 1.3.0 MIT, native binary (02 §6.7) | zprint re-lays out each form; larger diffs are 02's assessment, not measured |
| Splint | idiom rules with suggested replacement (`alt`) | MPL-2.0; Babashka ≥ 1.12.205 or JVM (02 §6.7) | autocorrect "removes all comments and uneval blocks"; start-up on Babashka not measured (02 §11.2) |
| ClojureDocs export | examples per var | JSON, 3.7 MB; examples CC0 (02 §9.7, §10.1) | the EDN mirror is frozen since 2024-12; needs a per-symbol index |
| Hosts: Pi, ECA | interception points | ECA Apache-2.0 (02 §10.1); Pi MIT (package metadata of the installed 1.9.1) | ECA needs native function calling and its modules must shell out (02 §10.1) |
| Design only | ideas, not code | Backseat Driver (MIT, VS Code-bound): lint delta, refuse-with-suggestion; cl-harness (MIT, Common Lisp): harness-built edit calls; dpsutton/repl-mcp (no licence): eval contract; samizdat, dirge (GPL-3.0): repair-or-refuse gate (02 §10.1, §11.2) | licence or runtime prevents embedding |

Report 02 names clj-kondo the "core dependency" and kmet-agent's `clj_edit.clj` the "best reusable edit engine on Babashka", and advises taking brepl's "simulate whole file" and "reload after edit" ideas but "not silent repair" (02 §11.2). For evaluation material it lists the Exercism Clojure track (101 exercises, MIT), MultiPL-E after prompt repair, the nibzard evaluator (Apache-2.0) and the Longtail-SWE Clojure subset, whose evaluator needs Docker (02 §10.1). Several tools named in the commissioning brief are not covered by the source reports beyond passing mentions: tools.reader, tools.analyzer, Orchard, Compliment, clj-refactor, refactor-nrepl, Kaocha, the Cognitect test-runner, Malli, clojure.spec, test.check, Specter, Meander, DataScript and Datalevin. Portal and Reveal are recorded as having no agent interface, and FlowStorm's MCP plugin as a dead prototype beside a maintained prompt file (02 §6 headline findings).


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


### 7.2 How accurate is the delimiter repair?

A repair that produces readable code with a different structure is worse than no repair: it converts a loud error into a quiet one. Prior work has no measurement of how often that happens (Section 6.6, gap 1), so it was measured twice — on synthetic damage with known ground truth, and on the errors the model actually made.

**Synthetic damage** (`bench/scripts/repair_bench.clj`; no model; log `results/logs/repair-bench-v4.log`). 400 source files of 30–600 lines sampled from 20 open-source Clojure projects; into a random form of each, eight kinds of delimiter damage were injected (3,152 damaged files, of which 3,047 no longer read); the repaired text is compared with the original token by token. Four policies:

| injected error | unreadable | **formwork** (trail-only inference, per form, ≤2 lines) exact / wrong / refused | Indent Mode over the whole file (parinferish) | closers at the end of the file only |
|---|---|---|---|---|
| last closer dropped | 400 | **400 / 0 / 0** | 394 / 6 / 0 | 66 / 0 / 334 |
| two last closers dropped | 390 | **390 / 0 / 0** | 384 / 6 / 0 | 68 / 0 / 322 |
| inner closer dropped | 387 | **386 / 0 / 1** | 381 / 6 / 0 | 0 / 17 / 370 |
| extra closer at the end | 400 | **400 / 0 / 0** | 394 / 6 / 0 | 76 / 0 / 324 |
| extra inner closer | 386 | **386 / 0 / 0** | 380 / 6 / 0 | 0 / 21 / 365 |
| wrong closer type | 400 | **400 / 0 / 0** | 394 / 6 / 0 | 0 / 0 / 400 |
| closer moved to another line | 286 | **286 / 0 / 0** | 283 / 3 / 0 | 0 / 0 / 286 |
| *all closer errors* | 2,649 | **2,648 / 0 / 1** | 2,610 / 39 / 0 | 210 / 38 / 2,401 |
| opener dropped | 398 | 0 / 357 / 41 | 0 / 369 / 29 | 0 / 26 / 372 |

[M] What the numbers say:

- For every kind of error in *closing* delimiters the repair restored exactly the original structure in 2,648 of 2,649 cases and was never wrong. The 105 further cases in which a moved closer left the file readable but mis-nested were all flagged by the nesting note.
- A dropped *opening* delimiter cannot be restored by a policy that only touches closers: 90% of those cases come back readable and different. Structurally they are indistinguishable from an extra closer. This is the residual risk of the approach, and the reason every repair is shown to the model.
- Inferring over the whole file instead of over the forms that fail to read is wrong on every damaged copy of the six files whose healthy formatting the inference would also change. Scoping the repair to unreadable forms removes that failure class at no cost.
- The policy several recent tools retreated to — append or trim closers at the end of the file only — repairs 8% of closer errors and refuses the rest; where it does act on an inner error it is wrong (38 cases).
- The two-line limit costs no exact repair (exact repairs change one line in 2,362 cases and two in 286) and stops five wrong ones. Repair time: median 5 ms, 95th percentile 17 ms per file.

**The model's own errors** [M] (`results/repair-audit/`; `bench/scripts/repair_audit.py` lists every logged repair with the text the model wrote before it). In the 120 runs of the five configurations with repair on the standalone tasks (Section 7.1) the repair acted 67 times, in 37 runs: 43 times after `edit`, 9 after `write`, 7 on code passed to the form tool, 6 after a shell command that changed a file (`sed`, a Python one-liner) and 2 on code sent for evaluation. 58 of the 67 change a single closer on a single line (32 added, 26 removed); four change two lines, two change three. Every one was read against the model's text and its stated intention.

| | repairs | structure the model meant | another structure |
|---|---|---|---|
| one closer added | 32 | 32 | 0 |
| one closer removed | 26 | 23 | 3 |
| several closers on one line; `)` for `]` | 3 | 3 | 0 |
| two or three lines | 6 | 5 | 1 |
| **all** | **67** | **63** | **4** |

- **63 of 67 restore what the model meant.** In each, the next line decides the nesting without doubt: the next top-level form at column 0, a sibling at the same indentation, the body of a `let` after its binding vector. The typical case is a run of five to ten closing parentheses at the end of a `letfn`, `lazy-seq`, `let`, `if` chain, miscounted by one. The miscount is stable: in five places the model sent the same wrong count for the same line two or three times in a row.
- **4 of 67 produce a structure the model did not mean, and none of the four is a miscounted closer:**
  - a function spec in `letfn` written without its opening parenthesis — the blind spot the synthetic benchmark predicts;
  - a surplus opening bracket, written three times in one file (`(letfn [[step (fn step …`), which the repair balanced instead of removing;
  - an edit that replaced the header line of a test and did not write it back: the old body, still indented, was joined to the new test before it;
  - a map literal closed twice, with entries between the two closers: text that contradicts itself.

  In all 67 cases the repaired text is exactly what the indentation says; in these four the indentation was itself the product of a mistake elsewhere in the text.
- **What the four cost.** In three, the same tool result carried the real defect (the linter: "Too many arguments to def", "Function arguments should be wrapped in vector"; the automatic test run: "Syntax error macroexpanding letfn"). In the fourth, the joined tests, the result was valid code and only the repair note pointed at the line. The model noticed every one in its next turn ("My edit was malformed", "I made it muddled", "The auto-fix mangled the parens") and needed two to four turns to reach the structure it wanted, twelve turns together; without the repair each text would have been unreadable and needed at least one correcting turn as well. None of the four structures is in a final file. Three of the four runs passed; the fourth failed a hidden concurrency test that has nothing to do with the repaired file.
- **The direction matters.** Every added closer was right. Three of the four wrong repairs removed a closer, which is exactly where "one closer too many" and "one opener too few" look the same. [J] A note about a removed closer could say so; the wording was not changed while the evaluation ran.
- **The price of being told.** After an edit that carried a repair note, the model's next action on that file is to read it in 28 of 52 cases (54%), against 59 of 699 (8%) after an edit without one. A repair therefore costs about half a turn of re-reading — about a quarter of a turn per run at the observed rate of repairs. The baseline spends 2.3 turns per run on files that do not read, the arms with repair 0.4 (Section 7.1).

**On the larger project** [M] (`results/repair-audit/storefront-80-repairs.md`). The 80 repairs of the storefront development runs (E17; in 46 of the 72 runs with checks: 57 after `edit`, 15 on code sent for evaluation, 5 after `write`, 3 after a shell command; 49 of them in test files) were read the same way, this time by a reader that had the traces and not this report; all eight of its negative verdicts and ten of the positive ones were then re-read by the supervisor, and none was changed.

| | repairs | structure the model meant | another structure |
|---|---|---|---|
| one closer added | 27 | 25 | 2 |
| one closer removed | 39 | 36 | 3 |
| several changes, or one closer exchanged for another | 14 | 11 | 3 |
| **all** | **80** | **72** | **8** |

- **72 of 80 restore what the model meant** — again miscounted closers at the end of a line. Test files are where it happens most (49 of the 80 repairs): a line there often ends five to eight nested `deftest`, `let`, `testing` and `is` forms at once.
- **The eight others are, again, not miscounts:**
  - four follow an edit whose old text included a line that opens a form — a `testing` header, `(is (= {…`, a `defn-` header, a `let` line — and whose new text did not write it back; the repair removed the closer that had lost its opener;
  - one opening parenthesis missing in code sent to the REPL (`[= a b)]`, evaluated as a vector that starts with the function `=`);
  - one new `(testing "…"` header with the forms it should contain left at their old indentation, which the repair closed empty;
  - one argument indented two columns too deep, which the repair therefore kept inside the function before it;
  - one file assembled with `echo`, `tail` and `sed` that was nonsense before the repair touched it.
- **What they cost.** All eight runs passed, and none of the eight structures is in a final diff. In seven cases the model had the structure it wanted after one to three turns, thirteen turns together; in the eighth, the evaluation, it noticed the note, read the answer off the printed values and moved on. Five results carried a second signal with the repair (a lint error, code that no longer loads, a failing test). Two did not, because the repaired code was valid: an empty `testing` form, and — the case the risk table of Section 12.3 describes — an assertion that disappeared while the tests stayed green: "all 76 pass (373 assertions)" where the run before had 374. The model caught it because the note printed the two lines that were changed ("Oops, that was a bad edit — I intended to insert a new testing block, not delete").
- **A right repair can be disputed.** In one run the model believed that the closing parenthesis after a namespace docstring belonged there, with the `(:require …)` after it. The repair removed it; the model put it back four times, by edit, by rewriting the file and by `sed`, and spent about ten of the run's 35 turns inspecting the file ("The file is genuinely missing `)`. But the tests pass??") before it compared with an existing namespace and concluded: "The auto-fix was actually correct, and the version I manually added was the broken one." The run passed. The note says what was changed, not which form the closer would have ended too early.
- **Direction.** On this project the asymmetry of the standalone tasks is weaker: 2 of 27 added closers and 3 of 39 removed ones were wrong.

**On the held-out tasks** [M] (`results/repair-audit/heldout-26-repairs.md`). The 26 repairs of the held-out runs (E18; in 11 of the 24 runs with checks, all of which passed) were read the same way: by an independent reader first, then both repairs it judged wrong, the three it reported as disputed and one more by the supervisor, without a change of verdict. 24 gave the structure the model meant; 22 of the 26 are in test files.

- *Wrong, the known kind:* an edit used the line that opens a `deftest` as its old text and did not write it back; the repair kept the preceding `deftest` open and the orphaned body became part of it. The model saw it in the next turn; two turns.
- *Wrong, a new kind:* the model had indented the second operand of a comparison into the vector before it, and closed it there, so that `=` had one operand and the assertion was always true. It then added the missing `]` in the right place and left the stray one behind. The file was unbalanced, the indentation still said "inside the vector", and the repair removed the `]` the model had just added. The linter's warning about the comparison was not new and was not repeated. The model called the repair unreliable, found the empty assertion by itself and rewrote the test; two turns.
- *Right and disputed:* three repairs ("the auto-fix is adding `]` in a wrong way"), six or seven turns of reading, counting and test runs; none was undone.
- *Looking again:* after 20 of the 26 repairs the model looked at the file in its next turn (11 times with the read tool, 9 times through the shell, 4 of those in one command with a test or lint run), although the note prints the changed line. Over all 149 changes by edit, write or shell command that carried a repair in the four experiments it is 83 (56%; between 41% and 77% by experiment), against 116 of 1,458 changes without a repair (8%), counted the same way (`bench/scripts/look_after_change.py`).

**The three task sets together:** 173 repairs in 216 runs with checks; 159 gave the structure the model meant (92%; 63 of 67, 72 of 80, 24 of 26); fourteen did not, and six of the fourteen follow an edit that deleted a line that opens a form. None of the fourteen is in final code; together they cost 29 turns.

**Would refusing help?** [M, offline replay on the repairs above; `bench/scripts/repair_rule_replay.py`] The obvious rule — do not repair when the edit that left the file unreadable deleted a line that opens a form — was replayed on the 125 repairs made after an exact-text edit (114 right, 11 wrong), where the old and the new text are known. In its plain form (the edit took away more opening than closing delimiters, and a line of the old text that opens a form has no identical line in the new text) it would have refused 7 of the 11 wrong repairs and 19 of the 114 right ones; a stricter form (no line of the new text even starts like the deleted one) 4 and 10. The model also drops a wrapping form on purpose and forgets its closer, and from the text alone that looks the same. With a refusal costing at least a turn and a wrong repair about two, refusing does not pay. [H] What the same signature can do at no cost is add a sentence to the note ("your edit removed the line `(let [app …]`"), and a note for a removed closer can name the form it would have ended. Neither was changed while the evaluation ran; the read repairs are the regression set for both.

**When the repair undoes the edit** [M, offline replay; `bench/scripts/repair_undo_replay.py`]. The new kind of wrong repair suggests another rule: if the repair would put back exactly what the edit changed, the model and the indentation disagree, and the tool should not win silently. Of the 125 repairs that followed an exact-text edit, four are exact reversals of the edit: the case above, and three in which the reading had found the repair right — twice the model had deleted closers by miscount, once it had deliberately put back a parenthesis that an earlier repair had removed (the run that disputed a right repair for ten turns). Refusing would have been right once in four. [H] What the four share is that the model does not expect the result. For this situation the note should say that the edit changed nothing but delimiters and was reverted, and name the line whose indentation contradicts it.

Earlier engines, for the record:

- Single-shot generations (E01, thinking off): 8 unreadable generations repaired by the first engine — 3 then passed their tests, 4 were structurally right but failed for unrelated reasons, 1 was balanced but wrong: the model had written `'['` for a character literal, so the reader's error was far from the cause. This case led to the rule that refuses to repair text containing such foreign literals.
- Development runs with the first engine (E04–E07): one wrong repair in a failing run — a closing bracket moved out of the *middle* of a line by the Indent Mode port in use, which re-parents on any deeper-indented continuation line. The model noticed at once (the note showed the lines) and needed four turns to undo it. This led to the engine described in Section 5.3, which never moves a mid-line closer.

**Conclusion.** [M] Indentation-based repair restricted to line-end closers of unreadable forms is exact for closer errors and blind to errors that are not about closers; on the model's own errors it was right 159 times in 173 (63 of 67 on the standalone tasks, 72 of 80 on the development tasks of the larger project, 24 of 26 on its held-out tasks). The fourteen other cases cost 29 turns in 216 runs, and none reached final code. [J] That makes it safe enough to apply automatically *provided the change is shown*: in three of the fourteen the repaired code was valid and the tests green, and the note with the changed lines was the only thing that told the model; an unannounced repair would have turned those into the quiet errors this section started with.

[M] A repair is not free even when it is right. The model looks at the file again after more than half of them (56%, against 8% after a change without a repair), and it disputed four right repairs in 216 runs, at a cost of ten turns in one run and six or seven turns together in the three others. On the held-out tasks the turns connected with repairs (looking again, disputes, recovery from the two wrong ones) come to between 22 and 26 in 24 runs, against 37 turns on unreadable files saved in comparison with the baseline (Section 7.8). [J] The repair moves the cost of a delimiter slip from several turns later to about one turn now; the remaining turn is the price of the model's justified habit of checking what was done to its text, and a note that explains more is the way to lower it.


## 7.3 Inference settings: thinking, sampling, context

The brief lists sixteen inference settings to examine (§17). The key gives access to requests only, so the settings fall into three groups: varied in an experiment, measured once, and out of reach.

| Setting | What was done | Where |
|---|---|---|
| Reasoning settings | varied: off / low / high (default), single shot and agentic, with and without tooling | E01, E09, E16 below |
| Temperature, top-p, top-k, presence penalty | varied with thinking off (the case where the server's defaults differ from the model card) | E19, E09c below |
| Context length, "effective" context | probed by adding up to the whole project to a one-request edit task | E20 below |
| Few-shot examples, prompt content | varied for idiom (skill text, examples) | 7.5 |
| Native function calling, tool-call parsing | measured: 3,040 tool calls in the three agentic experiments on the standalone tasks (168 runs), none malformed, none emitted as text; six calls refused by the harness, all for a file path outside the project | section 4 |
| Maximum output tokens | measured: limit 16,384 per response as in the supplied configuration; none of the 2,703 responses in those runs was cut off; the longest was 8,645 tokens | — |
| Prefix caching | measured: works per conversation, survives a few interleaved conversations, is switched off by `seed`, and is lost when too many conversations share the single slot | section 2, appendix on method |
| Structured output, grammar-constrained decoding | measured once: JSON schema and GBNF grammars are accepted; with thinking on, the grammar is applied to the thinking block and the visible answer stays empty, so constrained output needs thinking off. Not used further: tool calls were already well-formed without it | section 2 |
| Stop conditions | not varied; every agent turn ends in tool calls or a final answer | — |
| Prompt template | fixed by the server (Qwen chat template; the effort setting is written into the first system block by the template) | section 2 |
| Quantization alternatives, context size, parallel slots, speculative decoding | **out of reach**: one model file (a 3-bit dynamic quantization) is loaded with one slot; changing any of it needs the management interface, which the key does not open | section 12 |

### Thinking, single shot (E01)

161 HumanEval problems in Clojure (MultiPL-E, with 71 unreadable prompts repaired), one request each, no tools, hidden tests in a fresh JVM.

| Effort | Pass | 95% interval | Output tokens per problem | of which thinking | Unreadable code |
|---|---|---|---|---|---|
| none (thinking off) | 100 / 161 = 62.1% | 54–69 | 250 | 0 | 11 |
| low | 129 / 161 = 80.1% | 73–86 | 584 | 347 | 1 |
| high (server default) | 133 / 161 = 82.6% | 76–88 | 942 | 695 | 2 |

Thinking is worth 18 points (39 problems gained, 10 lost; p < 0.0001). `high` over `low` costs 61% more output tokens for a difference that cannot be told from noise (21 gained, 17 lost; p = 0.63). Unreadable code is a thinking-off phenomenon in single functions: 6.8% of the answers without thinking, about 1% with.

### Sampling with thinking off (E19)

A seeded probe showed that the server keeps its thinking-mode sampling (temperature 1.0, top-p 0.95, top-k 20) when thinking is switched off; the model card recommends other values for that mode (temperature 0.7, top-p 0.8, and a presence penalty of 1.5). Same 161 problems, one sample each:

| Variant (thinking off) | Pass | 95% interval | Unreadable | Compile errors |
|---|---|---|---|---|
| server default — E01's run | 100 = 62.1% | 54–69 | 11 | 4 |
| server default — repeated | 107 = 66.5% | 59–73 | 4 | 8 |
| temperature 0.7, top-p 0.8 | 114 = 70.8% | 63–77 | 4 | 3 |
| the same with presence penalty 1.5 | 112 = 69.6% | 62–76 | 8 | 4 |
| *for scale:* low effort, default sampling | 129 = 80.1% | 73–86 | 1 | 3 |
| low effort, temperature 0.6 (what the predecessor model's card recommends for precise coding with thinking on; this model's card gives only 1.0) | 135 = 83.9% | 77–89 | 1 | 1 |

Two runs with identical settings differ by 7 problems, with 45 of 161 problems changing sides (26 against 19; p = 0.37). That is the noise floor of this benchmark at one sample per problem within a few hours — a later experiment found a larger difference, eleven points, between early and late runs of an identical request on the same day (Section 7.5) — and the sampling variants lie inside it: against the repeated default run, temperature 0.7 gains 26 and loses 19 (p = 0.37), with the presence penalty 24 against 19 (p = 0.54). Pooled, the two default runs pass 64.3% and the two lower-temperature runs 70.2% — a difference of about 6 points in the expected direction that this design cannot confirm. Every thinking-off variant stays far below `low` (p < 0.03 for each). With thinking at low effort, lowering the temperature from the server's 1.0 to 0.6 changes 30 problems, 18 for the better and 12 for the worse (p = 0.36): again inside the noise.

**Reading** [J]. Sampling settings are a second-order lever here: the best case is a third of what switching thinking from off to low brings, at no cost in tokens. Worth setting (it costs nothing), not worth tuning.

### Do the non-thinking sampling settings hurt exact-text edits? (E09c)

A presence penalty discourages repeating tokens, and an exact-text edit consists of repeating text. The 40 edit items of Section 7.4, thinking off, one request per trial:

| Interface | Default sampling | Temperature 0.7 | Temperature 0.7 + presence penalty 1.5 |
|---|---|---|---|
| `edit` (exact text): pass of 40 | 28 | 28 | 26 |
| `edit`: old text not found | 0 | 0 | 1 |
| `write` (whole file): pass of 40 | 38 | 38 | 37 |
| Output tokens per trial, `edit` / `write` | 150 / 1,756 | 155 / 1,802 | 146 / 1,760 |

No difference is distinguishable (discordant pairs 1 / 1, 4 / 2 and 1 / 0). The presence penalty produced the only mismatch of old text in 120 thinking-off `edit` trials — the suspected mechanism exists and is rare.

The same data answers a question of the brief's taxonomy, "lost comments or metadata": the 80 whole-file rewrites were compared with the original files outside the top-level forms the change concerns. Of 9,824 non-blank lines there (86 comment lines, 1,964 docstring lines) **none was changed, dropped or re-indented**. Whole-file rewriting is expensive (twelve times the output tokens of an exact-text edit) but, on files up to 287 lines, not lossy.

By the rule fixed beforehand (highest single-shot pass count among the thinking-off variants, provided exact-text edits do not suffer), the thinking-off arms of the next experiment use temperature 0.7 and top-p 0.8 without the presence penalty.

### Can tooling substitute for thinking? (E16)

**Design.** The baseline and the arm with checks (`check`), each at low effort and with thinking switched off (sampling as chosen above), on the eight standalone tasks, two runs each: 64 runs, interleaved. The default-effort rows are the 24 runs per arm of 7.1, made earlier the same day; they are a reference, not part of the interleaving.

*All 64 runs of the design are recorded (tables generated at 19:42 from `results/e16-effort/`).*

| Configuration | Runs | Passed | 95% interval | Turns per run | Output tokens per run: mean (median) | Output tokens per pass (all runs ÷ passes) | Compute s per run: mean (median) | of which tools | Passes per million output tokens | Passes per compute hour | Runs ended by a limit |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `e16-effort:conv@low` | 16 | 12 (75%) | 51–90 | 17.5 | 6,163 (4,704) | 8,218 | 69 (25) | 57% | 122 | 39 | 1 |
| `e16-effort:check@low` | 16 | 14 (88%) | 64–97 | 13.9 | 5,832 (3,756) | 6,665 | 76 (22) | 63% | 150 | 42 | 1 |
| `e16-effort:conv@none_t07` | 16 | 13 (81%) | 57–93 | 18.2 | 4,943 (2,804) | 6,084 | 55 (19) | 59% | 164 | 54 | 1 |
| `e16-effort:check@none_t07` | 16 | 12 (75%) | 51–90 | 16.4 | 4,927 (3,763) | 6,570 | 38 (22) | 42% | 152 | 72 | 0 |
| `conv@high` | 24 | 20 (83%) | 64–93 | 17.7 | 7,230 (4,097) | 8,676 | 101 (27) | 65% | 115 | 30 | 1 |
| `check@high` | 24 | 23 (96%) | 80–99 | 16.6 | 7,749 (4,325) | 8,085 | 101 (25) | 61% | 124 | 34 | 1 |

`check` against `conv` at low effort, and with thinking off:

*8 shared tasks; e16-effort:conv@low n=16, e16-effort:check@low n=16*

| Measure | `conv@low` | `check@low` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 75.0% | 87.5% | +12.5 points [−24.6, +49.6] | 0.64 |
| Turns per run | 17.5 | 13.9 | −3.63 (−21%) [−7.31, +0.06] | 0.15 |
| Output tokens per run | 6,163 | 5,832 | −331 (−5%) [−1,701, +1,038] | 0.71 |
| Compute seconds per run | 68.6 | 75.5 | +6.96 (+10%) [−19.4, +33.3] | 0.95 |
| of which in tools | 39.4 | 47.5 | +8.06 (+20%) [−12.3, +28.4] | 0.83 |
| Turns repairing an unreadable file | 3.31 | 0.75 | −2.56 (−77%) [−7.06, +1.94] | 0.24 |
| Turns on compile errors | 1.13 | 0.31 | −0.81 (−72%) [−1.86, +0.23] |  |
| Largest prompt, tokens | 10,063 | 9,554 | −509 (−5%) [−1,974, +956] |  |
| Prompt tokens per run, summed over requests | 140,041 | 109,860 | −30,181 (−22%) [−63,126, +2,763] |  |

*8 shared tasks; e16-effort:conv@none_t07 n=16, e16-effort:check@none_t07 n=16*

| Measure | `conv@none_t07` | `check@none_t07` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 81.3% | 75.0% | −6.2 points [−33.0, +20.5] | 1.0 |
| Turns per run | 18.2 | 16.4 | −1.81 (−10%) [−7.01, +3.39] | 0.43 |
| Output tokens per run | 4,943 | 4,927 | −16.0 (+0%) [−1,820, +1,788] | 0.98 |
| Compute seconds per run | 54.6 | 37.7 | −16.9 (−31%) [−47.4, +13.6] | 0.45 |
| of which in tools | 32.5 | 15.8 | −16.7 (−51%) [−42.6, +9.25] | 0.37 |
| Turns repairing an unreadable file | 1.81 | 0.19 | −1.63 (−90%) [−3.68, +0.43] | 0.076 |
| Turns on compile errors | 1.25 | 1.19 | −0.06 (−5%) [−1.55, +1.43] |  |
| Largest prompt, tokens | 10,873 | 10,990 | +118 (+1%) [−3,327, +3,562] |  |
| Prompt tokens per run, summed over requests | 137,971 | 119,259 | −18,712 (−14%) [−89,351, +51,927] |  |

Each arm against its own default-effort runs:

*8 shared tasks; e08-st:conv n=24, e16-effort:conv@low n=16, e16-effort:conv@none_t07 n=16*

| Difference from `conv` | `conv@low` | `conv@none_t07` |
|---|---|---|
| Passed | −8.3 points, p = 0.66 | −2.1 points, p = 1.0 |
| Turns per run | −1%, p = 0.95 | +3%, p = 0.85 |
| Output tokens per run | −15%, p = 0.31 | **−32%, p = 0.036** |
| Compute seconds per run | −32%, p = 0.32 | −46%, p = 0.17 |
| of which in tools | −40%, p = 0.38 | −51%, p = 0.26 |
| Turns repairing an unreadable file | +62%, p = 0.57 | −11%, p = 0.87 |
| Turns on compile errors | −33% | −25% |
| Largest prompt, tokens | −20% | −13% |
| Prompt tokens per run, summed over requests | −17% | −18% |

| Mean over tasks | `conv` | `conv@low` | `conv@none_t07` |
|---|---|---|---|
| Passed | 83.3% | 75.0% | 81.3% |
| Turns per run | 17.7 | 17.5 | 18.2 |
| Output tokens per run | 7,230 | 6,163 | 4,943 |
| Compute seconds per run | 101 | 68.6 | 54.6 |
| of which in tools | 65.9 | 39.4 | 32.5 |
| Turns repairing an unreadable file | 2.04 | 3.31 | 1.81 |
| Turns on compile errors | 1.67 | 1.13 | 1.25 |
| Largest prompt, tokens | 12,555 | 10,063 | 10,873 |
| Prompt tokens per run, summed over requests | 169,177 | 140,041 | 137,971 |

*8 shared tasks; e08-st:check n=24, e16-effort:check@low n=16, e16-effort:check@none_t07 n=16*

| Difference from `check` | `check@low` | `check@none_t07` |
|---|---|---|
| Passed | −8.3 points, p = 0.57 | −20.8 points, p = 0.14 |
| Turns per run | −17%, p = 0.17 | −2%, p = 0.93 |
| Output tokens per run | −25%, p = 0.060 | −36%, p = 0.080 |
| Compute seconds per run | −25%, p = 0.59 | −63%, p = 0.21 |
| of which in tools | −23%, p = 0.71 | −75%, p = 0.28 |
| Turns repairing an unreadable file | −25%, p = 0.72 | −81%, p = 0.26 |
| Turns on compile errors | −53% | +78% |
| Largest prompt, tokens | **−23%** | −12% |
| Prompt tokens per run, summed over requests | −39% | −33% |

| Mean over tasks | `check` | `check@low` | `check@none_t07` |
|---|---|---|---|
| Passed | 95.8% | 87.5% | 75.0% |
| Turns per run | 16.6 | 13.9 | 16.4 |
| Output tokens per run | 7,749 | 5,832 | 4,927 |
| Compute seconds per run | 101 | 75.5 | 37.7 |
| of which in tools | 61.9 | 47.5 | 15.8 |
| Turns repairing an unreadable file | 1.00 | 0.75 | 0.19 |
| Turns on compile errors | 0.67 | 0.31 | 1.19 |
| Largest prompt, tokens | 12,474 | 9,554 | 10,990 |
| Prompt tokens per run, summed over requests | 179,008 | 109,860 | 119,259 |

By task:

| Task | `conv@low` | `check@low` | `conv@none_t07` | `check@none_t07` |
|---|---|---|---|---|
| st-01-lazy-import | 2/2 (13) | **1/2 (6)** | **1/2 (12)** | 2/2 (14) |
| st-02-cache-once | **1/2 (24)** | 2/2 (18) | 2/2 (32) | **1/2 (28)** |
| st-03-macro-retry | 2/2 (16) | 2/2 (16) | 2/2 (12) | 2/2 (22) |
| st-04-lazy-streams | **0/2 (33)** | 2/2 (30) | **1/2 (26)** | **1/2 (21)** |
| st-05-debug-sales | 2/2 (11) | 2/2 (14) | 2/2 (18) | 2/2 (12) |
| st-06-rename-ns | 2/2 (8) | 2/2 (6) | 2/2 (10) | 2/2 (12) |
| st-07-simplify-logstats | 2/2 (8) | 2/2 (4) | 2/2 (10) | **1/2 (9)** |
| st-08-rules-operators | **1/2 (26)** | **1/2 (16)** | **1/2 (24)** | **1/2 (14)** |
| **all** | **12/16** | **14/16** | **13/16** | **12/16** |

*Cells: runs passed / runs, and in parentheses the mean number of turns; bold where a run failed.*

*13 of 64 runs failed the hidden tests.*

| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |
|---|---|---|---|---|---|---|---|
| st-01-lazy-import | `check@low` | 1 | finished | 6 | 1,540 | 2 failures, 0 errors in 21 assertions | `import-duplicate-ids-within-one-file` |
| st-01-lazy-import | `conv@none_t07` | 1 | finished | 11 | 1,814 | 2 failures, 0 errors in 21 assertions | `import-duplicate-ids-within-one-file` |
| st-02-cache-once | `check@none_t07` | 1 | finished | 33 | 14,512 | 2 failures, 0 errors in 79 assertions | `invalidate-forces-reload` |
| st-02-cache-once | `conv@low` | 1 | max-turns | 40 | 17,048 | 6 failures, 0 errors in 49 assertions | `loader-runs-once-under-contention`, `waiters-get-the-in-flight-result` |
| st-04-lazy-streams | `check@none_t07` | 2 | finished | 16 | 4,252 | 1 failures, 1 errors in 39 assertions | `dedupe-by-test` |
| st-04-lazy-streams | `conv@low` | 1 | finished | 40 | 19,738 | 2 failures, 0 errors in 54 assertions | `dedupe-by-test` |
| st-04-lazy-streams | `conv@low` | 2 | finished | 26 | 11,448 | 0 failures, 1 errors in 39 assertions | `moving-average-test` |
| st-04-lazy-streams | `conv@none_t07` | 1 | finished | 18 | 4,203 | 1 failures, 0 errors in 39 assertions | `dedupe-by-test` |
| st-07-simplify-logstats | `check@none_t07` | 2 | finished | 6 | 1,782 | 2 failures, 0 errors in 35 assertions | `top-users-behaviour` |
| st-08-rules-operators | `check@low` | 2 | finished | 15 | 5,476 | 3 failures, 0 errors in 62 assertions | `describe-and-explain` |
| st-08-rules-operators | `check@none_t07` | 1 | finished | 12 | 4,209 | 3 failures, 0 errors in 62 assertions | `describe-and-explain` |
| st-08-rules-operators | `conv@low` | 1 | finished | 28 | 6,766 | 1 failures, 0 errors in 62 assertions | `validate-new-operators` |
| st-08-rules-operators | `conv@none_t07` | 2 | finished | 21 | 6,727 | 3 failures, 0 errors in 62 assertions | `describe-and-explain` |

`check` against `conv` over the two reduced settings together (32 runs per arm, interleaved; added after the fact, since neither setting alone has the runs to show anything):

*8 shared tasks; conv n=32, check n=32*

| Measure | `conv` | `check` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 78.1% | 81.3% | +3.1 points [−14.3, +20.6] | 1.0 |
| Turns per run | 17.8 | 15.1 | −2.72 (−15%) [−6.39, +0.95] | 0.11 |
| Output tokens per run | 5,553 | 5,380 | −174 (−3%) [−1,327, +980] | 0.83 |
| Compute seconds per run | 61.6 | 56.6 | −4.95 (−8%) [−17.3, +7.45] | 0.83 |
| of which in tools | 35.9 | 31.6 | −4.31 (−12%) [−13.5, +4.87] | 0.83 |
| **Turns repairing an unreadable file** | **2.56** | **0.47** | **−2.09 (−82%) [−4.36, +0.17]** | **0.028** |
| Turns on compile errors | 1.19 | 0.75 | −0.44 (−37%) [−1.31, +0.43] |  |
| Largest prompt, tokens | 10,468 | 10,272 | −196 (−2%) [−2,035, +1,643] |  |
| Prompt tokens per run, summed over requests | 139,006 | 114,560 | −24,447 (−18%) [−68,268, +19,374] |  |

**Reading** [M unless marked].

- **The checks do not stand in for thinking.** At both reduced settings the arm with checks and the baseline pass about equally often: 14 and 12 of 16 at low effort, 12 and 13 of 16 with thinking off; together 26 and 25 of 32 (+3 points, interval −14 to +21). The hypothesis that tooling lets the model get by with less reasoning is not supported.
- **What the checks do, they do at every setting.** Turns on unreadable files fall from 2.6 to 0.5 per run over the two settings together (−82%, p = 0.028; −77% at low effort, −90% with thinking off, −51% at default effort in Section 7.1). This is the fourth interleaved comparison with that result, and the first at other inference settings. Turns −15% (p = 0.11), output tokens −3% (p = 0.83), compute time −8% (p = 0.83): as elsewhere, nothing established for the run as a whole.
- **What less thinking saves.** Against the default-effort runs of Section 7.1 (earlier the same day, not interleaved): low effort saves 15% of the output tokens in the baseline (p = 0.31) and 25% with the checks (p = 0.060); thinking off saves 32% (p = 0.036) and 36% (p = 0.080). The number of turns does not move (baseline 17.7, 17.5, 18.2). At default effort the model already thinks little in an agent run (median 17 tokens per response, Section 4), so there is less to save than in single requests, where low effort saved 38%.
- **What it may cost.** Passes over both arms: 43 of 48 at default effort, 26 of 32 at low effort, 25 of 32 with thinking off — eight and eleven points fewer, in the direction of the single-request result and not established here (exact tests against default effort: p = 0.33 and 0.21). The single largest difference, the arm with checks without thinking against its default-effort runs, is −21 points (permutation p = 0.14). Switching thinking off costs a single request 18 to 21 points (above); it cost these agent runs 11 points against default effort and 3 against low effort — less, as one would expect of a loop that can test what it wrote, and not established.
- **Failures** (13 of 64, each read). Twelve are finished runs in which a stated detail or an edge case is wrong, ten of them after a green run of the visible tests: the printed form of `:in` in `describe` (3 runs), `dedupe-by` on empty or `nil` input (3), duplicate ids within one file (2), and one each for cache invalidation, the order of ties after a refactoring, a window of one, and the text of one validation message. None is syntactic, and the checks cannot see any of them. Runs that finish with such an error: 3 of 48 at default effort, 5 of 32 at low effort, 7 of 32 with thinking off (default against both reduced settings: p = 0.09, exact test, not interleaved). The thirteenth is a delimiter spiral in the baseline at low effort: a test appended through the shell at turn 4 ended one `)` short; looking for the gap, the model added closers in the wrong places (at turn 16 a fourth `)` to a line that needed three, which it then counted and found right); 36 turns of reading, counting and reader experiments, the turn limit, and an implementation that never ran. It is the only run of the experiment that ended with a file that does not read.
- **A check that was not believed.** One run with checks (low effort, st-08) carried an unreadable file for eight turns. The edit had written a destructuring map with an odd number of forms, `{:keys [pass?] sub-trace}`, which the repair does not cover; the check reported it in the result of the edit, with line and column. The model took the warning for a linter's false positive ("The linter's warning might be a false positive"), went on with a restructuring, and corrected the map at turn 12. The run passed. [H] A note for a file that cannot be read and is not repaired should quote the text it stumbles on, so that it cannot be taken for an opinion.

[J] For agent work with this model the effort setting is a smaller lever than in single requests, and the trade is unattractive at both ends: low effort saves 15–25% of the output and thinking off about a third, the turns stay, and the failures that reduced effort may add are of the kind nobody notices — finished runs, green visible tests, a stated detail wrong. The default effort is the reasonable setting where correctness counts; low effort where tokens are the constraint and the tests are strong. The checks are independent of the choice.

### Does precision fall as the conversation grows? (from the agent runs)

[M] Every response of the agent runs, put in a class by the size of the prompt it answered; per class, the exact-text edits it contains and how many of them found no match because the model's copy of the file text was not exact (`scripts/context_effect.py`):

| Prompt answered | Standalone tasks, 168 runs: edits without a match | Storefront development tasks, 108 runs |
|---|---|---|
| under 8k tokens | 27 of 641 (4.2%) | 6 of 51 (11.8%) |
| 8k–16k | 10 of 208 (4.8%) | 17 of 299 (5.7%) |
| 16k–24k | 5 of 96 (5.2%) | 16 of 327 (4.9%) |
| 24k–32k | 0 of 27 | 7 of 206 (3.4%) |
| 32k–48k | 0 of 3 | 4 of 131 (3.1%) |
| 48k and more | — | 0 of 5 |

On the storefront the output per response falls from 560 tokens in the first class to 405 in the fifth, and the thinking in it from 379 to 159.

[J] Up to 48k tokens — the range these runs reach, less than half the window — the model's copying does not get less exact as the prompt grows; if anything the reverse. This is a description, not an experiment: late responses belong to the longer and harder runs and do different work from early ones. The controlled version of the question follows.

### How much context can be added before a simple edit suffers? (E20)

**Design, reduced in advance** (journal 15:05): the 40 edit items with the exact-text interface and the whole project (about 33k tokens) placed in the prompt before the file to change, at default effort and, if time allowed, with thinking off; against E09's arm without added context (36 of 40 at default effort, 28 of 40 with thinking off). Reading rule fixed in advance: "no detectable effect up to about 33k tokens" if the result is within four items of E09's.

```text
iface  effort    n    raw% +repair   95% CI(+rep)  out-tok    think     secs applyfail  outcomes
edit   high     40   67.5%   77.5%   62.5–87.7        216       61     17.0         5  {"apply-failed" 5, "pass" 31, "wrong" 4}
edit   none     40   65.0%   67.5%   52.0–79.9        175        0      7.7         1  {"apply-failed" 1, "pass" 27, "wrong" 12}

apply errors:
  edit   high   {"no-match" 5}
  edit   none   {"no-match" 1}

by edit kind (pass with repair / n):
  kind             edit     
  add-clause         8/8    
  args               3/8    
  deep-literal       6/8    
  delete             7/8    
  let-binding        6/8    
  multi-site         3/8    
  new-form           3/8    
  test-edit          8/8    
  threading          8/8    
  wrap               6/8    
```

**Reading.** [M] By the rule, the result at default effort is not "no detectable effect": 31 of 40 against 36, five items fewer, where four were allowed. With thinking off it is within the rule: 27 against 28.

- *Where the five went.* Paired by item, default effort: 6 items lost and 1 gained (p = 0.13). Four of the six were edits whose old text did not match; in all, the old text failed to match in 5 of the 40 trials with the project in the prompt (and once with thinking off) against none of the 80 trials of E09. Of those six mismatches two differ from the file only in indentation and four give text that is not in the file; none was copied from another file of the project.
- *What it cost otherwise.* Nothing visible in the output: 216 output tokens per trial against 226, the same share of reasoning. The prompt grew from 2,040 to 34,450 tokens.
- *What limits the comparison.* E09 was run between 11:34 and 13:40 and E20 at 19:32, and E14 showed, half an hour earlier, that an identical single request can differ by eleven points between such batches (Section 7.5). A difference of five items in 40 between runs made hours apart is therefore not evidence of an effect; the mismatching old text, a kind of failure absent from 80 earlier trials, is the part that is hard to explain by a batch difference alone.

[J] The careful statement: adding the whole of a 33k-token project in front of a simple edit did not leave the edit visibly intact at default effort, and it was not shown to harm it. If there is a cost, it is in copying exactly, which is what the exact-text interface depends on — a reason to keep added context small and close to the change (Section 7.9), and no reason to fear the context sizes the agent runs reached (above: no loss of exactness up to 48k tokens within runs).


### 7.4 Edit interfaces (E09, E09b)

**Question.** Structural editing is the first idea everyone has for an AI working on Lisp code: address forms instead of text, and delimiter errors become impossible. Does this model edit more reliably through a structural interface than through the text tools every harness already has?

**Set-up.** 40 edit items: one file of the storefront (25–287 lines, median 118), one precise change request, an executable check of the requested behaviour plus the project's tests. Ten kinds of change, four items each: add a clause, wrap an expression, new `let` binding, change arguments, change deep inside a literal, edit a threading pipeline, several sites, edit a test, new form, delete. The file is in the prompt; the model gets one tool and one response, and every tool call of that response is applied in order. Six interfaces × two effort levels (thinking off, default) = 480 trials.

| interface | what the model has to supply |
|---|---|
| `write` | the whole new file |
| `edit` | old text (exact, unique) and new text — the tool of Pi, Claude Code, Qwen Code, … |
| `lines` | first line, last line (the listing is numbered), new lines |
| `form` | the name of a top-level form and its complete new code |
| `sexp` | an old expression and a new one; matched structurally, whitespace-insensitive (formwork's `replace-sexp`; the same idea as clojure-mcp's `clojure_edit_replace_sexp`) |
| `patch` | a unified diff, applied with `patch -l -F3` |

"Pass raw" is the file as the calls left it; "pass" is after formwork's delimiter repair on the result, which is what an agent would experience with the feedback layer in place.

| interface | effort | pass raw | **pass** | 95% CI | output tokens | did not apply | applied, wrong |
|---|---|---|---|---|---|---|---|
| `write` | default | 40/40 | **40/40** | 91–100% | 1,862 | 0 | 0 |
| | off | 36/40 | **38/40** | 84–99% | 1,756 | 0 | 2 |
| `edit` | default | 35/40 | **36/40** | 77–96% | 226 | 0 | 4 |
| | off | 28/40 | **28/40** | 55–82% | 150 | 0 | 12 |
| `lines` | default | 30/40 | **36/40** | 77–96% | 258 | 0 | 4 |
| | off | 26/40 | **32/40** | 65–90% | 148 | 0 | 8 |
| `form` | default | 32/40 | **32/40** | 65–90% | 377 | 4 | 4 |
| | off | 29/40 | **29/40** | 57–84% | 270 | 1 | 10 |
| `patch` | default | 11/40 | **11/40** | 16–43% | 311 | 25 | 4 |
| | off | 22/40 | **24/40** | 45–74% | 216 | 10 | 6 |
| `sexp` | default | 7/40 | **9/40** | 12–38% | 225 | 30 | 1 |
| | off | 16/40 | **17/40** | 29–58% | 176 | 19 | 4 |

*E09, n = 40 per cell, one trial per item. Paired by item (exact McNemar): `edit` against `sexp` 36 vs 9 with thinking (28 items only `edit`, 1 only `sexp`; p < 0.0001) and 28 vs 17 without (p = 0.007); `edit` against `lines` and `form`: no difference at either effort (p ≥ 0.34); `write` against `edit`: 40 vs 36 (p = 0.13) with thinking, 38 vs 28 (p = 0.006) without.*

**What fails, and why** (from the recorded error of every failed trial):

1. **The structural interface fails on its arguments.** All 49 `sexp` failures to apply have the same cause: `old` is not a complete expression. In 23 it is the beginning of a form without its end; in 26 it begins in the middle of a form, so that it holds closing delimiters without their openers. The tool description says "one or more complete expressions exactly as they occur in the file"; the model selects *lines*. A structural tool turns the delimiter problem from "the result does not read" (which a repair step can fix afterwards) into "the request does not read" (which nothing can fix but another request).
2. **Unified diffs fail the same way**: 35 of 80 patches are rejected by `patch` (17 "malformed patch", 18 without any hunk it recognizes).
3. **More thinking makes both worse**: `sexp` 9/40 with thinking against 17/40 without (p = 0.04), `patch` 11/40 against 24/40 (p = 0.001). For `edit` it is the reverse (36 vs 28, p = 0.02).
4. **Exact-text `edit` never failed to apply** — 80 of 80. With the file in view, copying text exactly is something this model does reliably. In the agent runs, where the model's picture of the file can be stale, 42 of 975 `edit` calls found no match (4.3%; in 29 of the 168 runs on the standalone tasks), and none matched more than once; each costs one turn (Section 4.3, row 13).
5. **`edit`'s failures are incomplete changes, not wrong ones** [H]: without thinking the model made exactly one call in all 40 trials, and 10 of its 12 failures are on the three kinds whose changes usually span more than one place (several sites; a new form and its use; changed arguments and their callers). In 12 of all 16 `edit` failures the project's tests still pass and only the check of the requested behaviour fails. In an agent loop the model would continue in the next turn; this protocol does not let it. A follow-up that tells the model it has a single response (E09b) was stopped at 146 of 320 trials when the slot was needed for the experiments of 7.7 and 7.8, and not resumed. On the trials it has, compared with the same items here: the three interfaces that work pass 99 of 111 instead of 89 (12 items gained, 2 lost; exact McNemar p = 0.013 — an incomplete, non-random half of the design and a comparison chosen after seeing it); `edit` without thinking passes 16 of 21 instead of 13 and still makes exactly one call per trial; `sexp` is not rescued (7 of 35 against 12). The hypothesis stays open: the instruction seems to make the single response more complete, not longer.
6. **Addressing a form by name (`form`) is no better than `edit`** and costs 67–80% more output, because the whole form is rewritten; 5 calls named a form that does not exist.
7. **Line ranges (`lines`) need the repair step**: 12 of the 68 passes exist only because of it — a replaced range that drops or duplicates the closing delimiters of the form around it. With repair it is level with `edit`.
8. **Whole-file `write` is the most reliable and the most expensive**: 78 of 80, at 5–12 times the output tokens of the others on files of this size (8 times `edit` with thinking, 12 times without), and the factor grows with the file.

Repair changed the result file in 28 of the 480 trials; 20 of those pass only because of it; in no trial did a result that passed without repair fail with it.

**What follows for the design** [J].

- Keep the harness's own text tools as the edit interface. For this model they are the interface with the best ratio of reliability to output, and they are what the harness's prompt, the model's training and its users already assume.
- Put the Clojure knowledge on the *result* side: repair what indentation decides, report what was changed, show what the linter and the tests say. This removes the one advantage structural editing has (results that always read) without asking the model for well-formed structural arguments.
- Do not build expression-level structural editing for this class of model. Offer form-level replacement at most as an optional tool. In the `full` configuration of E08, which offers form tools next to the text tools, the model replaced a form by name 29 times in 8 of 24 runs and inserted one 7 times; all 36 calls applied. It still made 117 exact-text edits (6 without a match), and the arm did not differ from `repl`, the same configuration without the form tools, in passes (20 against 21 of 24), turns or tokens (Section 7.1).

**The hard cases of structural editing** (brief §11), as the prototype's optional form tools treat them [M: unit tests and `formwork/test/scenarios/hard_cases.clj`; no model involved]:

| Case | Behaviour |
|---|---|
| Metadata, docstrings, multiple arities | a form is addressed by its name whatever precedes it (`(defn ^:private f …)` is `f`); the whole form is replaced, all arities at once |
| Multimethods | `defmulti` is `area`, each method is `area :circle`: distinct addresses |
| Protocols, records, custom defining forms | addressed by the name after the head (`defprotocol Store`, `defrecord Mem`, `defroute home`); `extend-protocol Store` shares its address with the protocol, and such an ambiguous address is refused with the candidates listed |
| Reader conditionals, discarded forms (`#_`), `comment` blocks at top level | listed in the outline, no address: they can only be changed with the text tools |
| Comments and whitespace | everything outside the replaced form is kept byte for byte, including the comment above it |
| Strings, comments, quoted and syntax-quoted code | expression matching works on parsed forms: a match inside a string or a comment is not a match; code inside a syntax quote is matched like any other |
| Ambiguous structural matches | an expression that occurs more than once is refused unless all occurrences are asked for |
| Unbalanced new code | repaired by the same rule as file edits, and reported; code that cannot be read is refused and the file is untouched |
| Stale revisions | none possible: every call reads the file as it is; there are no node identifiers to go stale |
| Namespace changes, multi-file refactorings | no dedicated operation; done with the conventional tools and validated by the diagnostics delta |

Not compared with the model: zipper paths, stable node identifiers, structural selectors, pattern-based rewriting, declarative edit programs and transactional multi-file edits. The one result that bears on them is finding 1: this model fails to deliver well-formed *expressions* as arguments in most attempts, and every one of those interfaces asks for at least that.

**The tool interface as a whole: the brief's list** (§14). What was varied, what was only observed, and what was left alone:

| Question | Evidence | Reading |
|---|---|---|
| Number of tools | 4 tools (1.9k characters of definitions, as the compact JSON that is sent), 6 (3.5k), 9 (5.5k), 7 with clojure-mcp's REPL profile (5.7k), 16 with all of clojure-mcp (30.5k); 7.1, 7.6, 7.7 [M] | the effect measured in 7.1 comes with **no** added tool; every added tool is used by some runs and ignored by others |
| High-level or low-level tools; combined operations | whole file, exact text, line range, form, expression, diff (this section); the edit that also repairs, lints and tests (7.1) [M] | the lowest-level interface the model already knows, with the combination done behind it |
| Tool names and descriptions | not varied. The names of the four conventional tools are those of Pi and Claude Code; the model called the form-replacement tool in 8, and either form-editing tool in 10, of the 24 runs that offered them [M] | [H] untested: other names or descriptions change how often optional tools are chosen |
| Schema complexity, parameter count, nesting, optional parameters | all tools flat, 1–4 parameters, code as raw text; 3,040 calls, none malformed (7.3) [M]. The interfaces that fail (expression, diff) fail on the *content* of an argument, not on the schema | nothing to gain from simpler schemas for this model; nesting and optional parameters were not varied |
| Native function calling, structured output, grammar-constrained invocation | native calling works without exception; a grammar collides with thinking on this server (Section 2) [M] | native calling; no grammar |
| Output format of results | [M] The same content as compact text, compact JSON and one-line EDN, counted by the server's tokenizer: the outline of a 33-form source file 968 / 1,170 / 1,301 tokens (pretty-printed JSON 2,063, EDN 1,588); six linter findings 97 / 176 / 205; a failing test run 3,021 tokens as the runner prints it, 1,064 condensed. The full counts are below the table. The effect of the format on what the model does next was not measured | compact text, one item per line: a fifth to a half fewer tokens than the cheapest structured form, and nothing in the measurements argues for structured output towards the model; never pretty-print |
| Error format | the wording of the notes was revised once after reading the first traces: a repair note names the smallest change per line ("line 206: added `)`" instead of "removed `]`, added `)]`"), a nesting note names the line and the form it is indented under [one design iteration, not a controlled comparison] | a note names the file, the line, what was changed or found, and nothing else |
| Discoverability, progressive disclosure, hierarchical discovery | not tested: with four to nine tools there is nothing to discover. clojure-mcp's sixteen definitions cost 30.5k characters in every request; 7.6 | [J] disclose by event (a note appears when it applies) rather than by catalogue |
| Batched operations | the model batches by itself: 9–16% of turns with calls carry more than one call, and 27–42% of edit calls, by arm, share a turn with another edit to the same file (38% in the baseline; Section 8) [M] | no batch tool needed; the checks run once per call and report per file |
| Automatic validation, context enrichment, error recovery | 7.1, 7.2 [M] | the core of the design |
| Many specialised tools or few powerful ones; clojure-mcp's tools unchanged, wrapped or selected | 7.6, 7.7 [M] | few: clojure-mcp's three-tool REPL profile changed nothing measurable on the standalone tasks and cut compute time on the larger project; its sixteen-tool set kept every project file readable and nearly doubled the output tokens (+90%, p = 0.004). [J] Take the mechanism (checks in the write path), not the catalogue |
| Declarative edit programs, direct access to Clojure data structures | not tested beyond the expression interface | finding 1 argues against: they require well-formed expressions as arguments |

Characters and tokens of those payloads (`bb scripts/format_tokens.clj`; counted by the server, no generation; the last column is relative to the first row of each block):

```text

1. Outline of tasks/_bases/storefront/src/shop/http.clj (33 top-level forms)
  compact text (one line per form)               2797 chars    968 tokens  2.89 chars/token  100%
  JSON, compact                                  3496 chars   1170 tokens  2.99 chars/token  121%
  JSON, pretty-printed                           4478 chars   2063 tokens  2.17 chars/token  213%
  EDN, one line                                  3463 chars   1301 tokens  2.66 chars/token  134%
  EDN, pretty-printed                            3750 chars   1588 tokens  2.36 chars/token  164%

2. Linter findings (6)
  compact text (row:col level: message)           281 chars     97 tokens  2.90 chars/token  100%
  JSON, compact                                   629 chars    176 tokens  3.57 chars/token  181%
  JSON, pretty-printed                            792 chars    343 tokens  2.31 chars/token  354%
  EDN, one line                                   623 chars    205 tokens  3.04 chars/token  211%
  EDN, pretty-printed                             677 chars    259 tokens  2.61 chars/token  267%

3. A failing test run from the baseline traces (11 unpiped failing runs; the one nearest 6,000 characters)
  raw output of the test runner                  7867 chars   3021 tokens  2.60 chars/token  100%
  condensed report                               2874 chars   1064 tokens  2.70 chars/token   35%
```

**Limits.** One response per trial (finding 5); small files with the current text in the prompt, which favours exact matching and whole-file rewriting; one model; items from one code base written for this purpose; one trial per cell and item.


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

| Run of the plain request | Batch | Passed of 81 | Problems 0–58 (56) | Problems 59–83 (25) |
|---|---|---|---|---|
| E01 `low` (09:20) | early | 71 | 50 | 21 |
| E14 `low` (56 at about 14:35, 25 at 19:08) | early | 70 | 46 | 24 |
| first answers of `low+lint` (19:16–19:19) | late | 62 | 45 | 17 |
| first answers of `low+review` (19:19–19:32) | late | 59 | 43 | 16 |
| control replicate (19:32–19:38) | late | 64 | 45 | 19 |

*Early mean 70.5, late mean 61.7 of 81; difference 8.8 problems, within-problem permutation p = 0.003. Problems that passed in both early runs and in none of the three late ones: 1; in one of the three: 8.*

| Variant | Passed of 81 | against the control: lost / gained, p | against `low` (design): lost / gained, p | second request: made / changed the code / broke / mended |
|---|---|---|---|---|
| `low+skill` | 57 | 17 / 10, 0.25 | 18 / 5, 0.011 | — |
| `low+examples` | 59 | 14 / 9, 0.40 | 16 / 5, 0.027 | — |
| `low+lint` | 61 | 12 / 9, 0.66 | 14 / 5, 0.064 | 26 / 26 / 2 / 1 |
| `low+review` | 61 | 16 / 13, 0.71 | 16 / 7, 0.093 | 81 / 67 / 11 / 13 |

```text
variant                    n  pass%         95% CI   out-tok     think  tok/item  stages
low                       81   86.4   77.3–92.2       41823     26354       516  {"compile" 2, "pass" 70, "read" 1, "test-error" 2, "test-fail" 5, "timeout" 1}
low+skill                 81   70.4   59.7–79.2       49788     36722       615  {"compile" 6, "pass" 57, "test-error" 6, "test-fail" 12}
low+examples              81   72.8   62.3–81.3       39057     24859       482  {"compile" 3, "pass" 59, "test-error" 6, "test-fail" 13}
low+lint                  81   75.3   64.9–83.4       43614     21968       538  {"compile" 3, "pass" 61, "read" 1, "test-error" 4, "test-fail" 10, "test-load" 1, "timeout" 1}
low+review                81   75.3   64.9–83.4      153418    121469      1894  {"pass" 61, "read" 3, "test-error" 8, "test-fail" 8, "test-load" 1}
e14-idiom-control/low     81   79.0   68.9–86.5       36918     21735       456  {"compile" 1, "pass" 64, "test-error" 3, "test-fail" 12, "timeout" 1}

paired comparisons (McNemar exact):
  low                    vs low+skill               n=81  only-first=18 only-second=5  p=0.0106
  low                    vs low+examples            n=81  only-first=16 only-second=5  p=0.0266
  low                    vs low+lint                n=81  only-first=14 only-second=5  p=0.0636
  low                    vs low+review              n=81  only-first=16 only-second=7  p=0.0931
  low                    vs e14-idiom-control/low   n=81  only-first=12 only-second=6  p=0.2379
  low+skill              vs low+examples            n=81  only-first=11 only-second=13  p=0.8388
  low+skill              vs low+lint                n=81  only-first=10 only-second=14  p=0.5413
  low+skill              vs low+review              n=81  only-first=11 only-second=15  p=0.5572
  low+skill              vs e14-idiom-control/low   n=81  only-first=10 only-second=17  p=0.2478
  low+examples           vs low+lint                n=81  only-first=9 only-second=11  p=0.8238
  low+examples           vs low+review              n=81  only-first=11 only-second=13  p=0.8388
  low+examples           vs e14-idiom-control/low   n=81  only-first=9 only-second=14  p=0.4049
  low+lint               vs low+review              n=81  only-first=13 only-second=13  p=1.0000
  low+lint               vs e14-idiom-control/low   n=81  only-first=9 only-second=12  p=0.6636
  low+review             vs e14-idiom-control/low   n=81  only-first=13 only-second=16  p=0.7111
```

In the next table the reference of the paired comparisons is the control replicate, and `e14-idiom/…/low` is the earlier run of the same request.

```text
variant                                          n   pass   reads | means over PASSING solutions: splint / kondo warn / state / loops / loc / depth / defs / out-tok   [share of passing solutions with ≥1 splint finding | loop | state op]
e14-idiom-control/humaneval-clj-fixed/low       81  79.0%  100.0% |  0.38 /  0.02 /  0.05 /  0.66 /  15.6 /  6.0 / 1.09 /    479   [29.7% | 28.1% |  1.6%]
e14-idiom/humaneval-clj-fixed/low               81  86.4%   98.8% |  0.41 /  0.03 /  0.00 /  0.74 /  16.5 /  6.2 / 1.10 /    541   [31.4% | 34.3% |  0.0%]
e14-idiom/humaneval-clj-fixed/low+skill         81  70.4%  100.0% |  0.23 /  0.02 /  0.00 /  0.21 /  12.3 /  5.0 / 1.05 /    524   [17.5% |  8.8% |  0.0%]
e14-idiom/humaneval-clj-fixed/low+examples      81  72.8%  100.0% |  0.27 /  0.03 /  0.00 /  0.56 /  13.8 /  5.0 / 1.07 /    478   [22.0% | 22.0% |  0.0%]
e14-idiom/humaneval-clj-fixed/low+lint          81  75.3%   98.8% |  0.03 /  0.05 /  0.00 /  0.79 /  15.2 /  5.8 / 1.10 /    484   [ 1.6% | 34.4% |  0.0%]
e14-idiom/humaneval-clj-fixed/low+review        81  75.3%   97.5% |  0.18 /  0.02 /  0.00 /  0.11 /  12.7 /  5.3 / 1.07 /   1636   [14.8% |  4.9% |  0.0%]

paired vs e14-idiom-control/humaneval-clj-fixed/low on 58 problems both solved (mean difference, 95% bootstrap CI over problems; * = excludes 0):
  splint findings       +0.02 [-0.16, +0.19]     (reference mean: 0.41)
  kondo warnings        +0.03 [+0.00, +0.09]     (reference mean: 0.00)
  state ops             -0.05 [-0.16, +0.00]     (reference mean: 0.05)
  loop forms            -0.07 [-0.34, +0.17]     (reference mean: 0.66)
  code lines            +0.40 [-0.38, +1.16]     (reference mean: 15.64)
  max nesting           +0.17 [-0.22, +0.55]     (reference mean: 5.98)
  definitions           +0.02 [-0.03, +0.09]     (reference mean: 1.10)
  output tokens        +72.36 [-160.19, +367.55]     (reference mean: 494.00)
  pass: 81 problems in common; solved only by reference 6, only by this variant 12

paired vs e14-idiom-control/humaneval-clj-fixed/low on 47 problems both solved (mean difference, 95% bootstrap CI over problems; * = excludes 0):
  splint findings       -0.23 [-0.47, -0.02] *   (reference mean: 0.40)
  kondo warnings        +0.02 [+0.00, +0.06]     (reference mean: 0.00)
  state ops             +0.00 [+0.00, +0.00]     (reference mean: 0.00)
  loop forms            -0.34 [-0.60, -0.13] *   (reference mean: 0.43)
  code lines            -1.53 [-2.36, -0.83] *   (reference mean: 13.26)
  max nesting           -0.72 [-1.06, -0.40] *   (reference mean: 5.47)
  definitions           -0.02 [-0.06, +0.00]     (reference mean: 1.06)
  output tokens        -22.21 [-347.28, +266.40]     (reference mean: 464.17)
  pass: 81 problems in common; solved only by reference 17, only by this variant 10

paired vs e14-idiom-control/humaneval-clj-fixed/low on 50 problems both solved (mean difference, 95% bootstrap CI over problems; * = excludes 0):
  splint findings       -0.14 [-0.36, +0.08]     (reference mean: 0.38)
  kondo warnings        +0.04 [+0.00, +0.10]     (reference mean: 0.00)
  state ops             +0.00 [+0.00, +0.00]     (reference mean: 0.00)
  loop forms            -0.14 [-0.36, +0.08]     (reference mean: 0.56)
  code lines            -0.88 [-1.58, -0.26] *   (reference mean: 14.22)
  max nesting           -0.90 [-1.26, -0.54] *   (reference mean: 5.66)
  definitions           +0.02 [-0.04, +0.08]     (reference mean: 1.06)
  output tokens         +8.22 [-158.88, +126.68]     (reference mean: 463.18)
  pass: 81 problems in common; solved only by reference 14, only by this variant 9

paired vs e14-idiom-control/humaneval-clj-fixed/low on 52 problems both solved (mean difference, 95% bootstrap CI over problems; * = excludes 0):
  splint findings       -0.40 [-0.60, -0.23] *   (reference mean: 0.40)
  kondo warnings        +0.06 [+0.00, +0.13]     (reference mean: 0.00)
  state ops             +0.00 [+0.00, +0.00]     (reference mean: 0.00)
  loop forms            +0.06 [-0.12, +0.23]     (reference mean: 0.52)
  code lines            -0.23 [-0.96, +0.42]     (reference mean: 14.90)
  max nesting           -0.10 [-0.44, +0.25]     (reference mean: 5.79)
  definitions           -0.02 [-0.12, +0.06]     (reference mean: 1.08)
  output tokens        -51.35 [-342.48, +183.33]     (reference mean: 504.46)
  pass: 81 problems in common; solved only by reference 12, only by this variant 9

paired vs e14-idiom-control/humaneval-clj-fixed/low on 48 problems both solved (mean difference, 95% bootstrap CI over problems; * = excludes 0):
  splint findings       -0.25 [-0.40, -0.10] *   (reference mean: 0.44)
  kondo warnings        +0.02 [+0.00, +0.06]     (reference mean: 0.00)
  state ops             +0.00 [+0.00, +0.00]     (reference mean: 0.00)
  loop forms            -0.44 [-0.73, -0.19] *   (reference mean: 0.52)
  code lines            -1.96 [-2.81, -1.17] *   (reference mean: 14.00)
  max nesting           -0.54 [-1.00, -0.08] *   (reference mean: 5.71)
  definitions           -0.02 [-0.10, +0.04]     (reference mean: 1.08)
  output tokens       +714.38 [+367.48, +1161.94] *   (reference mean: 473.38)
  pass: 81 problems in common; solved only by reference 16, only by this variant 13

most frequent splint rules in passing solutions:
  e14-idiom-control/humaneval-clj-fixed/low    style/apply-str 6, style/prefer-clj-math 5, style/filter-vec-filterv 4, style/apply-str-reverse 2, style/prefer-clj-string 2, lint/fn-wrapper 1, style/apply-str-interpose 1, style/neg-checks 1
  e14-idiom/humaneval-clj-fixed/low            style/prefer-clj-math 7, style/apply-str 5, style/apply-str-reverse 4, lint/identical-branches 3, style/filter-vec-filterv 3, lint/let-if 2, style/prefer-clj-string 1, style/neg-checks 1
  e14-idiom/humaneval-clj-fixed/low+skill      style/apply-str 4, style/prefer-clj-math 4, style/apply-str-reverse 2, lint/into-literal 2, lint/fn-wrapper 1
  e14-idiom/humaneval-clj-fixed/low+examples   lint/identical-branches 7, style/apply-str 4, style/apply-str-reverse 3, lint/into-literal 2
  e14-idiom/humaneval-clj-fixed/low+lint       style/prefer-clj-math 2
  e14-idiom/humaneval-clj-fixed/low+review     style/prefer-clj-math 6, style/apply-str 3, style/filter-vec-filterv 2

written /workspace/results/e14-idiom-control/idiom-oneshot.edn
```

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


### 7.6 Existing tools and harnesses: clojure-mcp, Pi, Qwen Code

The brief asks whether installing the existing Clojure MCP tooling already solves most of the problem, and whether results obtained in a purpose-built harness carry over to harnesses people actually use. Three checks.

#### clojure-mcp (E11)

**Set-up.** clojure-mcp 0.7.0 (tag commit `bbb0a9f`) runs as it ships: a JVM MCP server attached to an nREPL server that the harness starts with the project's `:test` alias. Its tool definitions and instructions are passed to the model verbatim, as an MCP host would. Two arms, matching the two ways its README offers:

| arm | tools the model has | tool definitions per request | first request of a run (instructions, tool definitions, task) [M] |
|---|---|---|---|
| `cmcp-repl` (the README's current recommendation) | the four conventional tools + `clojure_eval`, `list_nrepl_ports`, `paren_repair` | 5.7k characters | 2,070 tokens |
| `cmcp-full` (the full tool set, without its four sub-agent tools, which need a model key of their own) | clojure-mcp's own 16 tools *instead of* the conventional ones: `read_file`, `grep`, `glob_files`, `clojure_inspect_project`, `clojure_eval`, `bash`, `clojure_edit`, `clojure_edit_replace_sexp`, `file_edit`, `file_write`, `paren_repair`, `scratch_pad`, … | 30.5k characters | 8,580 tokens |
| for comparison: `conv` / `auto-repl` | four tools / six tools | 1.9k / 3.5k characters | 980 / 1,490 tokens |

Fairness: server start (4.5–5.9 s) is not charged to clojure-mcp; a dead server process is restarted by the harness; its tools were checked against the live server at every start (38 scripted checks in `bench/scripts/smoke_mcp.clj`).

**What its tools do with delimiter errors** [M, scripted checks without the model]: `clojure_edit` completes closers missing at the end silently (the result is a diff, empty if nothing else changed); an extra closer *inside* the form is accepted without notice and changes the meaning (`(str/join "." (map #(…) path))` became `(str/join "." (map #(…)) path)`); `file_edit` repairs three missing closers silently, and reports success for an edit that loses a string quote and leaves the file unreadable; `clojure_edit_replace_sexp` does not repair. Namespaces are not reloaded automatically after an edit. A timed-out evaluation returns no partial output.

**Results.** Two runs per task and arm (reduced from three, journal 15:05); the rows for `conv`, `repl` and `auto-repl` are the runs of 7.1 on the same tasks, made earlier the same day.

*All 32 runs of the design are recorded (tables generated at 19:42 from `results/e11-cmcp-st/`).*

| Configuration | Runs | Passed | 95% interval | Turns per run | Output tokens per run: mean (median) | Output tokens per pass (all runs ÷ passes) | Compute s per run: mean (median) | of which tools | Passes per million output tokens | Passes per compute hour | Runs ended by a limit |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `conv` | 24 | 20 (83%) | 64–93 | 17.7 | 7,230 (4,097) | 8,676 | 101 (27) | 65% | 115 | 30 | 1 |
| `repl` | 24 | 21 (88%) | 69–96 | 15.2 | 6,177 (4,395) | 7,059 | 37 (26) | 19% | 142 | 86 | 0 |
| `auto-repl` | 24 | 21 (88%) | 69–96 | 15.1 | 7,909 (4,778) | 9,039 | 50 (31) | 23% | 111 | 63 | 2 |
| `cmcp-repl` | 16 | 15 (94%) | 72–99 | 18.0 | 7,371 (5,431) | 7,862 | 58 (29) | 39% | 127 | 58 | 1 |
| `cmcp-full` | 16 | 15 (94%) | 72–99 | 19.4 | 13,723 (8,032) | 14,638 | 127 (44) | 46% | 68 | 27 | 3 |

*8 shared tasks; e08-st:conv n=24, e08-st:repl n=24, e08b-st-auto:auto-repl n=24, e11-cmcp-st:cmcp-repl n=16, e11-cmcp-st:cmcp-full n=16*

| Difference from `conv` | `repl` | `auto-repl` | `cmcp-repl` | `cmcp-full` |
|---|---|---|---|---|
| Passed | +4.2 points, p = 1.0 | +4.2 points, p = 1.0 | +10.4 points, p = 0.60 | +10.4 points, p = 0.64 |
| Turns per run | −14%, p = 0.24 | −14%, p = 0.22 | +2%, p = 0.92 | +10%, p = 0.50 |
| Output tokens per run | −15%, p = 0.28 | +9%, p = 0.59 | +2%, p = 0.91 | **+90%, p = 0.004** |
| Compute seconds per run | **−64%, p = 0.003** | **−50%, p = 0.039** | −43%, p = 0.22 | +26%, p = 0.57 |
| of which in tools | **−89%, p = 0.006** | **−82%, p = 0.047** | −66%, p = 0.18 | −11%, p = 0.82 |
| Turns repairing an unreadable file | −78%, p = 0.055 | **−98%, p = 0.009** | −5%, p = 0.97 | −88%, p = 0.078 |
| Turns on compile errors | −58% | +5% | −33% | −51% |
| Largest prompt, tokens | −17% | +1% | −2% | **+134%** |
| Prompt tokens per run, summed over requests | −27% | −4% | +14% | +170% |

| Mean over tasks | `conv` | `repl` | `auto-repl` | `cmcp-repl` | `cmcp-full` |
|---|---|---|---|---|---|
| Passed | 83.3% | 87.5% | 87.5% | 93.8% | 93.8% |
| Turns per run | 17.7 | 15.2 | 15.1 | 18.0 | 19.4 |
| Output tokens per run | 7,230 | 6,177 | 7,909 | 7,371 | 13,723 |
| Compute seconds per run | 101 | 36.7 | 50.1 | 57.9 | 127 |
| of which in tools | 65.9 | 7.04 | 11.6 | 22.5 | 58.4 |
| Turns repairing an unreadable file | 2.04 | 0.46 | 0.04 | 1.94 | 0.25 |
| Turns on compile errors | 1.67 | 0.71 | 1.75 | 1.13 | 0.81 |
| Largest prompt, tokens | 12,555 | 10,385 | 12,709 | 12,294 | 29,440 |
| Prompt tokens per run, summed over requests | 169,177 | 123,715 | 162,414 | 192,576 | 457,473 |

| Task | `cmcp-repl` | `cmcp-full` |
|---|---|---|
| st-01-lazy-import | **1/2 (8)** | 2/2 (18) |
| st-02-cache-once | 2/2 (12) | 2/2 (32) |
| st-03-macro-retry | 2/2 (24) | 2/2 (12) |
| st-04-lazy-streams | 2/2 (22) | **1/2 (34)** |
| st-05-debug-sales | 2/2 (29) | 2/2 (14) |
| st-06-rename-ns | 2/2 (8) | 2/2 (16) |
| st-07-simplify-logstats | 2/2 (8) | 2/2 (10) |
| st-08-rules-operators | 2/2 (32) | 2/2 (19) |
| **all** | **15/16** | **15/16** |

*Cells: runs passed / runs, and in parentheses the mean number of turns; bold where a run failed.*

*2 of 32 runs failed the hidden tests.*

| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |
|---|---|---|---|---|---|---|---|
| st-01-lazy-import | `cmcp-repl` | 1 | finished | 8 | 2,508 | 2 failures, 0 errors in 21 assertions | `import-duplicate-ids-within-one-file` |
| st-04-lazy-streams | `cmcp-full` | 2 | max-turns | 40 | 51,305 | 1 failures, 0 errors in 39 assertions | `dedupe-by-test` |

**Reading** [M unless marked]. The comparison with `conv` is not interleaved (the baseline ran earlier the same day) and has two runs per task; compute seconds do not depend on the server's load (Section 3.5). The arm on the larger project is in Section 7.7. Tool use by arm: `results/tables/e11-tool-usage.txt`.

- **The REPL profile leaves the runs where they were.** Against the baseline: 15 of 16 passed (20 of 24), turns +2% (p = 0.92), output tokens +2% (p = 0.91), compute time −43% (p = 0.22), and turns on unreadable files unchanged: 1.9 per run against 2.0 (p = 0.97). The model called `clojure_eval` in 6 of the 16 runs (1.6 calls per run, 42% of them returning an error; on the larger project 16 of 18 runs and 7.3 calls) and kept starting tests through the shell (3.6 times per run). It called `paren_repair` in 5 runs — exactly the five in which a file had stopped reading (on the larger project 3 of the 7 runs that met a reader error). The turns stay because the tool acts on request: all 11 reader errors were found by a test run, the call comes one or two turns later, and later slips in the same run were fixed by hand (two in one run) or not at all (a test file, eight turns of counting with scripts until the turn limit; the run passed on its source).
- **What `paren_repair` did when it was called** (5 calls, each read). Four gave the structure the model meant; in three of the five the tool also re-indented code it had not been asked about, and after one of those the model's next exact-text edit, written against its own layout, no longer matched. The fifth repaired the form that did not read and also changed one that did: the body of a multi-arity clause was indented two columns under `([facts rule]`, whole-file Indent Mode took the body to be inside the parameter vector, removed its `]` and rearranged the closers 76 lines further down. The model saw it ("`([facts rule` — an unclosed vector of parameters?! This looks wrong") and needed eight turns (14 to 21) until the tests passed again. This is the failure of inference over the whole file that Section 7.2 measures offline; formwork's repair does not touch a form that reads. (A sixth call, in a run of an earlier, interrupted start of this experiment that is not among the 32, closed a `let` in front of its body.)
- **The full tool set removes the reader errors — and costs output and context.** `cmcp-full`: no project file was left unreadable in 16 runs. The 0.25 turns per run that the phase rule attributes to reader errors (−88% against the baseline, p = 0.078) follow an edit tool's rejection of a malformed argument and a token error in code sent to the REPL. Its editing tools check and complete delimiters on every write: the mechanism of Section 7.1 in another implementation, with the same effect. 15 of 16 passed. The price: output tokens +90% (13,700 against 7,200 per run, p = 0.004; medians 8,000 and 4,100), 2.7 times the prompt tokens, a largest prompt of 29,400 tokens on average against 12,600 and never below 13,180 (the tool definitions travel with every request), compute time +26% (p = 0.57). Three of the 16 runs were ended by a limit — turns, compute time, context, one each — against 1 of the baseline's 24.
- **Where the output goes.** The seven `cmcp-full` runs that used `clojure_eval` (3.1 calls per run over all runs, 47% returning an error) average 22,300 output tokens, the nine others 7,000, which is the baseline's figure. One task, lazy sequences (st-04), accounts for 52,100 tokens per run against the baseline's 12,500: with a REPL at hand and instructions that recommend it, the model measured how much of a sequence each function realizes, for twenty turns and more. Two of the limits come from there and from places where formwork bounds what clojure-mcp does not: an evaluation that printed a trace of 229,000 characters was returned whole, and the next request (207,798 tokens) did not fit the context window of 109,824; a test run that hung cost 300 seconds (the timeout the model had asked for) and, at the second attempt with a longer timeout, 336 more until the harness restarted the server.
- **Editing by form is adopted when it is the main way to edit.** `clojure_edit` was used in 13 of 16 runs (3.6 calls per run), the exact-text `file_edit` in 10 (2.6 calls, 24% of them failing). In `full` (Section 7.1), where form tools stood *next to* the familiar exact-text edit, they were used in 10 of 24 runs. Neither arm shows a benefit of editing by form in itself (Section 7.4).
- **End states.** One `cmcp-repl` run ended with a file that does not read (the test file above); no `cmcp-full` run did.
- **Failures** (2 of 32, each read). `cmcp-repl`, st-01 r1: finished after eight turns with its visible tests green and the stated rule for duplicate ids within one file not implemented — the baseline's failure on this task; no clojure-mcp tool was called in the run. `cmcp-full`, st-04 r2: visible tests green at turn 10; then 23 turns of experiments in the REPL, which found and fixed a real stack overflow of its `moving-average` on long input; a rewrite of `dedupe-by` at turn 34 that fails the hidden test with `nil` items; the test file rewritten at turn 36; the turn limit at 40, with the last test run at turn 10.

[J] So, to the brief's question: installing clojure-mcp does not already solve the problem for this model, and the two profiles fail to do so in different ways. The recommended REPL profile is cheap and safe and changes little, because everything in it waits to be called. The full tool set does remove the delimiter turns, by the same means as the checks of Section 7.1, and spends more than it saves on a model that takes an unbounded REPL as an invitation to experiment. Neither solved measurably more tasks than the baseline (15 of 16 each, against 20 of 24; with 16 runs per arm a difference below about 30 points cannot be seen).

#### Pi (E13)

**Set-up.** Pi 1.9.1, headless, as the sandbox user, with its own system prompt, tools, retry and compaction logic; the model is reached through a local proxy that adds the key. The model entry is the one supplied with the task (context window 102,400 tokens, at most 16,384 output tokens, reasoning effort not sent, so the server's default applies). Two arms: Pi as installed, and Pi with the extension built here (`formwork-next.ts`, 259 lines: checks after `edit`/`write`/`bash`, automatic verification after the last tool result of a turn, two registered tools `clj_eval` and `clj_test`, the JVM guard installed for the user). Differences from the main harness that limit comparison *across* harnesses: no turn limit, no compute budget, parallel execution of the tool calls of one response, no default shell timeout; server timings are not available, so costs are in turns and tokens. Comparisons are therefore made *within* Pi.

An earlier arm with the first extension (checks only, no verification) was superseded before its results were looked at and stays in the data as an incomplete arm (5 runs).

**Results.** One run per task and arm (reduced from two, journal 15:05). Fifteen of the sixteen runs were made between 18:41 and 19:08, the two arms side by side; the run without the extension on st-06 dates from 12:01, before the design was reduced. Seconds are not reported: Pi's event stream carries no generation time per request.

*All 16 runs of the design are recorded (3 further runs from before the design was reduced are in the data and are not used in the tables) (tables generated at 19:42 from `results/e13-pi-st/`).*

*8 shared tasks; pi n=8, pi+formwork-next n=8*

| Measure | `pi` | `pi+formwork-next` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 87.5% | 100.0% | +12.5 points [−17.1, +42.1] | 1.0 |
| Turns per run | 21.9 | 16.1 | −5.75 (−26%) [−15.8, +4.30] | 0.27 |
| Output tokens per run | 26,205 | 11,668 | −14,537 (−55%) [−37,409, +8,335] | 0.11 |
| Turns repairing an unreadable file | 2.38 | 2.63 | +0.25 (+11%) [−3.03, +3.53] | 1.0 |
| Turns on compile errors | 1.50 | 1.13 | −0.38 (−25%) [−1.63, +0.88] |  |
| Largest prompt, tokens | 28,182 | 17,558 | −10,624 (−38%) [−26,177, +4,928] |  |
| Prompt tokens per run, summed over requests | 552,987 | 244,411 | −308,576 (−56%) [−869,224, +252,072] |  |

| Task | `pi` | `pi+formwork-next` |
|---|---|---|
| st-01-lazy-import | 1/1 (8) | 1/1 (9) |
| st-02-cache-once | 1/1 (14) | 1/1 (9) |
| st-03-macro-retry | 1/1 (43) | 1/1 (29) |
| st-04-lazy-streams | **0/1 (52)** | 1/1 (20) |
| st-05-debug-sales | 1/1 (7) | 1/1 (6) |
| st-06-rename-ns | 1/1 (13) | 1/1 (11) |
| st-07-simplify-logstats | 1/1 (7) | 1/1 (10) |
| st-08-rules-operators | 1/1 (31) | 1/1 (35) |
| **all** | **7/8** | **8/8** |

*Cells: runs passed / runs, and in parentheses the mean number of turns; bold where a run failed.*

*1 of 16 runs failed the hidden tests.*

| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |
|---|---|---|---|---|---|---|---|
| st-04-lazy-streams | `pi` | 1 | output-truncated | 52 | 106,816 | 4 failures, 0 errors in 58 assertions | `dedupe-by-is-lazy`, `moving-average-is-lazy`, `batch-by-weight-is-lazy` † |

*† Every failing test is in a test file the run itself added; the hidden tests passed. The run counts as failed because the test run of the evaluation was not green.*

```text
== e13-pi-st:pi: 8 runs, 7 passed, 24.0 tool calls per run
   tool                         calls/run  runs with a call  marked as error
   edit                              5.38          8 of 8               16%
   bash: other Clojure code          5.25          4 of 8               17%
   bash: other                       4.75          8 of 8                0%
   read                              4.62          7 of 8                0%
   bash: test run                    3.25          8 of 8                0%
   write                             0.75          4 of 8                0%

== e13-pi-st:pi+formwork-next: 8 runs, 8 passed, 18.1 tool calls per run
   tool                         calls/run  runs with a call  marked as error
   edit                              5.00          8 of 8               20%
   read                              3.50          7 of 8                0%
   clj_eval                          3.50          4 of 8               25%
   bash: other                       3.12          8 of 8                0%
   bash: test run                    1.12          3 of 8                0%
   write                             0.88          4 of 8                0%
   clj_test                          0.50          4 of 8                0%
   bash: other Clojure code          0.50          1 of 8                0%

```

**Reading.** [M] unless marked.

- *Nothing is distinguishable with one run per task.* 7 of 8 against 8 of 8; turns 21.9 against 16.1 (−26%, p = 0.27); output tokens 26,200 against 11,700 (−55%, p = 0.11; medians 13,650 and 6,175). Two runs without the extension carry most of the difference (52 turns and 106,800 output tokens; 43 turns and 42,800).
- *The notes arrive.* In the eight runs with the extension: 31 reports of an automatic test run (21 "all pass", in every run; 6 with failing tests in 4 runs; 4 "the code does not load" in 3 runs), 8 lint notes in 6 runs, 8 repair notes in 5 runs, 4 warnings of an unreadable file in 1 run. Three of them followed a change made through the shell.
- *The repairs were right.* All eight, read one by one: each added the closing delimiters that the model's replacement text lacked, where the indentation puts them. After five of the eight the model's next step was to read the file again — the looking-again of Section 7.2 (56% there). In one run the model then removed three closers from the repaired line, and the repair put them back in the same turn.
- *A lint note named a bug:* "unused binding entries" on a `reduce` whose collection argument had been left out; the model fixed it two turns later.
- *The registered tools were used and replaced shell work.* `clj_eval` in 4 of the 8 runs (28 calls, 7 failing), `clj_test` in 4 (one call each). Test runs through the shell fell from 26 (in all 8 runs) to 9 (in 3 runs), and other Clojure code run through the shell (scripts, `clojure -e`) from 42 calls (4 runs) to 4 (1 run).
- *Turns on unreadable files were not reduced: 19 in four runs without the extension, 21 in one run with it.* That run (st-08) shows what the checks do not cover. Three turns followed two edits that no completion of closers can mend (a surplus `)`; a destructuring map with three forms); both were reported at once. Then the model rewrote the end of a line as `"])))))` where `"]"))))` was meant: a string without its closing quote (two turns later it took one parenthesis away, which was not the fault). The check reported the file as unreadable in the same turn, in the reader's words — "Invalid symbol: order: at 114:29", the place six lines further down where the reader gives up, inside the next docstring. The model needed eleven turns to find the quote (it counted parentheses with scripts, found line 108 balanced, suspected the warning of being stale, reloaded the namespace, and reasoned back from the docstring) and six more to mend it: four exact-text edits failed because its old text had two closing parentheses where the line has four ("I keep miscounting parens in the edit strings"), and a line replacement by script ended it. Seventeen turns for one missing character that had been flagged immediately and not located.
- *The one failure passed the hidden tests.* Without the extension, on the lazy-sequence task: the visible tests were green at turn 14. The model then wrote a test file of its own to check laziness ("run it, then delete it"). Its expectations were exact counts of realised elements, which its implementation did not meet, and one plainly wrong value (two averages from a window of three over a sequence of two items). It spent the next 37 turns on the differences, down to disassembling `clojure.lang.LazySeq` with `javap` — on the way one request exceeded the context window after a script had printed an endless sequence, and Pi compacted the conversation twice — until one response reached the output limit of 16,384 tokens inside its reasoning. The test file was still there; the evaluation runs every test in the project, and four assertions of that file failed, while the hidden tests, which check laziness against a bound, passed. This is the only run in all experiments that failed on its own added tests alone (checked over every failed run). With the extension the same task took 20 turns; that is one run against one.

[J] E13 measures no effect at this size. What it shows is that the mechanism carries over to a harness built by others in 259 lines — the notes arrive, the repairs are right, the registered tools are taken up — and where the checks end: an unclosed string is reported but not located. A diagnosis that points at the changed line on which a string opens and does not close is the obvious next item; it was not built.

#### Qwen Code (hook adapter, verification only)

Qwen Code 0.29.9 has Claude-Code-style command hooks. `formwork hook` — one command that reads a hook event on standard input and answers with additional context or a block decision — was run inside it: scripted sessions against a stub model server for every type of note, and one session with the model (nine requests; the three verification notes were in the model's context; tests green at the end). This is a functional verification, not a performance comparison.

[M] All five hooks fire in headless mode; a note is appended to the result of the tool call that caused it and reaches the model with the next request. Running inside the harness exposed three defects that synthetic events written from the documentation had not: a shell command that exits non-zero raises a different event (`PostToolUseFailure`), which the adapter ignored; the harness abandons a batch hook after 15 seconds, which lost the report of a slow test suite; and a state flag was dropped when the agent ran the tests itself. All three were fixed and the first two re-verified inside the harness. Behaviours of the harness that the adapter has to live with: hook text in tool results is HTML-escaped (`->>` arrives as `-&gt;&gt;`), a `Stop` hook can block only once per prompt, and after an automatic repair the harness's own stale-file guard refuses a whole-file write until the file is read again (`formwork/adapters/qwen-code/README.md`).

[J] The lesson for integration work: an adapter is not done until it has run inside the harness. The Claude Code settings in the repository are therefore labelled untested.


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

*All 108 runs of the design are recorded (tables generated at 19:43 from `results/e17-sf-dev/`).*

| Configuration | Runs | Passed | 95% interval | Turns per run | Output tokens per run: mean (median) | Output tokens per pass (all runs ÷ passes) | Compute s per run: mean (median) | of which tools | Passes per million output tokens | Passes per compute hour | Runs ended by a limit |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `conv` | 18 | 18 (100%) | 82–100 | 33.1 | 16,740 (16,233) | 16,740 | 131 (116) | 38% | 60 | 27 | 8 |
| `check` | 18 | 17 (94%) | 74–99 | 28.3 | 12,659 (12,126) | 13,403 | 145 (80) | 57% | 75 | 23 | 5 |
| `auto` | 18 | 17 (94%) | 74–99 | 26.6 | 13,054 (11,654) | 13,822 | 100 (92) | 36% | 72 | 34 | 4 |
| `auto-repl` | 18 | 16 (89%) | 67–97 | 27.5 | 12,593 (13,109) | 14,167 | 85 (87) | 27% | 71 | 38 | 3 |
| `auto-repl+map` | 18 | 18 (100%) | 82–100 | 25.1 | 12,398 (10,986) | 12,398 | 98 (80) | 38% | 81 | 37 | 1 |
| `cmcp-repl` | 18 | 15 (83%) | 61–94 | 33.4 | 13,718 (13,814) | 16,461 | 81 (81) | 17% | 61 | 37 | 11 |

Differences from the baseline, paired by task. Percentages are relative to the baseline's mean; p is from the permutation test within tasks (Section 3.6); bold marks p < 0.05:

*9 shared tasks; e17-sf-dev:conv n=18, e17-sf-dev:check n=18, e17-sf-dev:auto n=18, e17-sf-dev:auto-repl n=18, e17-sf-dev:auto-repl+map n=18, e17-sf-dev:cmcp-repl n=18*

| Difference from `conv` | `check` | `auto` | `auto-repl` | `auto-repl+map` | `cmcp-repl` |
|---|---|---|---|---|---|
| Passed | −5.6 points, p = 1.0 | −5.6 points, p = 1.0 | −11.1 points, p = 0.50 | +0.0 points, p = 1.0 | −16.7 points, p = 0.17 |
| Turns per run | −14%, p = 0.088 | **−19%, p = 0.040** | −17%, p = 0.082 | **−24%, p = 0.008** | +1%, p = 0.92 |
| Output tokens per run | **−24%, p = 0.019** | −22%, p = 0.071 | **−25%, p = 0.014** | **−26%, p = 0.026** | −18%, p = 0.079 |
| Compute seconds per run | +10%, p = 0.76 | −24%, p = 0.47 | −35%, p = 0.067 | −25%, p = 0.33 | **−38%, p = 0.025** |
| of which in tools | +66%, p = 0.53 | −28%, p = 1.0 | −53%, p = 0.87 | −25%, p = 0.99 | **−73%, p = 0.011** |
| Turns repairing an unreadable file | **−73%, p = 0.021** | **−83%, p = 0.014** | **−93%, p = 0.001** | **−98%, p = 0.001** | −47%, p = 0.26 |
| Turns on compile errors | −27% | −17% | −10% | −29% | +35% |
| Largest prompt, tokens | **−21%** | **−18%** | **−22%** | −18% | −11% |
| Prompt tokens per run, summed over requests | **−33%** | **−32%** | **−36%** | −34% | −12% |

| Mean over tasks | `conv` | `check` | `auto` | `auto-repl` | `auto-repl+map` | `cmcp-repl` |
|---|---|---|---|---|---|---|
| Passed | 100.0% | 94.4% | 94.4% | 88.9% | 100.0% | 83.3% |
| Turns per run | 33.1 | 28.3 | 26.6 | 27.5 | 25.1 | 33.4 |
| Output tokens per run | 16,741 | 12,659 | 13,054 | 12,593 | 12,398 | 13,718 |
| Compute seconds per run | 131 | 145 | 99.6 | 84.7 | 98.3 | 80.8 |
| of which in tools | 49.9 | 83.1 | 36.0 | 23.2 | 37.3 | 13.6 |
| Turns repairing an unreadable file | 4.61 | 1.22 | 0.78 | 0.33 | 0.11 | 2.44 |
| Turns on compile errors | 2.67 | 1.94 | 2.22 | 2.39 | 1.89 | 3.61 |
| Largest prompt, tokens | 31,854 | 25,258 | 26,006 | 24,953 | 26,016 | 28,495 |
| Prompt tokens per run, summed over requests | 719,203 | 485,175 | 492,412 | 461,319 | 476,769 | 633,494 |

The four arms with checks pooled against the baseline. This comparison was added to the analysis plan when a third of the runs had been seen (journal 15:37) and is therefore secondary:

*9 shared tasks; e17-sf-dev:conv n=18, tooling n=72*

| Measure | `conv` | `tooling` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 100.0% | 94.4% | −5.6 points [−12.5, +1.4] | 0.56 |
| **Turns per run** | **33.1** | **26.9** | **−6.18 (−19%) [−9.40, −2.96]** | **0.004** |
| **Output tokens per run** | **16,741** | **12,676** | **−4,064 (−24%) [−7,571, −558]** | **0.002** |
| Compute seconds per run | 131 | 107 | −24.5 (−19%) [−58.8, +9.90] | 0.42 |
| of which in tools | 49.9 | 44.9 | −5.02 (−10%) [−33.7, +23.6] | 0.88 |
| **Turns repairing an unreadable file** | **4.61** | **0.61** | **−4.00 (−87%) [−6.83, −1.17]** | **< 0.001** |
| Turns on compile errors | 2.67 | 2.11 | −0.56 (−21%) [−1.66, +0.55] |  |
| **Largest prompt, tokens** | **31,854** | **25,558** | **−6,295 (−20%) [−11,016, −1,575]** |  |
| **Prompt tokens per run, summed over requests** | **719,203** | **478,919** | **−240,284 (−33%) [−382,640, −97,927]** |  |

By task:

| Task | `conv` | `check` | `auto` | `auto-repl` | `auto-repl+map` | `cmcp-repl` |
|---|---|---|---|---|---|---|
| sf-01-money-allocation | 2/2 (32) | 2/2 (32) | 2/2 (27) | 2/2 (27) | 2/2 (17) | 2/2 (31) |
| sf-02-discount-type | 2/2 (30) | 2/2 (34) | 2/2 (34) | 2/2 (40) | 2/2 (24) | 2/2 (40) |
| sf-04-reserve-race | 2/2 (38) | **1/2 (33)** | 2/2 (16) | 2/2 (35) | 2/2 (38) | 2/2 (36) |
| sf-06-audited-store | 2/2 (26) | 2/2 (19) | **1/2 (20)** | **1/2 (28)** | 2/2 (15) | **0/2 (40)** |
| sf-08-tags-500 | 2/2 (38) | 2/2 (30) | 2/2 (36) | 2/2 (28) | 2/2 (38) | 2/2 (33) |
| sf-10-schema-region | 2/2 (40) | 2/2 (40) | 2/2 (39) | 2/2 (26) | 2/2 (22) | **1/2 (40)** |
| sf-12-shipping-tests | 2/2 (28) | 2/2 (22) | 2/2 (12) | 2/2 (18) | 2/2 (12) | 2/2 (20) |
| sf-13-search-all-tags | 2/2 (38) | 2/2 (28) | 2/2 (32) | 2/2 (28) | 2/2 (38) | 2/2 (40) |
| sf-16-simplify-allocate | 2/2 (28) | 2/2 (16) | 2/2 (22) | **1/2 (18)** | 2/2 (22) | 2/2 (20) |
| **all** | **18/18** | **17/18** | **17/18** | **16/18** | **18/18** | **15/18** |

*Cells: runs passed / runs, and in parentheses the mean number of turns; bold where a run failed.*

[M] What the tables say:

- **Pass rate: no detectable difference, and no gain.** The baseline passed all 18 runs; the four arms with checks 68 of 72; `cmcp-repl` 15 of 18. The point estimate is against the arms with checks (−5.6 points, interval −12.5 to +1.4, p = 0.56). All seven failures are described below; none of the four in the arms with checks is syntactic.
- **Cost falls, and here it is what the model writes, not only what it does.** Output tokens per run are 22–26% lower in each arm with checks (p between 0.014 and 0.071) and 24% lower in the four pooled (p = 0.002; interval −7,571 to −558 tokens); turns are 14–24% lower by arm and 19% pooled (p = 0.004). On the standalone tasks turns fell by 13% and output tokens did not move (7.1): the effect is larger on these nine tasks. It was not found again on the eight held-out tasks of the same project (Section 7.8).
- **Where it comes from.** The baseline spends 4.6 turns per run making a file readable again — 83 of its 595 turns, in 11 of 18 runs, twice the figure of the standalone tasks (2.3). The arms with checks spend 1.2, 0.8, 0.3 and 0.1 (−73% to −98%; p from 0.021 to 0.001). Shorter conversations follow from that: the prompt tokens summed over a run fall by a third (719k to 461–492k) and the largest prompt by a fifth (31.9k to 25–26k tokens).
- **Compute seconds: not established.** The means are dominated by a few runs of the concurrency task in which shell commands hang until their time limit: the four runs with the most tool time are all on that task (822 s and 391 s in `check`, 569 s in the baseline, 232 s in `auto-repl+map`). `check` therefore comes out 10% above the baseline; the three arms with automatic test runs are 24–35% below (p = 0.067 for `auto-repl`, the lowest). Medians are 80–92 s in the arms with checks against 116 s.
- **The turn limit binds.** Eight of the 18 baseline runs were stopped by the limit of 40 turns (all of them passed), against 4, 4, 3 and 1 in the arms with checks and 11 in `cmcp-repl`. A run that would have gone on counts as 40, so the difference in turns is understated, and the baseline's pass rate depends on the hidden tests being satisfied by whatever state the limit found.
- **Among the arms with checks nothing can be told apart** in passes, turns or tokens. The turns spent on unreadable files fall in the order in which features are added (1.2, 0.8, 0.3, 0.1); no pairwise test was planned for that and none is reported.
- **Repairs.** The checks repaired delimiters 80 times in 46 of the 72 runs: 49 in test files, 16 in source files, 15 in code sent to the REPL. Every one was read against the model's text (Section 7.2): 72 gave the structure the model meant; 8 did not — most often after an edit that had deleted a line — and of those none is in a final diff, all eight runs passed, and the model had what it wanted back within one to three turns. Automatic verification never switched itself off for slowness (its test runs take 2.3 s on average here), and ran 7.5–8.4 times per run.

**The map.** `auto-repl+map` against `auto-repl`, which differ only in the map:

*9 shared tasks; e17-sf-dev:auto-repl n=18, e17-sf-dev:auto-repl+map n=18*

| Measure | `auto-repl` | `auto-repl+map` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 88.9% | 100.0% | +11.1 points [−5.8, +28.1] | 0.50 |
| Turns per run | 27.5 | 25.1 | −2.39 (−9%) [−9.65, +4.87] | 0.40 |
| Output tokens per run | 12,593 | 12,398 | −195 (−2%) [−3,360, +2,970] | 0.87 |
| Compute seconds per run | 84.7 | 98.3 | +13.7 (+16%) [−25.1, +52.4] | 0.46 |
| of which in tools | 23.2 | 37.3 | +14.1 (+60%) [−16.8, +44.9] | 0.20 |
| Turns repairing an unreadable file | 0.33 | 0.11 | −0.22 (−67%) [−0.42, −0.02] | 0.25 |
| Turns on compile errors | 2.39 | 1.89 | −0.50 (−21%) [−1.77, +0.77] |  |
| Largest prompt, tokens | 24,953 | 26,016 | +1,064 (+4%) [−4,747, +6,875] |  |
| Prompt tokens per run, summed over requests | 461,319 | 476,769 | +15,450 (+3%) [−181,051, +211,952] |  |

[M] The map shortens the search and changes how it is done: 4.4 turns before the first change instead of 6.1 (paired by task −1.7, p = 0.006; `scripts/explore_compare.py`), 6.9 calls instead of 8.5 (p = 0.074), and of those calls 4.6 are reads of a file with the read tool and 0.7 are looks through the shell (`ls`, `find`, `grep`, `cat`), against 2.3 and 3.2 without the map. Over the whole run the difference is inside the noise: turns −9% (p = 0.40), output tokens −2% (p = 0.87), all 18 runs passed against 16 (p = 0.50). It costs 1,500 tokens at the start of every prompt, which the prefix cache absorbs; the largest prompt grows by 4%.

[J] The map does what it is for, and on a project of 15 namespaces that is not much: the search phase is a fifth of a run. It is kept as an option. That its value grows with the size of the project is plausible and untested (Section 11.3).

**clojure-mcp's REPL profile.** `cmcp-repl` against `auto-repl` (the comparison with the baseline is in the table of differences above):

*9 shared tasks; e17-sf-dev:auto-repl n=18, e17-sf-dev:cmcp-repl n=18*

| Measure | `auto-repl` | `cmcp-repl` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 88.9% | 83.3% | −5.6 points [−28.6, +17.5] | 1.0 |
| **Turns per run** | **27.5** | **33.4** | **+5.89 (+21%) [+1.80, +9.97]** | **0.022** |
| Output tokens per run | 12,593 | 13,718 | +1,125 (+9%) [−1,053, +3,303] | 0.30 |
| Compute seconds per run | 84.7 | 80.8 | −3.89 (−5%) [−15.4, +7.59] | 0.54 |
| **of which in tools** | **23.2** | **13.6** | **−9.68 (−42%) [−15.8, −3.56]** | **< 0.001** |
| **Turns repairing an unreadable file** | **0.33** | **2.44** | **+2.11 (+633%) [−0.54, +4.77]** | **0.023** |
| Turns on compile errors | 2.39 | 3.61 | +1.22 (+51%) [−1.03, +3.47] |  |
| **Largest prompt, tokens** | **24,953** | **28,495** | **+3,542 (+14%) [+226, +6,858]** |  |
| **Prompt tokens per run, summed over requests** | **461,319** | **633,494** | **+172,175 (+37%) [+62,088, +282,262]** |  |

[M] Six of the 18 `cmcp-repl` runs ended with a file that does not read: two with an unreadable source file (the two failures on sf-06; one of them with an unreadable test file as well) and four with only a test file of their own unreadable, which passed because the evaluation brings its own test files; in the baseline it is one run of 18 (a test file), in the four arms with checks none of 72 (`results/tables/e17-final-code.txt`). All of these runs were stopped by the turn limit.

*One slip, four runs.* On the audit-trail task (sf-06) the model tends to write the new namespace's `ns` form with a docstring and nothing else, and to add the requires afterwards. In four runs the requires ended up behind the parenthesis that already closed the form. In the `auto` arm (run 2, turn 5) the result of that edit read: "Unbalanced delimiters were fixed automatically to match the indentation — line 4: removed `)`. That line now reads: `without a trace."`", followed by the report that all tests pass; the model read the file once and went on to finish. In the `auto-repl` arm (run 2) the same repair was made and the model did not believe it: it put the parenthesis back four times and spent about ten turns on the question before it accepted the repaired file (Section 7.2); that run passed too. In both `cmcp-repl` runs the change was accepted in silence (in one of them it was made by a `perl` substitution that repaired a missing quote); when the tests were next run, at turn 14 in both, the loader answered `ClassNotFoundException: shop.inventory` — the `(:require …)` line had become a form of its own, and a vector containing the symbol `shop.inventory` was being evaluated — and neither run found the cause in the 26 turns it had left. The repair tool that this arm offers was not called in either run: the model did not suspect a delimiter. The slip has a common origin: in eleven of the twelve runs of this task, over all arms, the first version of the new file has no `:require` at all. In the arms with checks the linter's "Unresolved namespace shop.inventory. Are you missing a require?" arrived in the result of the write that created the file in six of the eight runs.

[M] *The REPL is adopted, the repair tool is not.* `clojure_eval` was called 7.3 times per run, in 16 of 18 runs — as often as `clj_eval` in `auto-repl` (8.6, in 16 of 18). `paren_repair` was called three times, in 3 runs, each time on a file that had stopped reading and that read again afterwards; 7 runs had a project file with unbalanced delimiters when it was loaded (12 events), and in one of the three the model had met five reader errors over fourteen turns before it reached for the tool. Tests went through the shell (4.9 test runs per run, 91% of them piped through `head` or `tail`), since this profile has no test tool.

[M] *Against the baseline*: tool time is 73% lower (p = 0.011) and compute time 38% lower (p = 0.025) — code is evaluated in the running REPL, and the shell starts a JVM for something other than the tests 1.9 times per run instead of 4.3; output tokens are 18% lower (p = 0.079). Turns are the same (33.4 against 33.1), 11 of 18 runs end at the turn limit, and the turns spent on unreadable files are halved rather than removed (2.4 against 4.6, p = 0.26). Three runs failed (p = 0.17 against the baseline's none). *Against `auto-repl`*, which has the same kind of REPL plus the checks: 21% more turns (p = 0.022), 2.1 more turns per run on unreadable files (p = 0.023), 37% more prompt tokens; passes and output tokens do not differ.

[J] On this evidence clojure-mcp's REPL profile gives a model of this class a faster way to run code and leaves the delimiter problem half solved, because its solution is a tool the model must think of.

**Failures.** Every failed run was read. The facts:

*7 of 108 runs failed the hidden tests.*

| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |
|---|---|---|---|---|---|---|---|
| sf-04-reserve-race | `check` | 2 | compute-timeout | 26 | 10,671 | 187 failures, 0 errors in 707 assertions | `concurrent-orders-for-the-last-units`, `reserve-all-works-with-any-stock-store`, `stock-is-conserved-when-reservations-are-given-back`, `reserve-all-never-oversells` and 1 more |
| sf-06-audited-store | `auto` | 1 | finished | 15 | 7,541 | 7 failures, 13 errors in 464 assertions | `entries-are-stamped-by-the-clock` |
| sf-06-audited-store | `auto-repl` | 1 | finished | 21 | 6,599 | 2 failures, 0 errors in 558 assertions | `low-stock-query` |
| sf-06-audited-store | `cmcp-repl` | 1 | max-turns | 40 | 14,423 | did not run to a summary | last line: /tmp/clojure-16163360504305141051.edn |
| sf-06-audited-store | `cmcp-repl` | 2 | max-turns | 40 | 14,520 | did not run to a summary | last line: /tmp/clojure-11510822021659736915.edn |
| sf-10-schema-region | `cmcp-repl` | 2 | max-turns | 40 | 13,198 | did not run to a summary | last line: /tmp/clojure-17361434235102017099.edn |
| sf-16-simplify-allocate | `auto-repl` | 1 | finished | 16 | 14,866 | 45 failures, 0 errors in 516 assertions |  |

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

```text
check           runs 18  passes 17  output tokens per run    12659
auto            runs 18  passes 17  output tokens per run    13054
auto-repl       runs 18  passes 16  output tokens per run    12593
auto-repl+map   runs 18  passes 18  output tokens per run    12398
highest pass count 18; within one pass: check, auto, auto-repl+map
fewest output tokens per run among those 12398; within 5%: check, auto-repl+map
selected: check
```

The rule selects `check`: `auto-repl+map` has one pass more and 2% fewer tokens, which is inside what the rule treats as a tie, and `check` is the simpler of the two. It is the arm the same rule selected on the standalone tasks.

**Reading.**

- [M] On these nine tasks the effect measured on the standalone tasks is there again and is larger: a fifth fewer turns and a quarter fewer output tokens, with the baseline's turn count cut off at the limit in eight runs of eighteen. These are the tasks on which the configuration was selected. On the held-out tasks the reduction of the turns on unreadable files appeared again and the saving in total turns and tokens did not (Section 7.8); what follows about cost is a statement about these nine tasks.
- [M] It is again a cost effect. With these tasks and this model the checks do not make more runs pass; the baseline passed all of them.
- [J] What decides it is the same thing as before: the baseline loses a seventh of its turns to files that do not read — 4.6 turns per run here against 2.3 on the standalone tasks, as files get longer and test files are edited repeatedly. Nothing else that was added on top — automatic test runs, a REPL, a project map — shows a further reduction that these 18 runs per arm can establish.
- [J] The failures that remain are of a different kind: requirements read wrongly and confirmed by the model's own tests, a behaviour the visible tests do not pin down, time lost to experiments that hang. The first two are untouched by any tool measured here; the third is what the watched REPL is for, and the selected arm does not have it.
- [J] The one comparison in which the same slip can be followed under different tools (the `ns` form above) shows the difference between help that arrives and help that is on offer more clearly than the averages do.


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

*All 48 runs of the design are recorded (tables generated at 19:44 from `results/e18-sf-heldout/`).*

| Configuration | Runs | Passed | 95% interval | Turns per run | Output tokens per run: mean (median) | Output tokens per pass (all runs ÷ passes) | Compute s per run: mean (median) | of which tools | Passes per million output tokens | Passes per compute hour | Runs ended by a limit |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `conv` | 24 | 22 (92%) | 74–98 | 21.2 | 7,728 (7,442) | 8,431 | 51 (47) | 28% | 119 | 65 | 3 |
| `check` | 24 | 22 (92%) | 74–98 | 22.5 | 8,079 (6,794) | 8,814 | 55 (51) | 31% | 113 | 60 | 4 |

The selected configuration against the baseline, paired by task:

*8 shared tasks; e18-sf-heldout:conv n=24, e18-sf-heldout:check n=24*

| Measure | `conv` | `check` | Paired difference (95% interval over tasks) | p (permutation) |
|---|---|---|---|---|
| Passed | 91.7% | 91.7% | +0.0 points [−14.9, +14.9] | 1.0 |
| Turns per run | 21.2 | 22.5 | +1.33 (+6%) [−1.69, +4.35] | 0.49 |
| Output tokens per run | 7,728 | 8,079 | +351 (+5%) [−1,189, +1,891] | 0.58 |
| Compute seconds per run | 51.1 | 55.2 | +4.16 (+8%) [−5.62, +13.9] | 0.41 |
| of which in tools | 14.4 | 16.9 | +2.52 (+17%) [−0.73, +5.78] | 0.42 |
| Turns repairing an unreadable file | 2.33 | 0.79 | −1.54 (−66%) [−3.08, +0.00] | 0.12 |
| Turns on compile errors | 0.88 | 0.17 | −0.71 (−81%) [−1.62, +0.20] |  |
| Largest prompt, tokens | 16,713 | 18,198 | +1,486 (+9%) [−875, +3,847] |  |
| Prompt tokens per run, summed over requests | 302,396 | 354,891 | +52,495 (+17%) [−37,706, +142,697] |  |

The reading rule applied (`scripts/verdict_e18.py`; every number is taken from the two comparison tables):

*Development tasks: 9 shared tasks; e17-sf-dev:conv n=18, e17-sf-dev:check n=18, e17-sf-dev:auto n=18, e17-sf-dev:auto-repl n=18, e17-sf-dev:auto-repl+map n=18, e17-sf-dev:cmcp-repl n=18. Held-out tasks: 8 shared tasks; e18-sf-heldout:conv n=24, e18-sf-heldout:check n=24.*

| Measure (`check` against `conv`) | Development tasks | Held-out tasks | p, held-out | Verdict by the rule fixed in advance |
|---|---|---|---|---|
| Turns repairing an unreadable file, per run | −3.39 (−73%) [−6.47, −0.30] | −1.54 (−66%) [−3.08, +0.00] | 0.12 | same direction (lower with `check`), not established |
| Turns per run | −4.78 (−14%) [−8.95, −0.60] | +1.33 (+6%) [−1.69, +4.35] | 0.49 | **not confirmed** (lower on the development tasks, higher here) |
| Output tokens per run | −4,082 (−24%) [−7,115, −1,049] | +351 (+5%) [−1,189, +1,891] | 0.58 | **not confirmed** (lower on the development tasks, higher here) |
| Passed | −5.6 points [−18.4, +7.3] | +0.0 points [−14.9, +14.9] | 1.0 | no claim was made in advance; the interval is the result |

By task:

| Task | `conv` | `check` |
|---|---|---|
| sf-03-rename-index-by | 3/3 (6) | 3/3 (7) |
| sf-05-csv-export-lazy | 3/3 (24) | 3/3 (24) |
| sf-07-coupon-codes | **2/3 (36)** | 3/3 (40) |
| sf-09-extract-tally | **2/3 (8)** | **2/3 (15)** |
| sf-11-with-timing-hygiene | 3/3 (18) | 3/3 (13) |
| sf-14-event-lines-detail | 3/3 (30) | 3/3 (30) |
| sf-15-shipping-zones-config | 3/3 (29) | **2/3 (28)** |
| sf-17-order-totals-bug | 3/3 (19) | 3/3 (24) |
| **all** | **22/24** | **22/24** |

*Cells: runs passed / runs, and in parentheses the mean number of turns; bold where a run failed.*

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

*4 of 48 runs failed the hidden tests.*

| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |
|---|---|---|---|---|---|---|---|
| sf-07-coupon-codes | `conv` | 3 | max-turns | 40 | 19,122 | did not run to a summary | last line: /tmp/clojure-13991237641061071877.edn |
| sf-09-extract-tally | `check` | 1 | finished | 17 | 6,651 | 6 failures, 0 errors in 453 assertions | `sales-report-over-http-test`, `daily-revenue-test` |
| sf-09-extract-tally | `conv` | 2 | finished | 9 | 2,399 | 6 failures, 0 errors in 453 assertions | `sales-report-over-http-test`, `daily-revenue-test` |
| sf-15-shipping-zones-config | `check` | 1 | max-turns | 40 | 12,982 | did not run to a summary | last line: /tmp/clojure-13269745086489471698.edn |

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


## 7.9 Retrieval: which method would put the right code in view? (offline, no model calls)

**Question.** The brief lists more than a dozen ways to select context (§15). Before building any of them into the agent, a cheaper question can be answered without the model: given only the text of a task, does the method *rank the code that has to change* near the top, and how much context does it cost to get all of it?

**Set-up** (`bench/scripts/retrieval_eval.py`). The unit is a top-level definition of the storefront project, in `src/` or `test/` (251 definitions; about 27,300 tokens in all, 13,100 of them sources). The gold set of a task is the existing definitions that its reference solution modifies or removes. This is evaluator-side use of the references; nothing of it reaches the agent. Two sets of queries:

- the prompts of the 9 storefront **development tasks**, which describe symptoms the way a bug report does (8 of them change an existing definition; 24 gold definitions). The held-out tasks were not read;
- the 40 **edit-benchmark instructions**, one sentence each, most of which name the function to change (39 concern Clojure source files, and 36 of those change an existing definition; 45 gold definitions).

Each method produces a ranked list of definitions. Recall is read off at a context budget, because a method that returns whole files or adds neighbours must pay for them.

| Method | Symptom prompts: MRR¹ | recall within 1k tokens | 2k | 4k | 8k | every gold definition within 4k | Instructions: MRR | recall within 1k |
|---|---|---|---|---|---|---|---|---|
| Names in the task text that are vars or namespaces of the project | 0.35 | 29% | 53% | 55% | 57% | 3 of 8 | 0.88 | 99% |
| Keyword ranking (BM25) over definitions | 0.47 | 33% | 56% | 67% | 86% | 4 of 8 | 0.91 | 100% |
| Keyword ranking over files, definitions returned file by file | 0.14 | 43% | 66% | 82% | 84% | 6 of 8 | 0.26 | 62% |
| Text embeddings over definitions (bge-small-en-v1.5, local, CPU) | 0.63 | 59% | 63% | 72% | 77% | 4 of 8 | 0.88 | 97% |
| Rank fusion of names, keywords and embeddings | 0.70 | 48% | 60% | 79% | 86% | 5 of 8 | 0.99 | 100% |
| Rank fusion of names and keywords | 0.48 | 26% | 61% | 78% | 86% | 5 of 8 | 0.94 | 100% |
| Keywords, plus one hop in the call graph after each hit | 0.45 | 30% | 38% | 68% | 79% | 4 of 8 | 0.90 | 95% |
| Names and keywords, plus the tests that use each hit | 0.32 | 29% | 44% | 61% | 71% | 4 of 8 | 0.86 | 99% |
| *Reference:* the project map (file, namespace, names; 1,490 tokens) | names 19 of 24 | | | | | | names 33 of 45 | |
| *Reference:* the whole project (27,300 tokens) | 100% | | | | | | 100% | |

¹ Mean reciprocal rank of the first gold definition. Tokens are estimated as characters / 3.4.

**Findings** [M], with their reading [J]:

1. **How the task is phrased matters more than how the context is retrieved.** For instructions that name what to change, the plainest method is enough: exact names or keywords put the definition first or second and everything needed inside 1,000 tokens. For symptom descriptions no method is reliable at a small budget: the best one gets every definition to change into 4,000 tokens for 5 of 8 tasks (6 of 8 for whole files).
2. **Methods fail on different tasks.** Name matching returns nothing useful for the two tasks whose prompts name no function; keyword ranking places the only gold definition of one task at rank 25 because the prompt talks about the symptom's vocabulary (HTTP status, tags) and not the cause's. Embeddings give the best first hit (0.63 against 0.47), fusion the best ranking overall, and still a fifth of the gold definitions lie outside 4,000 tokens.
3. **Call-graph expansion and attached tests cost more context than they return** when used to fill the context in advance: at 2,000 tokens recall drops from 56% to 38% with one hop. They are navigation aids for an agent that already stands in the right place, which is how the prototype offers them (an outline tool, and plain `grep`).
4. **At this project size the trivial options dominate.** The map costs 1,490 tokens and names 79% of the definitions to change (the rest are private helpers). The whole project costs 27,300 tokens, a quarter of the loaded context window. An embedding index would add a second model, an index to keep fresh after every edit, and a retrieval step that still misses a fifth of the definitions at 4,000 tokens.

**What this does not show.** Recall of definitions is not task success: the brief asks for the downstream effect, and that is measured by the `+map` arm of the storefront experiment (7.7) and by the context-dilution probe (7.3). The sample is one project and eight symptom-style tasks; reference solutions are one of several valid sets of changes; nothing here says how retrieval behaves in a project ten or a hundred times larger, where neither the map nor the whole tree fits. For that case the table suggests the order in which to try things: a map, then keyword ranking over definitions, then fusion with embeddings — and it suggests measuring against symptom-style prompts, since instruction-style prompts make every method look good.

**Not compared.** Of the brief's list: static namespace dependency graphs and call graphs appear as the expansion step; symbol lookup as name matching; keyword search, embeddings and hybrid retrieval as shown; full-file context as the file-level row. Semantic code search by a hosted service, long-term project memory, summaries and conversation compaction were not evaluated — the agent runs of this study stayed within about half of the context window on the tasks used (largest prompt of any storefront development run: 56,490 tokens of 109,824; mean of the largest prompts 25–32k by arm), so there was nothing for compaction to do.


## 8. Trajectory analysis

The traces of every run are kept in full: each request with its token counts and timings, each tool call with its result. This section reads them for the eight things the brief asks about and for the patterns that recur. Material: the 168 runs on the standalone tasks (E02, E08, E08b; 2,703 turns) and the 108 runs on the storefront development tasks (E17; 3,131 turns), classified by the scripts of Appendix A.4; every failed run was read to its end, and the runs quoted were read in full. The 48 runs on the held-out tasks (E18; 1,050 turns) are described in Section 7.8 and compared in 8.11.

### 8.1 The shape of a run

[M] A baseline run looks at the project for two turns, then alternates between editing and verifying, and stops one turn after its last green test run. By kind of turn: editing 34%, running tests 23%, looking (read, search) 23%, running other code 12%, answering 5%. The first test run or evaluation comes at turn 6 (median). The most frequent sequences of three turns in runs that pass are edit–edit–edit (8%), look–look–edit (7%) and edit–edit–test (7%).

Length predicts failure: of the 168 runs, 95% of those with at most 10 turns passed, 90% of those with 11–20, 75% of those with 21–30 and 73% of those with more. Failed runs use 24.9 turns and 14,400 output tokens on average, passed ones 14.9 and 6,400. Two tasks hold 14 of the 20 failures (concurrency 8, lazy sequences 6).

### 8.2 Unnecessary calls

| What | How often [M] | What removes it |
|---|---|---|
| A turn that only verifies what the previous turn edited | 2.9 per run, 16% of all turns; the model issues several calls in one turn in 11% of its turns (several edits, or several reads) but never an edit together with its verification | running the tests automatically: 1.3 per run in `auto` — without a gain in total turns (7.1) |
| A second test run because the first one's output was cut off by the model's own `head` or `tail` | 74% of test runs are piped; the message was lost 7 times in 5 of 48 runs | a test report that is short to begin with: with `clj_test` on offer the piped runs fall to 17–33% of all test runs |
| Looking at a file again after an automatic repair | after 46% of the repair notes (8% after an ordinary change) | not removed; the note already shows the changed lines. The cost is one turn against a median of four for repairing by hand |
| Running the tests oneself after an automatic report said they pass | after 35% of the green reports | — |
| Repeating a call with the same arguments | 0.08 per run | — |
| Reading a file twice, or reading back what was just written | 0.00 and 0.02 per run | — |

[J] The redundancy this model produces is not repetition; it is the fixed cost of a protocol in which every question to the system takes a turn.

### 8.3 Missing information

[M] What the model lacked at the moment it needed it, as seen in the turns that followed:

- **Where a file stopped being readable.** The reader reports the end of the file or the line of an opening delimiter. The model then counts parentheses by hand, with `awk`, or by re-reading the file; each attempt moves the imbalance. Seven of the 24 baseline episodes took more than five turns (Section 4.2).
- **Why a command did not return.** A hang gives a timeout and no output. In one run of the `check` arm the model spent 13 turns on shell experiments under a 15-second limit, five of which ran into it, to find a tail of `nil`s produced by `(when s …)` on a `rest` that is never nil. With the stall report it gets the thread, the reason and the line (Section 5.4).
- **The signature it had just changed.** 76 of the 124 wrong-arity findings in the runs with checks concern the project's own functions: the model changes the parameters of a helper and misses call sites (`lookup is called with 1 arg but expects 2`: 34 findings in 6 runs of the same task). Without the note this surfaces as an exception at the next test run.
- **That `recur` cannot cross `lazy-seq`.** 37 further findings, in 12 runs of the lazy-sequence task, are a `recur` that expects no arguments: the model writes `(loop [coll …] (lazy-seq … (recur (rest coll))))`, the loop it would write eagerly, and the recursion point inside `lazy-seq` is the sequence's own thunk. The compiler's message ("Mismatched argument count to recur, expected: 0 args") does not say why.
- **What the visible tests do not check.** Ten of the fourteen failed runs of the arms with checks ended with every visible test green.
- **The idiom.** For the concurrency task 20 of 21 runs built a single-flight protocol by hand from promises, compare-and-set loops and futures (30 added lines in the passing baseline runs); the reference is a `delay` stored in the atom (5 lines), which one run used. No tool result could have told the others.

### 8.4 Irrelevant context

[M] On the standalone tasks context is never scarce: the largest prompt of a run is 12,100 tokens on average over all 168 runs (12,800 in the baseline) and 43,200 at most, of 109,824. Tool results add 13,600 characters per baseline run — 35% test output, 31% file reads, 30% other shell output. In the arms `repl` and `full`, which have `clj_test`, the test output falls to 21% and 17% of a smaller total (9,300 and 8,600 characters); in `auto-repl` to 8% of 11,500. Automatic test reports add 1,300–1,400 characters per run.

[M] On the storefront the prompts are two and a half times as large and still far from the limit: the largest prompt of a baseline run is 31,900 tokens on average and 49,000 at most; with checks 25,000–26,000 on average (56,500 at most, in one run). Tool results add 44,000 characters per baseline run, and what they consist of changes: 44% file reads, 27% other shell output, 18% looking around through the shell (`ls`, `grep`, `cat`), 10% test output. With the project map and the REPL the total is 33,900 characters, 65% of it file reads and 4% looking around. The precision of the model's exact-text edits does not fall with the size of the prompt in the range reached (Section 7.3).

### 8.5 Decisions that caused errors

| Decision | Seen in [M] | Consequence |
|---|---|---|
| Counting delimiters by hand after a reader error | 16 of 48 baseline runs | 13% of all baseline turns (10% after unbalanced delimiters, 3% after other reader errors); 3 failed runs |
| Trying blocking or unbounded code in the shell | `conv`: 13 commands over 30 seconds | 82% of the arm's tool time |
| Cutting test output with `tail` before knowing what it says | 74% of baseline test runs | lost messages, repeated runs |
| Building a concurrency protocol instead of using `delay` | 20 of 21 runs of that task | 8 of the 21 failed; the most expensive task per pass |
| Forcing a lazy sequence at the wrong place (`doall` before the `map` that has the side effect; realizing a whole sequence to dedupe it) | 4 failed runs | wrong behaviour on inputs the visible tests do not contain |
| Changing a test fixture so that the run's own test passes | 1 run | hidden test fails |
| Writing a test runner of one's own to find which test hangs | 1 run (`auto`), 20 turns | compute limit |
| Continuing after the task is done: a script that checks laziness, whose own bugs are then debugged | 1 baseline run, 8 turns | turn limit (the run passed) |

### 8.6 Preventable failures

[J on the classification, M on the counts] The 20 failed runs of 168, by what would have prevented them:

| Preventable by | Failed runs | Evidence that it works |
|---|---|---|
| Deterministic tooling: repair of unbalanced delimiters | 3 (all in the baseline) | 0 such failures in 120 runs with checks |
| Deterministic tooling: bounded, explained execution | 2 (`check`: turn limit after shell experiments that timed out; `auto`: compute limit after the automatic run switched itself off) | no run of a REPL arm ended at the compute limit; the second case is a defect of a rule in the prototype (Section 11, roadmap) |
| Context: one idiom ("store a `delay` in the atom") | 6 of the 8 concurrency failures | untested [H] |
| A completion check against the task's stated requirements | 5 (duplicates within one file, the bundled fixture, an empty trace, a string comparison) | untested [H] |
| The model: sequence semantics | 4 | — |

So five of the twenty are failures that deterministic tooling prevents or would prevent, and they are the ones the measured arms removed. Eleven are candidates for context — an idiom, a checklist — which this work did not test in agent runs. Four need a better model or more tests.

### 8.7 Operations that can be combined

[M] Three combinations are visible in the traces:

- **Edit and verify.** Done by `auto`: one turn instead of two, 1.6 turns per run saved in round trips.
- **Several edits to one file.** 38% of the baseline's edit calls (116 of 305) come in turns with several edits to the same file. A check after each of them judges states the model never meant; the first version of the tool did that and reported stale findings (Section 7.1). The check now runs once, after the last edit of the turn.
- **Write and run in one shell command.** Seen once; a check after the command comes too late for it (7.1).

### 8.8 Feedback that caused corrections

[M] Section 7.1 gives the table of what the model did after each kind of note. In short: after a lint note with an error the next turn is a change in 60% of the cases and a test run in 8%; after a change without a note it is 39% and 49%. After an automatic test report with failures the next turn is a change in 76%. No run with checks ended with clj-kondo errors in its code (2 of 48 baseline runs did). Warnings are acted on as well: after a note with warnings only (35 turns; unused bindings are the commonest, 87 findings in all) the next turn changes the same file in 63% of the cases. At the end, one of the 120 runs with checks has more clj-kondo warnings in its code than the task started with (3 of 48 baseline runs); 17 of them have a warning at all (10 of 48), and in 15 it is the one that the starting code of one task carries.

One kind of feedback made things worse before it was changed: a repair note that said only *that* closers had been re-inferred, not which. The model distrusted three correct repairs in a row and blamed the tool for its own later mistakes (journal, E04). Since the note shows each changed line as it now is, no such episode occurred.

### 8.9 Interventions that reduced reasoning

[M] Thinking tokens per run: baseline 4,025; arms with checks 3,607 (−10%, not distinguishable from zero); the two arms with a REPL and without automatic test runs lie 22% and 19% below the baseline runs of their own experiment (3,702), with intervals that include zero. Nothing here reduces reasoning by an amount these experiments can confirm. The large reduction was already there before any tool: with tools at hand the model verifies instead of deliberating — 3 of 853 baseline responses think for more than 4,000 tokens, against 15 of 130 answers in the single-request probe that ran into the token limit (Section 4.1). Nor does tooling make up for reasoning that is switched off: at low effort and without thinking the arm with checks passed as often as the baseline (26 and 25 of 32), while its effect on unreadable files was the same as at default effort (Section 7.3).

### 8.10 Recurring patterns of success

[M] What the runs that pass have in common, and what the tools changed about it:

- **Short loops.** Passing runs are short (median 11 turns) and verify early. In the REPL arms the dominant sequence becomes evaluate–evaluate–evaluate (11% of all three-turn sequences in `auto-repl`): small experiments in the running process instead of test runs.
- **Tests first for behaviour that is hard to see.** The model writes tests for its changes (+17 lines per baseline run) and, for laziness and concurrency, its own probes (counters in `map` functions, promises as gates). These probes are where its shell experiments hang; in a REPL the same probes are bounded.
- **Trust in the visible tests.** The model stops one turn after the last green run in every arm. This is efficient when the visible tests are the specification and the source of most remaining failures when they are not.

### 8.11 The larger project: what changes

[M] The same model with the same four tools on the standalone tasks (baseline, 48 runs), on the storefront development tasks (E17; baseline, 18 runs) and on the storefront held-out tasks (E18; baseline, 24 runs):

| Per baseline run | Standalone tasks | Storefront, development tasks | Storefront, held-out tasks |
|---|---|---|---|
| Turns | 17.8 | 33.1 | 21.2 |
| Runs ended by the turn limit | 5 of 48 (3 of them failed) | 8 of 18 (all passed) | 3 of 24 (1 failed) |
| Output tokens | 7,700 | 16,700 | 7,700 |
| Turns before the first change | 2.1 (12% of all turns) | 4.8 (15%) | 4.3 (20%) |
| Changes to files | 7.9 | 14.5 | 8.7 |
| of which through the shell (redirection, `sed -i`, scripts) | 15%, in 19 of 48 runs | 22%, in 11 of 18 runs | 9%, in 11 of 24 runs |
| Test runs | 4.2, 74% of them piped through `head` or `tail` | 6.9, 91% piped | 3.2, 87% piped |
| Turns making a file readable again | 2.3 (13.0% of all turns), in 16 of 48 runs | 4.6 (13.9%), in 11 of 18 runs | 2.3 (11.0%), in 9 of 24 runs |
| Largest prompt, tokens | 12,800 | 31,900 | 16,700 |

The bullets compare the first two columns; the third is taken up below them.

- **Everything doubles except the share lost to syntax, which stays at a seventh** — but it now reaches most runs (11 of 18 against a third), because every task touches several files and edits a test file more than once. Of the 80 delimiter repairs made in the arms with checks, 49 are in test files: long `deftest` forms with nested `testing`, `is` and literal data are where closers go wrong.
- **The turn limit becomes the main way a baseline run ends** (8 of 18). A budget of 40 turns that the standalone tasks hardly touch is tight here; the arms with checks reach it in 12 of 72 runs.
- **Searching becomes visible but stays small**: 4.8 turns before the first change, 15% of the run. The map removes 1.7 of them (7.7).
- **More changes go around the edit tool** (22% through the shell), which is why a check bound to the edit tool alone would miss a fifth of the changes on this project; the checks here follow the files.
- **The failures change kind.** On the standalone tasks failed runs are about laziness, concurrency and requirements the visible tests do not check (8.6). On the storefront, with checks, they are requirements read wrongly and confirmed by the model's own tests (two runs), a behaviour the visible tests do not pin down (one) and a budget lost to hanging experiments (one); without checks but with tools on offer (`cmcp-repl`), two runs were lost to a single stray delimiter in an `ns` form that the loader reported as a missing class (7.7).

[M] **The held-out tasks are smaller than the development tasks.** The split into development, validation and test tasks was made when the tasks were written, before any was run, and it turned out uneven: the baseline needs 21 turns on the held-out tasks against 33 on the development tasks, makes 8.7 changes against 14.5 and reaches the turn limit in 3 of 24 runs against 8 of 18. It looks around as long before the first change (4.3 turns) and loses a slightly smaller share of its turns to unreadable files (11%, in 9 of 24 runs). In size of the work the held-out tasks resemble the standalone tasks; in what has to be found first, the development tasks. This matters for reading Section 7.8: there were half as many reader-repair turns to remove per run (2.3 against 4.6), and the saving over the whole run that the development tasks showed did not appear.

### 8.12 What each recurring pattern should become

The brief asks whether recurring patterns should turn into workflows, composite tools, extensions, skills, retrieval policies or training data (§23). What the traces support:

| Pattern in the traces | Should become | Status here |
|---|---|---|
| A reader error, then delimiter counting by hand | a deterministic step after every change: repair where indentation decides, report always | built and measured (7.1, 7.2) |
| A look at the file after a repair (56% of repairs; 8% after other changes), a dispute after a few | a repair note that explains itself: the deleted opening line, the form a removed closer would have ended, an edit that was reversed | [H], roadmap item 3 (7.2, 7.8) |
| Edit, then a turn that only runs the tests | a deterministic workflow in a harness extension: the test run rides on the edit | built and measured; no net saving on small tasks (7.1) |
| A blocking experiment typed into the shell | a composite tool: evaluation with reload, deadline and stall report; for scripts, a watchdog | the tool is built and measured (7.1); the watchdog covers test runs only (roadmap) |
| Test output piped through `tail`, message lost | a compact formatter that applies to every test run of the user | built (the guard); with a test tool on offer the piping falls to 17–33% of test runs |
| A changed signature, callers missed | a diagnostics delta on the edit | built and measured: 76 such findings; after a lint note with an error of any kind the next turn changes code in 60% of the cases |
| A hand-built concurrency protocol where a `delay` would do | a line of context — a skill in the narrowest sense, attached to the moment it applies | [H], roadmap item 6 |
| "Done" with green visible tests and a stated requirement unmet | a completion check against the task text | [H], roadmap item 7 |
| Two or more turns of looking before the first change | a context policy: a generated map of the project | measured (7.7): 4.4 instead of 6.1 turns before the first change (p = 0.006); no measurable effect on the whole run |
| Runs that pass, end on their own and leave lint-clean code | training examples | selection pipeline built and verified on these runs (`training/build_dataset.clj`: 11 trajectories selected from 20 runs of one arm of an early experiment); no model trained |
| Repair episodes (error, attempts, resolution) | a fine-tuning dataset for self-correction | extraction built (170 episodes from 80 development runs); not used |

The traces themselves are kept in full (`results/`, one JSON line per model response and per tool call, with usage and timings) so that they can be re-read with other questions.


## 9. Alternative architectures

Four architectures were considered. Three were built and run with the model at least in part; the fourth could only be assessed. They differ in *who has to act* for Clojure-specific help to arrive, which turned out to be the property that matters most for a small model.

| | A. Tools the model calls | B. Feedback on the harness's own tools | C. Clojure-native harness | D. B + specialized model |
|---|---|---|---|---|
| Idea | an MCP server (or skill + CLI) offers REPL evaluation, structural edit tools, repair and lint on request | a thin adapter appends deterministic findings — repair report, lint delta, test delta, stall diagnosis — to the results of the tools the harness already has; two optional tools | an agent loop of its own: form-addressed editing instead of text edits, REPL-first workflow, a structural context engine, possibly constrained decoding | B, plus a LoRA adapter trained on verified trajectories from B |
| Exists as | clojure-mcp, neorepl, Backseat Driver, …; here: `cmcp-repl`, `cmcp-full`, and formwork's own MCP server | here: formwork (`check`, `auto`, `auto-repl`; Pi extension; hook command) | kmet-agent, samizdat, dirge, vis, Psi; here only its ingredients: `full` (form tools), the edit-interface benchmark, `+map` | nowhere for Clojure; pipeline in `training/`, not trained |
| Who must act | the model: choose the tool, build the call | nobody: it rides on results the model reads anyway | the model, but with no alternative | nobody (B) + training |

### 9.1 Evaluation

*Measured effectiveness and efficiency are filled from Section 7; all other rows are engineering judgment [J] unless a measurement is cited.*

| criterion | A. tools the model calls | B. feedback layer | C. Clojure-native harness | D. B + adapter |
|---|---|---|---|---|
| **Measured effectiveness** (pass rate) | clojure-mcp's REPL profile on the storefront: 15 of 18 against 18 of 18 for the baseline (p = 0.17); standalone tasks: 15 of 16 with the REPL profile and 15 of 16 with the full tool set, against 20 of 24 (p = 0.60 and 0.64; 7.6) | no detectable difference from the baseline: standalone tasks 88.3% of 120 runs against 87.5% of 48 (7.1); storefront development tasks 68 of 72 against 18 of 18 (p = 0.56); held-out tasks 22 of 24 in both arms (7.8) | form tools next to text edit: 20 of 24, as the baseline (7.1). Edit interfaces in isolation, at high effort: whole file 100%, exact-text and line-range edits 90%, form by name 80%, patch 28%, expression replacement 23% (7.4). Project map: 18 of 18 against 16 of 18 without it (p = 0.50) | not measured |
| **Efficiency** (turns, output tokens per solved task) | storefront: turns as the baseline (+1%), output tokens −18% (p = 0.079), compute time −38% (p = 0.025), 11 of 18 runs at the turn limit; standalone tasks: REPL profile as the baseline (turns +2%, output tokens +2%, turns on unreadable files −5%), full tool set no project file left unreadable (turns attributed to reader errors −88%, p = 0.078) with output tokens +90% (p = 0.004) and 2.7 times the prompt tokens (7.6); tool definitions cost context on every request: 5.7k characters (REPL profile) to 30.5k (full tool set) against 1.9k for the baseline [M] | turns on unreadable files −81% (standalone), −87% (storefront development tasks), −66% (held-out tasks, checks alone). Whole runs: standalone tasks turns −13% (p = 0.051), output tokens −6% (p = 0.49); development tasks turns −19% (p = 0.004), output tokens −24% (p = 0.002); held-out tasks, checks alone, turns +6% (p = 0.49), output tokens +5% (p = 0.58) — the saving over the whole run was not confirmed (7.8); no tool definitions for the checks; the notes add 330 characters per run (`check`: 23% of the edits carry one) to 1,400–1,600 (with automatic test reports), of about 12,000 characters of tool results per run | per single edit at high effort (7.4): exact-text edit 226 output tokens, none failing to apply; form by name 377, 4 of 40 failing to apply; expression replacement 225, 30 of 40; patch 311, 25 of 40; whole file 1,862, none | published: fewer turns in the training harness; not measured here |
| **Technical feasibility** | available today | built and run here; needs a harness that lets an extension or hook add to tool results — Pi, Claude Code, Qwen Code, Codex, OpenCode, ECA do (Section 6.5) | feasible (several exist); the work is the harness, not the Clojure part | training route unverified for this model family; needs GPU and hundreds of tasks |
| **Implementation complexity** | none for users of an existing server; a server of one's own is small once the functions exist (160 lines here) | ≈3,000 lines for the core, 100–250 per adapter | a whole agent: loop, context management, provider quirks, UI, permissions, sessions | B + data generation + training + adapter distribution per model and quantization |
| **Maintenance burden** | tracks MCP revisions and each client's tool-exposure defaults (deferred tools, code mode) | tracks each harness's extension API — one small file each; clj-kondo's finding types | tracks every model provider and every expectation users have of a harness | retrain for every base model, every harness change, every quantization |
| **Portability** | any MCP client | any harness with result post-processing; degrades to A (MCP) or to a plain CLI elsewhere | none: it *is* the harness | tied to one model file |
| **Compatibility with existing harnesses** | high in principle; in practice MCP tools sit behind an indirection by default in Pi, OpenCode V2, Qwen Code and Claude Code (Section 6.5) | high where hooks exist; built-in tools keep their names and schemas, so the harness's own prompts stay valid | replaces them | as B |
| **Compatibility with different models** | depends on the model's tool selection: evidence here and in prior work that offered tools go unused (Section 7.1; clj-surgeon 0 of 4) | independent of tool selection; notes are plain text | needs a model that follows an unfamiliar tool surface — the published Common Lisp runs on this model class are discouraging (Section 6.4) | one model |
| **Reuse of existing components** | complete (use clojure-mcp) | Babashka, edamame, rewrite-clj, clj-kondo, the project's own test runner; own repair engine | could reuse B's core | B + Unsloth |
| **Licensing** | clojure-mcp EPL-2.0 | own code (MIT proposed); dependencies EPL-1.0 / MIT, none copyleft beyond file level | mixed: samizdat and dirge GPL-3.0, kmet-agent EPL-2.0, vis Apache-2.0, Psi without a licence file | base model Apache-2.0; training data needs per-repository licences |
| **Adoption barriers** | install a server, a running nREPL, per-client configuration | one binary and one adapter file; nothing to learn — the agent's tools look the same | switch harness | download and serve a second artifact; trust in an adapter's side effects |
| **Security** | a server with code execution in the project JVM; network transport options | no network, no model calls; executes only the project's tests and what the agent evaluates; state in the user's cache | as any harness | adapter provenance |
| **Extensibility** | add tools (each one more choice for the model) | add checks (each one more deterministic note); the two tool layers remain optional | unconstrained | — |
| **Community value** | exists | new: measured, harness-neutral; plus the benchmark, which lets anyone re-measure with their own model | fragmenting: another harness | low until the tooling is stable |

### 9.2 Where each responsibility belongs

The brief names nine places where a responsibility can live (§19). The allocation this study supports [J, from the measurements cited]:

| Place | Belongs there | Does not belong there | Evidence |
|---|---|---|---|
| The model | deciding what to change and writing it as text; choosing what to try | counting delimiters; remembering to verify; building well-formed structural arguments | 7.1, 7.4 |
| The inference server | the reasoning-effort setting; a prefix cache that survives a few interleaved conversations | syntax by grammar (it collides with thinking here) | 2, 7.3 |
| The general-purpose harness | the loop, the four tools, permissions, context management, and a way for others to post-process tool results | Clojure knowledge | 6.5 |
| A harness extension | calling one command after a tool result and appending what it prints; registering two tools | logic of its own (the adapters here are 100–260 lines) | 7.6 |
| An MCP server | the optional tools, for clients without hooks | the core benefit: a server cannot see the harness's own edits, and its tools must be chosen | 6.5, 7.6 |
| A reusable Clojure library | repair, check, test-run delta, condensed reports, form addressing | anything that needs a model | 5 |
| A persistent workspace service | only the project REPL, started on demand and ending by itself, and a state directory outside the project for deltas | a daemon the user has to manage | 5.2 |
| Deterministic development tools | reading (edamame), rewriting (rewrite-clj), static analysis (clj-kondo), the project's test runner | — | 5.6 |
| An external retrieval component | nothing at this project size | an embedding index and a second model | 7.9, 7.7 |

### 9.3 Conclusion

**B, the feedback layer on the harness's own tools, is the architecture the measurements support — for a narrower reason than the development tasks alone suggested.** [M for the numbers cited, J for the choice]

- *It is where the one robust effect is.* Fewer turns on unreadable files, and no run that ends with unreadable code: every experiment shows this, and the part that needs no decision from the model produces it. The checks alone (the arm `check`) show −51% on the standalone tasks (p = 0.31), −73% on the development tasks of the larger project (p = 0.021) and −66% on its held-out tasks (p = 0.12); over all 25 tasks −67% (p = 0.001). In turns, output tokens and passes, nothing that was added to the checks could be separated from them at the sample sizes used here (7.1, 7.7); the nearest to a separate effect is the compute time of the arms with a watched REPL on the standalone tasks: −61% to −64% against the baseline (p ≤ 0.003), and against the checks alone the same size but just short of the threshold (p = 0.06 to 0.07; third bullet).
- *It is not a demonstrated way to cheaper or more successful runs.* The saving over the whole run that came with the checks on the development tasks (−14% turns, −24% output tokens) was not there on the held-out tasks (+6%, +5%; Section 7.8), and no architecture raised the pass rate anywhere. B is chosen because it removes a kind of work at no measured cost, not because it was shown to make the model better at the tasks.
- *A, tools on offer, delivers what the model reaches for and no more.* The model used an evaluation tool readily under both servers (16 of 18 runs) and a repair tool rarely (in 3 of the 7 runs that met a reader error), so clojure-mcp's REPL profile made runs cheaper in compute time and left their length at the baseline's (7.7). On the standalone tasks the same profile changed nothing measurable: the evaluation tool was used in 6 of 16 runs, the repair tool in the five runs that needed it, after a test run had found the error, so the turns on unreadable files stayed (7.6). The full tool set is a different case, and the instructive one: its editing tools check and complete delimiters on every write, and no project file was left unreadable in its 16 runs (turns attributed to reader errors −88%, p = 0.078), as with the checks of B; what it adds on top — sixteen tool definitions in every request and an unbounded REPL that the model is told to use — came with 90% more output. That is architecture B's mechanism inside architecture A's packaging, and it supports the separation made here: the check belongs in the write path, the tools stay optional. What A adds to B is real and optional: evaluation in the running process is the one tool this model adopts by itself, and it removes the hanging shell experiments that cost the baseline most of its tool time (7.1). It belongs in the product as an optional tool, not as the mechanism.
- *C, a harness of its own, is not supported by anything measured.* Its two distinctive ingredients were tested in isolation. Form-addressed editing is less reliable for this model than the exact-text edit it already knows (80% against 90% of single edits at default effort; expression replacement 23%; 7.4), and was used in 10 of 24 runs when offered (7.1). A structural context engine, in its cheapest form of a generated map, shortened the search by 1.7 turns and did not change a run measurably (7.7). Against that stands the cost of maintaining an agent loop, providers, sessions and a user interface. What is kept of C is small: the outline that generates the map, and form-level tools behind a switch for models that can use them.
- *D, a specialized model on top of B, could not be tried and is not justified yet* (Section 10): B removes the syntactic costs that training would target, and the failures that remain are few, semantic and spread over tasks.

[J] The order of the four is therefore not a ranking of ideas but of who has to act. Help that rides on results the model reads anyway is used every time; help that must be chosen is used when the model thinks of it; help that replaces a habit the model was trained on has to beat that habit first. For a model of this size the first kind is the one to build, and it is also the cheapest of the four to build and to keep working: about 3,000 lines and one small adapter per harness.

[H] The boundary can move. A model that selects tools more reliably shifts value from B to A; a model trained on form-addressed edits would change the verdict on C's editing interface. The benchmark is published with the layer so that both can be re-measured rather than argued.


## 10. Model specialization

### 10.1 What could and could not be done

No model was trained. [M] The provided key is inference-only: every training and model-management route of the server answers 403; the sandbox has no GPU and no weights. (A full-access key was offered during the work but not supplied; the plan for it — read-only discovery first, explicit consent before anything that changes the server — is in the journal.) What follows is therefore an assessment from this project's measurements and from published work, plus the parts of a training pipeline that can be built and verified without training (`training/`).

### 10.2 What would there be to gain?

Specialization can only pay where the model, inside the tooling, still spends effort or fails. The measurements locate that:

- **Syntax** — delimiters, reader errors — is handled deterministically (Sections 5.3, 7.2). Training a model to balance parentheses would spend GPU-days to approximate what an exact algorithm does in a millisecond. [J]
- **Predicting what code evaluates to** is unreliable in exactly the areas where Clojure differs from mainstream languages (Section 4.1) — and asking the runtime is exact and cheap. Not a training target either. [J]
- **Language knowledge in the narrow sense** — unknown functions, wrong arities, invented namespaces — is rare (Section 4.3, rows 1, 5, 8, 9: no invented library function in 48 baseline runs) and is caught by the lint delta at the edit that introduces it.
- **What remains** after tooling, from the 14 failed runs of the arms with checks on the standalone tasks (Section 7.1): five concurrency failures, five from lazy sequences and their edge cases, four requirements the code does not implement although the task states them. The first two groups *are* Clojure knowledge, of a deeper kind than syntax or names: how reference types and laziness behave, and which idiom makes a problem small (a `delay` in an atom instead of a hand-built protocol; no `recur` across `lazy-seq`). This is the one place where the measurements point at what the model knows about the language. The third group is general attention, not Clojure skill.
- **Turns** spent on verification that the harness now does anyway are *harness-specific behaviour* — the one thing fine-tuning inside a fixed harness is reported to improve.

The six training objectives the brief names (§18), against these measurements:

| Objective | What the measurements say | Worth training for? |
|---|---|---|
| A. Language competence | syntax is handled deterministically; no invented library function in 48 baseline runs; the remaining failures sit in the semantics of laziness and concurrency (10 of 14 in the arms with checks) | the only objective with a measured need, and a narrow one; context first |
| B. Idiomatic competence | asked to simplify, every passing run removed all state and loops as the reference does; the style linter finds 0.24 new findings per run (7.5) | no measured need beyond two constructs |
| C. Structural editing competence | an expression-level interface fails on its arguments (31 of 80 applied), text edits with repair do not (7.4) | no: the need disappears with the tooling |
| D. Tool-use competence | no malformed call in 3,040; offered tools are used inconsistently, but the main effect needs no tool selection (7.1) | no |
| E. Efficient trajectories | the model spends turns on verification the harness can do; published adapters gained exactly this, inside one harness | the objective with published evidence; needs a frozen harness |
| F. Self-correction | 114 of 170 repair episodes in early runs were resolved within two turns; the long ones are delimiter spirals, which repair removes | little left to gain |

The data sources, the hazards the brief lists (licensing, contamination, repository-level separation, overfitting, forgetting, adapter portability, inference overhead) and the infrastructure are treated in `training/README.md`; the essentials are in 10.3.

Published evidence, none of it on Clojure (research notes 04 §7):

- An RL-trained LoRA for a 27B model in the Pi harness cut median turns from 59 to 23 and raised the pass rate on 51 tasks from 39.2% to 64.7% with thinking off; the *same base model with thinking at maximum effort* scored 74.5%. The adapter bought efficiency (about a fifth of the generated tokens), not capability. Self-reported; checkpoint chosen partly on the test tasks. [published]
- Supervised fine-tuning of a 27B model on 1,000–1,600 distilled trajectories *lowered* its score in the harness where the base was strongest (42.7% → 28.1% → 40.5% over two versions) and helped in another. Single runs. [published]
- Gains from trajectory fine-tuning that held up used 5,000+ verified trajectories over hundreds to thousands of distinct tasks (SWE-smith, Skywork-SWE, SERA), or reinforcement learning with a verifier (DeepSWE: 64 H100 for six days). [published]
- For a Lisp-family language the only validated recipe is translate-and-test (MultiPL-T, Racket): correctness rose, *style scores fell slightly*. [published]
- LoRA on a mixture-of-experts model: 16-bit base, router frozen; whether the recipe carries over unchanged to this model's architecture is not established. [published / unknown]

[J] Taken together: the expected benefit of an adapter for this model is fewer turns per solved task in one frozen harness — a constant-factor efficiency gain on top of tooling — with a real risk of regression, and no evidence of a gain in what the model can solve.

### 10.3 What it would take

| requirement | status here |
|---|---|
| Verified tasks, hundreds of distinct ones, split by repository | 25 agentic tasks exist; `training/mutants.clj` generates seeded-fault tasks from any tested project ([M] 33 tasks from 40 faults in 92 s on one project) — narrow (bug fixing with visible failing tests) but fully verified and model-free |
| Trajectories from the frozen harness | [M] ≈80 standalone runs per hour on the single slot; E05's `repl` runs yield 11 eligible trajectories on 6 tasks. 5,000 trajectories ≈ 60 slot-hours |
| Selection by execution | `training/build_dataset.clj` (verified): passed, self-terminated, lint-clean, no syntax spiral, cheapest K per task; refuses validation and test tasks |
| Sequence length | [M] whole conversations: median 7,367 tokens, maximum 24,091 — the published recipe trains at 1,024; memory at 16k tokens must be measured before anything else |
| Training route | not executed: `training/train_unsloth.py` (16-bit LoRA, attention modules, loss on assistant turns) or the Studio's own job API on the serving machine, which trains adapters against the served GGUF and attaches them at load time |
| Hardware | estimate from the vendor's tables: 76–96 GB for a 32–40B model at short sequences; the Studio route claims to fit smaller GPUs by spilling to disk — unverified |
| Evaluation | exists: the benchmark, base against base + adapter on held-out tasks, including the idiom metrics |

### 10.4 Recommendation

**Not now.** Fine-tuning is not justified by the evidence of this project. The tooling removes the syntactic costs that are specific to Clojure. The failures that remain are few and concentrated in two semantic areas, laziness and concurrency, for which a far cheaper remedy — one paragraph of idiom in the context, or a diagnostic that explains itself — has not been tried yet and must be tried first (Section 11, roadmap). The available task pool is two orders of magnitude too small. And the one target for which published evidence exists — efficiency inside a frozen harness — presupposes a harness that has stopped changing.

It becomes worth a controlled experiment when three conditions hold: (1) the tool surface is frozen and released; (2) at least several hundred verified tasks from a few dozen repositories exist; (3) measurements with the released tooling show either a stable, harness-specific inefficiency worth a constant factor (for example, verification turns that duplicate what the harness reports) or semantic failures that context did not remove. The experiment should then be the smallest one: one adapter, trained on selected trajectories of the model itself (no teacher), evaluated on held-out repositories for turns and tokens per solved task *and* pass rate *and* idiom metrics, and discarded if the pass rate drops.

The order of spending, by expected return: tooling first; then inference settings (Section 7.3: in agent runs low effort saves 15–25% of the output tokens and thinking off a third, with eight and eleven points fewer passes that the experiment could not establish or exclude); then context for the two semantic areas; then, possibly, an adapter.


## 11. Recommendation

### 11.1 The fourteen questions

**1. What should be built?** A small, harness-neutral **feedback layer for Clojure**, and the **benchmark** that measures it. The layer is a command-line tool and library (prototype: `formwork`, about 3,000 lines) that answers, deterministically and without being asked, the questions an agent has after it changed Clojure code — does it read, what did the change break, do the tests still pass, why does this not return — and appends the answers to the results of the tools the agent already uses. By default only the checks on every change are active — the configuration that the selection rule picked on both task sets; the watched REPL tools, automatic verification and the project map are switches, because their additional effect on turns, output and passes could not be separated from that of the checks at the sample sizes used here (Sections 7.1, 7.7); what the watched REPL adds in compute time is established against the baseline on the standalone tasks (−61% to −64%, p ≤ 0.003) and falls just short against the checks alone (p = 0.06 to 0.07). It is not an agent, not a harness, not an editor and not a model.

**2. Which problems does it solve?** Those that the baseline measurements show to be costly *and* deterministic (Section 4.5):

- unreadable files after edits and the manual delimiter counting that follows (13% of all baseline turns, three of six failed baseline runs);
- commands that hang or run for minutes (78% of the baseline's tool time in 20 commands);
- errors that surface one or several turns after the edit that caused them (wrong arity at a changed call site, unresolved names);
- test output that is cut off by the model's own `tail` or floods the context.

It does not solve what the remaining failures are made of: semantics of laziness and concurrency, and requirements that the visible tests do not check (Sections 7.1, 8.6).

**3. Which improvements were demonstrated with the model?** [M]

- Turns spent repairing unreadable files: −81% (2.3 → 0.4 per run; 48 baseline runs against 120 runs with checks; p < 0.001), and no run lost to a delimiter spiral in 120 (3 of 48 without). Section 7.1.
- Compute time per run in the three arms with bounded evaluation: −50%, −61% and −64% (p = 0.04, 0.002, 0.003), all of it from hangs that no longer happen. Section 7.1.
- Suggestive only: total turns per run on the standalone tasks, −13% pooled over the five arms with tooling (17.8 → 15.4, p = 0.051), −6% for the checks alone (p = 0.62). Section 7.1; see the last bullet.
- Repair accuracy: on synthetic damage with known ground truth, 2,648 of 2,649 errors in closing delimiters restored exactly and none wrongly; in the agent runs, 159 of 173 repairs gave the structure the model meant (63 of 67 on the standalone tasks, 72 of 80 and 24 of 26 on the development and held-out tasks of the larger project); the fourteen others (deleted lines, opener errors, misleading indentation) cost 29 turns and none reached final code. Section 7.2.
- No final code with linter errors in 120 runs with checks (2 of 48 without).
- On the nine development tasks of the larger project (18 baseline runs against 72 with checks): turns repairing unreadable files −87% (4.6 → 0.6 per run, p < 0.001), turns per run −19% (33.1 → 26.9, p = 0.004), output tokens per run −24% (16.7k → 12.7k, p = 0.002), prompt tokens per run −33%. Section 7.7.
- On eight held-out tasks of the same project (the configuration with the checks alone against the baseline, 24 runs each, design and reading rule fixed in advance, run once): turns repairing unreadable files −66% (2.3 → 0.8 per run; p = 0.12, the same direction and size as before, not established by this experiment alone; over all 17 tasks of the project −71%, p = 0.004). Section 7.8.
- **Not demonstrated: a higher pass rate**, anywhere. On the standalone tasks all arms lie between 20 and 23 of 24; on the development tasks of the larger project the baseline passed 18 of 18 and the arms with checks 68 of 72 (p = 0.56); on the held-out tasks both arms passed 22 of 24.
- **Not demonstrated as a general result: a lower total cost of a task.** The checks alone needed 14% fewer turns and 24% fewer output tokens on the development tasks (19% and 24% for the four arms with checks together); on the held-out tasks they needed 6% and 5% more (the intervals, −8% to +21% and −15% to +24%, exclude a saving of the size seen before), and on the standalone tasks the saving was not there either (−6% turns, +7% output tokens). Over all three task sets, for the checks alone against the baseline (25 tasks, 66 runs per arm; table at the end of Section 7.8): 62 against 60 runs passed, turns on unreadable files −67% (p = 0.001), turns −7% (p = 0.22), output tokens −11% (p = 0.11). What is established is the removal of one kind of work, not a shorter run.

**4. Which improvements remain hypothetical?** [H] In order of expected value:

- that the checks shorten the whole run where a task makes the model write much nested code. The development tasks of the larger project, on which the baseline lost 4.6 turns per run to unreadable files, showed it; the held-out tasks, on which it lost 2.3, did not (Section 7.8);
- that the optional layers add to the checks. On the storefront two measures order the four arms as features are added — turns on unreadable files 1.2, 0.8, 0.3, 0.1; runs ended by a limit 5, 4, 3, 1 of 18 — while turns, output tokens, passes and compute time do not, and no step between the arms was established with 18 runs per arm (Section 7.7); the compute-time saving of the watched REPL on the standalone tasks is established against the baseline and just short of it against the checks alone (p = 0.06 to 0.07; 7.1);
- a line of idiom at the right moment for the construct whose absence made a task large and fragile (`delay` for once-only computation): 6 of the 20 failed runs on the standalone tasks (Section 8.6);
- a completion check against the requirements stated in the task: 5 of the 20;
- explanations attached to the compiler's and the linter's most cryptic messages;
- the watchdog extended from test runs to any script the agent starts;
- test selection, so that automatic verification stays fast on large projects;
- everything about other models, other quantizations, larger code bases and longer sessions.

**5. What existing software should be reused?** Babashka as the runtime; edamame (reader with delimiter diagnostics), rewrite-clj (layout-preserving edits) and Cheshire, all bundled in it; clj-kondo for static analysis; the project's own test runner; the harness's own tools, prompts and extension or hook interface. clojure-mcp's REPL profile where a team already works against a live nREPL session: it is small (three tools, 1,100 tokens more in every request), the model used its evaluation tool, and it cut compute time on the larger project by 38% (p = 0.025); it left the turns and the delimiter problems where they were, and on the standalone tasks it changed nothing measurable (Sections 7.6, 7.7). Its full tool set shows that the mechanism recommended here works in a second implementation — its editing tools check delimiters on every write, and no project file was left unreadable in 16 runs — and that the packaging matters: with sixteen tool definitions and an unbounded REPL the output tokens of this model nearly doubled (+90%, p = 0.004; Section 7.6). splint for measuring idiom. MultiPL-E's Clojure problems (after repair of the prompts) for single-request probes.

**6. What new software should be developed?** Only what did not exist (Section 6.6): a delimiter repair that is restricted to what indentation decides and reports every change; the check that follows files instead of one edit tool; the test-run delta; the guard that makes any test run short, bounded and explained; a small evaluation server with safe reload; one thin adapter per harness; and the benchmark with its analysis.

**7. What should explicitly not be developed?**

- **An expression-level structural editor for this class of model.** In isolation it applied in 31 of 80 requests against 80 of 80 for exact-text edits, and more thinking made it worse (Section 7.4); offered next to text editing, form-level tools were used in 10 of 24 runs without measurable benefit (Section 7.1).
- **Retrieval infrastructure** (embeddings, vector stores, indexes) for projects of this size: a generated one-page map names 79% of the definitions a task changes for 1,500 tokens, and the agent's own `grep` finds the rest (Section 7.9). Given to the agent, the map shortened the search before the first change by 1.7 turns and changed nothing measurable in the run as a whole (Section 7.7).
- **Another harness.** The effect does not need one, and a harness is the expensive thing to maintain (Section 9).
- **A large catalogue of Clojure tools.** The model adopts one tool by itself, evaluation; a catalogue of sixteen adds 7,600 tokens to every request and, with an unbounded REPL in it, came with 90% more output (Section 7.6).
- **Model calls inside tools**, sub-agents and LLM-written summaries: they compete for the same single slot.
- **Constrained decoding** for syntax: it collides with thinking on this server, and repair leaves little for it to win.
- **A general idiom engine or automatic style fixes**: the linter finds one nit in every third or fourth solution (Section 7.5).
- **A fine-tuned model**, now (question 9).

**8. Which model and inference optimizations are worthwhile?** [M] The reasoning-effort setting is the one large lever found: in single requests thinking at low effort solves 129 of 161 problems against 100 without, and the default (high) solves 133 for 61% more output tokens, a difference that cannot be told from noise (Section 7.3). In agent runs it is a smaller lever: low effort saves 15–25% of the output tokens and switching thinking off about a third, the number of turns stays the same, and passes go from 43 of 48 to 26 and 25 of 32, which is neither established nor excluded; twelve of the thirteen failures at reduced effort are finished runs with a stated detail wrong. Keep the default effort where correctness counts. The checks neither need thinking nor replace it: their effect on unreadable files is the same at every setting, and with reduced effort the arm with checks passed as often as the baseline. Sampling settings moved nothing measurable (three variants on single functions, two on single edits). Keep the prompt prefix stable and do not send a seed (it disables the prefix cache on this server); keep the number of conversations per model slot at two to four. Added context is not free: with the whole project (33k tokens) in front of a single edit, 31 of 40 edits succeeded against 36 without it, and the text to replace failed to match in 5 trials against none — not established as an effect (the runs were made hours apart), and reason enough to keep added context small and near the change (Section 7.3). Quantization, context size, parallel slots and speculative decoding could not be varied with the access given.

**9. Is model fine-tuning justified?** No, not on this evidence (Section 10): the syntactic costs are removed deterministically; the failures that remain are few and concentrated in two semantic areas for which a paragraph of context has not been tried; the task pool is two orders of magnitude too small; and the published gains from adapters are efficiency inside one frozen harness. The conditions under which a controlled experiment becomes worthwhile are listed in 10.4; the data pipeline for it exists and is verified up to the training step (`training/`).

**10. What is the smallest coherent initial release?** The command-line tool with the checks (on by default) and, behind switches, the guard, automatic verification and the two tools, all exactly as evaluated; the Pi extension and the hook command, each with a settings file tested inside the harness it is for; a README; the unit tests and the repair benchmark in CI. Form-level tools, the MCP server and the project map are left out or marked experimental (proposal, §11).

**11. How should it be distributed?** As one Babashka tool (source repository, installable with `bbin` or a package manager; a single uberjar exists), one file per harness (a Pi package; a settings snippet for hook-based harnesses), and the benchmark as a separate directory or repository with a one-command runner for any OpenAI-compatible endpoint. No service, no account, no model download.

**12. How can its effectiveness be verified independently?** By running the benchmark: tasks with hidden tests, the sandboxed runner, the configurations and every analysis script are in `bench/`; Appendix A gives the command for every table; all raw traces of this study are in `results/`. The repair benchmark needs no model at all. The honest test is a second model and a second code base, which this study could not provide.

**13. Why would the Clojure community adopt it?** Because it asks for nothing: no new workflow, no REPL to keep running, no prompt to maintain, no change of harness — the agent's tools look the same and their results get better. Because it is small, has two dependencies the community already trusts, and never changes a file without saying so. And because the claims come with the means to check them.

**14. How can the project remain simple and maintainable?** By keeping the rule that defined the prototype: the core contains only deterministic answers to questions the agent provably has, each one justified by a measurement; nothing that requires the model to change its habits goes into the core; every note the model can see is pinned by a test, and a change of wording is a release; adapters stay thin enough to rewrite in an afternoon when a harness changes its interface.

### 11.2 Roadmap

Ordered by measured impact first, then by information gained per unit of effort.

| # | Item | Why (evidence) | Effort |
|---|---|---|---|
| 1 | Package the release of question 10 | turns measured effects into something installable | days |
| 2 | Run the benchmark with two more local models and one hosted model; add a second code base and several times the tasks, with a held-out part | every result here is one model on small projects (Section 12.1), and the saving over whole runs that nine development tasks showed was absent on eight held-out ones (7.8): the evidence, not the tool, is what is short | days to weeks |
| 3 | [H] Repair notes that make a second look unnecessary: name an opening line that the edit deleted, the form that a removed closer would have ended, and an edit that the repair reversed | the model looks at the file again after 56% of all repairs (77% on the held-out tasks; 8% after a change without a repair), which there gave back about half of the turns the repairs saved (7.2, 7.8) | days, plus one experiment |
| 4 | Bounded execution for anything the agent runs, not only tests and evaluations | hangs are the largest remaining cost in the arms without a REPL (7.1; one storefront run lost to it, 7.7) | days |
| 5 | Keep automatic verification on after a slow run, with a selection of tests instead of switching itself off | one run lost to the present rule (7.1) | days |
| 6 | [H] Context for the two semantic areas: one line on `delay` for once-only computation, and an explanation attached to the compiler's `recur` message inside `lazy-seq` | 6 of 20 failed runs (concurrency), 37 lint findings in 12 runs (`recur`); the cheapest test of the largest remaining failure class | days, plus one experiment |
| 7 | [H] Completion check against the task's stated requirements | 5 of 20 failed runs on the standalone tasks; one failed run per arm on the held-out tasks changed a behaviour the task had said must stay (7.8) | 1–2 weeks with evaluation |
| 8 | Adapters verified inside Claude Code and Codex CLI; OpenCode plugin; ECA hooks | reach; two of three adapter defects were found only inside the harness (7.6) | days each |
| 9 | Leiningen, Kaocha, shadow-cljs test commands; Windows | reach | weeks |
| 10 | [H] Fine-tuning study under the conditions of 10.4 | efficiency, not capability | weeks, GPU |

### 11.3 Open hypotheses

What this study believes without having shown it, each with the experiment that would decide it.

| # | Hypothesis | Why it is believed | Experiment that would decide it |
|---|---|---|---|
| 1 | The effects carry over to other models, quantizations and code bases | they do not depend on the model choosing a tool; but the error distribution they answer is this model's | the benchmark as it is with two more local models and one hosted one; a second application |
| 2 | One line of context on `delay`, given when a task is about once-only computation, removes most of the concurrency failures | 6 of 8 concurrency failures hand-built what `delay` provides; the reference solution is a `delay` in an atom | the two concurrency tasks, with and without the line, ten runs each; and a check that the line is not applied where it does not fit |
| 3 | An explanation attached to the compiler's `recur` message inside `lazy-seq` saves the turns now spent on it | 37 such findings in 12 runs; the message names the symptom, not the cause | the lazy-sequence task with and without the explanation; turns in the compile-error state |
| 4 | A completion check against the requirements stated in the task reduces "done, tests green, requirement unmet" | 5 of 20 failed runs on the standalone tasks; further cases on the larger project (7.7) | needs a design first (a deterministic check of signatures and names quoted in the task, or one extra model turn); then all tasks, three runs |
| 5 | A watchdog for any process the agent starts removes the remaining runs lost to hangs | two runs lost to shell scripts that wait for ever (7.1, 7.7) | scripted scenarios, then the concurrency tasks |
| 6 | Test selection and a warm JVM keep automatic verification under two seconds on projects ten times larger | per automatic test run: 1.1 s at the median on the small projects, 2.3 s on average for the 76–82 tests of the larger one | open-source projects of 10k–100k lines: time per edit, and the same benchmark design |
| 7 | Other names or descriptions change how often optional tools are chosen | form tools were chosen in 10 of the 24 runs that offered them | description variants of one tool, same tasks |
| 8 | A repair note that names the opening line an edit removed, and the form a removed closer would have ended, shortens recoveries and disputes | 6 of the 14 wrong repairs follow an edit that deleted a line that opens a form; four right repairs were disputed, one for ten turns; four repairs exactly reversed the model's edit, three of them rightly; the model looks at the file again after 56% of all repairs. Refusing to repair was replayed offline for both situations and does not pay (7.2) | the new wording replayed on the edits of the wrong, the disputed and the reversed repairs; then the share of repairs followed by a look, in an agent experiment |
| 9 | A style linter's findings attached to edits improve idiom at no cost in turns or passes | 0.24 new style findings per passing run, concentrated in two rules; on single functions, handing the findings back removed them with one more request for a third of the answers, and the solved problems did not change measurably (7.5) | an agent arm with the linter's findings among the notes, interleaved with the checks alone |
| 10 | Telling the model that a response is its only one makes single edits more complete | incomplete follow-up: 12 items gained, 2 lost (7.4) | finish E09b |
| 11 | Lower reasoning effort with the checks costs fewer tokens at the same pass rate | single requests: low effort loses 4 of 161 problems and saves 38% of the output. Agent runs with the checks (E16): low effort −25% output tokens (p = 0.060), 14 of 16 passed against 23 of 24 at default effort (p = 0.57) (7.3) | open: the saving is there, the pass rate is undecided; the same comparison interleaved, with three times the runs |
| 12 | On projects of 100k lines a map no longer fits and keyword ranking over definitions, then fusion with embeddings, is the order in which to add retrieval | offline ranking on one small project (7.9) | a benchmark on a large code base with symptom-style tasks |
| 13 | Fine-tuning inside the frozen harness buys efficiency (fewer turns), not capability | published results in other languages (Section 10) | the conditions of 10.4: several hundred verified tasks, a GPU, held-out evaluation |
| 14 | Checking against schemas (malli, spec) at the edit would catch data-shape errors early | two storefront tasks turn on data shapes behind an HTTP layer | not designed |
| 15 | The optional layers (watched REPL, automatic test runs, project map) each add to the checks on a larger project | on the storefront two measures order the four arms as features are added (turns on unreadable files, runs ended by a limit), the others do not, and no step is established (7.7) | the storefront development tasks with `check` and `auto-repl+map` only, with several times the runs used here: the differences seen (turns −11%, runs ended by a limit 1 against 5 of 18) are too small for 18 runs per arm |
| 16 | A larger turn budget changes the comparison on the larger project | 8 of 18 baseline runs were cut off at 40 turns, all in a passing state (12.1) | the same arms with 80 turns |
| 17 | The checks shorten whole runs where a task makes the model write much nested code, and not otherwise | development tasks: baseline 4.6 turns per run on unreadable files, runs with checks 14% shorter; held-out tasks: 2.3 turns, runs not shorter (7.8). Two task sets, chosen for other reasons | new tasks in two groups that differ in how much test code has to be written, the checks alone against the baseline, enough runs to see a difference of two turns |
| 18 | A note that names the changed line on which a string opens and does not close ends the search for a missing quote | one run in Pi: the unreadable file was reported at once with the reader's position, six lines below the missing quote, and the model needed 17 turns (7.6); the tokenizer of the repair already knows where a string is left open | scripted scenarios for the note; then the count of such episodes in the existing runs' edits, replayed |


## 12. Risks and limitations

### 12.1 What the evidence does not support

**One model, one quantization, one server.** Every model result is for `Qwen4-35B-A3B` at 3-bit quantization behind one llama.cpp build. The measured failure distribution — delimiters right at writing time and wrong after repeated edits, exact-text edits that mostly apply, no malformed tool calls — is a property of this model. A weaker model, a different quantization or a model with JSON-escaped tool arguments will have a different distribution, and the ranking of interventions may change with it: the prior-art survey found that the main Clojure tool author reversed his advice on structural editing within a year as models changed (Section 6). What transfers is the method — attribute every turn, remove the largest measured cost, measure again — and the benchmark that makes repeating it cheap.

**Small benchmark, wide intervals.** Eight standalone tasks and seventeen tasks on one application, two or three repetitions each. Per-task differences dwarf per-configuration differences; cost differences of a quarter or more are detectable, pass-rate differences below about twenty points are not (Section 3.6). Where the report says two configurations "do not differ", it means "not distinguishable here".

**Development data was reused.** All design iteration used the eight standalone tasks and the nine development tasks of the storefront; the tool's rules (for example what the repair refuses) were shaped by failures on exactly those tasks. The held-out evaluation (Section 7.8) is the only result free of that; it is eight tasks on the same application as the development tasks, written by the same process, and therefore measures generalization to new tasks in a known codebase, not to new codebases. It showed what the reuse was worth: the reduction of the turns on unreadable files was found again in direction and relative size (−66%, p = 0.12, not established by that experiment alone); the saving in turns and output tokens over the whole run was not found. Every efficiency figure in Sections 7.1 and 7.7 is a result on development tasks and should be read with that in mind; so should every comparison in this report that has no held-out counterpart (reasoning effort, clojure-mcp, Pi, the map, the idiom interventions).

**Tasks are small and well specified.** The largest codebase has 1,500 lines of source. Every task has a precise prompt, a fast deterministic test suite and a `deps.edn` project. Nothing here measures: vague requirements, large legacy codebases, slow or flaky test suites, ClojureScript, Leiningen or shadow-cljs projects, multi-module repositories, long sessions with context compaction, or interactive use with a human in the loop. The project map was tested at 15 namespaces; whether it still pays at 300 is an open question [H].

**Synthetic authorship.** Tasks, the application, the edit items and the evaluation-prediction set were written by AI systems (the supervisor and its sub-agents), not sampled from real repositories. They were validated mechanically, but their distribution is what such systems think Clojure development looks like. HumanEval is very likely in the subject's training data; the storefront is not.

**Passing hidden tests is not the same as correct.** Hidden tests check what the prompt states. Idiom and simplicity were measured by proxies — linter findings, counts of loops and state forms, lines, nesting depth, distance from a reference solution — not by expert review. No human Clojure developer read the generated code for this report.

**Statistical independence.** Repetitions of a task share the task; runs of one experiment share the server's load history. Pairing by task (t-intervals over tasks, permutation within tasks) accounts for the first; the second is addressed by interleaving the configurations of an experiment and by a cost measure that does not depend on the server's load (Section 3.5). Experiment E08 was paused and resumed and its second half ran on a slightly newer code version (the two visible differences are listed in the journal); its results are reported per half as a check.

**Single-request results from different times of the day are not comparable to better than ten to fifteen points.** An identical request (81 single functions, low effort) solved 71 and 70 problems in two runs and 62, 59 and 64 in three runs made within half an hour in the evening (Section 7.5); the answers differ, the grading does not, the server reported unchanged settings, and no cause was found. The agent experiments are protected where their arms ran interleaved within one experiment, which holds for the comparisons the conclusions rest on (E08, E16, E17, E18); comparisons across experiments — E08b and E11 against E08's baseline, E16 against E08's default effort, and the one run of E13's design that dates from midday — were marked as not interleaved where they are made, and this finding is one more reason to read them with reserve. Whether the cause of the difference also touches agent runs is not known. The single-request experiments ran their variants one after another: the reasoning-effort comparison of Section 7.3 (three variants within about half an hour; its large difference, thinking off against low effort, was 18 points there and 17 between two runs of the early afternoon, the second of them at a lower temperature), the sampling variants (spread over an hour and a half; nothing was claimed from them), the idiom variants (read against a control of their own batch for this reason) and the context experiment E20 against E09 (hours apart; read accordingly). The single-edit experiments E09, E09b and E09c interleave interfaces and efforts within one run and are not affected within a run; the two efforts of E20 were run one after the other, and each is compared with E09.

**Timing.** All runs queue for one model slot, so wall-clock time measures the queue. The report uses compute seconds (server-side model time plus tool time). Even those depend on load, because prefix-cache hits fell when many conversations were interleaved (Section 3 and journal); token and turn counts do not.

**The turn limit shapes the larger project's numbers.** Forty turns are rarely reached on the standalone tasks (5 of 48 baseline runs) and often on the storefront: 8 of the 18 baseline runs of E17 ended there, 12 of the 72 runs with checks, 11 of 18 with clojure-mcp's REPL profile. A run cut off at the limit is counted with 40 turns and is evaluated in whatever state it had reached, so differences in turns between arms are understated, and a pass at the limit — all eight of the baseline's — means the hidden tests were satisfied at that moment, not that the model had finished. A larger budget would have cost more of the one model slot; it was not varied.

**The sandbox was not tight.** Workers ran as separate users with private home directories, but shared `/tmp`, and until 16:12 on the day of the experiments a scratch file there was readable by the others. Ten of the agent runs made before that hit a name collision (`/tmp/check.clj`, `/tmp/dbg.clj`): their own script could not be written and the next command ran another run's file, which failed on a namespace of a different task in eight cases and on an unknown symbol in two; one run copied a stale file into its project and lost three turns to it. No run is known to have seen another run's work on the same task, the affected runs are spread over the arms, and a turn or three in ten runs explains none of the differences reported — but the channel existed. It was closed for the last third of E17 and for everything after it by a loop that makes such files private within a second (journal 16:13); from then on a collision costs a turn and shows nothing: in four further runs of E17 and in one of the 48 runs of E18 the name was taken, writing and reading were refused, and the run chose another place; none in the 96 runs of E16 and E11 (`scripts/tmp_collisions.py`; the Pi runs of E13 have no harness trace to count from). Process listings of other users were also visible to a run (the harness's command line shows the names of the experiment's arms, nothing about tasks or tests), and loopback ports are shared: the prototype's REPL asks for a token that only its user can read, clojure-mcp's nREPL server does not; no run was seen to connect to another worker's port. A benchmark of this kind needs a private file-system, process and network view per run.

**The supervisor is an AI model.** The harness, tools, tasks, analysis scripts and this text were produced by an AI model under time pressure, with no human review. Mechanical validation, tests and re-derivation of reported numbers from raw data reduce the risk of error but do not remove it; three hygiene defects and several analysis errors were found and corrected during the work (all recorded in the journal), and there is no reason to believe those were the last.

### 12.2 What could not be done

- **No fine-tuning**: the key allows inference only, the sandbox has no GPU and no access to the weights. Section 10 is an assessment and a pipeline, not a result.
- **No constrained decoding in the agentic loop**: on this server a grammar is applied inside the reasoning block and collides with thinking (Section 2).
- **No controlled server-side settings**: quantization, context length, number of slots, cache size and chat template were whatever the server had.
- **No seeds**: a seed disables the prefix cache on this server, so no run is exactly reproducible; reproduction means "same distribution".
- **Existing harnesses were compared selectively**: Pi was run with and without the extension on the eight standalone tasks, once each; Qwen Code was used to verify the hook adapter (one real-model session); OpenCode, ECA, Aider and Psi were studied from source and documentation only (Section 6). The Claude Code hook configuration was written from documentation and has not been run inside Claude Code.

### 12.3 Risks of the recommended design

| risk | why it is real | mitigation in the design | residual |
|---|---|---|---|
| A wrong automatic repair goes unnoticed | a dropped *opening* delimiter cannot be told from an extra closing one; 90% of such synthetic cases are "repaired" to a different structure, and in the agent runs 14 of 173 repairs gave a structure the model did not mean (4 of 67 on the standalone tasks, 8 of 80 and 2 of 26 on the development and held-out tasks of the larger project). None reached final code; in three of the fourteen the repaired code was valid and the tests stayed green — once with an assertion silently gone, once with an assertion left always true — and only the note told the model (Section 7.2) | repairs only where the file does not read, only line-end closers, at most two lines, never with foreign literals; every repair is shown with the changed lines; tests run right after | a repair in code that no test covers, accepted by a model that does not look |
| Automatic test runs are slow or have side effects | the tool runs the project's test command without being asked | fresh JVM, time limit, a budget for harnesses that wait only seconds, off by configuration; never runs anything but the project's own test alias | projects whose tests touch shared databases or cost money must turn it off |
| Tests or experiments that hang or print forever | observed in the baseline: 20 commands of more than a minute hold 78% of all tool time, and one test run ended with the heap exhausted (Section 4.2) | a watchdog stops a test or an evaluation whose threads wait without using the CPU and says what they wait for; values in failure reports are printed with limits; every evaluation has a deadline | a busy loop is cut only at the deadline; a script the model starts through the shell is not watched (seen in one storefront run, Section 7.7) |
| The project's tests are weak | verification notes say "all pass" when nothing checks the change | the note reports what ran (counts), not "correct" | false confidence remains possible; the tool cannot know what is untested |
| Code evaluation is an injection surface | a REPL executes what the model sends | REPL process runs as the user, loopback only, token file readable by the user only; no network listener beyond that | the model can already run shell commands in every harness considered; the REPL adds no new power |
| Linter false positives mislead the model | macros and generated vars confuse static analysis | only findings the change introduced; only errors and thirteen linter types that indicate a likely bug, never style; the project's own clj-kondo configuration is respected | a new false positive costs a turn |
| Harness hooks change | adapters depend on hook protocols of fast-moving harnesses; two of three defects were found only by running inside the harness | one generic command, thin per-harness settings; adapter tests against the real harness | each harness release can break an adapter |
| Dependence on upstream tools | clj-kondo, Babashka, rewrite-clj | all three are stable, widely used, permissively licensed; one workaround for a clj-kondo cache defect is isolated in one function | upstream regressions |
| The model gets better | the largest measured saving comes from errors better models may stop making | the layer is silent when nothing is wrong: in the `check` arm 77% of the edits carried no note, and the notes added 330 characters per run, 3% of what the tool results held (1,400–1,600 characters with the automatic test reports) | the value shrinks to verification and feedback shaping |


## References

The sources below were retrieved on 2026-12-11 by the desk research for this report (reports 01–04 in `research/prior-art/`). Those reports record for each source what was read (source code at a stated commit, documentation, or a paper) and what could not be verified. The list contains only works that this report names and relies on; works it names only in passing are marked. URLs, repository names, versions, commit ids and licences are copied in the form in which the research reports give them, so some repositories appear without `https://` and some works only as a package coordinate or an `owner/repo` name; "licence not recorded" means that those reports state none; where a licence is given with "Maven metadata", "`package.json`" or "repository `LICENSE`" as its source, it was read for this list from the copy installed in the sandbox or from the named file. Notes in square brackets carry over caveats from the research reports. Grades are report 04's evidence grades (A: peer-reviewed, venue confirmed; B: preprint, workshop paper, vendor post, model card or leaderboard; C: anecdote or a sample too small to carry weight); report 04 read 115 of the 138 arXiv papers it cites from the abstract page only.

### Model and server

- **llama.cpp** — inference backend of the model server — https://github.com/ggml-org/llama.cpp/releases/tag/b13042 — read: upstream source and docs at tag `b13042` (commit `90a6562cd4bdf1b920af4e129f37ca3ef0347684`); the server runs Unsloth's prebuilt bundle `b13042-mix-4eb7550`, https://github.com/unslothai/llama.cpp/releases/tag/b13042-mix-4eb7550 — licence not recorded. [exact merged build source is not public]
- **Qwen4-35B-A3B** — base model of the experimental subject, published by Alibaba's Qwen team — https://huggingface.co/Qwen/Qwen4-35B-A3B — read: model card (updated 2026-12-07) and repository metadata — licence tag `apache-2.0`. [official scores are vendor-reported]
- **Qwen4-35B-A3B-GGUF** (`unsloth/Qwen4-35B-A3B-GGUF`) — the served quantized files of that model, quantization `UD-Q3_K_XL` — https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF — read: GGUF headers and repository metadata on 2026-12-11 (repository last modified 2026-12-09) — licence not recorded. [labelled Q3_K_M; averages about 4.31 bits per weight]
- **Unsloth and Unsloth Studio** — fine-tuning library and the Studio server that serves the model — https://github.com/unslothai/unsloth — read: Studio source on branch `main` on 2026-12-11 (the server reports version 2026.12.4, two releases older); guides https://unsloth.ai/docs/models/qwen4 (last updated 2026-12-08), https://unsloth.ai/docs/models/qwen4/train and https://unsloth.ai/docs/get-started/fine-tuning-for-beginners/unsloth-requirements — core package Apache 2.0, Studio UI AGPL-3.0. [Studio details need an empirical check]

### Clojure tooling for AI agents

- **ai-tools** (`nextdoc/ai-tools`) — Babashka tasks that run tests through nREPL with filtered stack traces — https://github.com/nextdoc/ai-tools — read: HEAD `9b9c869493a248629a318e79942df3370673ef02` (2026-07-13) — README says EPL-1.0 (no LICENSE file).
- **ast-grep** — syntax-tree search tool; Clojure is not among its built-in languages — https://ast-grep.github.io/reference/languages.html (fetched 2026-12-11) — read: MCP wrapper https://github.com/ast-grep/ast-grep-mcp at HEAD `51d5a23f` (2026-11-05), which is MIT — licence of ast-grep itself not recorded. [named in a quotation only; Clojure use unverified]
- **brepl** (`licht1stein/brepl`) — Babashka eval CLI with Claude Code and ECA hooks (balance, reload) — https://github.com/licht1stein/brepl — read: HEAD `c9e57a027a4ed4fbf10fe6209be3b47caf34e7a5` (2026-11-17), version 2.8.0 — MPL-2.0.
- **Calva Backseat Driver** (`BetterThanTomorrow/calva-backseat-driver`) — VS Code extension offering Clojure edit, eval and lint-delta tools to agents — https://github.com/BetterThanTomorrow/calva-backseat-driver — read: HEAD `6eb4ec46f0171a37f152658f1af8ec8e5ab49331` (2026-11-29), `package.json` version 0.0.51, latest tag v0.0.50; issue https://github.com/BetterThanTomorrow/calva-backseat-driver/issues/41 — MIT.
- **cclsp** (`@dazld/cclsp`) — generic LSP-to-MCP bridge; this fork adds `execute_command` — https://github.com/dazld/cclsp — read: HEAD `66d1767aad85ad301d9b85f17401e31b7c71bdb4` (2026-03-10), package version 0.8.2 — MIT.
- **cl-mcp** (`cl-ai-project/cl-mcp`) — Common Lisp MCP server with form-level edit tools — https://github.com/cl-ai-project/cl-mcp — read: HEAD `2bab96b8993a61b2525c6233648679dbd4dc47cb` (2026-12-10), version `4.0.0` — MIT.
- **Claude Code LSP plugins for clojure-lsp** — plugin manifests that register clojure-lsp in Claude Code — https://github.com/Bigsy/claude-clojure-lsp (v1.0.1), https://github.com/boostvolt/claude-code-lsps, https://github.com/hugoduncan/claude-marketplace — read: `3d26315` (2026-01-28), `351b4e0` (2026-03-10), `026a133` (2025-12-23) — MIT (boostvolt); none stated in the other two.
- **clj-native-agent** (`humorless/clj-native-agent`) — skill pack with one structural-replace script, `clj-replace.bb` — https://github.com/humorless/clj-native-agent — read: `b9e3e15` (2026-12-02), v2.1.0 — MIT.
- **clj-surgeon** (`realgenekim/clj-surgeon`) — Babashka CLI and experimental MCP server for structural Clojure edits — https://github.com/realgenekim/clj-surgeon — read: HEAD `9b9ad16` (2026-11-28) — MIT. [measurements self-reported; hosted frontier models only]
- **clojure-agent-starter** (`JoinIn-AI/clojure-agent-starter`) — `CLAUDE.md` with the "write first, then eval" rule, and hooks — https://github.com/JoinIn-AI/clojure-agent-starter — read: `0c72b48` (2026-10-07) — MIT.
- **clojure-ai-pack** (`berzileux/clojure-ai-pack`) — VS Code extension pack and project template with agent hooks — https://github.com/berzileux/clojure-ai-pack — read: `ea9a165` (2026-12-01) — MIT.
- **clojure-mcp** (`bhauman/clojure-mcp`) — JVM MCP server attached to the project's nREPL — `github.com/bhauman/clojure-mcp` — read: release `0.7.0` (2026-12-03), HEAD `b74ffa7100aa2562cfff38b34a1fed5ad563a11b` — EPL-2.0.
- **clojure-mcp-light** (`bhauman/clojure-mcp-light`) — three Babashka CLIs: paren-repair hook, paren repair, nREPL eval — https://github.com/bhauman/clojure-mcp-light — read: HEAD `aa29071c5932f5e79210d391d7397249f1435e82` (2026-12-03, "Release v0.2.3") — EPL-2.0. [hook statistics are the author's own log]
- **clojure-skills** (`iwillig/clojure-skills`) — skill library with a SQLite search CLI — https://github.com/iwillig/clojure-skills — read: `c363e80` (2025-12-02) — README says MIT; no LICENSE file exists in the repo.
- **clojure-skills** (`just-sultanov/clojure-skills`) — eight skills, a whole-form edit CLI and a benchmark harness — https://github.com/just-sultanov/clojure-skills — read: `0aaf9bc` (2026-12-10), v0.13.3 — Apache-2.0 plus per-skill upstream licenses. [benchmark as published, not reproduced]
- **clojure-system-prompt** (`iwillig/clojure-system-prompt`) — one always-loaded system prompt; successor to the iwillig skill library — https://github.com/iwillig/clojure-system-prompt — read: `1e5ef23` (2026-05-13), prompt version `v1.9.1` — MIT.
- **flow-storm-mcp-plugin** — two-commit prototype of an MCP server over FlowStorm recordings — `github.com/flow-storm/flow-storm-mcp-plugin` — read: HEAD `f62dd0e` (2025-05-30), version `0.0.1` — no LICENSE file (pom data says Unlicense). [untouched for 18 months: "treat as dead"]
- **gerbil-mcp** (`ober/gerbil-mcp`) — Gerbil Scheme MCP server with balance-gated text edits — https://git.cons.io/ober/gerbil-mcp — read: HEAD `4f77330230bcee42c434cfe2fca361f5829b1aaa` (2026-12-09), `VERSION` 1.1.0 — README says MIT; no LICENSE file.
- **JetBrains IDE built-in MCP server** — MCP server integrated in IntelliJ IDEA — https://www.jetbrains.com/help/idea/mcp-server.html — read: documentation page (fetched 2026-12-11) — licence not recorded. [named in a quotation only; Clojure support unverified]
- **jolt-lsp** (`jlt-commons/jolt-lsp`) — agent-first language server for the Jolt dialect — `github.com/jlt-commons/jolt-lsp` — read: HEAD `449f474f8ed0ee8ef8968ed9350a35ec429eba28` (2026-12-10, "Release 0.6.2") — EPL-2.0 with NOTICE. [results on JVM Clojure projects unverified]
- **neorepl** (`nrepl/neorepl`) — nREPL client delivered as CLI, MCP server and skill — https://github.com/nrepl/neorepl — read: HEAD `cc037ab5779c74e30aaa340f446c94123f515fb3` (2026-12-09), release 0.6.0 (2026-11-28) — EPL-1.0.
- **pi-clojure** — Pi extension for nREPL evaluation, port discovery and paren repair — npm package `pi-clojure` 1.1.0 (no repository URL in the npm metadata) — read: unpacked tarball; v1.1.0 published 2026-05-18 — EPL-2.0.
- **pi-clojure-mcp** — Pi package that registers clojure-mcp as an MCP server — https://github.com/harismh/pi-clojure-mcp — read: unpacked npm tarball; v0.1.0 published 2026-10-23 — MIT.
- **repl-mcp** (`dpsutton/repl-mcp`) — Babashka MCP server over a plain socket REPL — `github.com/dpsutton/repl-mcp` — read: HEAD `ffb9646` (2026-12-07), server version 0.2.0 — no LICENSE file.
- **Serena** (`oraios/serena`) — MCP server with symbol-level tools on top of language servers — https://github.com/oraios/serena — read: HEAD `09b14b9b` (2026-12-10), `pyproject.toml` version `2.1.1.dev0` — SolidLSP MIT; Serena application GPL-3.0-or-later.
- **vis-lang-clojure** (`Blockether/vis-lang-clojure`) — Clojure extension of the vis agent: delimiter repair, lint, REPL — `github.com/Blockether/vis-lang-clojure` — read: HEAD 6e20912 (2026-12-10), version 2.1.2 — Apache-2.0.

### Clojure tooling used or built upon

- **Babashka** — Clojure scripting runtime; host of the prototype and of several tools — `babashka/babashka` (owner/repo name only); changelog https://raw.githubusercontent.com/babashka/babashka/master/CHANGELOG.md (fetched 2026-12-11) — read and run: 1.13.231, the latest release (2026-12-07) — EPL-1.0 (repository `LICENSE`, https://raw.githubusercontent.com/babashka/babashka/master/LICENSE, fetched 2026-12-11 for this list).
- **Calva** — VS Code Clojure extension on which Backseat Driver depends — `BetterThanTomorrow/calva` (owner/repo name only) — read: only `.github/copilot-instructions.md` at HEAD `ecba0682ec` — licence not recorded.
- **Cheshire** — JSON library bundled in Babashka; used by the prototype and the benchmark — Maven `cheshire/cheshire` (6.2.1 in the sandbox); no URL in the research reports — MIT (Maven metadata of the copy in the sandbox).
- **clj-kondo** — linter and static analyser, native binary — `github.com/clj-kondo/clj-kondo` — read: HEAD `182f366` (2026-12-10); run: installed binary v2026.12.07 — EPL-1.0.
- **clj-parinferish** (`Blockether/clj-parinferish`) — Parinfer engines in Java with Clojure facades; repair library behind vis — `github.com/Blockether/clj-parinferish` — read: HEAD 81a355e (2026-09-27, v0.2.4), Maven `com.blockether/parinferish` — MIT. [speed claims are its author's]
- **clj-reload** — library for reloading changed namespaces — `tonsky/clj-reload` (owner/repo name only) — no version or commit recorded — licence not recorded. [usage mentions only; not assessed]
- **cljfmt** — code formatter — `github.com/weavejester/cljfmt` — read: HEAD `f9d4cfd` (2026-12-08); last release 0.16.6 (2026-09-24) — EPL-1.0.
- **Clojure** — the language implementation and its CLI, run in the project JVM — `clojure/clojure` (owner/repo name only) — sandbox: Clojure CLI 1.12.8.1686 with Clojure 1.12.8; the benchmark projects pin Clojure 1.12.3 — EPL-1.0 (Maven metadata of the copies in the sandbox).
- **clojure-lsp** — language server with CLI, JVM API and Babashka pod; no agent interface — https://github.com/clojure-lsp/clojure-lsp — read: HEAD `efc953ab04d0546a3d936df0436829a1b71f02ed`; latest release tag `2026.10.15-11.42.38` — MIT. [never executed; performance figures are maintainers']
- **ClojureDocs export** — community examples for Clojure vars as one JSON file — https://clojuredocs.org/clojuredocs-export.json — checked 2026-12-11 (`last-modified: Wed, 09 Dec 2026 06:50:03 GMT`) — examples CC0. [licence of user notes not stated]
- **ClojureScript** — Clojure implementation for JavaScript hosts; test support is a roadmap item — `clojure/clojurescript` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **Datalevin** — library named in the commissioning brief, not covered beyond a mention — `juji-io/datalevin` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **DataScript** — library named in the commissioning brief, not covered beyond a mention — `tonsky/datascript` (owner/repo name only) — read: only its `CLAUDE.md` at `34915cf673` — licence not recorded. [passing mention only; not assessed]
- **edamame** — Clojure reader with positions and delimiter diagnostics, bundled in Babashka; the prototype's reader — Maven `borkdude/edamame` (1.5.35 in clojure-mcp, 1.6.44 in the sandbox); no URL in the research reports — EPL-1.0 (Maven metadata of the copies in the sandbox).
- **FlowStorm** (`flow-storm-debugger`) — debugger whose maintained agent path is a prompt file, `llm-prompt.txt` — `github.com/flow-storm/flow-storm-debugger` — read: HEAD `6e8217e` (2026-08-21), latest release 4.8.1 — Unlicense.
- **Jolt** — Clojure compiler on Chez Scheme; dialect of samizdat and jolt-lsp — `github.com/jolt-lang/jolt` (site https://jolt-lang.net) — read: `38b3ea2` (2026-12-11) — licence not recorded.
- **Leiningen** — build tool; support for its test command is a roadmap item — `technomancy/leiningen` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **Malli** — schema library; named as not used by the design — `metosin/malli` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **nREPL** (`nrepl/nrepl`) — network REPL server and protocol behind the surveyed eval tools — `github.com/nrepl/nrepl` — read: HEAD `612f63fd1d6659477d9d177160be55c2a0b947f8` (2026-11-19); latest release 1.8.0 (2026-10-02) — EPL-1.0 (Maven metadata of the 1.3.1 copy in the sandbox).
- **Orchard** — library named in the commissioning brief; reads the frozen ClojureDocs mirror — `github.com/clojure-emacs/orchard` — read: HEAD `0032cf0` (2026-12-09) — licence not recorded. [passing mention only; not assessed]
- **Parinfer** (parinfer.js) — indentation-driven delimiter inference; its Indent Mode drives most repair tools — npm package `parinfer` (3.13.1 in pi-clojure, `^3.13.1` in Backseat Driver); no URL in the research reports — licence not recorded.
- **Parinfer, Java port** — Parinfer for the JVM, used by clojure-mcp — `org.clojars.oakes/parinfer 0.4.0` (class `com.oakmac.parinfer.Parinfer`); no URL in the research reports — licence not recorded.
- **parinferish** — Parinfer-style delimiter inference in pure Clojure; the prototype's first repair engine, kept in the benchmark for comparison — Maven `parinferish/parinferish` 0.8.0; no URL in the research reports — "Public Domain" with the Unlicense URL (Maven metadata of the copy in the sandbox).
- **parinfer-rust** — Parinfer binary, used by clojure-mcp-light when on the PATH — `eraserhd/parinfer-rust` (owner/repo name only) — no version or commit recorded — licence not recorded.
- **parmezan** (`borkdude/parmezan`) — 47-line reader-guided delimiter fixer built on edamame — `github.com/borkdude/parmezan` — read: HEAD `772feae8ae7fe08cda829033788c677d21599c43` (2026-01-01) — README says MIT (no LICENSE file).
- **Portal** — data viewer for humans; no agent interface — `github.com/djblue/portal` — read: HEAD `1c51ceb` (2026-11-15), release 0.69.2 — MIT.
- **Reveal** — runtime-introspection tool; nothing agent-related found — `github.com/vlaaad/reveal` — read: HEAD `66c2d5e` (2026-03-03), latest tag `v1.3.327` — licence not recorded.
- **rewrite-clj** — layout-preserving Clojure parser with zippers — https://github.com/clj-commons/rewrite-clj — bundled in Babashka 1.13.231; version 1.1.47 in clojure-mcp — MIT (Maven metadata of the copies in the sandbox).
- **shadow-cljs** — ClojureScript build tool; support for its test command is a roadmap item — `thheller/shadow-cljs` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **Splint** (`NoahTheDuke/splint`) — idiom linter with machine-readable suggested replacements (`alt`) — `github.com/NoahTheDuke/splint` — read: HEAD `f67b078` (2026-11-24), release 1.26.0 — MPL-2.0.
- **zprint** — code formatter, native binary — `github.com/kkinnear/zprint` — read: HEAD `118d10b` (2025-05-07); the sandbox binary reports `zprint-1.3.0` — MIT.

### Agent harnesses

- **Aider** (`Aider-AI/aider`) — coding agent with built-in edit formats and a lint and test loop — https://github.com/Aider-AI/aider — read: `5dc9490b` (2026-05-22), version 0.86.3.dev (PyPI 0.86.2) — licence not recorded.
- **brainyard-jolt** (`grumatic/brainyard-jolt`) — behaviour-tree agent on Jolt — `github.com/grumatic/brainyard-jolt` — read: HEAD `d935a92` (2026-12-11) — MIT. [delimiter observation is a code comment]
- **cl-harness** (`masatoi/cl-harness`) — Common Lisp agent harness with benchmark logs on local models — https://github.com/masatoi/cl-harness — read: HEAD `3932ff6` (2026-12-10), version 0.7.0 — MIT (no LICENSE file). [results as published; nothing re-run]
- **Claude Code** — closed-source coding agent whose hook format other harnesses share — `https://code.claude.com/docs/en/` (documentation, fetched 2026-12-11) — npm `@anthropic-ai/claude-code` 2.1.341 — licence not recorded. [documentation only; no source inspection possible]
- **Codex CLI** (`openai/codex`) — coding agent CLI with Claude Code-style hooks — https://github.com/openai/codex — read: `a68d0012` (2026-12-11); npm `@openai/codex` 0.177.1 — licence not recorded.
- **crush** (`charmbracelet/crush`) — coding agent that appends LSP diagnostics to edit results — `github.com/charmbracelet/crush` — read: `e833ada3` (2026-12-10); npm 1.0.0 — licence not recorded.
- **dirge** (`yogthos/dirge`) — Rust coding agent with a parse gate on every write — https://github.com/yogthos/dirge (the `Cargo.toml` repository field names dirge-code/dirge, https://github.com/dirge-code/dirge) — read: HEAD 969ab37 (2026-11-23), crate `dirge-agent` 0.27.1 — GPL-3.0-only.
- **ECA** (`editor-code-assistant/eca`, with `eca-cli`) — editor-neutral agent server written in Clojure, with a headless CLI — https://github.com/editor-code-assistant/eca — read: HEAD `c815a32ad04dffe878961c7b1a7fe90c8c6fba7d` (2026-12-10; 4 commits after tag `0.178.0`); `github.com/editor-code-assistant/eca-cli` at `17227d3` (2026-12-09), tag `0.1.110` — Apache-2.0.
- **efrit** (`steveyegge/efrit`) — Emacs-native agent centred on an `eval_sexp` tool — https://github.com/steveyegge/efrit — read: HEAD `a4d9001` (2026-07-04), version 0.4.1 — Apache-2.0.
- **kmet-agent** (`kmetia/kmet-agent`) — pi-like agent on Babashka carrying a port of clojure-mcp's editors (`clj_edit.clj`) — https://github.com/kmetia/kmet-agent — read: HEAD `85c800e` (2026-12-10) — EPL-2.0. [no published evaluation]
- **Model Context Protocol (MCP)** — protocol through which servers offer tools to agent hosts — https://modelcontextprotocol.io/specification/2026-07-28/changelog — read: changelog of the current revision, `2026-07-28`.
- **OpenCode** (`anomalyco/opencode`) — coding agent in two lines, V1 and V2, with different extension APIs — https://github.com/anomalyco/opencode — read: V2 on branch `dev` at `34610ce6` (2026-12-11), 2.5.1; V1 at tag `v1.19.6`, `f4e363c8` (2026-11-17), 1.19.6 — licence not recorded.
- **Pi** (`earendil-works/pi`) — coding agent with in-process TypeScript extensions; host of the prototype's extension — https://github.com/earendil-works/pi — read: `df52288c` (2026-12-11); npm `@earendil-works/pi-coding-agent` 1.9.1 — MIT (`package.json` of the installed package).
- **Psi** (`hugoduncan/psi`) — coding-agent harness in Clojure with a structural `edit-clj` extension — https://github.com/hugoduncan/psi — read: HEAD `b86d135b` (2026-11-30); Clojars `org.hugoduncan/psi` latest `0.1.2166` — no LICENSE file; EPL-2.0 per POM. [pre-1.0; report 03 calls it unlicensed]
- **Qwen Code** (`QwenLM/qwen-code`) — coding agent with Claude Code-style hooks — `github.com/QwenLM/qwen-code` — read: `02af715b` (2026-12-11), 0.29.9 — licence not recorded.
- **samizdat** (`yogthos/samizdat`) — agent harness written in Jolt with a single syntax gate — `github.com/yogthos/samizdat` — read: HEAD 6242a8f (2026-12-10) — GPL-3.0 (SPDX GPL-3.0-or-later headers). [now served as samizdat-code/samizdat]
- **vis** (`Blockether/vis`) — Rust agent gateway; its Clojure repair logic lives in an extension — `github.com/Blockether/vis` — read: HEAD cc72133 (2026-12-11, "v1.3.0") — Apache-2.0.

### Research literature

- Cassano et al. (2024). "MultiPL-T". OOPSLA 2024, arXiv:2308.09895 — https://arxiv.org/abs/2308.09895 — translate-and-test fine-tuning recipe for low-resource languages, including Racket.
- Cheng et al. (2026). "To Diff or Not to Diff?". ACL Findings 2026, arXiv:2604.27296 — https://arxiv.org/abs/2604.27296 — edit formats compared on a fine-tuned 7B model.
- Dai et al. (2025). "FeedbackEval". arXiv:2504.06939 — https://arxiv.org/abs/2504.06939 — repair success by type of feedback. [no venue given; report 04 grade B]
- Glukhov et al. (2025). "Diff-XYZ" (JetBrains). arXiv:2510.12487 — https://arxiv.org/abs/2510.12487 — diff formats for applying and generating edits. [regraded A to B: no venue stated]
- Kagitha et al. (2025). "Unifying Inference-Time Planning Language Generation" (PDDL). arXiv:2505.14763 — https://arxiv.org/abs/2505.14763 — constrained decoding and solver feedback for PDDL. [no venue given; report 04 grade B]
- Kim et al. (2026). "CODESTRUCT". ACL 2026, arXiv:2604.05407 — https://arxiv.org/abs/2604.05407 — structure-aware edit interface evaluated on SWE-bench Verified.
- Kjellberg et al. (2026). "The Impact of Providing an LLM with a Compiler". arXiv:2601.12146 — https://arxiv.org/abs/2601.12146 — compiler feedback across 16 models. [no venue given; report 04 grade B]
- Luo et al. (2025). "DeepSWE". Blog post — https://www.together.ai/blog/deepswe — reinforcement learning of a coding agent on verifiable rewards. [report 04 grade B]
- Ray (2026). "The Constraint Tax". arXiv:2605.26128 — https://arxiv.org/abs/2605.26128 — accuracy cost of hard schema decoding on small models. [grade B; body-level numbers rest on a mirror]
- Shen et al. (2026). "SERA" (Allen Institute for AI). arXiv:2601.20789 — https://arxiv.org/abs/2601.20789 — cheaper synthetic trajectories for fine-tuning coding agents. [ICML 2026 reported, not confirmed; grade B]
- Skywork-SWE. arXiv:2506.19290 — https://arxiv.org/abs/2506.19290 — fine-tuning on about 8,000 agent trajectories. [authors and year not given in report 04]
- Walsh, Jason (2026). "Building a Clojure Agent Environment". Web article, 2026-09-24 — https://wal.sh/research/clojure-agent-environment/ — survey of Clojure agent tooling with an audit of 93 projects. [one survey; quotes confirmed 2026-12-11]
- Yang et al. (2024). "SWE-agent". NeurIPS 2024, arXiv:2405.15793 — https://arxiv.org/abs/2405.15793 — coding agent with a linting edit tool; source also read: `github.com/SWE-agent/SWE-agent` at `3ea751c0` (2026-07-16), 1.1.0.
- Yang et al. (2025). "SWE-smith". NeurIPS 2025, arXiv:2504.21798 — https://arxiv.org/abs/2504.21798 — task instances and expert trajectories for fine-tuning a coding model.

### Benchmarks and datasets

- **Advent of Code 2025 LLM benchmark, Clojure post** (Thomas) — web benchmark: 10 models, days 1–5, in the `pi` harness — https://benjamin-thomas.github.io/posts/aoc-2025-llm-benchmark-clojure/ — posted 2026-02-27. [single run per cell; report 04 grade C]
- **Aider polyglot leaderboard** — 225 Exercism exercises in six languages; edit-format results per model — https://aider.chat/docs/leaderboards/ — dated Nov 2025 in report 04. [separate submissions; not about Clojure]
- **clojure-llm** (`nibzard/clojure-llm`, "clj-bench") — 558 MultiPL-E Clojure tasks in chat mode, with evaluator and results — https://github.com/nibzard/clojure-llm — read: `8ed80ac5` (2026-04-23) — Apache-2.0. [single author; self-reported single runs]
- **Exercism Clojure track** — 101 practice exercises with stubs, tests and example solutions — https://github.com/exercism/clojure — read: `a762b49` (2026-11-27) — MIT. [no LLM evaluation using it found]
- **Longtail-SWE** — issue-resolution benchmark in 13 long-tail languages, with published trajectories — Dobrovolskii, Badertdinov, Golubev (Nebius), November 2026, arXiv 2611.10304, https://arxiv.org/abs/2611.10304; code https://github.com/SWE-rebench/Longtail-SWE at `87afdd6` (2026-11-16); data https://huggingface.co/datasets/nebius/Longtail-SWE and https://huggingface.co/datasets/nebius/Longtail-SWE-trajectories — code MIT, data CC BY 4.0. [trace counts are report 02's own analysis]
- **MultiPL-E** — function-level benchmark translated into many languages; Clojure split `humaneval-clj` — Cassano et al. (2022-24), "MultiPL-E", IEEE TSE 2023 (per the project's `CITATION.cff`), arXiv:2208.08227, https://arxiv.org/abs/2208.08227; repository `github.com/nuprl/MultiPL-E` at `c9c7ed0` (2026-12-08); dataset https://huggingface.co/datasets/nuprl/MultiPL-E at sha `28441b6024e71d4a1c1c0f6bf171c935cd5a43f2`; Clojure added in https://github.com/nuprl/MultiPL-E/pull/136; prompt fix https://github.com/nuprl/MultiPL-E/pull/182 closed unmerged — dataset licence MIT. [71 of 161 Hub prompts broken, own count]
- **SWE-bench** — benchmark behind the SWE-bench Lite and SWE-bench Verified results cited — Jimenez et al. (2024), "SWE-bench", ICLR 2024, arXiv:2310.06770, https://arxiv.org/abs/2310.06770. [no separate source given for Lite or Verified]

### Named in the report without a locatable source

The research reports give no URL, package coordinate or repository name for these; nothing was added from memory. (Cheshire, edamame and parinferish are listed above with the coordinates and licences found in the sandbox's own package metadata.)

- **babashka.process** — `PROPOSAL.md` §4 (component table: dependency of `formwork.project`). Report 02 uses only the namespace name.
- **bbin** — `PROPOSAL.md` §6 ("bbin install …") and §12 (roadmap item 1). Report 02 names it only as the install command of other tools.
- **clj-refactor** — `sections/06-prior-art.md` §6.7, last paragraph (tools named in the commissioning brief, "not covered by the source reports beyond passing mentions").
- **clojure.spec** — `sections/05-design.md` §5.6 ("Schemas and specs are data (malli, spec)", not used); `sections/06-prior-art.md` §6.7, last paragraph.
- **Cognitect test-runner** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **Compliment** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **DeepSWE v1.1** (benchmark) — `sections/06-prior-art.md` §6.4 (vendor-reported score 61.8). Report 01 §4.1 takes the score from the Unsloth guide listed above and gives no source for the benchmark; its name "could not be cross-checked" (04 App. A.5). The reports do not say whether it is related to Luo et al., "DeepSWE".
- **Kaocha** — `sections/06-prior-art.md` §6.7, last paragraph; `PROPOSAL.md` §12 (roadmap item 9).
- **Meander** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **refactor-nrepl** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **Specter** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **Terminal-Bench 4.1** — `sections/06-prior-art.md` §6.4 (vendor-reported score 21.2). Report 01 §4.1 takes the score from the Unsloth guide listed above and notes that it equals the measurement published by Artificial Analysis (https://artificialanalysis.ai/models/qwen4-35b-a3b); neither is a source for the benchmark itself. Report 02 cites a repository only for Terminal-Bench 2.0, a different version.
- **test.check** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **tools.analyzer** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **tools.namespace** — `sections/06-prior-art.md` §6.2 (neorepl `reload`) and §6.7 (reuse candidates, "not assessed: usage mentions only").
- **tools.reader** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **tree-sitter** — `sections/06-prior-art.md` §6.3 (dirge write gate) and §6.5 (Aider's lint after edits). The research reports name only the `tree-sitter-clojure` crate.


## Appendix A. Reproducing the measurements

Everything below is run from `bench/`. `bench/README.md` describes the harness; this appendix lists what was run for the report and how to get each table again.

### A.1 What is needed

- Linux and root: the runner creates one unprivileged user per worker (`agentN`) and runs everything the model writes as that user.
- A JDK (Temurin 25 was used), the Clojure CLI 1.12, Babashka 1.13, clj-kondo, splint 1.26.0 (idiom metrics only), Python 3.
- An OpenAI-compatible endpoint with tool calling, described in a Pi-style `models.json` (path in `BENCH_MODELS_JSON`). The numbers in this report come from one model file on one server (Section 2); another model or quantization gives other numbers.
- For the clojure-mcp arms: clojure-mcp 0.7.0; for the Pi arms: Pi 1.9.1 and Node 22; for the embedding arm of the retrieval evaluation: a Python environment with `fastembed` (the model `BAAI/bge-small-en-v1.5` is downloaded on first use).

### A.2 Checks that need no model

| What | Command | Expected |
|---|---|---|
| Every task is solvable and its hidden tests discriminate | `bb -m bench.run validate` | hidden tests fail on the starting point and pass with the reference, for all 25 tasks |
| Every edit item is solvable | `bb -m bench.editbench validate` | 40 items (and 2 smoke items) valid |
| The tool prototype | `cd ../formwork && bb test` | 20 tests, 187 assertions, 0 failures |
| Every configuration starts on the larger project, its tools answer | `bb test/scenarios/test_storefront_configs.clj` | per configuration: tools listed, test run green |
| Delimiter repair on synthetic damage (Section 7.2) | `bb scripts/repair_bench.clj 400` | the table of Section 7.2 |
| Retrieval methods (Section 7.9) | `python3 scripts/retrieval_eval.py --per-task`; with `--embed` under the Python environment that has `fastembed` | the table of Section 7.9 |

### A.3 The experiments

Runners skip what a results file already contains, so every command can be interrupted and repeated. `--workers` is the number of simultaneous conversations; on a server with one slot, two to four is the useful range (Section 3). Experiment names are free; the ones below are the directories under `results/`.

| Experiment | Command |
|---|---|
| E01 | `bb -m bench.oneshot --exp e01 --dataset humaneval-clj-fixed --variants none,low,high` |
| E03 | `bb -m bench.oneshot --exp e03-semantics --dataset clj-semantics --variants none,low,high` |
| E02 | `bb -m bench.run run --exp e02-baseline --configs conv --tasks 'st-*' --reps 3 --workers 3` |
| E08 | `bb -m bench.run run --exp e08-st --configs conv,check,repl,full --tasks 'st-*' --reps 3 --workers 6` |
| E08b | `bb -m bench.run run --exp e08b-st-auto --configs auto,auto-repl --tasks 'st-*' --reps 3 --workers 3 --worker-offset 12` |
| E09 | `bb -m bench.editbench run --exp e09-edit --ifaces write,edit,form,sexp,patch,lines --variants none,high --items 'ed-0*,ed-1*,ed-2*,ed-3*,ed-4*' --workers 2` |
| E09b | the same with `--exp e09b-edit-oneresponse --ifaces edit,sexp,lines,form --one-response true` |
| E09c | the same with `--exp e09c-edit-sampling --ifaces edit,write --variants none+t07,none+nt` |
| E20 | `bb -m bench.editbench run --exp e20-ctx-src-before --ifaces edit --variants high --items … --context src --context-position before`; `--exp e20-ctx-all-before --variants high,none --context all --context-position before`; `--exp e20-ctx-all-after --variants high --context all --context-position after` |
| E19 | `bb -m bench.oneshot --exp e19-sampling --dataset humaneval-clj-fixed --variants none,none+t07,none+nt,low+t06` |
| E14 | `bb -m bench.oneshot --exp e14-idiom --dataset humaneval-clj-fixed --variants low,low+skill,low+examples,low+lint,low+review` |
| E17 | `bb -m bench.run run --exp e17-sf-dev --configs conv,check,auto,auto-repl,auto-repl+map,cmcp-repl --tasks 'sf-*' --split dev --reps 2 --workers 4` |
| E18 | `python3 scripts/select_e18.py` prints the arm selected on the development tasks (Section 7.7 gives its output); then, with that arm in place of `ARM` (here `check`), `bb -m bench.run run --exp e18-sf-heldout --configs conv,ARM --tasks 'sf-03*,sf-05*,sf-09*,sf-14*,sf-07*,sf-11*,sf-15*,sf-17*' --reps 3 --workers 4` |
| E16 | `bb -m bench.run run --exp e16-effort --configs 'conv@low,check@low,conv@none_t07,check@none_t07' --tasks 'st-*' --reps 2 --workers 2` |
| E11 | `bb -m bench.run run --exp e11-cmcp-st --configs cmcp-repl,cmcp-full --tasks 'st-*' --reps 2 --workers 2` (needs the clojure-mcp server jar; `bench/README.md`) |
| E13 | `bb -m bench.pi run --exp e13-pi-st --tasks 'st-*' --reps 1 --workers 2` and the same with `--extension /workspace/formwork/adapters/pi/formwork-next.ts --jvm-guard true` (needs Pi and the key-injecting proxy, `scripts/model_proxy.sh start`) |

The experiments stopped early (E04–E07, Appendix C) used the same runner with earlier versions of the tools; their data are kept under `results/` and are not reproducible from the final code.

### A.4 From results to tables

`sh scripts/analyze_all.sh OUT` writes every table of this report into the directory `OUT`, one text file per table; it runs in about a minute and calls no model. The scripts behind it, each usable on its own (`EXP:CONFIG` names one arm):

| Table | Command |
|---|---|
| Pass rates, cost per run, combined metrics (Sections 4, 7.1, 7.7, 7.8) | `python3 scripts/combined.py [--md] NAME=EXP:CONFIG …` |
| Paired comparison against the first arm: t-intervals over tasks, permutation test, medians | `bb -m bench.compare EXP:CONFIG EXP:CONFIG …` |
| Where the turns went, fix episodes (Sections 4, 8) | `bb -m bench.analyze phases --exp EXP`, `bb -m bench.analyze episodes --exp EXP` |
| Error classes with the turns and tokens that follow them (Section 4) | `python3 scripts/taxonomy.py EXP:CONFIG …` |
| Agent behaviour: exploration, repeated calls, verification, context (Sections 4, 8) | `python3 scripts/behaviour.py EXP:CONFIG …` |
| Shape of the trajectories: kinds of turns, frequent sequences (Section 8) | `python3 scripts/patterns.py EXP:CONFIG …` |
| What the tools did: checks, repairs, notes, REPL events (Sections 7.1, 8) | `python3 scripts/events.py EXP --failures --verify-notes` |
| Every automatic repair in the runs, with what happened next (Section 7.2) | `python3 scripts/repair_audit.py EXP …` |
| Final code: unreadable files, lost comments; untouched text in whole-file rewrites | `python3 scripts/final_code.py EXP:CONFIG …`, `python3 scripts/collateral.py EXP` |
| Idiom and size metrics of the final code (Section 7.5) | `bb scripts/idiom.clj EXP …`, `bb scripts/idiom_oneshot.clj …` |
| Single-shot benchmarks with exact McNemar tests (Sections 2, 7.3, 7.5) | `bb scripts/oneshot_stats.clj EXP DATASET VARIANT …` |
| Edit benchmark (Sections 7.3, 7.4) | `bb -m bench.editbench summary --exp EXP` |
| Where unreadable code turned up: project file, scratch file, shell argument, evaluation (Sections 4, 7.7) | `python3 scripts/reader_where.py EXP:CONFIG …` |
| What the evaluation tool was used for (Section 7.1) | `python3 scripts/eval_usage.py EXP:CONFIG …` |
| Exact-text edits without a match, by size of the prompt answered (Section 7.3) | `python3 scripts/context_effect.py EXP …` |
| Turns and calls before the first change, two arms compared by task (Section 7.7) | `python3 scripts/explore_compare.py EXP:BASE EXP:OTHER` |
| Turns per phase, two arms compared by task; experiments pooled with `+` (Section 7.8) | `python3 scripts/phase_compare.py EXP[+EXP]:BASE EXP[+EXP]:OTHER` |
| Two arms over several experiments pooled (Section 7.8, all 17 storefront tasks) | `bb -m bench.compare conv=e17-sf-dev:conv,e18-sf-heldout:conv check=e17-sf-dev:check,e18-sf-heldout:check` |
| The checks alone against the baseline over all three task sets (Section 7.8, last table) | `bb -m bench.compare conv=e08-st:conv,e17-sf-dev:conv,e18-sf-heldout:conv check=e08-st:check,e17-sf-dev:check,e18-sf-heldout:check` |
| Repairs that reversed the edit before them (Section 7.2) | `python3 scripts/repair_undo_replay.py EXP …` |
| Tools called, per configuration (Section 7.6) | `python3 scripts/tool_usage.py EXP[:CONFIG] …` |
| Failed runs with what the hidden tests reported | `python3 scripts/failures.py EXP` |
| The reading rule of the held-out evaluation, applied (Section 7.8) | `python3 scripts/verdict_e18.py OUT/e17-compare.txt OUT/e18-compare.txt` |
| Token counts of tool-result formats (Section 7.4) | `bb scripts/format_tokens.clj` (asks the server's tokenizer; no generation) |
| Runs that met another run's file in the shared `/tmp` (Section 12.1) | `python3 scripts/tmp_collisions.py EXP …` |
| The Markdown tables of Sections 7.3 and 7.6–7.8: comparison, tasks by arm, failed runs, completeness sentence, runs recorded | `python3 scripts/compare_md.py FILE`, `task_matrix.py EXP`, `failures_md.py EXP`, `exp_status.py EXP N`, `status_table.py` |
| One run, turn by turn | `bb -m bench.trace EXP CONFIG TASK REP [chars]` |
| Cost of the whole programme (below) | `python3 scripts/totals.py [--md]` |

Each run directory `results/EXP/CONFIG/TASK/rN/` holds the full record: `trace.jsonl` (every request with its timings and token counts, every tool call with its result), `messages.json`, `diff.patch` (what the run changed), `eval.txt` (output of the hidden tests) and the run's line in `results/EXP/runs.jsonl`, which also records the commit of the code that produced it.

### A.5 What will differ elsewhere

- **Outcomes vary from run to run.** Sampling is not seeded (a seed switches the server's prefix cache off), and the same configuration on the same task passes in one run and fails in the next. The noise is measured, not assumed: two identical single-shot runs differ on 45 of 161 problems (Section 7.3); per-task results of agent runs are in the per-task tables. Differences smaller than the intervals given should not be expected to reproduce.
- **Time depends on the machine.** Token counts and turns do not depend on load; seconds do. The report's "compute seconds" replace the measured prompt time by tokens × 0.1635 ms (this server's rate) so that runs made under different load can be compared; on other hardware the constant in `scripts/combined.py` and `src/bench/compare.clj` has to be measured again.
- **Two code versions.** E08 was paused once. Its first 50 runs and all of E08b ran on the code of 11:29 and 11:45 on the day of the experiments, in which unbalanced delimiters were repaired through a library (parinferish); the rest of E08 and every later experiment ran on the final code, in which the prototype repairs with its own implementation of the same rule and the automatic verification lives in the prototype's library instead of the benchmark harness. Each run records the commit it ran on; Section 7.1 gives the split.

### A.6 What the programme cost

Generated by `python3 scripts/totals.py --md` from the recorded runs:

| Experiment | Unit | Units | Model requests | Prompt tokens evaluated or cached | Output tokens | of which thinking | Server time (h) |
|---|---|---|---|---|---|---|---|
| `e01` | single-shot items | 483 | 483 | 103,379 | 285,849 | 167,878 | 0.36 |
| `e02-baseline` | agent runs | 24 | 429 | 4,494,585 | 194,617 | 104,331 | 0.28 |
| `e03-semantics` | single-shot items | 390 | 390 | 39,838 | 289,812 | 269,884 | 0.37 |
| `e04-check-v1` | agent runs | 14 | 198 | 1,567,703 | 83,059 | 41,691 | 0.12 |
| `e05-repl` | agent runs | 20 | 318 | 2,887,883 | 141,414 | 63,162 | 0.22 |
| `e05-smoke` | edit trials | 12 | 12 | 22,212 | 4,758 | 0 | 0.01 |
| `e06-full` | agent runs | 20 | 281 | 2,383,655 | 122,490 | 62,612 | 0.20 |
| `e07-check` | agent runs | 16 | 203 | 2,295,107 | 121,621 | 74,123 | 0.19 |
| `e08-st` | agent runs | 96 | 1,517 | 14,208,319 | 653,917 | 323,934 | 1.05 |
| `e08b-st-auto` | agent runs | 48 | 757 | 8,666,559 | 381,832 | 197,741 | 0.62 |
| `e09-edit` | edit trials | 480 | 480 | 1,057,780 | 239,056 | 22,432 | 0.35 |
| `e09b-edit-oneresponse` | edit trials | 146 | 146 | 329,289 | 36,002 | 7,506 | 0.06 |
| `e09c-edit-sampling` | edit trials | 161 | 161 | 323,727 | 155,921 | 0 | 0.21 |
| `e10-pi-smoke` | agent runs | 2 | 19 | 76,788 | 5,151 | 1,893 | 0.01 |
| `e10-pi-stub` | agent runs | 1 | 9 | 23,400 | 720 | 30 | 0.00 |
| `e10-pi-stub2` | agent runs | 1 | 9 | 23,400 | 720 | 30 | 0.00 |
| `e10-pi-stub3` | agent runs | 1 | 9 | 23,400 | 720 | 30 | 0.00 |
| `e11-cmcp-st` | agent runs | 32 | 599 | 10,400,783 | 337,505 | 190,816 | 0.55 |
| `e13-pi-st` | agent runs | 24 | 396 | 6,976,781 | 347,812 | 241,340 | 0.46 |
| `e14-idiom-control` | single-shot items | 81 | 81 | 15,182 | 36,918 | 21,735 | 0.05 |
| `e14-idiom` | single-shot items | 405 | 512 | 176,297 | 327,700 | 231,372 | 0.42 |
| `e14-smoke` | single-shot items | 9 | 14 | 4,866 | 9,807 | 7,130 | 0.01 |
| `e15-sf-pilot` | agent runs | 1 | 19 | 326,773 | 9,838 | 5,274 | 0.02 |
| `e16-effort` | agent runs | 64 | 1,055 | 8,114,111 | 349,850 | 88,565 | 0.49 |
| `e17-sf-dev` | agent runs | 108 | 3,131 | 58,830,676 | 1,460,922 | 694,340 | 2.16 |
| `e18-sf-heldout` | agent runs | 48 | 1,050 | 15,774,872 | 379,382 | 142,437 | 0.54 |
| `e19-sampling` | single-shot items | 644 | 644 | 138,107 | 217,138 | 62,723 | 0.28 |
| `e20-ctx-all-before` | edit trials | 80 | 80 | 2,755,692 | 15,634 | 2,373 | 0.10 |
| **all** | | 3,411 | 13,002 | 142,041,164 | 6,210,165 | 3,025,382 | 9.1 |

median generation speed over 8,898 traced responses: 221 tokens/s

### A.7 The brief's metrics and where they are reported

| Metric (brief, §22) | How it is recorded | Where |
|---|---|---|
| Task success rate; semantic correctness | hidden tests on a fresh copy of the final workspace in a fresh JVM; runs whose visible tests were green and hidden tests red are counted separately | every results table; 7.1, 8.3 |
| Syntax correctness | reader errors as events, the turns until each was cleared, final files that do not read | 4.2, 4.3, 7.1 |
| Idiomatic quality | style-linter findings introduced and fixed, state and loop forms, lines, each against the reference solution | 7.5 |
| Input, cached and output tokens | per response from the server's usage record; thinking tokens separately | results tables; A.6 |
| Inference cycles | turns | results tables |
| Tool calls, failed tool calls, failed edits, file reads | per run by tool and by kind of failure | 4.2, 4.3, 7.4 |
| Bytes returned by tools; context growth | characters of tool results by kind; first and largest prompt of a run | 4.2, 8.4, 7.3 |
| Correction cycles | every turn attributed to building or to repairing a reader, compile, runtime or test failure; episodes with their length | 4.2, 7.1 |
| Repeated actions | identical calls without a change in between | 8.2 |
| Retrieval precision | offline: rank of the definitions a task changes, recall at a token budget | 7.9 |
| Time to first valid edit | turns before the first change | 4.2 |
| Time to successful completion; model and tool time | compute seconds per run and per pass (the cost of all runs divided by the number of passes): generation time as the server reports it, tool time, and prompt time at the measured rate (Section 3.5); wall-clock time is not used because it measures the queue for the single slot | results tables |
| Unnecessary modifications; diff size | lines against the reference; text changed by whole-file rewrites outside the requested change; comment lines lost | 7.5, 7.3, 4.3 |
| Human intervention | none in any run | — |
| Regression rate | not separate: the hidden suites contain the visible tests, so a regression fails the run | — |
| GPU resources | not measurable with the access given | 12.2 |
| Successful tasks per million tokens, per unit of compute; tokens and cycles per successful task | `scripts/combined.py`: passes per million output tokens and per compute hour, output tokens and turns per pass, failed runs included in the cost | 7.1, 7.7, 7.8 |
| Correct edits per model invocation | not computed; the nearest figures are changes per run and failed edits per run | 4.2, 7.4 |


## Appendix B. Defects and hazards found in existing software and data

Found in passing; each was reproduced here [M] unless marked. None was reported upstream from this sandbox (no accounts, and the brief does not authorize outward communication); they are listed so that someone can.

| where | what | how it was found | effect | workaround used |
|---|---|---|---|---|
| MultiPL-E, `humaneval-clj` (and `mbpp-clj`) | 71 of 161 prompts (1 of 397) are not readable Clojure: the docstring contains unescaped double quotes | a smoke run scored 6 of 12; the prompts fail in the Clojure reader | a model that keeps the prompt verbatim fails for a reason that is not its own; published Clojure scores on this dataset are understated | `bench/scripts/prepare_multipl_e.clj` escapes the quotes → `humaneval-clj-fixed` |
| clj-kondo v2026.12.07 | `NullPointerException` in `clj-kondo.impl.cache/skip-write?` (cache.clj:51) when `--cache-dir` is given without a configuration directory | linting a project without `.clj-kondo/` using an external cache | no findings, exit with a stack trace | always pass `--config-dir` (the project's, or an empty one) — `formwork.lint/cache-args` |
| parinferish (Indent Mode port) | (a) a closing delimiter in the *middle* of a line is moved when a later line is indented deeper, which re-parents code that was correct; (b) 6 of 400 healthy real-world files are changed by a whole-file pass | (a) one wrong repair in a development run, (b) the repair benchmark | a readable file with a different structure | not used any more; formwork's own inference moves line-end closers only and only in forms that fail to read (Section 5.3) |
| llama.cpp build b13042 behind Unsloth Studio 2026.12.4 | a request with `seed` never hits the prompt cache | same 8.2k-token prompt twice with and without seed | seeded runs pay full prompt evaluation every turn | no seeds; repetitions instead |
| same | with thinking on, a GBNF grammar is applied from the first generated token, i.e. inside the reasoning block: the constrained text lands in `reasoning_content` and `content` is empty | probe with thinking on | grammar-constrained output needs thinking off (or a raw prompt with a prefilled reasoning block) | constrained decoding not used in agentic runs |
| same | with thinking switched off the server keeps the thinking-mode sampling defaults (temperature 1.0, top-p 0.95) instead of the model card's non-thinking settings | seeded probe comparing token streams | "thinking off" results depend on whether the client sets sampling itself (Section 7.3) | explicit sampling parameters where it matters |
| same | `/v1/embeddings` does not answer (30 s timeout) | probe | no server-side embeddings; retrieval experiments would need another model | none needed (no embedding retrieval in the design) |
| Qwen Code 0.29.9 | text a hook adds to a tool result is HTML-escaped (`->>` arrives as `-&gt;&gt;`) | captured requests of a headless session | code in hook notes is harder to read for the model; an edit copied from it would not match | none (noted in the adapter's README) |
| Qwen Code 0.29.9 | a `PostToolBatch` hook is abandoned after 15 s and its output dropped, without a message to the model | stub-server scenario with an 18 s test suite | a slow hook's report is lost silently | `formwork hook --batch-budget` |
| ECA (commit `c815a32a`), read from source, not run | the exact-match tier of its file-edit tool replaces the *first* occurrence when the old text occurs more than once | reading `try-exact-match` → `string/replace-first` | an ambiguous edit is applied to a place the model may not have meant, silently | — (the benchmark's `edit`, like Pi's, refuses an ambiguous match) |


## Appendix C. Experiment index

Every experiment that produced data, including those stopped early and those superseded. "Runs" are agent runs unless stated. Raw data: `results/<id>/`; record with all numbers and decisions: the journal entry of the same name.

| id | question | design | status | reported in |
|---|---|---|---|---|
| E00, E00b | what is the model, what does the server do | probes of every endpoint and request field | done | 2, Appendix B |
| E01 | single-shot competence by reasoning effort | 161 problems × none / low / high | done | 2 |
| E01c | how idiomatic are those solutions | offline metrics on E01's passing solutions | done | 7.5 |
| E02 | agentic baseline, conventional tools | 8 standalone tasks × 3 | done | 4 |
| E03 | can the model predict evaluation | 130 expressions × none / low / high | done | 2 |
| E04 | checks after every change, first version | `check`, 8 × 3 | **stopped after 13 of 24 runs** (tool defects: a repair note the model could not verify and therefore distrusted; checks after each of several edits of one turn judged states the model never intended) | 7.1 (history) |
| E05, E06, E07 | second version: + REPL tools, + form tools, checks alone | `repl`, `full`, `check`, 8 × 3 each | **stopped after 20, 20 and 16 of 24 runs** (a wrong repair by the inference library then in use; two code versions mixed across the three experiments; nesting notes that repeated) | 7.1 (history), 7.2 |
| repair-bench | accuracy of delimiter repair on synthetic damage | 400 files × 8 kinds of damage × 4 policies; no model | done (v4 with the final code) | 7.2 |
| E08 | the ablation, final tools | `conv`, `check`, `repl`, `full` × 8 × 3, interleaved | done (96 runs; paused and resumed once: the first 50 runs and the last 46 ran on two code versions) | 7.1 |
| E08b | does automatic verification add to it | `auto`, `auto-repl` × 8 × 3 | done (48 runs) | 7.1 |
| E09 | edit interfaces in isolation | 40 edit items × 6 interfaces × none / high; one request each | done (480 trials) | 7.4 |
| E09b | is E09 biased against interfaces that need several calls | 40 items × `edit`, `sexp`, `lines`, `form` × none / high, the model told that it has one response | **incomplete: 146 of 320 trials**; stopped when the slot was given to E17 and E18, not resumed; reported as partial | 7.4 |
| E09c | do the non-thinking sampling settings hurt exact-text edits | 40 items × `edit`, `write` × two sampling variants, thinking off | done (160 trials; one further trial, on a smoke item that a first start without item filter included, is in the file and not used) | 7.3 |
| E10 | does the Pi arm work | 2 smoke runs, stub scenarios | done (not evidence) | 7.6 |
| E11 | does clojure-mcp already solve it | `cmcp-repl`, `cmcp-full` × 8 × 2 (reduced from 3) | see the table of recorded runs below (paused once for server load) | 7.6 |
| E13 | does the effect carry over to an existing harness | Pi without / with the extension, 8 × 1 (reduced from 2, journal 15:05) | see the table below (the extension arm was restarted with the version that also runs the tests; 5 runs of the earlier version are kept but not compared) | 7.6 |
| E14 | which idiom intervention changes the code | the first 81 of the 161 problems (reduced, journal 15:05) × default / skill text / examples / lint feedback / review pass; one control replicate of the default variant (81 requests) was added when the first numbers were seen, its reading rule written first (journal 19:31) | see the table below | 7.5 |
| E15 | storefront pilot | 1 run recorded | stopped on purpose (pilot for load, not analysed) | — |
| E16 | can tooling substitute for reasoning | `conv` vs tooling arm × effort none / low, 8 × 2 | see the table below | 7.3 |
| E17 | larger project; project map; clojure-mcp again | 9 storefront development tasks × 2 × 6 arms (`conv`, `check`, `auto`, `auto-repl`, `auto-repl+map`, `cmcp-repl`); `check` was added before the start, as the arm the selection rule picked on the standalone tasks | see the table below | 7.7 |
| E18 | confirmation on tasks never used for design | 8 held-out storefront tasks × 3 × 2 arms | see the table below | 7.8 |
| E19 | do sampling settings matter | 161 problems × 3 sampling variants with thinking off and one at low effort | done (644 requests) | 7.3 |
| E20 | how much added context before a simple edit suffers | 40 items × exact-text `edit` with the whole project (about 33k tokens) added before the file, at default effort and, time allowing, with thinking off (reduced from four conditions, journal 15:05) | see the table below | 7.3 |
| retrieval (offline) | which retrieval method ranks the code to change first | 9 development-task prompts and 40 edit instructions × 8 methods; no model calls (one arm uses a local embedding model) | done | 7.9 |
| script review | are the analysis scripts right | independent recomputation on a snapshot; 14 findings, all fixed | done | 3.6 |
| Qwen Code | does the hook adapter work in a real harness | stub scenarios + 1 real-model session | done (verification, not a comparison) | 7.6 |

**Runs recorded for the last experiments**, counted from the data when the tables were generated. Five of them were reduced in advance when the model server's single slot turned out to be the limit (journal 15:05); none was extended, except that E14 received the one control replicate named above:

*Counted from the records on disk at 19:51.*

| Experiment | Design | Runs recorded | By arm | State |
|---|---|---|---|---|
| E17 | 9 development tasks × 6 arms × 2 | 108 of 108 | `conv` 18, `check` 18, `auto` 18, `auto-repl` 18, `auto-repl+map` 18, `cmcp-repl` 18 | complete |
| E18 | 8 held-out tasks × 2 arms × 3 | 48 of 48 | `conv` 24, `check` 24 | complete |
| E16 | 8 standalone tasks × 4 arms × 2 | 64 of 64 | `conv@low` 16, `check@low` 16, `conv@none_t07` 16, `check@none_t07` 16 | complete |
| E11 | 8 standalone tasks × 2 arms × 2 (reduced from 3) | 32 of 32 | `cmcp-repl` 16, `cmcp-full` 16 | complete |
| E13 | 8 standalone tasks × 2 arms × 1 (reduced from 2) | 16 of 16 | `pi` 8, `pi+formwork-next` 8 | complete; `pi+formwork` (the earlier extension, 5 runs) is kept and not compared; 3 further runs of a repetition dropped from the design are in the data and are not used in the tables |
| E14 | first 81 problems × 5 variants (reduced from 161) | 405 of 405 | `low` 81, `low+skill` 81, `low+examples` 81, `low+lint` 81, `low+review` 81 | complete |
| E20 | 40 edit items × whole project before the file × effort default, then off (reduced from 4 conditions) | 80 of 80 | `high` 40, `none` 40 | complete |

Not run, and why: fine-tuning (no training access, Section 10); grammar-constrained decoding in the agentic loop (collides with thinking on this server, Section 2); embedding retrieval *inside the agent* (the server's embeddings endpoint does not answer; offline, with a local embedding model, it is compared in Section 7.9, and the largest project fits a one-page map); OpenCode, ECA, Aider and Psi as harness arms (time; studied from source, Section 6).

**The brief's illustrative matrix (§20) and what stands for each row here.**

| Brief | Intervention | Here |
|---|---|---|
| A | conventional coding tools | `conv` (E02, E08, E17, E18) |
| B | A + idiomatic instructions | single requests only: the skill-text and examples variants of E14 |
| C | A + Clojure MCP REPL tools | `cmcp-repl` (E17, E11) |
| D | A + Clojure MCP structural editing | `cmcp-full` (E11) |
| E | + optimized tool interfaces | the edit-interface benchmark (E09) and `full` (E08) |
| F | + semantic code retrieval | offline comparison of eight methods (7.9); the project-map arm (E17) |
| G | + automatic validation | `check`, `auto` (E08, E08b, E17) |
| H | + optimized REPL workflows | `repl`, `auto-repl` (E08, E08b, E17) |
| I | best combination | the arm selected by the rule fixed in advance (E17 → E18) |
| J | I + optimized inference configuration | reasoning effort and sampling: E01, E19, E09c, E16 |
| K | I + LoRA adapter | not possible with the access given (Section 10) |
| L | best overall | Section 11 |


