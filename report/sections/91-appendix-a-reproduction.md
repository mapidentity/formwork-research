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

{{table totals-md.txt}}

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
