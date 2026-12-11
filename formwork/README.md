# formwork

Deterministic help for coding agents that edit Clojure — delivered in the results of the tools
the agent already uses.

> *Formwork*: the temporary mould that holds concrete in shape while it sets. Here: the tooling
> that holds forms in shape while a model writes them. (Working name of a research prototype.)

After every change an agent's next questions are predictable: *does it still read? does it still
compile? do the tests still pass? what did I break?* formwork answers them at once, without a
model, and appends the answer to the result of the edit or shell command that made the change.
The agent does not have to learn a new tool or spend a turn on asking.

```
Successfully replaced text in src/rules/engine.clj.

Unbalanced delimiters were fixed automatically to match the indentation — line 206: added `)`. That line now reads:
206|             (lookup facts path))))

Tests were run automatically after your changes: 1 failure, 0 errors in 1 of 14 tests (newly failing: between-test).

FAIL in (between-test) (engine_test.clj:88)
expected: (= true (engine/matches? {:op :between :path [:age] :lo 18 :hi 65} {:age 65}))
  actual: (not (= true false))
```

Everything is plain Babashka and Clojure. No model calls, no daemon you have to manage, no
editor required. Measured effects, method and limitations are in the research report
(`report/REPORT.md` in this repository).

## What it does

| | when | what the agent sees |
|---|---|---|
| **Delimiter repair** | a changed Clojure file does not read | closing delimiters are re-derived from the indentation — only at line ends, only in the top-level forms that do not read, only if unambiguous — and every changed line is shown as it now is; otherwise the reader's message with position |
| **Nesting note** | a changed file reads, but indentation and delimiters disagree | "line 6 `:else 2)` is indented as part of `(cond` (line 4), but the delimiters end that form on line 5" |
| **Diagnostics delta** | after every change | clj-kondo findings *this change introduced* that mean the code is broken (unresolved symbol, wrong arity, …) or very likely wrong (unused value, unused binding, misplaced docstring, …); nothing about style, nothing that was there before |
| **Automatic verification** | after the last change of a turn | the project's tests run in a fresh JVM; one line when all pass or nothing changed; otherwise which tests are newly failing or now passing, details only of failures not shown before; a compiler message when the code does not load |
| **Hang protection** | a test or an evaluation waits forever | stopped after 20 s without CPU use, with what each thread inside project code is waiting for and where |
| **Short, complete test reports** | any `clojure.test` run of the user, also `clojure -M:test` in a shell | failing assertions with location, expected/actual and project stack frames; values printed with limits (an infinite sequence in a failing assertion does not hang the run) |
| `clj_eval` | on request | evaluation in a persistent project REPL; changed namespaces and their dependents are reloaded first, in dependency order, without stale definitions |
| `clj_test` | on request | all tests, one namespace or one test, in a fresh JVM, condensed |
| `clj_outline`, `clj_replace_form`, `clj_insert_form` | on request (optional) | read and edit by top-level form, addressed by name |

The first six need nothing from the model: same tools, same prompt, different tool results.

## Requirements

[Babashka](https://babashka.org) (developed and tested with 1.13.231),
[clj-kondo](https://github.com/clj-kondo/clj-kondo) on the `PATH`, and for the project itself a
JDK with the Clojure CLI. No other dependencies (reader, zippers and JSON are the ones bundled
in Babashka).

The automatic test run uses the project's `:test` alias (`clojure -M:test`, e.g. the Cognitect
test-runner). Projects without that alias get everything except automatic verification.

## Install

```sh
git clone <this repository> && cd formwork
bb uberjar formwork.jar -m formwork.cli        # optional: faster start than from source
ln -s "$PWD/bin/formwork" ~/.local/bin/formwork
formwork guard on                               # optional: hang protection and short reports for every test run of this user
```

`formwork guard on` adds one `:local/root` dependency to the user-level `deps.edn` (formatting
and comments are preserved; `formwork guard off` removes it). It puts a `user.clj` on the
classpath of JVMs started through the Clojure CLI, which does nothing until `clojure.test` is
loaded and only ever stops a test run that hangs.

## Use it from an agent harness

**Pi** — one extension file, `adapters/pi/formwork-next.ts`:

```sh
pi --extension /path/to/formwork/adapters/pi/formwork-next.ts
```

It post-processes the results of Pi's own `edit`, `write` and `bash`, runs the tests after
the last tool result of a turn when Clojure files changed, and registers `clj_eval` and
`clj_test`. Environment: `FORMWORK_BIN` (default `formwork`), `FORMWORK_TOOLS` (`eval,test`
by default; add `outline,replace-form,insert-form`, or `none`), `FORMWORK_VERIFY=off`.
(`adapters/pi/formwork.ts` is the earlier version without the automatic test run.)

**Claude Code, Qwen Code, Codex CLI** (command hooks) — `formwork hook` reads the hook event on
stdin and answers in the hook protocol; see `adapters/` for settings files. In outline:

```json
{"hooks": {"SessionStart":       [{"hooks": [{"type": "command", "command": "formwork hook"}]}],
           "PostToolUse":        [{"matcher": "Edit|Write|MultiEdit|Bash", "hooks": [{"type": "command", "command": "formwork hook"}]}],
           "PostToolUseFailure": [{"matcher": "Edit|Write|MultiEdit|Bash", "hooks": [{"type": "command", "command": "formwork hook"}]}],
           "PostToolBatch":      [{"hooks": [{"type": "command", "command": "formwork hook"}]}],
           "Stop":               [{"hooks": [{"type": "command", "command": "formwork hook"}]}]}}
```

`--verify each` runs the tests after every tool call that changed files (for harnesses without
a batch event), `--verify off` never; `--batch-budget SECONDS` is for harnesses that wait only
a limited time for a hook between tool calls. Run inside Qwen Code (`adapters/qwen-code/`);
the Claude Code settings are written from its documentation and have not been run there.

**Any MCP client** — `formwork mcp` serves `clj_eval`, `clj_test`, `clj_outline`,
`clj_replace_form`, `clj_insert_form`, `clj_check` over stdio:

```json
{"mcpServers": {"formwork": {"command": "formwork", "args": ["mcp"]}}}
```

An MCP server cannot see edits made with the client's own tools, so it runs the pending
checks before each of its tool calls and puts their note in front of the result. Prefer hooks
or an extension where the harness has them.

**Anything else** — the CLI. Call `formwork after-edit FILE` after an edit, `formwork
after-command` after a shell command, `formwork verify` at the end of a turn, and append what
they print to what the model reads. Exit status 1 means "the agent should look at this".

## Commands

```
formwork after-edit FILE         check one changed file (repair, new diagnostics)
formwork snapshot                remember all Clojure files (session start)
formwork after-command           the same check for everything changed since
formwork verify [--budget SEC]   run the tests if files changed since they last ran; report what is new
formwork check FILE...           report only
formwork fix FILE...             delimiter repair only
formwork outline PATH            forms of a file / namespaces of a directory
formwork replace-form FILE NAME  new code on stdin
formwork insert-form FILE [--before NAME | --after NAME]
formwork replace-sexp FILE --old-file F --new-file F [--all]
formwork eval [CODE] [--ns NS]   persistent project REPL
formwork test [all | NS | NS/VAR]
formwork guard on | off | status
formwork hook [--verify batch|each|off] [--batch-budget SEC]
                                 Claude-Code-style hook adapter
formwork mcp                     MCP server (stdio)
```

`--json` gives every result as JSON; `--project DIR` overrides the project root (default: the
nearest directory above the current one that holds a `deps.edn`, `project.clj`, `bb.edn` or
`shadow-cljs.edn`).

## Rules the tool keeps

1. **Never silent.** Every automatic change to a file is reported with the changed lines.
2. **Closers only, line ends only.** A repair never moves code and never touches a delimiter in
   the middle of a line. When indentation cannot decide — a mismatched closer mid-line, tabs,
   an unterminated string, more than two changed lines in one form — it refuses and passes the
   reader's message on.
3. **Deltas.** Only what the change introduced; unchanged failures are one line.
4. **One judgment per finished thought.** Several edits to one file in one turn are checked
   once, after the last; tests run after the last tool call of the turn.
5. **The truth comes from a fresh JVM.** Test results the agent relies on never come from a
   long-lived REPL.
6. **Bounded output.** Reports are condensed, values are printed with limits, hangs end.

## State and files

Nothing is written into the project. Per project, under `~/.cache/formwork/<hash of the
project path>/` (`$XDG_CACHE_HOME` is respected; override with `FORMWORK_STATE_DIR`): the
snapshot of file contents used for deltas, the clj-kondo analysis cache, what the agent has
been told about the tests, and the REPL's connection file. `formwork repl-stop` ends the REPL
process; it also ends by itself after 30 minutes without a request.

## Limits

- Repair trusts indentation. Wrapping existing lines in a new form *without re-indenting them*
  reads as "the new form ends at once"; the note shows the line, and the diagnostics usually
  flag the result, but the repair itself is then wrong.
- Repair only adds and removes closing delimiters. A missing *opening* delimiter looks like an
  extra closing one: the closer is removed and the file reads, with a structure that was not
  meant (measured on synthetic damage: 90% of dropped openers; closing-delimiter errors are
  repaired exactly). The note names the line; lint and tests then usually name the real defect.
  In 120 measured agent runs the repair acted 67 times and gave the intended structure 63 times;
  the other four were a missing opener, a surplus opener, an edit that had deleted a line, and a
  map closed twice. All four were noticed by the model in its next turn.
- Automatic verification assumes a test suite that runs in well under a minute (it disables
  itself when a run takes longer than 45 s) and a `:test` alias. No test selection yet.
- JVM Clojure with `deps.edn`. Leiningen projects get checks and form tools but no REPL, tests
  or guard; ClojureScript, Babashka scripts and ClojureDart files are checked and linted only.
- Hang detection sees waits on promises, futures, locks, latches and queues without timeout;
  a busy loop is only ended by the deadline.
- A project that has its own `user.clj` on the classpath shadows the guard's: test runs
  started by hand in such a project are not protected (verified: the same hanging test is
  stopped after 20 s without, and runs into the caller's timeout with, a project `user.clj`).
  `formwork test`, `clj_test` and the automatic verification load the guard explicitly and
  are not affected.
- The hook adapter and the MCP server are thin and young: see `adapters/*/README.md` for what
  was tested in which harness version.

## Development

```sh
bb test          # unit tests
```

`test/scenarios/` holds scripted end-to-end scenarios (hook events, an MCP session) whose
output is read by a person; see its README.

Source layout: `src/formwork/` — `infer` (delimiter inference), `repair`, `lint`, `check`,
`project` (snapshot, state), `testout` (test report condensing), `verify`, `forms`
(form-level editing), `repl` (client), `guard`, `mcp`, `cli`; `resources/formwork/` — code that
runs inside the project's JVM (`repl_server.clj`, `hang.clj`, `test_guard.clj`,
`guard/user.clj`); `adapters/` — harness glue.
