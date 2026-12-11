# formwork: design of the project-first architecture

Status: implemented (2026-12-11). This file records the audit of what existed, the plan, and every
decision with its reason. Claims are marked: **[measured]** (in the research report, `report/REPORT.md`),
**[tested]** (by formwork's own tests or a scripted run), **[judgment]** (an engineering decision not
measured with a model), **[hypothesis]** (untested).

## 1. Audit: what existed before this refactor

| Capability | State before | Evidence | Action |
|---|---|---|---|
| Delimiter repair (closers from indentation, reported) | implemented, validated | 2,649 synthetic errors, 0 wrong; 159 of 173 agent repairs gave the intended structure **[measured]** | keep unchanged |
| Nesting note (indentation vs. delimiters) | implemented | part of every checks arm; not measured on its own | keep |
| Incremental clj-kondo diagnostics | implemented, validated as part of the checks arm | **[measured]** (with repair): −51% to −82% turns on unreadable files | modify: drop formwork's own lint policy (it raised two linters and filtered by its own type lists); use the project's configuration, cache and working directory; classify by clj-kondo's own levels |
| Change detection (snapshot, `after-command`) | implemented, used in all agent runs | **[measured]** indirectly | keep |
| Project root | nearest directory with a project file above the working directory | **[tested]** | modify: resolve the *module* root per file (monorepos) |
| Configuration discovery (linter, formatter, tasks, docs) | absent | — | new |
| Configuration precedence, `.formwork.edn`, user preferences | absent | — | new |
| Formatting | absent | — | new; off by default (§5) |
| Runtime: JVM (Clojure CLI) | implemented, validated | all agent experiments **[measured]** | keep; becomes one backend |
| Runtime: Babashka, none | added in this refactor | **[tested]** without Java | new |
| Runtime: Leiningen, ClojureScript | absent | — | new: verification through the project's commands |
| Test command | `clojure -M:test` only | — | modify: discover the project's command |
| Execution safeguards (stall/deadlock report, deadline, bounded printing, condensed reports) | JVM guard implemented | scripted hang scenarios **[tested]**; in agent runs | keep for the JVM; Babashka gets deadline + bounded printing (no stall detection: no thread CPU times in Babashka) |
| Automatic verification | implemented, on by default in the adapters | no measurable benefit over the checks alone; the selection rule chose the arm without it twice **[measured]** | make it **off by default** (the research-backed default) |
| Duplicate-verification avoidance (`verify --seen`) | implemented | used in agent runs | keep; extend to `bb test` and discovered commands |
| Hook adapter (Claude-Code-style) | implemented | Qwen Code: scripted + one model session; Claude Code: synthetic events only | keep; test in Claude Code for real |
| Pi extension | implemented | 8 runs with the model (E13) **[measured]**: works, no effect measurable at n = 8 | keep; tools off by default; locate the CLI relative to the package |
| MCP server | implemented | scripted protocol session | keep |
| Optional tools (`clj_eval`, `clj_test`, form tools) | implemented, on by default in Pi | form tools: no benefit; REPL: no pass-rate effect, −38% compute time on the larger project **[measured]** | off by default; opt-in |
| Installation | clone + symlink; optional uberjar | — | Babashka only; no build step; `formwork doctor` |

## 2. Plan (in the order of the brief)

All eight steps are done.

1. Babashka-native core: no Java for anything that does not run project code (runtime backends; clj-kondo from the PATH or Babashka's pod registry; `doctor`, `setup`).
2. Project discovery and configuration resolution: module roots, an inventory of the project's tooling, one precedence order, cached with invalidation.
3. Project-aware linting (the project's clj-kondo configuration, levels, cache) and formatting (cljfmt or zprint, the project's configuration, changed forms only).
4. Runtime-aware verification: the project's own test command, safeguards where they fit.
5. One core for every adapter: the adapters ask the CLI (`formwork config --json`, `formwork hook`); defaults from the research.
6. Installation: Pi package from Git, Claude Code plugin with a marketplace file, plain checkout; no build step.
7. Integration tests (`bb test:integration`) and real harness runs (`test/harness/`).
8. Documentation (README, this file, adapter notes).

## 3. Configuration precedence

1. Invocation overrides (command-line options, `FORMWORK_*` environment variables).
2. Project-local formwork configuration: `.formwork.edn` in the module root (or a parent up to the repository root).
3. The project's own tooling: `.clj-kondo/`, formatter files, `bb.edn` tasks, `deps.edn` aliases, `project.clj`, `Makefile`, `package.json`.
4. User preferences: `$XDG_CONFIG_HOME/formwork/config.edn` (default `~/.config/formwork/config.edn`).
5. Built-in defaults.

formwork configuration only controls integration behaviour (what runs automatically, which command
to use, which formatter to prefer). It never duplicates configuration owned by another tool: lint
rules stay in `.clj-kondo/`, formatting rules in the formatter's file. `formwork doctor` prints every
effective value with its source.

## 4. Decisions

### What the agent is told about lint findings

clj-kondo finds what the project's configuration says, and nothing else: formwork no longer
passes level overrides on the command line. (The research version raised `unused-value` and
`unresolved-var`, which overrode a project that had set them otherwise; with clj-kondo
2026.12.07 both are reported at `:warning` by default anyway.)

What is *pushed* to the agent after an edit is an integration decision and stays formwork's:
`:lint/report`, a set of kinds and levels. The default is `#{:broken :suspicious}`, the
classification the research measured (§2 of the brief asks to distinguish errors, warnings
and style; §10 to keep the measured configuration as the default). `:broken` means "will not
read, compile or run" or an error by the project's configuration. `#{:error :warning}` selects
by the project's levels instead.

- **[tested]** On 1,622 stored model solutions (every single-function experiment) the current
  default pushes exactly what the research version pushed: 440 findings, identical in type,
  position, message and label (`bench/scripts/lint_policy_compare.clj`). Not replayed: the
  per-change deltas of the agent runs with project context. The classification and the delta
  logic are unchanged, so no difference is expected there.
- **[tested]** `#{:error :warning}` would push 466 on the same corpus: 26 more in 25 solutions,
  all style (single-operand comparison 13, loop without recur 6, redundant let 5, two others).
- **[judgment]** An unresolved var is labelled `error` even where clj-kondo's level is
  `warning`: it fails at compile time. This keeps what the model saw in the research.

An intermediate version of this refactor pushed by level only. It was caught before release
by the research harness's own use of `:tiers`, and the measurement above.

### Defaults: repair and diagnostics on; verification, formatting and tools off

**[measured]** Repair with diagnostics is the one robust effect in the research (fewer turns on
unreadable files). Automatic verification added nothing measurable on top of it, and the
selection rule chose the arm without it on both task sets (report 7.1, 7.7). The REPL showed no
pass-rate effect (7.1, 7.7), the form tools no benefit (7.4). They stay available as opt-in settings.

### Formatting

**[judgment]** Not measured with a model, so off by default. The brief asks to investigate the
lifecycle. All four moments are implemented and selectable with `:format {:auto …}`:

| moment | risk | benefit |
|---|---|---|
| on request (`formwork format`) | none: the agent or the user decides | formatted code without surprise |
| after each edit (`:edit`) | the model's copy of the file goes stale: its next exact-text edit of those lines fails | the model sees canonical code at once |
| after the last edit of a turn (`:batch`) | the same, once per turn; tests then run on formatted code | fewer stale copies than `:edit` |
| when the agent finishes (`:finish`) | none for the agent; the user gets formatted code | nothing for the agent |

**[measured, related]** In the research, text the model has to reproduce exactly is a real
cost: whole-file context in front of a single edit was followed by five failed matches against
none (report 7.3). Reformatting lines the model has in context could plausibly cause the same.
That is why the `:edit` note says which lines changed and asks to re-read them.

**[hypothesis]** `:finish` costs the agent nothing and `:edit` costs turns. Experiment to
decide: the larger project's development tasks (as in 7.7), arms `checks` vs. `checks +
format :edit` vs. `checks + format :finish`, 8 runs per task. Measures: failed exact-text edits
per run, turns, passes, and whether the final diff is formatted. Until it has run, the default
stays off.

Safety of formatting **[tested]**: a formatted form is kept only if its token stream
(rewrite-clj nodes without whitespace, newlines and commas) equals the original's. Comparing
the read data was tried first and was unsound: regex literals never compare equal,
syntax-quote gensyms differ between reads, and reordered map keys compare equal. Forms that
appear verbatim in the session's baseline are not touched; nor are forms that do not start at
column 1.

### Downloads only in `formwork setup`

**[judgment]** §8 forbids installing dependencies automatically. clj-kondo and the formatter
libraries are formwork's own dependencies, not the project's, but a hook run reaching the
network unannounced is the same kind of surprise. `setup` is the only command that downloads
(clj-kondo through Babashka's pod registry, the formatter from Clojars). Everything else uses
what is installed, works without it, and `doctor` says what `setup` would add.

### Writing into the project

Nothing, with one exception **[judgment]**: when the project already has `.clj-kondo/.cache`,
clj-kondo's analysis cache goes there. Any clj-kondo run in the project (editor, clojure-lsp,
CI) does the same, and the cache knows the project's dependencies. Otherwise the cache lives in
formwork's state directory. Directories that are not Clojure projects get no state at all
**[tested]**.

### Runtimes

- **[judgment]** Babashka is never used for a JVM project, even when Java is missing: the same
  code can mean different things (interop, libraries, `*clojure-version*`). Without the project's
  runtime, `formwork test` says what is missing, and everything that does not run project code
  still works **[tested]**.
- **[tested]** Babashka has no thread CPU times (`java.lang.management` is absent), so the JVM
  guard's stall detection cannot be ported. Babashka runs get the deadline and bounded printing
  only. Babashka's built-in test reporter ignores `*print-length*` bound in interpreted code, so
  the guard renders values with limits itself before reporting (an infinite sequence in a
  failing assertion otherwise ran out of memory after 88 s).

### Which test command

Order: `.formwork.edn`; `bb.edn` task `test`; `Makefile` target `test`; `deps.edn` alias `:test`;
`lein test` (a `project.clj` with `defproject`); `package.json` script `test`. **[judgment]**:
a task or target the project wrote is the project's own statement of how to test, and often
wraps the alias with setup. The cost is that formwork's guard reaches only `bb …` commands
(`--init`) and `clojure -M:test` (`-Sdeps`, `-i`). A Makefile target that calls the Clojure CLI
gets the deadline but not the JVM guard. The project's command is still preferred, because a
guarded alias that skips the project's own setup would test something else.

### Module roots

A file belongs to the nearest directory above it with `deps.edn`, `bb.edn`, `shadow-cljs.edn`
or a `project.clj` containing `(defproject`. **[tested]**: the last condition exists because
formwork's own `src/formwork/project.clj` was taken for a Leiningen file.

### Adapters

The Pi extension and the Claude Code plugin hold no settings of their own. The Pi extension
reads `formwork config --json` once, and the hooks resolve the configuration on every call.
Both are inert outside Clojure projects **[tested in both harnesses]**. Testing them in the
real harnesses found two defects the synthetic tests had missed (sets in `.formwork.edn`, state
written for non-Clojure directories).

## 5. Validation

| what | how | result |
|---|---|---|
| unit tests | `bb test` | 22 tests, 195 assertions, 0 failures |
| integration (§10 list) | `bb test:integration`: temporary projects, the real launcher, no Java on the PATH (one JVM test with Java; Leiningen, kaocha and the Cognitect runner through stand-in executables that record the command) | 23 tests, 116 assertions, 0 failures |
| Pi 1.9.1 | `test/harness/pi_harness.clj`: `pi install` from a local package, sandbox user, local model | diagnostics, opt-in verification, opt-in `clj_eval`, silence outside Clojure projects |
| Claude Code 2.1.346 | `test/harness/cc_harness.clj`: plugin from a local marketplace, sandbox user, local model, no account | diagnostics as `PostToolUse` context, verification as `PostToolBatch` context, silence outside Clojure projects |
| research baseline | `bench/scripts/lint_policy_compare.clj` | identical pushed findings on 1,622 solutions |

Not covered: installation from GitHub (the repository was not published when this was
written; the local-path forms of the same commands were run); real Leiningen and kaocha runs
(neither is installed here: the commands formwork builds are checked, not their execution);
ClojureScript beyond running a discovered command; Windows.
