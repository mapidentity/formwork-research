### 7.6 Existing tools and harnesses: clojure-mcp, Pi, Qwen Code

The brief asks whether installing the existing Clojure MCP tooling already solves most of the problem, and whether results obtained in a purpose-built harness carry over to harnesses people actually use. Three checks.

#### clojure-mcp (E11)

**Set-up.** clojure-mcp 0.7.0 (tag commit `bbb0a9f`) runs as it ships: a JVM MCP server attached to an nREPL server that the harness starts with the project's `:test` alias. Its tool definitions and instructions are passed to the model verbatim, as an MCP host would. Two arms, matching the two ways its README offers:

| arm | tools the model has | tool definitions per request | first request of a run (instructions, tool definitions, task) [M] |
|---|---|---|---|
| `cmcp-repl` (the README's current recommendation) | the four conventional tools + `clojure_eval`, `list_nrepl_ports`, `paren_repair` | 5.7k characters | 2,070 tokens |
| `cmcp-full` (the full tool set, without its four sub-agent tools, which need a model key of their own) | clojure-mcp's own 16 tools *instead of* the conventional ones: `read_file`, `grep`, `glob_files`, `clojure_inspect_project`, `clojure_eval`, `bash`, `clojure_edit`, `clojure_edit_replace_sexp`, `file_edit`, `file_write`, `paren_repair`, `scratch_pad`, … | 30.5k characters | 8,580 tokens |
| for comparison: `conv` / `auto-repl` | four tools / six tools | 1.9k / 3.5k characters | 980 / 1,490 tokens |

Fairness: server start (4.5–5.9 s) is not charged to clojure-mcp; a dead server process is restarted by the harness; its tools were checked against the live server at every start (38 scripted checks in `bench/scripts/smoke_mcp.clj`).

**What its tools do with delimiter errors** [M, scripted checks without the model]: `clojure_edit` completes closers missing at the end silently (the result is a diff, empty if nothing else changed); an extra closer *inside* the form is accepted without notice and changes the meaning (`(str/join "." (map #(…) path))` became `(str/join "." (map #(…)) path)`); `file_edit` repairs three missing closers silently, and reports success for an edit that loses a string quote and leaves the file unreadable; `clojure_edit_replace_sexp` does not repair. Namespaces are not reloaded automatically after an edit. A timed-out evaluation returns no partial output.

**Results.** Two runs per task and arm (reduced from three, journal 15:05); the rows for `conv`, `repl` and `auto-repl` are the runs of 7.1 on the same tasks, made earlier the same day.

{{table e11-status.txt}}

{{table e11-combined-md.txt}}

{{table e11-compare-md.txt}}

{{table e11-task-matrix.txt}}

{{table e11-failures-md.txt}}

**Reading** [M unless marked]. The comparison with `conv` is not interleaved (the baseline ran earlier the same day) and has two runs per task; compute seconds do not depend on the server's load (Section 3.5). The arm on the larger project is in Section 7.7. Tool use by arm: `results/tables/e11-tool-usage.txt`.

- **The REPL profile leaves the runs where they were.** Against the baseline: 15 of 16 passed (20 of 24), turns +2% (p = 0.92), output tokens +2% (p = 0.91), compute time −43% (p = 0.22), and turns on unreadable files unchanged: 1.9 per run against 2.0 (p = 0.97). The model called `clojure_eval` in 6 of the 16 runs (1.6 calls per run, 42% of them returning an error; on the larger project 16 of 18 runs and 7.3 calls) and kept starting tests through the shell (3.6 times per run). It called `paren_repair` in 5 runs — exactly the five in which a file had stopped reading (on the larger project 3 of the 7 runs that met a reader error). The turns stay because the tool acts on request: all 11 reader errors were found by a test run, the call comes one or two turns later, and later slips in the same run were fixed by hand (two in one run) or not at all (a test file, eight turns of counting with scripts until the turn limit; the run passed on its source).
- **What `paren_repair` did when it was called** (5 calls, each read). Four gave the structure the model meant; in three of the five the tool also re-indented code it had not been asked about, and after one of those the model's next exact-text edit, written against its own layout, no longer matched. The fifth repaired the form that did not read and also changed one that did: the body of a multi-arity clause was indented two columns under `([facts rule]`, whole-file Indent Mode took the body to be inside the parameter vector, removed its `]` and rearranged the closers 76 lines further down. The model saw it ("`([facts rule` — an unclosed vector of parameters?! This looks wrong") and needed eight turns (14 to 21) until the tests passed again. This is the failure of inference over the whole file that Section 7.2 measures offline; formwork's repair does not touch a form that reads. (A sixth call, in a run of an earlier, interrupted start of this experiment that is not among the 32, closed a `let` in front of its body.)
- **The full tool set removes the reader errors — and costs output and context.** `cmcp-full`: no project file was left unreadable in 16 runs. The 0.25 turns per run that the phase rule attributes to reader errors (−88% against the baseline, p = 0.078) follow an edit tool's rejection of a malformed argument and a token error in code sent to the REPL. Its editing tools check and complete delimiters on every write: the mechanism of Section 7.1 in another implementation, with the same effect. 15 of 16 passed. The price: output tokens +90% (13,700 against 7,200 per run, p = 0.004; medians 8,000 and 4,100), 2.7 times the prompt tokens, a largest prompt of 29,400 tokens on average against 12,600 and never below 13,180 (the tool definitions travel with every request), compute time +26% (p = 0.57). Three of the 16 runs were ended by a limit — turns, compute time, context, one each — against 1 of the baseline's 24.
- **Where the output goes.** The seven `cmcp-full` runs that used `clojure_eval` (3.1 calls per run over all runs, 47% returning an error) average 22,300 output tokens, the nine others 7,000, which is the baseline's figure. One task, lazy sequences (st-04), accounts for 52,100 tokens per run against the baseline's 12,500: with a REPL at hand and instructions that recommend it, the model measured how much of a sequence each function realizes, for twenty turns and more. Two of the limits come from there and from places where formwork bounds what clojure-mcp does not: an evaluation that printed a trace of 229,000 characters was returned whole, and the next request (207,798 tokens) did not fit the context window of 109,824; a test run that hung cost 300 seconds (the timeout the model had asked for) and, at the second attempt with a longer timeout, 336 more until the harness restarted the server.
- **Editing by form is adopted when it is the main way to edit.** `clojure_edit` was used in 13 of 16 runs (3.6 calls per run), the exact-text `file_edit` in 10 (2.6 calls, 24% of them failing). In `full` (Section 7.1), where form tools stood *next to* the familiar exact-text edit, they were used in 10 of 24 runs. Neither arm shows a benefit of editing by form in itself (Section 7.4).
- **End states.** One `cmcp-repl` run ended with a file that does not read (the test file above); no `cmcp-full` run did.
- **Failures** (2 of 32, each read). `cmcp-repl`, st-01 r1: finished after eight turns with its visible tests green and the stated rule for duplicate ids within one file not implemented — the baseline's failure on this task; no clojure-mcp tool was called in the run. `cmcp-full`, st-04 r2: visible tests green at turn 10; then 23 turns of experiments in the REPL, which found and fixed a real stack overflow of its `moving-average` on long input; a rewrite of `dedupe-by` at turn 34 that fails the hidden test with `nil` items; the test file rewritten at turn 36; the turn limit at 40, with the last test run at turn 10.

[J] So, to the brief's question: installing clojure-mcp does not already solve the problem for this model, and the two profiles fail to do so in different ways. The recommended REPL profile is cheap and safe and changes little, because everything in it waits to be called. The full tool set does remove the delimiter turns, by the same means as the checks of Section 7.1, and spends more than it saves on a model that takes an unbounded REPL as an invitation to experiment. Neither solved measurably more tasks than the baseline (15 of 16 each, against 20 of 24; with 16 runs per arm a difference below about 30 points cannot be seen).

#### Pi (E13)

**Set-up.** Pi 1.9.1, headless, as the sandbox user, with its own system prompt, tools, retry and compaction logic; the model is reached through a local proxy that adds the key. The model entry is the one supplied with the task (context window 102,400 tokens, at most 16,384 output tokens, reasoning effort not sent, so the server's default applies). Two arms: Pi as installed, and Pi with the extension built here (`formwork-next.ts`, 259 lines: checks after `edit`/`write`/`bash`, automatic verification after the last tool result of a turn, two registered tools `clj_eval` and `clj_test`, the JVM guard installed for the user). Differences from the main harness that limit comparison *across* harnesses: no turn limit, no compute budget, parallel execution of the tool calls of one response, no default shell timeout; server timings are not available, so costs are in turns and tokens. Comparisons are therefore made *within* Pi.

An earlier arm with the first extension (checks only, no verification) was superseded before its results were looked at and stays in the data as an incomplete arm (5 runs).

**Results.** One run per task and arm (reduced from two, journal 15:05). Seconds are not reported: Pi's event stream carries no generation time per request.

{{table e13-status.txt}}

{{table e13-compare-md.txt}}

{{table e13-task-matrix.txt}}

{{table e13-failures-md.txt}}

{{pre e13-tool-usage.txt}}

**Reading.** [M] unless marked.

- *Nothing is distinguishable with one run per task.* 7 of 8 against 8 of 8; turns 21.9 against 16.1 (−26%, p = 0.27); output tokens 26,200 against 11,700 (−55%, p = 0.11; medians 13,650 and 6,175). Two runs without the extension carry most of the difference (52 turns and 106,800 output tokens; 43 turns and 42,800).
- *The notes arrive.* In the eight runs with the extension: 31 reports of an automatic test run (21 "all pass", in every run; 6 with failing tests in 4 runs; 4 "the code does not load" in 3 runs), 8 lint notes in 6 runs, 8 repair notes in 5 runs, 4 warnings of an unreadable file in 1 run. Three of them followed a change made through the shell.
- *The repairs were right.* All eight, read one by one: each added the closing delimiters that the model's replacement text lacked, where the indentation puts them. After five of the eight the model's next step was to read the file again — the looking-again of Section 7.2 (56% there). In one run the model then removed three closers from the repaired line, and the repair put them back in the same turn.
- *A lint note named a bug:* "unused binding entries" on a `reduce` whose collection argument had been left out; the model fixed it two turns later.
- *The registered tools were used and replaced shell work.* `clj_eval` in 4 of the 8 runs (28 calls, 7 failing), `clj_test` in 4 (one call each). Test runs through the shell fell from 26 (in all 8 runs) to 9 (in 3 runs), and Clojure scripts run through the shell from 42 (4 runs) to 4 (1 run).
- *Turns on unreadable files were not reduced: 19 in four runs without the extension, 21 in one run with it.* That run (st-08) shows what the checks do not cover. Three turns followed two edits that no completion of closers can mend (a surplus `)`; a destructuring map with three forms); both were reported at once. Then the model wrote `"]))))` where `"]"))))` was meant: a string without its closing quote. The check reported the file as unreadable in the same turn, in the reader's words — "Invalid symbol: order: at 114:29", the place six lines further down where the reader gives up, inside the next docstring. The model needed twelve turns to find the quote (it counted parentheses with scripts, found line 108 balanced, suspected the warning of being stale, reloaded the namespace, and reasoned back from the docstring) and five more to mend it: four exact-text edits failed because its old text had two closing parentheses where the line has four ("I keep miscounting parens in the edit strings"), and a line replacement by script ended it. Seventeen turns for one missing character that had been flagged immediately and not located.
- *The one failure passed the hidden tests.* Without the extension, on the lazy-sequence task: the visible tests were green at turn 14. The model then wrote a test file of its own to check laziness ("run it, then delete it"). Its expectations were exact counts of realised elements, which its implementation did not meet, and one plainly wrong value (two averages from a window of three over a sequence of two items). It spent the next 37 turns on the differences, down to disassembling `clojure.lang.LazySeq` with `javap`, until one response reached the output limit of 16,384 tokens inside its reasoning. The test file was still there; the evaluation runs every test in the project, and four assertions of that file failed, while the hidden tests, which check laziness against a bound, passed. This is the only run in all experiments that failed on its own added tests alone (checked over every failed run). With the extension the same task took 20 turns; that is one run against one.

[J] E13 measures no effect at this size. What it shows is that the mechanism carries over to a harness built by others in 259 lines — the notes arrive, the repairs are right, the registered tools are taken up — and where the checks end: an unclosed string is reported but not located. A diagnosis that points at the changed line on which a string opens and does not close is the obvious next item; it was not built.

#### Qwen Code (hook adapter, verification only)

Qwen Code 0.29.9 has Claude-Code-style command hooks. `formwork hook` — one command that reads a hook event on standard input and answers with additional context or a block decision — was run inside it: scripted sessions against a stub model server for every type of note, and one session with the model (nine requests; the three verification notes were in the model's context; tests green at the end). This is a functional verification, not a performance comparison.

[M] All five hooks fire in headless mode; a note is appended to the result of the tool call that caused it and reaches the model with the next request. Running inside the harness exposed three defects that synthetic events written from the documentation had not: a shell command that exits non-zero raises a different event (`PostToolUseFailure`), which the adapter ignored; the harness abandons a batch hook after 15 seconds, which lost the report of a slow test suite; and a state flag was dropped when the agent ran the tests itself. All three were fixed and the first two re-verified inside the harness. Behaviours of the harness that the adapter has to live with: hook text in tool results is HTML-escaped (`->>` arrives as `-&gt;&gt;`), a `Stop` hook can block only once per prompt, and after an automatic repair the harness's own stale-file guard refuses a whole-file write until the file is read again (`formwork/adapters/qwen-code/README.md`).

[J] The lesson for integration work: an adapter is not done until it has run inside the harness. The Claude Code settings in the repository are therefore labelled untested.
