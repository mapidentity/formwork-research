# formwork (research-era prototype)

> **Historical.** This is the formwork the experiments in this repository ran with, kept as it
> was and not maintained. Its install commands below now lead to the standalone product,
> formwork 0.2.0 and later, at [mapidentity/formwork](https://github.com/mapidentity/formwork).
> See [../MIGRATION.md](../MIGRATION.md).

Formwork is a lightweight, model-agnostic tooling layer that gives AI coding agents automatic
Clojure syntax repair, actionable diagnostics, and bounded execution.

> *Formwork*: the temporary mould that holds concrete in shape while it sets. Here: the tooling
> that holds forms in shape while a model writes them.

After every change an agent's next questions are predictable: *does it still read? what did I
break?* formwork answers at once, without a model, and appends the answer to the result of the
edit or shell command that made the change. The agent does not learn a new tool or spend a turn
asking.

```
Successfully replaced text in src/rules/engine.clj.

Unbalanced delimiters were fixed automatically to match the indentation — line 206: added `)`. That line now reads:
206|             (lookup facts path))))

clj-kondo found 1 new problem in src/rules/engine.clj:
  212:5 error: Unresolved symbol: lookup-path
```

**Formwork adapts to the project; the project does not adapt to formwork.** It uses the
project's clj-kondo configuration, the project's formatter and its settings, and the project's
own test command. It needs no configuration file, writes nothing into the project, and stays
silent in directories that are not Clojure projects.

## What it does

| | default | what the agent sees |
|---|---|---|
| **Delimiter repair** | on | when a changed file does not read: closing delimiters re-derived from the indentation (only at line ends, only in forms that do not read, only when unambiguous), every changed line shown; otherwise the reader's message with its position |
| **Nesting note** | on | the file reads, but indentation and delimiters disagree: which line, which form |
| **Diagnostics** | on | the clj-kondo findings *this change introduced*, as the project's configuration reports them: what will not compile or run (as errors) and what is very likely a bug (as warnings); no style, nothing that was there before |
| **Automatic verification** | off | after the last change of a turn: the project's tests; one line when all pass, otherwise what is newly failing or now passing, and load errors |
| **Formatting** | off | the project's formatter (cljfmt or zprint), only the forms that changed, only layout |
| **Bounded execution** | on | test runs and evaluations end at a deadline; values print with limits (an infinite sequence in a failing assertion does not hang the run); reports are condensed. JVM test runs that stall are stopped with what each thread waits for |
| `clj_eval`, `clj_test` | off | persistent project REPL with safe reload; tests in a fresh process |
| `clj_outline`, `clj_replace_form`, `clj_insert_form` | off | read and edit by top-level form |

The defaults are the configuration the research behind formwork supports
([`report/REPORT.md`](../report/REPORT.md)). Repair with diagnostics was the one robust effect: fewer
turns spent on unreadable files. The repair restored the original in 2,648 of 2,649 synthetic
closing-delimiter errors and was never wrong; in agent runs, 159 of 173 repairs gave the
structure the model meant, and none of the others reached final code. Automatic verification,
the REPL and the form tools showed no measurable benefit on top of that, so they are opt-in.
Formatting was not measured at all (see [docs/DESIGN.md](docs/DESIGN.md#formatting)).

## Requirements

**[Babashka](https://babashka.org)** — the only requirement (developed with 1.13.231; 1.12.200
or newer). No Java, no build step.

Optional, fetched by `formwork setup` when missing (nothing is ever downloaded otherwise):
- [clj-kondo](https://github.com/clj-kondo/clj-kondo) for diagnostics: one on the `PATH` is used
  first; otherwise `setup` fetches the pinned version through Babashka's pod registry.
- cljfmt or zprint for formatting: run as libraries inside Babashka, fetched from Clojars.

Needed only by the project being worked on, never by formwork itself:

| project | runs tests and the REPL with | needs |
|---|---|---|
| `bb.edn` only | Babashka | nothing more |
| `deps.edn` | the Clojure CLI (JVM) | a JDK and the Clojure CLI |
| `project.clj` | Leiningen | a JDK and `lein` |
| `shadow-cljs.edn` | the project's test command (e.g. an npm script) | whatever that command needs |

Without the project's runtime everything that does not run project code still works (repair,
diagnostics, formatting); `formwork test` says what is missing. Babashka is never used in
place of the JVM for a JVM project.

## Install

### Pi

```sh
pi install git:github.com/mapidentity/formwork          # for this user
pi install -l git:github.com/mapidentity/formwork       # for this project only (.pi/settings.json)
pi install git:github.com/mapidentity/formwork@<tag>    # pinned to a release tag
```

The extension finds formwork inside its own package; `FORMWORK_BIN` overrides the path. Update
with `pi update`; a pinned ref is not moved by updates.

### Claude Code

```sh
claude plugin marketplace add mapidentity/formwork
claude plugin install formwork@formwork                 # --scope project for this project only
```

or `/plugin marketplace add mapidentity/formwork` and `/plugin install formwork@formwork` inside
Claude Code. Update with `claude plugin update formwork@formwork`. The plugin's hooks call
formwork through `${CLAUDE_PLUGIN_ROOT}`; nothing has to be on the `PATH`.

### The command line, other harnesses

```sh
git clone https://github.com/mapidentity/formwork && cd formwork
ln -s "$PWD/formwork/bin/formwork" ~/.local/bin/formwork
```

Update with `git pull`; pin with `git checkout <tag>`. Then, for any harness:

- **Command hooks** (Qwen Code, Codex CLI, Claude Code without the plugin): `formwork hook`
  reads the hook event on stdin and answers in the hook protocol. Settings files are in
  `adapters/`.
- **MCP**: `{"mcpServers": {"formwork": {"command": "formwork", "args": ["mcp"]}}}`. An MCP
  server cannot see edits made with the client's own tools, so it runs the pending checks before
  each of its own tool calls; prefer hooks or an extension where the harness has them.
- **Anything else**: call `formwork after-edit FILE` after an edit, `formwork after-command`
  after a shell command and `formwork verify` at the end of a turn, and append what they print
  to what the model reads. Exit status 1 means "the agent should look at this".

### After installing

```sh
formwork setup     # fetch clj-kondo (and the project's formatter) if missing
formwork doctor    # in a project: what formwork found and what it will do
```

For an installed Pi or Claude Code package, the launcher is `formwork/bin/formwork` inside the
package directory (`pi list` shows where it is).

Installed for a user, formwork does nothing in directories without `deps.edn`, `bb.edn`,
`project.clj` (with `defproject`) or `shadow-cljs.edn` above them: no output, no state, no tools.

## Configuration

None is needed. When something should differ from what formwork finds, the first of these that
sets it wins:

1. **Invocation**: command-line options and `FORMWORK_*` environment variables.
2. **`.formwork.edn`** in the project (or module) root.
3. **The project's tooling**: `.clj-kondo/`, `.cljfmt.edn` / `cljfmt.edn` / `.zprintrc` /
   `.zprint.edn`, `:cljfmt` in `project.clj`, `bb.edn` tasks, `deps.edn` aliases, `Makefile`
   targets, `package.json` scripts.
4. **User preferences**: `$XDG_CONFIG_HOME/formwork/config.edn` (default
   `~/.config/formwork/config.edn`).
5. **Defaults**.

`.formwork.edn` (and the user file) only control integration — what runs automatically, which
command, which formatter. Lint rules stay in `.clj-kondo/`, formatting rules in the formatter's
own file.

```clojure
{:verify {:auto :batch}                 ; :off (default) | :batch (end of turn) | :each (every change)
 :test   {:command ["make" "test"]}     ; instead of the discovered command
 :format {:formatter :zprint            ; :cljfmt | :zprint | :none
          :auto :finish                 ; :off (default) | :edit | :batch | :finish
          :command ["bb" "fmt"]}        ; the project's command for `formwork format --project-command`
 :lint   {:enabled true                 ; false: no diagnostics
          :report #{:broken :suspicious}} ; what is pushed: by kind (default; also :style)
                                        ; or by the project's levels: #{:error :warning}
 :tools  #{:eval :test}                 ; also :outline :replace-form :insert-form
 :runtime :auto}                        ; :jvm | :lein | :bb | :none
```

Environment: `FORMWORK_VERIFY` (`off`, `batch`, `each`), `FORMWORK_FORMAT_AUTO`,
`FORMWORK_FORMATTER`, `FORMWORK_TOOLS` (comma list, `none`), `FORMWORK_RUNTIME`,
`FORMWORK_CLJ_KONDO` (a path, or `none`), `FORMWORK_BB`, `FORMWORK_STATE_DIR`, `FORMWORK_BIN`
(Pi: the launcher to use).

`formwork config` prints every effective value with the layer it came from; `formwork doctor`
adds what was found and what is missing:

```
Project: app
Root: /home/me/src/app

Runtime: Babashka — bb.edn
  bb: /usr/local/bin/bb; test paths: test

Linter: clj-kondo
  Config: .clj-kondo/config.edn
  Source: project
  Executable: /usr/local/bin/clj-kondo (PATH)

Formatter: cljfmt
  Config: .cljfmt.edn
  Source: project
  Available: yes

Verification:
  Command: bb --init …/bb_test_guard.clj test
  Source: project

Formwork:
  Delimiter repair: enabled
  Incremental diagnostics: enabled (pushed: broken, suspicious)
  Formatter available: yes
  Automatic formatting: disabled (default)
  Automatic verification: disabled (default)
  Execution safeguards: enabled (deadline, bounded printing)
  Agent tools: none

Status: ready
```

When the project leaves a choice open — two formatters configured and no formatting command
that names one, several test commands — formwork decides by a fixed rule, and `doctor` lists
the decision under "Decided by rule" with the setting that overrides it.

**Which test command.** In order: `.formwork.edn`; a `test` task in `bb.edn`; a `test` target
in the `Makefile`; the `:test` alias in `deps.edn`; `lein test`; a `test` script in
`package.json`. A `bb` command runs with formwork's guard loaded (`bb --init`), a `clojure -M:test`
with the JVM guard; other commands run as they are, with the deadline. Single tests
(`formwork test NS/VAR`) use the runtime's own runner.

**Monorepos.** Each file belongs to the nearest directory above it with a project file (its
module). Configuration, diagnostics and test commands are per module; `formwork verify` runs
the tests of each module with changes.

## Commands

```
formwork after-edit FILE            check one changed file: repair, new diagnostics
formwork snapshot                   remember all Clojure files (session start)
formwork after-command              the same check for everything changed since
formwork verify                     run the tests if files changed since they last ran; report what is new
formwork check FILE...              report only; changes nothing
formwork fix FILE...                delimiter repair only
formwork format [FILE...]           format the forms changed this session (--all: whole files)
formwork outline PATH               forms of a file / namespaces of a directory
formwork replace-form FILE NAME     new code on stdin
formwork insert-form FILE [--before NAME | --after NAME]
formwork eval [CODE] [--ns NS]      persistent project REPL
formwork test [all | NS | NS/VAR]   fresh process, condensed report
formwork guard on | off | status    JVM: the guard for every test run of this user
formwork hook                       Claude-Code-style hook adapter
formwork mcp                        MCP server (stdio)
formwork doctor | config | setup
```

`--json` gives every result as JSON; `--project DIR` sets the project root.

## Rules formwork keeps

1. **Never silent.** Every automatic change to a file is reported with the changed lines.
2. **Never changes valid code by itself.** Repair touches only forms that do not read, and only
   closing delimiters at line ends; when indentation cannot decide, it refuses and passes the
   reader's message on. Formatting is off by default, and when on it changes only layout: a
   formatted form whose tokens differ from the original (reordered requires, for instance) is
   left alone and reported.
3. **Deltas.** Only what the change introduced; unchanged failures are one line.
4. **One judgment per finished thought.** Several edits to one file in one turn are checked once,
   after the last; tests run after the last tool call of the turn.
5. **Results from a fresh process.** Test results the agent relies on never come from a
   long-lived REPL.
6. **Bounded output.** Reports are condensed, values print with limits, runs end.
7. **No surprises in the project.** formwork never installs dependencies, never writes
   configuration or build files, and never runs commands found in documentation. It runs the
   project's own commands only for the purpose they are named for (`test`, `fmt`), and only
   when asked or configured to.

## State and files

Nothing is written into the project, with one exception: when the project already has
`.clj-kondo/.cache`, clj-kondo's analysis cache is kept there, as any clj-kondo run in the
project does. Per project, under `~/.cache/formwork/<name>-<hash>/`
(`$XDG_CACHE_HOME` is respected; `FORMWORK_STATE_DIR` overrides): the file snapshot used for
deltas, the discovery cache (read again when a project file changes), the clj-kondo cache
otherwise, what the agent has been told about the
tests, and the REPL's connection file. The REPL ends with `formwork repl-stop` or after 30
minutes without a request.

Downloads happen only in `formwork setup`: clj-kondo into Babashka's pod repository
(`~/.babashka/pods`), the formatter library into `~/.m2`.

## Troubleshooting

| symptom | cause and remedy |
|---|---|
| `formwork needs Babashka (bb)` | install Babashka; `FORMWORK_BB` points at a bb elsewhere |
| doctor: `Executable: not installed` | no clj-kondo: `formwork setup`, or put one on the `PATH`, or `FORMWORK_CLJ_KONDO=/path` |
| doctor: formatter `Available: no` | `formwork setup` in the project |
| `formwork test`: needs the Clojure CLI and a JDK | a JVM project on a machine without Java: install them, or configure a test command that works here |
| the wrong test command | `{:test {:command [...]}}` in `.formwork.edn`; `formwork doctor` shows the source of the current one |
| "Decided by rule" in doctor | the project leaves a choice open; set it in `.formwork.edn` |
| nothing happens in a project | `formwork doctor` there: `Status: inactive` means no project file was found above the directory |
| hooks time out | `formwork hook --batch-budget SECONDS`, or leave automatic verification off |

## Limits

- Repair trusts indentation. Wrapping lines in a new form *without re-indenting them* reads as
  "the new form ends at once"; the note shows the line and the diagnostics usually flag the
  result, but the repair itself is then wrong. A missing *opening* delimiter looks like an extra
  closing one.
- An unterminated string is reported, not located.
- Babashka cannot see thread CPU times: Babashka test runs and evaluations end at their deadline,
  but a stall is not reported the way it is on the JVM.
- A test command that is not `bb …` or `clojure -M:test` (a Makefile target, a wrapper script)
  runs without formwork's guard in its process: deadline yes, bounded printing and stall reports
  only if the command itself loads them.
- Automatic verification assumes a test suite that runs in well under a minute (it switches
  itself off after a run longer than 45 s). No test selection.
- ClojureScript: diagnostics, repair and formatting; tests only through the project's command;
  no REPL.
- A project with its own `user.clj` shadows the user-level JVM guard for test runs started by
  hand; formwork's own runs are not affected.

## Development

```sh
cd formwork
bb test               # unit tests
bb test:integration   # real projects in temporary directories, the real launcher, no Java on the PATH
```

`test/harness/` holds the scripts that ran formwork inside Pi and Claude Code (see its README).
The design, the decisions and what each was based on: [docs/DESIGN.md](docs/DESIGN.md).

Source layout: `src/formwork/` — `discovery` (what the project has), `config` (precedence),
`runtime` (backends, commands), `kondo` (where clj-kondo comes from), `lint`, `format`, `infer`
(delimiter inference), `repair`, `check`, `project` (snapshot, state), `testout`, `verify`,
`forms`, `repl`, `guard`, `mcp`, `cli`; `resources/formwork/` — code that runs inside the
project's process (JVM: `repl_server.clj`, `hang.clj`, `test_guard.clj`; Babashka:
`bb_repl_server.clj`, `bb_test_guard.clj`, `bb_test_runner.clj`); `adapters/` — harness glue.
