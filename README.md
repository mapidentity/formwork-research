# formwork-research: what a local model needs to write good Clojure

This repository is a research programme on AI-assisted Clojure development with a locally
served open-weight model: the question, the benchmark, every experimental run, the analysis,
and the report. It also holds the research-era prototype of **formwork**, the tool the
research led to.

> **The product lives elsewhere.** formwork is maintained and released at
> **[github.com/mapidentity/formwork](https://github.com/mapidentity/formwork)**, with its own
> history, from version 0.2.0 on. The `formwork/` directory here is the implementation the
> experiments ran with, kept as it was; it is not maintained. See [MIGRATION.md](MIGRATION.md).

The full report is [report/REPORT.md](report/REPORT.md). The chronological record of every
decision and correction is [journal/JOURNAL.md](journal/JOURNAL.md). The original brief is
[RESEARCH.md](RESEARCH.md).

## Objective and questions

**Objective** (brief §2): let AI models read, write, change, test and debug Clojure with the
least possible effort, while keeping correctness and code quality, especially for an open-weight
model that runs locally.

**The research question** (report §1): how can the intelligence, context, computation and
correction a model must supply be minimized? Its work is counted in turns first, output tokens
second and input tokens third, which is the order that matters for a local server with one slot
(report §2).

The experimental questions the brief asked, and where the report answers each:

| question | report |
|---|---|
| What does the model know about Clojure without tools, and what goes wrong in agent runs with conventional tools? | §2, §4 |
| Which deterministic help removes the measured costs, and how safe is automatic delimiter repair? | §5, §7.1, §7.2 |
| Do structural (form-level, expression-level) edit interfaces help? | §7.4 |
| What do inference settings (thinking, sampling, context size) change? | §7.3 |
| Can the model be steered toward idiomatic code? | §7.5 |
| How do existing tools and harnesses (clojure-mcp, Pi, Qwen Code) compare? | §6, §7.6 |
| Does it hold on a larger project, and on tasks set aside in advance? | §7.7, §7.8 |
| Would retrieval, other architectures or fine-tuning pay? | §7.9, §9, §10 |

## Model and serving environment

| | |
|---|---|
| Model | `unsloth/Qwen4-35B-A3B-GGUF`, file `UD-Q3_K_XL` (about 4.3 bits per weight) |
| Server | Unsloth Studio (API 2026.12.4) in front of llama.cpp; **one slot**, so requests are served one at a time |
| Context | 109,824 tokens loaded; at most 16,384 output tokens per response |
| Access | inference only: no training, adapters or metrics. Sampling cannot be seeded without losing the prefix cache, so no run is exactly repeatable |
| Supervisor | the tasks, harness, tools, analysis and report were written by an AI model of another family; no human reviewed the generated code |

All experiments ran on 2026-12-11. Details: report §2, journal E00.

## Method

- **Benchmark** (`bench/`; report §3.1):
  - 8 standalone projects (`st-*`, development);
  - one 15-namespace application with 17 tasks (`sf-*`: 9 development, 8 held out and never
    run or read until the final evaluation);
  - 40 single-edit items;
  - single-request probes: MultiPL-E HumanEval-Clojure with repaired prompts, and a 130-item
    evaluation-prediction set.

  Every task has hidden tests, checked mechanically to fail on the starting state and pass with
  the reference.
- **Harness** (`bench/src/bench/agent.clj`; §3.2): a plain tool-calling loop that imitates a
  minimal general-purpose agent. Every request, response and tool result is logged.
- **Sandbox** (§3.3): one unprivileged user per run, with a private home and a minimal
  environment. The model's key never enters the sandbox. The network and `/tmp` were not
  isolated; what that allowed is in §12.1.
- **Budgets** (§3.4): 40 turns, 15 minutes of compute time and 100,000 prompt tokens per run.
- **Metrics** (§3.5):
  - pass on a fresh copy with the hidden tests;
  - turns and tokens;
  - compute seconds;
  - a per-turn attribution to what the agent was doing (building, or fixing a reader error,
    compile error, runtime error or failing test).
- **Statistics** (§3.6):
  - arms compared paired by task: t-intervals over tasks and a permutation test within tasks;
  - Wilson intervals for pass rates;
  - exact McNemar tests for paired binary outcomes;
  - an independent recomputation of the main numbers before they were used.

**Configurations** (§3.2). Each one adds one thing to the previous:

| id | adds |
|---|---|
| `conv` | the baseline: `read`, `bash`, exact-text `edit`, `write` |
| `check` | automatic checks after every change: reported delimiter repair, new clj-kondo findings, bounded test runs (only the tool *results* change) |
| `repl` | `clj_eval`, `clj_test` |
| `full` | form-level tools: `clj_outline`, `clj_replace_form`, `clj_insert_form` |
| `auto`, `auto-repl` | an automatic test run after the last change of a turn |
| `cmcp-repl`, `cmcp-full` | clojure-mcp 0.7.0's tools |
| `pi`, `pi+formwork-next` | the Pi coding agent, without and with the prototype's extension |

## Findings

In the report's labels, **[M]** is measured, **[J]** judgment and **[H]** an untested
hypothesis. Everything below is [M] unless marked.

**Established**

- **Automatic checks remove most of the turns spent on unreadable files** (§7.1, §7.7, §7.8).
  - On the standalone tasks: −81% (2.3 to 0.4 turns per run, p < 0.001).
  - On the larger project's development tasks: −87%.
  - On the held-out tasks: −66% (p = 0.12, not significant on its own); −71% over all 17
    storefront tasks (p = 0.004).
  - The help arrives in the results of the tools the model already uses: nothing new to learn
    and no new tool to choose.
- **Reported repair of closing delimiters is safe** (§7.2).
  - On 2,649 synthetic errors it restored the original 2,648 times and was never wrong.
  - In agent runs, 159 of 173 repairs gave the structure the model meant. None of the other 14
    reached final code.
- **Baseline costs** (§4). With conventional tools, 13% of all turns went into making a file
  readable again, 8% into compile errors, and hanging shell commands held 78% of tool time.

**Not established, or negative**

- **No more tasks solved.** The pass rate did not change measurably with any tool tried. The
  model solves about nine in ten tasks without them.
- **Run-wide savings did not hold up on held-out tasks** (§7.8). On the development tasks, the
  configurations with checks needed 19% fewer turns and 24% fewer output tokens. On the eight
  held-out tasks, turns and output tokens did not fall (+6% and +5%). The broader efficiency
  gain is a development-task result that the held-out evaluation did not confirm.
- **Structural editing as a model interface made things worse** (§7.4). An expression-level
  replace applied in 31 of 80 requests, against 80 of 80 for exact-text edits. Form-level
  tools brought no measurable benefit.
- **Help the model has to choose is chosen inconsistently** (§7.1, §7.6, §7.7). Examples:
  clojure-mcp's REPL profile, and tools offered next to the conventional ones.
- **Tooling does not stand in for thinking** (§7.3). Thinking was worth about 18 points on
  single functions.
- **Nothing here measurably changed the remaining, semantic failures**: concurrency, laziness,
  unstated requirements.
- **Not measured at all:** automatic formatting; other models, including frontier models; other
  quantizations.

**How far it goes** (§12):
- one model in one quantization on one server;
- small, AI-written tasks;
- two or three repetitions per task and arm;
- cost differences of about a quarter are detectable, pass-rate differences below about twenty
  points are not;
- identical single requests at different times of day differed by up to fifteen points;
- only one comparison was repeated on held-out tasks.

## What is in the repository

```
report/       REPORT.md (built from sections/ by build.sh), PROPOSAL.md (the product proposal)
journal/      JOURNAL.md: the chronological record, every number and correction
research/     prior-art/01–04: source-level studies of the model, the Clojure tooling,
              agent harnesses and the literature
bench/        tasks (standalone, storefront, smoke), edit items, datasets, harness and runners
              (src/bench), analysis scripts (scripts/), model-free test scenarios (test/)
results/      one directory per experiment: runs.jsonl, and per run its trace, messages, diff
              and hidden-test output; tables/ holds every table of the report; logs/
training/     fine-tuning data pipeline and assessment (no model was trained)
formwork/     the research-era formwork prototype, as the experiments used it (historical)
.devcontainer/  the container the work ran in (Debian, Temurin 25, Clojure CLI, Babashka,
              clj-kondo; the model server is reached over a separate container network)
```

Not in the repository: the clones of third-party projects read for the prior-art studies, and
the model server's endpoint configuration with its key.

## Reproducing

Report Appendix A lists every experiment's command and every table's script. The scripts find the
repository from their own location, so it can be checked out anywhere. In short:

- **Requirements**:
  - Linux and root (the runner creates one unprivileged user per worker);
  - a JDK (Temurin 25 was used), Clojure CLI 1.12, Babashka 1.13, clj-kondo, Python 3;
  - splint 1.26.0 for the idiom metrics;
  - clojure-mcp 0.7.0, and Pi 1.9.1 with Node 22, for those arms;
  - for the `pi+formwork` arm of E10 and E13: the prototype's launcher as `formwork` in
    `/usr/local/bin`. That arm's Pi extension (`formwork/adapters/pi/formwork.ts`) runs
    `formwork` from the `PATH`, and the runner gives workers the fixed `PATH`
    `/usr/local/bin:/usr/bin:/bin`. During the runs it was a build of `formwork/` (journal, E13
    entry). Any other `formwork` found there, the product included, would run in its place;
  - an OpenAI-compatible endpoint with tool calling, described in a Pi-style `models.json` at
    the repository root (or where `BENCH_MODELS_JSON` points).
- **Without a model**:
  - `cd bench && bb -m bench.run validate` (every task is solvable and its hidden tests
    discriminate);
  - `bb scripts/repair_bench.clj 400` (repair accuracy);
  - `sh scripts/analyze_all.sh OUT` (every table of the report from `results/`, in about a
    minute).
- **With a model**: the commands in Appendix A.3, for example
  `bb -m bench.run run --exp my-e08 --configs conv,check --tasks 'st-*' --reps 3 --workers 3`.
  Runs are resumable.

What stands in the way of an exact reproduction:
- The model server is not public. Another server, model or quantization gives other numbers.
- Sampling was not seeded.
- Experiments E04–E07 and the first half of E08 ran on earlier code (each run records its
  commit; §7.1, Appendix C).
- The isolation was not tight (§12.1).
- Seconds depend on the machine: token and turn counts transfer, compute seconds need the
  constant in `scripts/combined.py` measured again (Appendix A.5).

## The research-era prototype and the product

`formwork/` is the prototype the experiments measured:
- the checks of the `check` arm;
- the REPL and form tools of the `repl` and `full` arms;
- the Pi extension `formwork-next.ts` of E13.

Results in `results/` record the commit they ran on, and are not updated for later changes.

After the research, formwork was rebuilt as a project-first, Babashka-only product and
hardened for release (atomic state, trust for project-requested test runs, located missing
quotes, lower overhead, Pi and Claude Code packages). That engineering work is documented in
the product repository (`docs/DESIGN.md`) and is **not** part of the measured results. The
defaults of the product are the configuration this research supports: repair and diagnostics
on; verification, formatting and extra tools off.

The version history:
- the tag `v0.1.0` here is the packaged research-era prototype;
- the branch `product-preparation` is the release preparation, from this repository's last
  research commit to the tree the product repository started from;
- formwork 0.2.0 and later are in [mapidentity/formwork](https://github.com/mapidentity/formwork)
  (tag [`v0.2.0`](https://github.com/mapidentity/formwork/tree/v0.2.0)).

## Licensing

The repository is not under one license. See [LICENSE.md](LICENSE.md):
- **research materials** (report, journal, studies, methodology, results, the
  evaluation-prediction set) are under **CC BY 4.0**;
- **research software** (benchmark, harness, scripts, tasks, training pipeline, the research-era
  formwork) is under **MIT**;
- the **MultiPL-E-derived datasets** keep their upstream terms
  ([bench/datasets/NOTICE.md](bench/datasets/NOTICE.md)), including a restriction against use
  as training data.

## Citing

Use [CITATION.cff](CITATION.cff) (GitHub's "Cite this repository" reads it). Please cite the
report together with the repository URL and the commit you used.

## Honesty notes

- Components that were not run are marked as such where they are described, for example the
  training script.
- The validation and test tasks of the storefront were not run or inspected before the final
  evaluation. It found one of three development-task findings again (fewer turns on unreadable
  files) and two not (shorter runs, fewer output tokens). The report's summary is written
  around the narrower result.
- Independent readers recomputed the report's numbers several times, and each time some
  statements were corrected (journal). Sections 5, 6 and 10 and the appendices were not
  checked that way.
