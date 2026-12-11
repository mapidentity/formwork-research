## 8. Trajectory analysis

The traces of every run are kept in full: each request with its token counts and timings, each tool call with its result. This section reads them for the eight things the brief asks about and for the patterns that recur. Material: the 168 runs on the standalone tasks (E02, E08, E08b; 2,703 turns) and the 108 runs on the storefront development tasks (E17; 3,131 turns), classified by the scripts of Appendix A.4; every failed run was read to its end, and the runs quoted were read in full. The 48 runs on the held-out tasks (E18; 1,050 turns) are described in Section 7.8 and compared in 8.11.

### 8.1 The shape of a run

[M] A baseline run looks at the project for two turns, then alternates between editing and verifying, and stops one turn after its last green test run. By kind of turn: editing 34%, running tests 23%, looking (read, search) 23%, running other code 12%, answering 5%. The first test run or evaluation comes at turn 6 (median). The most frequent sequences of three turns in runs that pass are edit–edit–edit (8%), look–look–edit (7%) and edit–edit–test (7%).

Length predicts failure: of the 168 runs, 95% of those with at most 10 turns passed, 90% of those with 11–20, 75% of those with 21–30 and 73% of those with more. Failed runs use 24.9 turns and 14,400 output tokens on average, passed ones 14.9 and 6,400. Two tasks hold 14 of the 20 failures (concurrency 8, lazy sequences 6).

### 8.2 Unnecessary calls

| What | How often [M] | What removes it |
|---|---|---|
| A turn that only verifies what the previous turn edited | 2.9 per run, 16% of all turns; the model issues several calls in one turn in 11% of its turns (several edits, or several reads) but never an edit together with its verification | running the tests automatically: 1.3 per run in `auto` — without a gain in total turns (7.1) |
| A second test run because the first one's output was cut off by the model's own `head` or `tail` | 74% of test runs are piped; the message was lost 7 times in 5 of 48 runs | a test report that is short to begin with: with `clj_test` on offer the piped runs fall to 17–33% of all test runs |
| Looking at a file again after an automatic repair | after 46% of the repair notes (8% after an ordinary change) | not removed; the note already shows the changed lines. The cost is one turn against a median of four for repairing by hand |
| Running the tests oneself after an automatic report said they pass | after 35% of the green reports | — |
| Repeating a call with the same arguments | 0.08 per run | — |
| Reading a file twice, or reading back what was just written | 0.00 and 0.02 per run | — |

[J] The redundancy this model produces is not repetition; it is the fixed cost of a protocol in which every question to the system takes a turn.

### 8.3 Missing information

[M] What the model lacked at the moment it needed it, as seen in the turns that followed:

- **Where a file stopped being readable.** The reader reports the end of the file or the line of an opening delimiter. The model then counts parentheses by hand, with `awk`, or by re-reading the file; each attempt moves the imbalance. Seven of the 24 baseline episodes took more than five turns (Section 4.2).
- **Why a command did not return.** A hang gives a timeout and no output. In one run of the `check` arm the model spent 13 turns on shell experiments under a 15-second limit, five of which ran into it, to find a tail of `nil`s produced by `(when s …)` on a `rest` that is never nil. With the stall report it gets the thread, the reason and the line (Section 5.4).
- **The signature it had just changed.** 76 of the 124 wrong-arity findings in the runs with checks concern the project's own functions: the model changes the parameters of a helper and misses call sites (`lookup is called with 1 arg but expects 2`: 34 findings in 6 runs of the same task). Without the note this surfaces as an exception at the next test run.
- **That `recur` cannot cross `lazy-seq`.** 37 further findings, in 12 runs of the lazy-sequence task, are a `recur` that expects no arguments: the model writes `(loop [coll …] (lazy-seq … (recur (rest coll))))`, the loop it would write eagerly, and the recursion point inside `lazy-seq` is the sequence's own thunk. The compiler's message ("Mismatched argument count to recur, expected: 0 args") does not say why.
- **What the visible tests do not check.** Ten of the fourteen failed runs of the arms with checks ended with every visible test green.
- **The idiom.** For the concurrency task 20 of 21 runs built a single-flight protocol by hand from promises, compare-and-set loops and futures (30 added lines in the passing baseline runs); the reference is a `delay` stored in the atom (5 lines), which one run used. No tool result could have told the others.

### 8.4 Irrelevant context

[M] On the standalone tasks context is never scarce: the largest prompt of a run is 12,100 tokens on average over all 168 runs (12,800 in the baseline) and 43,200 at most, of 109,824. Tool results add 13,600 characters per baseline run — 35% test output, 31% file reads, 30% other shell output. In the arms `repl` and `full`, which have `clj_test`, the test output falls to 21% and 17% of a smaller total (9,300 and 8,600 characters); in `auto-repl` to 8% of 11,500. Automatic test reports add 1,300–1,400 characters per run.

[M] On the storefront the prompts are two and a half times as large and still far from the limit: the largest prompt of a baseline run is 31,900 tokens on average and 49,000 at most; with checks 25,000–26,000 on average (56,500 at most, in one run). Tool results add 44,000 characters per baseline run, and what they consist of changes: 44% file reads, 27% other shell output, 18% looking around through the shell (`ls`, `grep`, `cat`), 10% test output. With the project map and the REPL the total is 33,900 characters, 65% of it file reads and 4% looking around. The precision of the model's exact-text edits does not fall with the size of the prompt in the range reached (Section 7.3).

### 8.5 Decisions that caused errors

| Decision | Seen in [M] | Consequence |
|---|---|---|
| Counting delimiters by hand after a reader error | 16 of 48 baseline runs | 13% of all baseline turns (10% after unbalanced delimiters, 3% after other reader errors); 3 failed runs |
| Trying blocking or unbounded code in the shell | `conv`: 13 commands over 30 seconds | 82% of the arm's tool time |
| Cutting test output with `tail` before knowing what it says | 74% of baseline test runs | lost messages, repeated runs |
| Building a concurrency protocol instead of using `delay` | 20 of 21 runs of that task | 8 of the 21 failed; the most expensive task per pass |
| Forcing a lazy sequence at the wrong place (`doall` before the `map` that has the side effect; realizing a whole sequence to dedupe it) | 4 failed runs | wrong behaviour on inputs the visible tests do not contain |
| Changing a test fixture so that the run's own test passes | 1 run | hidden test fails |
| Writing a test runner of one's own to find which test hangs | 1 run (`auto`), 20 turns | compute limit |
| Continuing after the task is done: a script that checks laziness, whose own bugs are then debugged | 1 baseline run, 8 turns | turn limit (the run passed) |

### 8.6 Preventable failures

[J on the classification, M on the counts] The 20 failed runs of 168, by what would have prevented them:

| Preventable by | Failed runs | Evidence that it works |
|---|---|---|
| Deterministic tooling: repair of unbalanced delimiters | 3 (all in the baseline) | 0 such failures in 120 runs with checks |
| Deterministic tooling: bounded, explained execution | 2 (`check`: turn limit after shell experiments that timed out; `auto`: compute limit after the automatic run switched itself off) | no run of a REPL arm ended at the compute limit; the second case is a defect of a rule in the prototype (Section 11, roadmap) |
| Context: one idiom ("store a `delay` in the atom") | 6 of the 8 concurrency failures | untested [H] |
| A completion check against the task's stated requirements | 5 (duplicates within one file, the bundled fixture, an empty trace, a string comparison) | untested [H] |
| The model: sequence semantics | 4 | — |

So five of the twenty are failures that deterministic tooling prevents or would prevent, and they are the ones the measured arms removed. Eleven are candidates for context — an idiom, a checklist — which this work did not test in agent runs. Four need a better model or more tests.

### 8.7 Operations that can be combined

[M] Three combinations are visible in the traces:

- **Edit and verify.** Done by `auto`: one turn instead of two, 1.6 turns per run saved in round trips.
- **Several edits to one file.** 38% of the baseline's edit calls (116 of 305) come in turns with several edits to the same file. A check after each of them judges states the model never meant; the first version of the tool did that and reported stale findings (Section 7.1). The check now runs once, after the last edit of the turn.
- **Write and run in one shell command.** Seen once; a check after the command comes too late for it (7.1).

### 8.8 Feedback that caused corrections

[M] Section 7.1 gives the table of what the model did after each kind of note. In short: after a lint note with an error the next turn is a change in 60% of the cases and a test run in 8%; after a change without a note it is 39% and 49%. After an automatic test report with failures the next turn is a change in 76%. No run with checks ended with clj-kondo errors in its code (2 of 48 baseline runs did). Warnings are acted on as well: after a note with warnings only (35 turns; unused bindings are the commonest, 87 findings in all) the next turn changes the same file in 63% of the cases. At the end, one of the 120 runs with checks has more clj-kondo warnings in its code than the task started with (3 of 48 baseline runs); 17 of them have a warning at all (10 of 48), and in 15 it is the one that the starting code of one task carries.

One kind of feedback made things worse before it was changed: a repair note that said only *that* closers had been re-inferred, not which. The model distrusted three correct repairs in a row and blamed the tool for its own later mistakes (journal, E04). Since the note shows each changed line as it now is, no such episode occurred.

### 8.9 Interventions that reduced reasoning

[M] Thinking tokens per run: baseline 4,025; arms with checks 3,607 (−10%, not distinguishable from zero); the two arms with a REPL and without automatic test runs lie 22% and 19% below the baseline runs of their own experiment (3,702), with intervals that include zero. Nothing here reduces reasoning by an amount these experiments can confirm. The large reduction was already there before any tool: with tools at hand the model verifies instead of deliberating — 3 of 853 baseline responses think for more than 4,000 tokens, against 15 of 130 answers in the single-request probe that ran into the token limit (Section 4.1). Nor does tooling make up for reasoning that is switched off: at low effort and without thinking the arm with checks passed as often as the baseline (26 and 25 of 32), while its effect on unreadable files was the same as at default effort (Section 7.3).

### 8.10 Recurring patterns of success

[M] What the runs that pass have in common, and what the tools changed about it:

- **Short loops.** Passing runs are short (median 11 turns) and verify early. In the REPL arms the dominant sequence becomes evaluate–evaluate–evaluate (11% of all three-turn sequences in `auto-repl`): small experiments in the running process instead of test runs.
- **Tests first for behaviour that is hard to see.** The model writes tests for its changes (+17 lines per baseline run) and, for laziness and concurrency, its own probes (counters in `map` functions, promises as gates). These probes are where its shell experiments hang; in a REPL the same probes are bounded.
- **Trust in the visible tests.** The model stops one turn after the last green run in every arm. This is efficient when the visible tests are the specification and the source of most remaining failures when they are not.

### 8.11 The larger project: what changes

[M] The same model with the same four tools on the standalone tasks (baseline, 48 runs), on the storefront development tasks (E17; baseline, 18 runs) and on the storefront held-out tasks (E18; baseline, 24 runs):

| Per baseline run | Standalone tasks | Storefront, development tasks | Storefront, held-out tasks |
|---|---|---|---|
| Turns | 17.8 | 33.1 | 21.2 |
| Runs ended by the turn limit | 5 of 48 (3 of them failed) | 8 of 18 (all passed) | 3 of 24 (1 failed) |
| Output tokens | 7,700 | 16,700 | 7,700 |
| Turns before the first change | 2.1 (12% of all turns) | 4.8 (15%) | 4.3 (20%) |
| Changes to files | 7.9 | 14.5 | 8.7 |
| of which through the shell (redirection, `sed -i`, scripts) | 15%, in 19 of 48 runs | 22%, in 11 of 18 runs | 9%, in 11 of 24 runs |
| Test runs | 4.2, 74% of them piped through `head` or `tail` | 6.9, 91% piped | 3.2, 87% piped |
| Turns making a file readable again | 2.3 (13.0% of all turns), in 16 of 48 runs | 4.6 (13.9%), in 11 of 18 runs | 2.3 (11.0%), in 9 of 24 runs |
| Largest prompt, tokens | 12,800 | 31,900 | 16,700 |

The bullets compare the first two columns; the third is taken up below them.

- **Everything doubles except the share lost to syntax, which stays at a seventh** — but it now reaches most runs (11 of 18 against a third), because every task touches several files and edits a test file more than once. Of the 80 delimiter repairs made in the arms with checks, 49 are in test files: long `deftest` forms with nested `testing`, `is` and literal data are where closers go wrong.
- **The turn limit becomes the main way a baseline run ends** (8 of 18). A budget of 40 turns that the standalone tasks hardly touch is tight here; the arms with checks reach it in 12 of 72 runs.
- **Searching becomes visible but stays small**: 4.8 turns before the first change, 15% of the run. The map removes 1.7 of them (7.7).
- **More changes go around the edit tool** (22% through the shell), which is why a check bound to the edit tool alone would miss a fifth of the changes on this project; the checks here follow the files.
- **The failures change kind.** On the standalone tasks failed runs are about laziness, concurrency and requirements the visible tests do not check (8.6). On the storefront, with checks, they are requirements read wrongly and confirmed by the model's own tests (two runs), a behaviour the visible tests do not pin down (one) and a budget lost to hanging experiments (one); without checks but with tools on offer (`cmcp-repl`), two runs were lost to a single stray delimiter in an `ns` form that the loader reported as a missing class (7.7).

[M] **The held-out tasks are smaller than the development tasks.** The split into development, validation and test tasks was made when the tasks were written, before any was run, and it turned out uneven: the baseline needs 21 turns on the held-out tasks against 33 on the development tasks, makes 8.7 changes against 14.5 and reaches the turn limit in 3 of 24 runs against 8 of 18. It looks around as long before the first change (4.3 turns) and loses a slightly smaller share of its turns to unreadable files (11%, in 9 of 24 runs). In size of the work the held-out tasks resemble the standalone tasks; in what has to be found first, the development tasks. This matters for reading Section 7.8: there were half as many reader-repair turns to remove per run (2.3 against 4.6), and the saving over the whole run that the development tasks showed did not appear.

### 8.12 What each recurring pattern should become

The brief asks whether recurring patterns should turn into workflows, composite tools, extensions, skills, retrieval policies or training data (§23). What the traces support:

| Pattern in the traces | Should become | Status here |
|---|---|---|
| A reader error, then delimiter counting by hand | a deterministic step after every change: repair where indentation decides, report always | built and measured (7.1, 7.2) |
| A look at the file after a repair (56% of repairs; 8% after other changes), a dispute after a few | a repair note that explains itself: the deleted opening line, the form a removed closer would have ended, an edit that was reversed | [H], roadmap item 3 (7.2, 7.8) |
| Edit, then a turn that only runs the tests | a deterministic workflow in a harness extension: the test run rides on the edit | built and measured; no net saving on small tasks (7.1) |
| A blocking experiment typed into the shell | a composite tool: evaluation with reload, deadline and stall report; for scripts, a watchdog | the tool is built and measured (7.1); the watchdog covers test runs only (roadmap) |
| Test output piped through `tail`, message lost | a compact formatter that applies to every test run of the user | built (the guard); with a test tool on offer the piping falls to 17–33% of test runs |
| A changed signature, callers missed | a diagnostics delta on the edit | built and measured: 76 such findings; after a lint note with an error of any kind the next turn changes code in 60% of the cases |
| A hand-built concurrency protocol where a `delay` would do | a line of context — a skill in the narrowest sense, attached to the moment it applies | [H], roadmap item 6 |
| "Done" with green visible tests and a stated requirement unmet | a completion check against the task text | [H], roadmap item 7 |
| Two or more turns of looking before the first change | a context policy: a generated map of the project | measured (7.7): 4.4 instead of 6.1 turns before the first change (p = 0.006); no measurable effect on the whole run |
| Runs that pass, end on their own and leave lint-clean code | training examples | selection pipeline built and verified on these runs (`training/build_dataset.clj`: 11 trajectories selected from 20 runs of one arm of an early experiment); no model trained |
| Repair episodes (error, attempts, resolution) | a fine-tuning dataset for self-correction | extraction built (170 episodes from 80 development runs); not used |

The traces themselves are kept in full (`results/`, one JSON line per model response and per tool call, with usage and timings) so that they can be re-read with other questions.
