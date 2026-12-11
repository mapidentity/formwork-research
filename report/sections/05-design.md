## 5. Design: deterministic help that arrives without being asked for

The prototype is called **formwork** (working name; `formwork/` in the repository). It is a small Clojure/Babashka library with a command-line interface; a Pi extension and an MCP server are thin adapters over the CLI. Everything in it is deterministic, and nothing in it calls a model.

### 5.1 Principles

Each principle below is the residue of a measurement or of a defect found in a trace; the evidence is in Sections 4, 7 and 8.

1. **Answers before questions.** After a change, the model's next questions are predictable: does it still read, does it still compile, do the tests still pass, what did I break. Whatever can answer them deterministically is run at once and its answer is appended to the result of the tool the model just used. Help that the model has to decide to call is called inconsistently — with a test tool on offer a third of the test runs still went through the shell, and the form-editing tools were used in a third of the runs (Section 7.1) — whereas help that rides on tool results always arrives, needs no tool schema and no prompt text, and works in any harness that lets a third party post-process tool results.
2. **Never silent.** Every automatic change to a file is reported with the changed lines *as they are now*. A repair the model cannot verify at a glance costs more turns than it saves (it re-reads the file and distrusts later results).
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

One known ambiguity remains: when the model wraps existing lines in a new form and does not re-indent them, the indentation says the new form ends at once. The repair then closes the new form on its first line. The note shows that line, and clj-kondo usually adds "missing body" or an unresolved symbol; nothing stronger was built because the case did not cost runs in the experiments.

And one blind spot: a missing *opening* delimiter cannot be told from an extra closing one. The repair removes the closer, and the code then reads with a structure the model did not mean. ⟨This happened once in the N repairs of the evaluation runs (Section 7.2): the diagnostics appended to the same tool result named the real defect, and the repair cost two turns.⟩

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
