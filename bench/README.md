# bench — a benchmark for coding agents working on Clojure

Everything needed to re-measure what the report measures, with any model behind an
OpenAI-compatible endpoint that supports tool calling: tasks with hidden tests, a sandboxed
runner, instrumented configurations, and the analysis that produces every table of the report.
Written in Babashka (runner, harness) and Python 3 standard library (trace analysis).

## What is measured

| Runner | Unit | Question | Material |
|---|---|---|---|
| `bench.oneshot` | one request, no tools | what does the model know | `datasets/` (HumanEval-Clojure with repaired prompts, 161 problems; an evaluation-prediction set of 130 expressions whose answers come from a REPL) |
| `bench.editbench` | one request, one editing interface | does a requested change land | `edit-items/` (40 items on files of the storefront: instruction, executable check, reference change) |
| `bench.run` | an agent run: a task, a configuration, up to 40 turns | does the agent solve it, and what does it cost | `tasks/agentic/` (8 standalone projects), `tasks/storefront/` (17 tasks on one 15-namespace application: 9 development, 4 validation, 4 test) |
| `bench.pi` | the same tasks solved by the Pi coding agent | does an effect carry over to a real harness | the same tasks |

A task is a directory: `task.edn` (prompt, split, category), `repo/` (what the agent sees,
laid over an optional shared base in `tasks/_bases/`), `hidden/` (tests copied over the final
workspace for evaluation) and `solution/` (reference; used by `validate` only). A run passes
when the hidden tests are green on a fresh copy of the final workspace in a fresh JVM.
`TASKS.md` gives the rules tasks obey and how to add one; `bb -m bench.run validate` checks
them mechanically (hidden tests fail before, pass with the reference).

## Requirements

Linux and root (each worker is an unprivileged user `agentN`, created on demand; see
"Sandbox"), a JDK, the Clojure CLI, Babashka, clj-kondo, git and Python 3. The endpoint is
described in a Pi-style `models.json` (first provider, first model: `baseUrl`, `apiKey`, `id`);
its path is taken from `BENCH_MODELS_JSON` (default `/workspace/models.json`). The key is read
by the runner and never enters a sandbox. Dependencies of the task projects are fetched once
into a shared read-only cache (`/opt/clj-cache`).

Paths are absolute in a few places (`/workspace/bench`, `/workspace/results`,
`/workspace/formwork`); the simplest way to run it elsewhere is to check the repository out at
`/workspace`.

## Running

```sh
bb -m bench.run list                                   # tasks with tier, category, split
bb -m bench.run validate                               # every task: fails before, passes with the reference
bb -m bench.run run --exp my-ablation --configs conv,check,repl,full,auto,auto-repl \
     --tasks 'st-*' --reps 3 --workers 4               # agent runs; resumable; one line per finished run
bb -m bench.oneshot --exp my-e01 --dataset humaneval-clj-fixed --variants none,low,high --workers 2
bb -m bench.editbench run --exp my-edits --ifaces write,edit,lines,form,sexp,patch --variants none,high
bb -m bench.pi run --exp my-pi --tasks 'st-*' --reps 2 --workers 2      # needs scripts/install_pi.sh and scripts/model_proxy.sh start
```

Runners skip what the result files already contain, so an interrupted experiment is continued
by repeating its command. Configurations of one experiment are interleaved over the workers.

**Budgets per run**: 40 turns, 15 minutes of compute time (server-side model time plus tool
time), 100,000 prompt tokens, 60 minutes of wall-clock time as a safety net.

**One model slot.** With a server that processes one request at a time, two or three workers
already keep it busy; more workers add queueing and, beyond a handful of interleaved
conversations, cost the prompt cache. Wall-clock time then measures the queue, which is why
costs are reported as compute seconds.

## Configurations (`src/bench/configs.clj`)

A configuration fixes everything the model sees except the task: system prompt, tools, request
parameters.

| id | tools | what differs from its predecessor |
|---|---|---|
| `conv` | `read`, `bash`, `edit` (exact text), `write` | the baseline: what a minimal general-purpose harness offers |
| `check` | the same | automatic checks after every change to a Clojure file, appended to the tool result (delimiter repair, new linter findings, nesting notes) |
| `repl` | + `clj_eval`, `clj_test` | a persistent REPL and a condensed test run |
| `full` | + `clj_outline`, `clj_replace_form`, `clj_insert_form` | form-level reading and editing |
| `auto`, `auto-repl` | as `check`, `repl` | the tests run automatically after the last change of a turn; what changed is appended |
| `cmcp-repl`, `cmcp-full` | clojure-mcp 0.7.0: its REPL profile next to the conventional tools, or its full default tool set | a comparison arm; the harness plays the MCP host |

Modifiers: `+map` adds a generated project map to the system prompt; `@effort` sets the
reasoning effort (`none`, `low`, `high`, `xhigh`) and, for thinking off, optionally the
sampling (`none_t07`, `none_nt`). Example: `auto-repl+map@low`.

The Clojure-specific behaviour is not implemented here: the configurations call the `formwork`
library (`../formwork`), the same code its command-line tool and harness adapters use.

## Results

```
results/<exp>/runs.jsonl                                 one record per finished run (outcome, pass, totals, diff size, linter findings before/after, code version)
results/<exp>/<config>/<task>/r<rep>/trace.jsonl         every model response (usage, server timings) and every tool call (arguments, result, instrumentation)
                                    /messages.json       the conversation as sent to the model
                                    /tools.json          the tool definitions as sent
                                    /diff.patch          final workspace against the initial one
                                    /eval.txt            output of the hidden tests
                                    /metrics.edn         the run record
results/<exp>/<dataset>/<variant>/items.jsonl            single-shot results
results/<exp>/trials.jsonl                               edit-benchmark trials
```

## Analysis

`sh scripts/analyze_all.sh [OUT_DIR]` regenerates every table the report cites from the stored
results (about half a minute; no model calls). The pieces:

| Command | What it reports |
|---|---|
| `bb -m bench.report summary\|runs\|failures --exp E` | pass, turns and tokens per configuration, task or run; failed tool calls |
| `bb -m bench.compare E:C E:C …` | configurations paired by task: task means, differences with paired t-intervals over tasks, a within-task permutation test, medians over runs; costs split into generation, tools and prompt evaluation |
| `bb -m bench.analyze phases\|episodes\|runs\|tags --exp E` | which state the agent was in when it produced each turn (building, the task's own failing tests, repairing a reader / compile / runtime error or a failing test); how long it takes to get out of an error |
| `bb -m bench.trace E C TASK REP` | one run, readable |
| `scripts/combined.py` | pooled cost metrics with failed runs included: per run, per passed run, passes per million output tokens and per compute hour |
| `scripts/taxonomy.py` | error classes as the agent met them: events, runs, turns and tokens spent until each was cleared |
| `scripts/behaviour.py` | exploration, repeated calls, test runs piped through `tail`, finishing without a passing test run, context growth, refused calls |
| `scripts/events.py` | what the tools did: checks, repairs, notes, REPL reloads and stops, automatic test runs; runs whose visible tests were green and hidden tests red |
| `scripts/patterns.py` | shapes of trajectories: turn kinds, verification round trips, frequent sequences |
| `scripts/notes_effect.py` | what the agent did in the turn after each kind of automatic note, against the turn after a change without one |
| `scripts/reader_where.py` | where unreadable code turned up: project file, edit just made, scratch file, code typed into the shell, evaluation |
| `scripts/by_task.py` | one configuration (or several pooled) task by task |
| `scripts/totals.py` | what the whole programme cost: requests, tokens and server time per experiment |
| `scripts/slot_usage.py` | what the model slot is doing right now: turns, prompt and generation seconds, cached share, per running experiment |
| `scripts/reread_after_repair.py` | how often the next action on a file is a read, after an edit with a repair note and after one without |
| `scripts/failures.py` | a digest of every failed run for reading: failing hidden tests, long tool calls, the model's last message |
| `scripts/format_tokens.clj` | characters and tokens of the same tool result as compact text, JSON and EDN (the server's token counter; no generation) |
| `scripts/compare_md.py`, `task_matrix.py`, `failures_md.py`, `exp_status.py`, `status_table.py` | Markdown renderings that the report includes as they are (`report/build.sh`): a `bench.compare` output as a table, passes per task and configuration, the failed runs, how complete an experiment's data is |
| `scripts/programme.sh`, `after_programme.sh`, `after_tables.sh` | the unattended chain of the last experiments with its fixed rules; regeneration of the tables and of the report when each ends |
| `scripts/repair_rule_replay.py` | replays a candidate rule ("do not repair after an edit that deleted an opening line") on the repairs that were read one by one (`results/repair-audit/`) |
| `scripts/tmp_collisions.py` | runs in which a sandbox user met another user's file in the shared `/tmp` ("Permission denied" on a path there), with what the run did next |
| `scripts/explore_compare.py` | turns and calls before the first change, two configurations compared by task (the project-map comparison of 7.7) |
| `scripts/phase_compare.py` | turns per phase (no error pending, unreadable file, compile error, runtime error, failing test), two configurations compared by task; experiments can be pooled with `+` (7.8; exploratory) |
| `scripts/repair_undo_replay.py` | which repairs put back exactly what the triggering edit had changed (7.2) |
| `scripts/tool_usage.py` | calls per run and runs with a call, per tool and configuration; shell calls split into test runs, other Clojure code and the rest (7.6) |
| `scripts/tmp_private.sh` | keeps sandbox users' files in the shared `/tmp` private to their owner (see Sandbox) |
| `scripts/eval_usage.py` | what the model sent to the REPL, by textual rules: defining helpers, probing exceptions, concurrency experiments, lookups |
| `scripts/verdict_e18.py` | applies the reading rule fixed in advance for the held-out evaluation to the two comparison tables |
| `scripts/select_e18.py` | applies the selection rule for the held-out evaluation to the storefront development experiment |
| `scripts/context_effect.py` | precision against prompt size: failed exact-text edits, output and thinking tokens per response, by size of the prompt answered (descriptive) |
| `scripts/lint_findings.py` | linter findings attached by the checks, by type; names from Clojure itself against project names |
| `scripts/repair_audit.py` | every automatic delimiter repair in real runs and what the agent did with the repaired code |
| `scripts/final_code.py`, `scripts/idiom.clj` | the code left behind: readability, nesting, style-linter findings, state and loop forms, size against the reference solution |
| `scripts/collateral.py` | what whole-file rewrites do to text the change does not concern |
| `scripts/oneshot_stats.clj`, `scripts/idiom_oneshot.clj` | paired statistics and code-shape metrics for single-shot experiments |
| `scripts/retrieval_eval.py` | which retrieval method ranks the code a task changes first, and at what context cost (no model calls; `--embed` needs the `fastembed` package) |
| `scripts/repair_bench.clj` | accuracy of delimiter repair on synthetic damage with known ground truth (no model) |

`scripts/tracelib.py` holds the definitions the trace scripts share: what counts as a passing
or failing test report, as a shell command that runs code, and as one that changes files.

## Sandbox (`src/bench/sandbox.clj`)

Isolation is by dedicated unprivileged users, because user namespaces are not available in the
container this was developed in. Worker N runs everything the model asks for as `agentN`, with
a private home, an explicit minimal environment and no access to the task directory or to
results; all its processes are killed and its home is emptied between runs. Stated plainly: the
network is not isolated, process listings of other users are visible, and `/tmp` is shared
between workers. Run third-party harnesses and model-written code only this way, never as root.

The shared `/tmp` matters: agents like the same scratch names (`/tmp/check.clj`), and a worker
whose name is taken runs the other worker's file next. Ten of 330 runs of the study did.
Until runs get a private file-system view (a mount namespace or a container per run), start
`sh scripts/tmp_private.sh &` as root before an experiment: it removes other users' access
from whatever a sandbox user puts into `/tmp` within a second, so that a collision costs a turn
but shows nothing. The harness removes a worker's files from `/tmp` between runs; after an
experiment was stopped by a signal, remove what its users left there by hand.

## Scripted checks of the benchmark itself

`test/scenarios/` contains model-free scenario scripts (for example: every configuration
planned for the storefront initialises on a storefront task and its tools answer). The edit
items were validated with 107 hand-written alternative edits (41 correct ones accepted, 66
plausible mistakes rejected).
