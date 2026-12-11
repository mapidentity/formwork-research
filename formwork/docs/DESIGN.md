# formwork: design of the project-first architecture

Status: in progress (2026-12-11). This file records the audit of what existed, the plan, and every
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

1. Babashka-native core: no Java for anything that does not run project code. *(done: runtime backends, clj-kondo from PATH or Babashka's pod registry, doctor, setup)*
2. Project discovery and configuration resolution: module roots, an inventory of the project's tooling, one precedence order, cached with invalidation.
3. Project-aware linting (the project's clj-kondo configuration, levels, cache) and formatting (cljfmt or zprint, the project's configuration, changed forms only).
4. Runtime-aware verification: the project's own test command, safeguards where they fit.
5. One core for every adapter: the adapters ask the CLI; defaults from the research.
6. Installation: Pi from Git, Claude Code plugin, `bbin`, plain checkout; no build step.
7. Integration tests (fixtures for every case in the brief) and real harness runs.
8. Documentation.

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

Recorded as they are made; see the sections below.
