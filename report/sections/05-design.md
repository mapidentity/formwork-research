## 5. Design: deterministic help that arrives without being asked for

The prototype is called **formwork** (working name; `formwork/` in the repository). It is a small Clojure/Babashka library with a command-line interface; a Pi extension and an MCP server are thin adapters over the CLI. Everything in it is deterministic, and nothing in it calls a model.

### 5.1 Principles

Each principle below is the residue of a measurement or of a defect found in a trace; the evidence is in Sections 4, 7 and 8.

1. **Answers before questions.** After a change, the model's next questions are predictable: does it still read, does it still compile, do the tests still pass, what did I break. Whatever can answer them deterministically is run at once and its answer is appended to the result of the tool the model just used. Help that the model has to decide to call is called inconsistently — with a test tool on offer, between a fifth and a third of the test runs still went through the shell, and the form-editing tools were used in 10 of 24 runs (Section 7.1) — whereas help that rides on tool results always arrives, needs no tool schema and no prompt text, and works in any harness that lets a third party post-process tool results.
2. **Never silent.** Every automatic change to a file is reported with the changed lines *as they are now*. The model checks what was done to its text — even with the lines shown, its next action on a repaired file is a read in half of the cases — and in the four repairs that were not what it meant, the note is what let it notice in the next turn (Section 7.2).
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

One known ambiguity remains: when the model wraps existing lines in a new form and does not re-indent them, the indentation says the new form ends at once. The repair then closes the new form on its first line. The note shows that line, and clj-kondo usually adds "missing body" or an unresolved symbol; nothing stronger was built because none of the 67 repairs in the evaluation runs on the standalone tasks was of this kind (Section 7.2).

And one blind spot: the repair trusts the indentation and only touches closers. A missing *opening* delimiter cannot be told from an extra closing one, a surplus opener is balanced instead of removed, and when a line of the text itself has gone missing the indentation of what is left is no longer the model's intention. The code then reads with a structure the model did not mean. This happened in 4 of those 67 repairs; in three of them the diagnostics appended to the same tool result named the real defect, the model noticed all four in its next turn, and none survived into a final file (Section 7.2).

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

### 5.7 Which work belongs to the model, which to deterministic software

The brief asks for a rule and a classification (§13). The rule this study arrived at [J, from the measurements cited]:

> Give to deterministic software every question whose answer does not depend on intent — *does it read, does it resolve, does it pass, why does it not return* — and deliver the answer without waiting to be asked. Leave to the model what depends on intent — *what* to change and *how* — and let it say so in the cheapest form it masters, which for this model is plain text. Do not ask the model for well-formed structure as an *argument*; check structure in the *result*.

The operations the brief lists, classified by its five classes (1 fully deterministic; 2 deterministic with parameters from the model; 3 heuristic; 4 model-driven with deterministic validation; 5 fully model-driven):

| Operation | Class here | In the prototype | Evidence |
|---|---|---|---|
| Repairing delimiters | 3, with deterministic refusal rules | automatic, after every change, reported | 7.2; reader-repair turns −81% on the standalone tasks (7.1), −87% and −66% on the development and held-out tasks of the larger project (7.7, 7.8); a repair is followed by a look at the file in 56% of cases (8% after a change without one) |
| Detecting unresolved symbols, invalid arities, namespace mismatches | 1 | automatic: diagnostics delta | 124 wrong-arity and 66 unresolved-name findings in 120 runs; after such a note the next turn is a correction in 60% of cases (7.1) |
| Detecting unused bindings | 1 | automatic, as a warning | 87 findings; mostly not acted on (8.8) |
| Running tests | 1 | automatic after the last change of a turn (`auto`), or one call | the round trip to verify halves; total turns unchanged on small tasks (7.1) |
| Validating transformations | 1 | read check, diagnostics delta, test delta on every change | 7.1 |
| Inspecting runtime values, expanding macros | 2 (the model supplies the expression) | `clj_eval` with reload, deadline and stall report | used in 14 of 24 runs when offered; tool time −82 to −89% in the three arms that have it (7.1) |
| Finding dependencies | 1 | reload order; project map | 7.7 |
| Locating definitions, selecting context | 5 at this project size (the model's own `grep` and `read`), 3 as an aid (map) | optional outline and map | offline ranking 7.9; map arm 7.7 |
| Replacing expressions | 4: the model writes text, the result is validated | the harness's own edit tool plus the checks | exact text applied in 80 of 80 isolated requests, an expression-level tool in 31 of 80 (7.4) |
| Locating a form, replacing it, validating and linting in one call (the brief's combined operation) | 2 | `clj_replace_form`, optional | applied 36 of 36 times (replace 29, insert 7), used in 10 of 24 runs, no measurable gain over separate calls (7.1, 7.4) |
| Renaming symbols, moving definitions | 4 here (2 is possible with clojure-lsp) | not built | the rename task passed in all 21 runs, in every arm, with the conventional tools |
| Adding and removing namespace requirements | 4 | validated by the diagnostics delta | 10 unused-namespace notes in 8 runs |
| Extracting functions | 4–5 | not built | not examined |
| Finding references and callers | 1 | not built as a tool; the arity findings at call sites cover the case that cost turns | 76 wrong-arity findings on the project's own functions (8.3) |
| Selecting relevant tests | 3 | not built: the whole suite runs | roadmap; suites here take 1–3 s |
| Formatting | 1 | deliberately not applied | it changes text the model holds in its context [J] |
| Checking schemas | 1–2 | not built | [H] |
| Managing revisions and rollbacks | 1 | a snapshot for deltas only; an unreadable edit is kept and reported, not reverted | SWE-agent's revert gate was considered and not adopted: with repair, 11 changes in 120 runs were left unreadable and reported [J] |

Two answers to the brief's direct questions. *Can deterministic components eliminate whole inference cycles?* Yes where the cycle exists only to fetch a deterministic answer: the turns spent on unreadable files, and the turn that only runs the tests. The first kind is mostly removed in every experiment (half to three quarters of those turns with the checks alone), though the run as a whole became shorter only on the development tasks of the larger project: on the held-out tasks it did not, and a look at the repaired file took back part of the gain (7.2, 7.8). The second was no saving on small tasks, because the model spent the saved turns elsewhere (7.1). *Do combined operations beat separate low-level calls?* Not as tools the model must choose: the combined form edit was reliable and changed nothing measurable. Combination pays when it needs no choice — the check, the lint and the test run that ride on an ordinary edit.

### 5.8 Prototypes built, and what became of them

The brief lists prototypes worth trying and asks that those without sufficient value be discarded (§24). "Verified" says how the component was exercised; nothing is called working that was not run.

| Prototype | What was built | Verified by | Fate |
|---|---|---|---|
| Deterministic validation pipeline | the check on every change: repair, diagnostics delta, nesting notes | unit tests; repair benchmark (7.2); every agent run of the tooling arms | core |
| Compact tool-response formatter | condensed test reports; the test-run delta | unit tests; agent runs | core |
| Bounded execution | the guard for any test run of the user; deadline and stall report for evaluations | scripted scenarios (deadlock, spin, sleep); agent runs | core |
| REPL-aware debugging tool | `clj_eval`: a project REPL started on demand, changed namespaces reloaded first | scripted scenarios; agent runs (7.1) | optional tool |
| Automatic verification | the project's tests after the last change of a turn, reported as a delta | unit tests; agent runs (7.1, 7.7) | optional, off in the recommended default: on neither task set does it add a measurable benefit to the checks alone, and the selection rule picked the arm without it both times (7.1, 7.7). An automatic test run takes 2.3 s on average on the larger project (76–82 tests); it never had to switch itself off there |
| First repair engine (Indent Mode over the whole file, library port) | used in the first four experiments | repair benchmark: 39 wrong repairs in 2,649, and healthy files changed | **discarded**; kept in the benchmark as a comparison |
| Simplified structural editing interface; rewrite-clj-based transformation | outline, replace and insert by form name, expression replacement | unit tests; hard cases (7.4); agent runs (`full`, 7.1); edit benchmark (7.4) | form tools kept behind a switch, off by default: used in 10 of 24 runs, no measurable benefit. Expression replacement **discarded** as an agent interface |
| Context provider | a generated project map (one line per file: namespace, size, names), from the prototype's own outline | agent runs (7.7) | optional: 4.4 instead of 6.1 turns before the first change (p = 0.006); no measurable effect on the turns or tokens of a whole run at 15 namespaces |
| Retrieval | none built; five methods evaluated offline against the definitions that tasks change (7.9) | offline evaluation, no model | not built |
| Semantic symbol inspection; clojure-lsp adapter | not built | — | not built: names and `grep` sufficed at this size (7.9), and a language server adds a daemon to manage |
| Pi extension | two versions: checks only (214 lines); checks, verification and the two tools (259 lines) | scripted stub server; 8 runs with the model (7.6) | works: 51 notes delivered in 8 runs, all 8 repairs right, both tools used; too few runs to measure an effect |
| Hook adapter | one command for hook-based harnesses, with settings for Qwen Code and Claude Code | Qwen Code 0.29.9: scripted sessions for every note type and one session with the model; Claude Code: synthetic events only | kept; the Claude Code settings are marked unverified |
| MCP server | the optional tools over MCP, pending checks riding on the next call | scripted protocol session | experimental |
| Clojure MCP extension; Psi extension | not built; clojure-mcp was measured as it is (7.6, 7.7) | — | not built |
| Idiomatic Clojure skill | seven lines of guidance and five before/after pairs, as prompt variants | single-request experiment (7.5) | shifts style as intended (fewer loops, shorter, flatter code); effect on solved problems not distinguishable from the run-to-run spread; not part of any measured agent configuration |
| Benchmark execution framework | tasks, sandbox, runners, analysis (`bench/`) | task validation; every experiment of this report | deliverable |
| Training trajectory generator | selection and export of verified trajectories; repair episodes; tasks from seeded faults | run on this study's own data (Section 10) | kept as a pipeline |
| Unsloth fine-tuning pipeline | a training script following the vendor's recipe | **not executed** (no training access, no GPU) | specification only |
