# formwork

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

formwork is an integration and feedback layer, not an agent, a linter, a formatter or a build
tool: clj-kondo finds the problems, the project's formatter formats, the project's test command
tests. formwork decides when to ask them, repairs what is safe to repair, and tells the agent
only what is new.

## What it does

| | default | what the agent sees |
|---|---|---|
| **Delimiter repair** | on | when a changed file does not read: closing delimiters re-derived from the indentation (only at line ends, only in forms that do not read, only when unambiguous), every changed line shown; otherwise the reader's message with its position, and for a missing quote where it most likely is |
| **Nesting note** | on | the file reads, but indentation and delimiters disagree: which line, which form |
| **Diagnostics** | on | the clj-kondo findings *this change introduced*, as the project's configuration reports them: what will not compile or run (as errors) and what is very likely a bug (as warnings); no style, nothing that was there before |
| **Automatic verification** | off | after the last change of a turn: the project's tests; one line when all pass, otherwise what is newly failing or now passing, and load errors |
| **Formatting** | off | the project's formatter (cljfmt or zprint), only the forms that changed, only layout |
| **Bounded execution** | on | test runs and evaluations end at a deadline; values print with limits (an infinite sequence in a failing assertion does not hang the run); reports are condensed. JVM test runs that stall are stopped with what each thread waits for |
| `clj_eval`, `clj_test` | off | persistent project REPL with safe reload; tests in a fresh process |
| `clj_outline`, `clj_replace_form`, `clj_insert_form` | off, experimental | read and edit by top-level form |
| MCP server | experimental | the checks and tools for harnesses with neither hooks nor extensions |

The defaults are the configuration the research behind formwork supports (methodology, data and
report: [formwork-research](https://github.com/mapidentity/formwork-research)). Repair with
diagnostics was the one robust effect: fewer turns spent on unreadable files. The repair
restored the original in 2,648 of 2,649 synthetic closing-delimiter errors and was never wrong;
in agent runs, 159 of 173 repairs gave the structure the model meant, and none of the others
reached final code. Automatic verification, the REPL and the form tools showed no measurable
benefit on top of that, so they are opt-in; the form tools and MCP are experimental. Formatting
was not measured at all (see [docs/DESIGN.md](docs/DESIGN.md#formatting)).

## Requirements

**[Babashka](https://babashka.org)**: the only requirement (tested with 1.13.231; 1.12.200 or
newer). No Java, no Node.js, no build step.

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

Platforms: tested on Linux; macOS and Windows through WSL are expected to work but untested.
See [Platforms](#platforms).

## Install

### Pi

```sh
pi install git:github.com/mapidentity/formwork            # for this user
pi install -l git:github.com/mapidentity/formwork         # for this project only (.pi/settings.json)
pi install git:github.com/mapidentity/formwork@v1.0.0     # pinned to a release
```

| | |
|---|---|
| update | `pi update --extensions` (a pinned install stays at its tag) |
| uninstall | `pi remove git:github.com/mapidentity/formwork` (with `-l` for a project install; Pi asks for project trust, or `--approve`) |
| the command line | `/formwork` in Pi runs `doctor`; also `/formwork setup`, `/formwork trust`, `/formwork config`, `/formwork version`. The launcher is `~/.pi/agent/git/github.com/mapidentity/formwork/bin/formwork` (project installs: `.pi/git/…`) |

The extension runs Babashka directly (`FORMWORK_BB` names another `bb`; `FORMWORK_BIN` another
launcher). A project install replaces a user install of the same package; they never both run.

### Claude Code

```sh
claude plugin marketplace add mapidentity/formwork
claude plugin install formwork@formwork                   # --scope project for this project only
```

or `/plugin marketplace add mapidentity/formwork` and `/plugin install formwork@formwork` inside
Claude Code.

| | |
|---|---|
| update | `claude plugin marketplace update formwork`, then `claude plugin update formwork@formwork`. Updates arrive with releases (a new version number), not with every commit |
| pin | `claude plugin marketplace add mapidentity/formwork#v1.0.0` |
| uninstall | `claude plugin uninstall formwork@formwork`, and `claude plugin marketplace remove formwork` |
| the command line | `/formwork:doctor`, `/formwork:setup`, `/formwork:trust`; and `formwork` is a command in the agent's shell while the plugin is enabled (a `formwork` earlier on your `PATH` takes precedence) |

For a team, `--scope project` writes the plugin to `.claude/settings.json`; each member still
adds the marketplace once.

### The command line, other harnesses

```sh
git clone https://github.com/mapidentity/formwork
ln -s "$PWD/formwork/bin/formwork" ~/.local/bin/formwork
```

Update with `git pull`; pin with `git checkout v1.0.0`; uninstall by removing the link and the
clone. Then, for any harness:

- **Command hooks** (Qwen Code, Codex CLI, Claude Code without the plugin): `formwork hook`
  reads the hook event on stdin and answers in the hook protocol. Settings files are in
  `adapters/`.
- **MCP** (experimental): `{"mcpServers": {"formwork": {"command": "formwork", "args": ["mcp"]}}}`.
  An MCP server cannot see edits made with the client's own tools, so it runs the pending checks
  before each of its own tool calls; prefer hooks or an extension where the harness has them.
- **Anything else**: call `formwork after-edit FILE` after an edit, `formwork after-command`
  after a shell command and `formwork verify` at the end of a turn, and append what they print
  to what the model reads.

### After installing

```sh
formwork setup     # fetch clj-kondo (and the project's formatter) if missing: the only download
formwork doctor    # in a project: what formwork found and what it will do
```

When something keeps formwork from doing its work in a project (no clj-kondo, a `.formwork.edn`
waiting for `formwork trust`, automatic formatting without the formatter library), it says so
once, to you and not to the model, at the start of a session.

Installed for a user, formwork does nothing in directories without `deps.edn`, `bb.edn`,
`project.clj` (with `defproject`) or `shadow-cljs.edn` above them: no output, no state, no tools.
Without Babashka it tells you once per session in a Clojure project and otherwise stays out of
the way.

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

**Trust.** Automatic verification runs the project's test command without anyone asking for
it. A repository cannot switch that on for you: `{:verify {:auto …}}` in `.formwork.edn` takes
effect only after `formwork trust` in the project (or `/formwork trust`, `/formwork:trust`), for
the file as it is then; a changed file needs trusting again (`formwork trust --remove` withdraws
it). You can always switch it on yourself: `FORMWORK_VERIFY=batch`, or `:verify` in your user
configuration. See [SECURITY.md](SECURITY.md) for what runs project code and when.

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
the tests of each module with changes. A nested git repository (a submodule, a vendored
checkout, a worktree inside the project) is another project: its files are left to it.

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
formwork trust [--remove]           let this project's .formwork.edn switch on automatic verification
formwork guard on | off | status    JVM: the guard for every test run of this user
formwork hook                       Claude-Code-style hook adapter
formwork mcp                        MCP server (stdio, experimental)
formwork doctor | config | setup | version
```

`--json` gives every result as JSON; `--project DIR` sets the project root. Exit status: 0
nothing to do or done, 1 the agent should look at this, 2 usage error, 3 formwork itself
failed. `formwork hook` exits 0 or 1 only, so a failure inside formwork never blocks the agent.

The form tools and `outline` act only on files inside the repository (or, outside one, the
project) they were started in.

## Rules formwork keeps

1. **Never silent.** Every automatic change to a file is reported with the changed lines.
2. **Never changes valid code by itself.** Repair touches only forms that do not read, and only
   closing delimiters at line ends; when indentation cannot decide, it refuses and passes the
   reader's message on. Formatting is off by default, and when on it changes only layout: a
   formatted form whose tokens differ from the original (reordered requires, for instance) is
   left alone and reported.
3. **Never overwrites what it did not see.** A repair or a formatted form is written only if the
   file still holds the text formwork checked; a file changed in between is left alone and the
   agent is told. Writes keep the file's permissions, and a symbolic link stays a link.
4. **Deltas.** Only what the change introduced; unchanged failures are one line.
5. **One judgment per finished thought.** Several edits to one file in one turn are checked once,
   after the last; tests run after the last tool call of the turn.
6. **Results from a fresh process.** Test results the agent relies on never come from a
   long-lived REPL.
7. **Bounded output.** Reports are condensed, values print with limits, runs end, and what a
   command prints is capped before it reaches the agent.
8. **No surprises in the project.** formwork never installs dependencies, never writes
   configuration or build files, and never runs commands found in documentation. It runs the
   project's own commands only for the purpose they are named for (`test`, `fmt`), and only
   when asked or configured to.

## State and files

Nothing is written into the project, with one exception: when the project already has
`.clj-kondo/.cache`, clj-kondo's analysis cache is kept there, as any clj-kondo run in the
project does. Per project, under `~/.cache/formwork/<name>-<hash>/`
(`$XDG_CACHE_HOME` is respected; on Windows `%LOCALAPPDATA%\formwork`; `FORMWORK_STATE_DIR`
overrides): the file snapshot used for deltas, the discovery cache (read again when a project
file changes), the clj-kondo cache otherwise, what the agent has been told about the tests, and
the REPL's connection file. Every state file is written atomically, and concurrent formwork
processes for one project take turns (parallel tool calls lose no updates). Damaged or
unwritable state is ignored: formwork then works without it. The REPL ends with
`formwork repl-stop` or after 30 minutes without a request.

In a large project the first analysis for cross-namespace diagnostics runs in the background,
so the first session start does not wait for it.

Downloads happen only in `formwork setup`: clj-kondo into Babashka's pod repository
(`~/.babashka/pods`), the formatter library into `~/.m2`. After that formwork needs no network.

## Platforms

| | status |
|---|---|
| Linux (x86-64) | tested: unit and end-to-end tests, Pi 1.9.1 and Claude Code 2.1.346 with a local model |
| macOS | expected to work, not tested: the launcher is plain POSIX `sh`, file handling goes through Babashka. Background analysis runs without `setsid` there. The CI workflow runs the tests on macOS once the repository is pushed |
| Windows, WSL | expected to work as Linux, not tested |
| Windows, native | not supported yet. The Pi extension starts Babashka without a shell, but formwork's own process handling and the Claude Code hooks (`bin/formwork` is a `sh` script: Git Bash needed) have not been tried |

Known limits on every platform: changes are noticed by modification time and size, then by
content; two sessions in the *same* directory share formwork's state, so a change one of them
makes may be reported to the other (use a git worktree per session). Test commands inherit the
harness's environment, credentials included, as they would in a terminal.

## Troubleshooting

| symptom | cause and remedy |
|---|---|
| `formwork needs Babashka (bb)` | install Babashka; `FORMWORK_BB` points at a bb elsewhere |
| doctor: `Executable: not installed` | no clj-kondo: `formwork setup`, or put one on the `PATH`, or `FORMWORK_CLJ_KONDO=/path` |
| doctor: formatter `Available: no` | `formwork setup` in the project |
| `formwork test`: needs the Clojure CLI and a JDK | a JVM project on a machine without Java: install them, or configure a test command that works here |
| the wrong test command | `{:test {:command [...]}}` in `.formwork.edn`; `formwork doctor` shows the source of the current one |
| `.formwork.edn` asks for automatic verification, nothing runs | it waits for your consent: `formwork trust` (doctor shows the request) |
| "Decided by rule" in doctor | the project leaves a choice open; set it in `.formwork.edn` |
| nothing happens in a project | `formwork doctor` there: `Status: inactive` means no project file was found above the directory |
| Claude Code: `formwork` runs an old version | another `formwork` comes first on your `PATH`; remove it or call the plugin's own |
| hooks time out | `formwork hook --batch-budget SECONDS`, or leave automatic verification off |

## Limits

- Repair trusts indentation. Wrapping lines in a new form *without re-indenting them* reads as
  "the new form ends at once"; the note shows the line and the diagnostics usually flag the
  result, but the repair itself is then wrong. A missing *opening* delimiter looks like an extra
  closing one.
- A missing or extra string quote is never repaired. formwork names where the quotes most likely
  stop pairing up; measured on three code bases with one quote removed, that is the right line
  in 51–83 % of cases (the reader's own position: 9–21 %), and a delimiter error was never
  blamed on a quote (`test/quality/runaway_strings.clj`).
- Babashka cannot see thread CPU times: Babashka test runs and evaluations end at their deadline,
  but a stall is not reported the way it is on the JVM.
- A test command that is not `bb …` or `clojure -M:test` (a Makefile target, a wrapper script)
  runs without formwork's guard in its process: deadline yes, bounded printing and stall reports
  only if the command itself loads them.
- Automatic verification assumes a test suite that runs in well under a minute (it switches
  itself off after a run longer than 45 s). No test selection.
- ClojureScript: diagnostics, repair and formatting; tests only through the project's command;
  no REPL.
- Files over 400 KB (generated code, usually) are left out of the snapshot: an edit tool's
  change to one is still checked, a shell command's change is not noticed.
- A project with its own `user.clj` shadows the user-level JVM guard for test runs started by
  hand; formwork's own runs are not affected.

## Development

```sh
bb test                 # unit tests
bb test:integration     # end-to-end: real projects, the real launcher, no Java on the PATH;
                        # reliability (concurrency, broken state, links, hangs, floods)
bb test:pi              # the Pi extension through Pi's extension API (needs node and Pi; no model)
bb test/perf/overhead.clj        # formwork's own overhead on small, medium and large projects
bb --config bb.edn test/quality/runaway_strings.clj [DIR...]   # how well missing quotes are located
```

Releases: [RELEASING.md](RELEASING.md); changes: [CHANGELOG.md](CHANGELOG.md). The design, the
decisions and what each was based on: [docs/DESIGN.md](docs/DESIGN.md). The harness runs and
benchmarks behind the defaults live in
[formwork-research](https://github.com/mapidentity/formwork-research).

Source layout: `src/formwork/` — `main` (entry; answers hooks that need no work without loading
the rest), `discovery` (what the project has), `config` (precedence, trust), `runtime`
(backends, commands), `kondo` (where clj-kondo comes from), `lint`, `format`, `infer` (delimiter
inference), `repair`, `check`, `files` (scanning, safe writes), `state` (atomic, locked state),
`project` (snapshot, changes), `proc` (bounded processes), `testout`, `verify`, `forms`, `repl`,
`guard`, `mcp`, `cli`; `resources/formwork/` — code that runs inside the project's process (JVM:
`repl_server.clj`, `hang.clj`, `test_guard.clj`; Babashka: `bb_repl_server.clj`,
`bb_test_guard.clj`, `bb_test_runner.clj`); `adapters/` — harness glue; `commands/`,
`hooks/`, `.claude-plugin/` — the Claude Code plugin; `package.json` — the Pi package.

The delimiter inference follows the idea of [parinfer](https://shaunlebron.github.io/parinfer/)'s
indent mode (Shaun Lebron): closing delimiters follow from indentation. formwork's
implementation is its own and narrower (it only adds or removes closers at line ends, in forms
that do not read).

License: not yet chosen (see [RELEASING.md](RELEASING.md)).
