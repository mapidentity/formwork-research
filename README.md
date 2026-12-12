# AI-assisted Clojure development with a local model — research workspace

> **formwork, the product, lives at [mapidentity/formwork](https://github.com/mapidentity/formwork).**
> This repository is the research behind it: the report, the experiments and their raw results,
> and the research-era copy of formwork in `formwork/` that the experiments ran with. See
> `MIGRATION.md` for how the two were separated.

This repository is the outcome of the research mission in `RESEARCH.md`: what does a locally
hosted open-weight model need in order to develop correct, simple, idiomatic Clojure with the
least intelligence, context, computation and correction — measured, not assumed.

| deliverable | where |
|---|---|
| A. Research report | `report/REPORT.md` |
| B. Experimental results | `results/` (raw runs: every request, response, tool result, diff, hidden-test output), `journal/JOURNAL.md` (chronological record with all numbers and decisions) |
| C. Experimental software | `bench/` (benchmark, sandboxed runner, instrumentation, analysis), `formwork/` (the tool prototype: library, CLI, harness adapters, MCP server), `training/` (data pipeline for model specialization; no model was trained) |
| D. Open-source product proposal | `report/PROPOSAL.md` |
| E. Model specialization artifacts | `training/` — pipeline and assessment only; the report explains why no adapter was produced |
| Desk research | `research/prior-art/` (four source-level reports), condensed in the report's prior-art section |

## Layout

```
bench/        tasks (8 standalone projects, 17 storefront tasks with dev/val/test split, 40 edit items),
              datasets (HumanEval-Clojure repaired, evaluation-prediction probe), harness (agent loop,
              sandbox, configurations), runners (bench.run, bench.oneshot, bench.editbench, bench.pi),
              analysis (bench.compare, bench.analyze, scripts/)
formwork/     src/ (≈2,300 lines of Clojure for Babashka), resources/ (code that runs inside project
              JVMs), adapters/ (Pi extension, hook settings for Claude-Code-style harnesses, Qwen Code),
              test/
training/     build_dataset.clj, mutants.clj, train_unsloth.py (not executed), README.md
report/       REPORT.md, PROPOSAL.md, sections/
journal/      JOURNAL.md
research/     prior-art/01…04
results/      one directory per experiment (eNN-name): runs.jsonl + per-run trace, messages, diff, metrics
```

`vendor/` (clones of third-party projects that were read, not modified) and `models.json`
(endpoint and key of the model server) are not part of the repository.

## Reproducing the measurements

Requirements: Linux, root (the runner creates one unprivileged user per worker), a JDK
(developed with Temurin 25), Clojure CLI 1.12, Babashka 1.13, clj-kondo, Python 3; an OpenAI-compatible endpoint with tool
calling, described in a Pi-style `models.json` (path in `BENCH_MODELS_JSON`, default
`/workspace/models.json`).

```sh
cd bench
bb -m bench.run validate                       # every task: hidden tests fail before, pass with the reference
bb -m bench.run list                           # tasks with tier, category, split
bb -m bench.oneshot --exp my-e01 --dataset humaneval-clj-fixed --variants none,low,high --workers 2
bb -m bench.run run --exp my-e08 --configs conv,check,repl,full,auto,auto-repl \
     --tier agentic --tasks 'st-*' --reps 3 --workers 6
bb -m bench.compare my-e08:conv my-e08:check my-e08:auto-repl     # paired by task: t-intervals, permutation test, medians
bb -m bench.analyze phases --exp my-e08                           # where the turns went
python3 scripts/combined.py conv=my-e08:conv auto-repl=my-e08:auto-repl
python3 scripts/taxonomy.py my-e08:conv
bb scripts/repair_bench.clj 400                                   # repair accuracy, no model needed
bb -m bench.editbench run --exp my-e09 --ifaces write,edit,form,sexp,patch,lines --variants none,high
```

Each experiment's exact command line is in its journal entry. Runs are resumable: a runner
skips what `results/<exp>/runs.jsonl` already contains.

Cost on the machine used here (one model slot, ≈220 tokens/s): about 20 model requests per
minute whatever the number of workers; a standalone-task run takes 15 turns on average, a
storefront run 25. Two to four simultaneous agent conversations already keep a single slot
busy; more only lengthen the queue, and above about ten the server's prefix cache starts to
miss (journal, method notes of 12:50, 12:57 and 15:05). `python3 scripts/slot_usage.py` shows
what the slot is doing.

## Using the tool prototype

See `formwork/README.md`. In short: `formwork guard on` once per user; the Pi extension or
the hook settings for your harness; nothing to configure per project.

## State of the report

`report/REPORT.md` is complete: it is built from `report/sections/` by `sh report/build.sh`
(`--strict` fails if any passage is still marked ⟨like this⟩; none is). Every experiment of the
plan has ended (`results/logs/programme.log`); the tables the report includes are generated into
`results/tables/` by `bench/scripts/analyze_all.sh`, and `journal/JOURNAL.md` says what was
decided when, including what was corrected after each of the independent number checks.

## Honesty notes

- Everything labelled [M] in the report and journal was measured here; [J] is judgment,
  [H] an untested hypothesis. Components that were not run are marked as such where they
  are described (e.g. the Claude Code hook settings, the training script).
- The experimental subject is one model in one quantization on one server. The benchmark is
  small. The report's limitations section says what that does and does not support.
- The validation and test tasks of the storefront were not run or inspected before the final
  evaluation. That evaluation found one of three development-task findings again (fewer turns
  on unreadable files) and two not (shorter runs, fewer output tokens); the report's summary
  is written around the narrower result.
- Results of single requests made at different times of the day differed by up to fifteen
  points for an identical request (59 to 71 of 81 problems), for no cause that was found
  (report, Sections 7.5 and 12). Within each agent experiment the arms ran interleaved; the
  single-request experiments ran their variants one after another.
- The numbers in the report were recomputed by independent readers several times, and each
  time some statements were corrected (journal). Sections 5, 6 and 10 and the appendices
  were not checked that way.
