### 7.2 How accurate is the delimiter repair?

A repair that produces readable code with a different structure is worse than no repair: it converts a loud error into a quiet one. Prior work has no measurement of how often that happens (Section 6.6, gap 1), so it was measured twice — on synthetic damage with known ground truth, and on the errors the model actually made.

**Synthetic damage** (`bench/scripts/repair_bench.clj`; no model; log `results/logs/repair-bench-v4.log`). 400 source files of 30–600 lines sampled from 20 open-source Clojure projects; into a random form of each, eight kinds of delimiter damage were injected (3,152 damaged files, of which 3,047 no longer read); the repaired text is compared with the original token by token. Four policies:

| injected error | unreadable | **formwork** (trail-only inference, per form, ≤2 lines) exact / wrong / refused | Indent Mode over the whole file (parinferish) | closers at the end of the file only |
|---|---|---|---|---|
| last closer dropped | 400 | **400 / 0 / 0** | 394 / 6 / 0 | 66 / 0 / 334 |
| two last closers dropped | 390 | **390 / 0 / 0** | 384 / 6 / 0 | 68 / 0 / 322 |
| inner closer dropped | 387 | **386 / 0 / 1** | 381 / 6 / 0 | 0 / 17 / 370 |
| extra closer at the end | 400 | **400 / 0 / 0** | 394 / 6 / 0 | 76 / 0 / 324 |
| extra inner closer | 386 | **386 / 0 / 0** | 380 / 6 / 0 | 0 / 21 / 365 |
| wrong closer type | 400 | **400 / 0 / 0** | 394 / 6 / 0 | 0 / 0 / 400 |
| closer moved to another line | 286 | **286 / 0 / 0** | 283 / 3 / 0 | 0 / 0 / 286 |
| *all closer errors* | 2,649 | **2,648 / 0 / 1** | 2,610 / 39 / 0 | 210 / 38 / 2,401 |
| opener dropped | 398 | 0 / 357 / 41 | 0 / 369 / 29 | 0 / 26 / 372 |

[M] What the numbers say:

- For every kind of error in *closing* delimiters the repair restored exactly the original structure in 2,648 of 2,649 cases and was never wrong. The 105 further cases in which a moved closer left the file readable but mis-nested were all flagged by the nesting note.
- A dropped *opening* delimiter cannot be restored by a policy that only touches closers: 90% of those cases come back readable and different. Structurally they are indistinguishable from an extra closer. This is the residual risk of the approach, and the reason every repair is shown to the model.
- Inferring over the whole file instead of over the forms that fail to read is wrong on every damaged copy of the six files whose healthy formatting the inference would also change. Scoping the repair to unreadable forms removes that failure class at no cost.
- The policy several recent tools retreated to — append or trim closers at the end of the file only — repairs 8% of closer errors and refuses the rest; where it does act on an inner error it is wrong (38 cases).
- The two-line limit costs no exact repair (exact repairs change one line in 2,362 cases and two in 286) and stops five wrong ones. Repair time: median 5 ms, 95th percentile 17 ms per file.

**The model's own errors** [M] (`results/repair-audit/`; `bench/scripts/repair_audit.py` lists every logged repair with the text the model wrote before it). In the 120 runs of the five configurations with repair on the standalone tasks (Section 7.1) the repair acted 67 times, in 37 runs: 43 times after `edit`, 9 after `write`, 7 on code passed to the form tool, 6 after a shell command that changed a file (`sed`, a Python one-liner) and 2 on code sent for evaluation. 58 of the 67 change a single closer on a single line (32 added, 26 removed); four change two lines, two change three. Every one was read against the model's text and its stated intention.

| | repairs | structure the model meant | another structure |
|---|---|---|---|
| one closer added | 32 | 32 | 0 |
| one closer removed | 26 | 23 | 3 |
| several closers on one line; `)` for `]` | 3 | 3 | 0 |
| two or three lines | 6 | 5 | 1 |
| **all** | **67** | **63** | **4** |

- **63 of 67 restore what the model meant.** In each, the next line decides the nesting without doubt: the next top-level form at column 0, a sibling at the same indentation, the body of a `let` after its binding vector. The typical case is a run of five to ten closing parentheses at the end of a `letfn`, `lazy-seq`, `let`, `if` chain, miscounted by one. The miscount is stable: in five places the model sent the same wrong count for the same line two or three times in a row.
- **4 of 67 produce a structure the model did not mean, and none of the four is a miscounted closer:**
  - a function spec in `letfn` written without its opening parenthesis — the blind spot the synthetic benchmark predicts;
  - a surplus opening bracket, written three times in one file (`(letfn [[step (fn step …`), which the repair balanced instead of removing;
  - an edit that replaced the header line of a test and did not write it back: the old body, still indented, was joined to the new test before it;
  - a map literal closed twice, with entries between the two closers: text that contradicts itself.

  In all 67 cases the repaired text is exactly what the indentation says; in these four the indentation was itself the product of a mistake elsewhere in the text.
- **What the four cost.** In three, the same tool result carried the real defect (the linter: "Too many arguments to def", "Function arguments should be wrapped in vector"; the automatic test run: "Syntax error macroexpanding letfn"). In the fourth, the joined tests, the result was valid code and only the repair note pointed at the line. The model noticed every one in its next turn ("My edit was malformed", "I made it muddled", "The auto-fix mangled the parens") and needed two to four turns to reach the structure it wanted, twelve turns together; without the repair each text would have been unreadable and needed at least one correcting turn as well. None of the four structures is in a final file. Three of the four runs passed; the fourth failed a hidden concurrency test that has nothing to do with the repaired file.
- **The direction matters.** Every added closer was right. Three of the four wrong repairs removed a closer, which is exactly where "one closer too many" and "one opener too few" look the same. [J] A note about a removed closer could say so; the wording was not changed while the evaluation ran.
- **The price of being told.** After an edit that carried a repair note, the model's next action on that file is to read it in 28 of 52 cases (54%), against 59 of 699 (8%) after an edit without one. A repair therefore costs about half a turn of re-reading — about a quarter of a turn per run at the observed rate of repairs. The baseline spends 2.3 turns per run on files that do not read, the arms with repair 0.4 (Section 7.1).

**On the larger project** [M] (`results/repair-audit/storefront-80-repairs.md`). The 80 repairs of the storefront development runs (E17; in 46 of the 72 runs with checks: 57 after `edit`, 15 on code sent for evaluation, 5 after `write`, 3 after a shell command; 49 of them in test files) were read the same way, this time by a reader that had the traces and not this report; all eight of its negative verdicts and ten of the positive ones were then re-read by the supervisor, and none was changed.

| | repairs | structure the model meant | another structure |
|---|---|---|---|
| one closer added | 27 | 25 | 2 |
| one closer removed | 39 | 36 | 3 |
| several changes, or one closer exchanged for another | 14 | 11 | 3 |
| **all** | **80** | **72** | **8** |

- **72 of 80 restore what the model meant** — again miscounted closers at the end of a line. Test files are where it happens most (49 of the 80 repairs): a line there often ends five to eight nested `deftest`, `let`, `testing` and `is` forms at once.
- **The eight others are, again, not miscounts:**
  - four follow an edit whose old text included a line that opens a form — a `testing` header, `(is (= {…`, a `defn-` header, a `let` line — and whose new text did not write it back; the repair removed the closer that had lost its opener;
  - one opening parenthesis missing in code sent to the REPL (`[= a b)]`, evaluated as a vector that starts with the function `=`);
  - one new `(testing "…"` header with the forms it should contain left at their old indentation, which the repair closed empty;
  - one argument indented two columns too deep, which the repair therefore kept inside the function before it;
  - one file assembled with `echo`, `tail` and `sed` that was nonsense before the repair touched it.
- **What they cost.** All eight runs passed, and none of the eight structures is in a final diff. In seven cases the model had the structure it wanted after one to three turns, thirteen turns together; in the eighth, the evaluation, it noticed the note, read the answer off the printed values and moved on. Five results carried a second signal with the repair (a lint error, code that no longer loads, a failing test). Two did not, because the repaired code was valid: an empty `testing` form, and — the case the risk table of Section 12.3 describes — an assertion that disappeared while the tests stayed green: "all 76 pass (373 assertions)" where the run before had 374. The model caught it because the note printed the two lines that were changed ("Oops, that was a bad edit — I intended to insert a new testing block, not delete").
- **A right repair can be disputed.** In one run the model believed that the closing parenthesis after a namespace docstring belonged there, with the `(:require …)` after it. The repair removed it; the model put it back four times, by edit, by rewriting the file and by `sed`, and spent about ten of the run's 35 turns inspecting the file ("The file is genuinely missing `)`. But the tests pass??") before it compared with an existing namespace and concluded: "The auto-fix was actually correct, and the version I manually added was the broken one." The run passed. The note says what was changed, not which form the closer would have ended too early.
- **Direction.** On this project the asymmetry of the standalone tasks is weaker: 2 of 27 added closers and 3 of 39 removed ones were wrong.

**On the held-out tasks** [M] (`results/repair-audit/heldout-26-repairs.md`). The 26 repairs of the held-out runs (E18; in 11 of the 24 runs with checks, all of which passed) were read the same way: by an independent reader first, then both repairs it judged wrong, the three it reported as disputed and one more by the supervisor, without a change of verdict. 24 gave the structure the model meant; 22 of the 26 are in test files.

- *Wrong, the known kind:* an edit used the line that opens a `deftest` as its old text and did not write it back; the repair kept the preceding `deftest` open and the orphaned body became part of it. The model saw it in the next turn; two turns.
- *Wrong, a new kind:* the model had indented the second operand of a comparison into the vector before it, and closed it there, so that `=` had one operand and the assertion was always true. It then added the missing `]` in the right place and left the stray one behind. The file was unbalanced, the indentation still said "inside the vector", and the repair removed the `]` the model had just added. The linter's warning about the comparison was not new and was not repeated. The model called the repair unreliable, found the empty assertion by itself and rewrote the test; two turns.
- *Right and disputed:* three repairs ("the auto-fix is adding `]` in a wrong way"), six or seven turns of reading, counting and test runs; none was undone.
- *Looking again:* after 20 of the 26 repairs the model looked at the file in its next turn (11 times with the read tool, 9 times through the shell, 4 of those in one command with a test or lint run), although the note prints the changed line. Over all 149 changes by edit, write or shell command that carried a repair in the four experiments it is 83 (56%; between 41% and 77% by experiment), against 116 of 1,458 changes without a repair (8%), counted the same way (`bench/scripts/look_after_change.py`).

**The three task sets together:** 173 repairs in 216 runs with checks; 159 gave the structure the model meant (92%; 63 of 67, 72 of 80, 24 of 26); fourteen did not, and six of the fourteen follow an edit that deleted a line that opens a form. None of the fourteen is in final code; together they cost 29 turns.

**Would refusing help?** [M, offline replay on the repairs above; `bench/scripts/repair_rule_replay.py`] The obvious rule — do not repair when the edit that left the file unreadable deleted a line that opens a form — was replayed on the 125 repairs made after an exact-text edit (114 right, 11 wrong), where the old and the new text are known. In its plain form (the edit took away more opening than closing delimiters, and a line of the old text that opens a form has no identical line in the new text) it would have refused 7 of the 11 wrong repairs and 19 of the 114 right ones; a stricter form (no line of the new text even starts like the deleted one) 4 and 10. The model also drops a wrapping form on purpose and forgets its closer, and from the text alone that looks the same. With a refusal costing at least a turn and a wrong repair about two, refusing does not pay. [H] What the same signature can do at no cost is add a sentence to the note ("your edit removed the line `(let [app …]`"), and a note for a removed closer can name the form it would have ended. Neither was changed while the evaluation ran; the read repairs are the regression set for both.

**When the repair undoes the edit** [M, offline replay; `bench/scripts/repair_undo_replay.py`]. The new kind of wrong repair suggests another rule: if the repair would put back exactly what the edit changed, the model and the indentation disagree, and the tool should not win silently. Of the 125 repairs that followed an exact-text edit, four are exact reversals of the edit: the case above, and three in which the reading had found the repair right — twice the model had deleted closers by miscount, once it had deliberately put back a parenthesis that an earlier repair had removed (the run that disputed a right repair for ten turns). Refusing would have been right once in four. [H] What the four share is that the model does not expect the result. For this situation the note should say that the edit changed nothing but delimiters and was reverted, and name the line whose indentation contradicts it.

Earlier engines, for the record:

- Single-shot generations (E01, thinking off): 8 unreadable generations repaired by the first engine — 3 then passed their tests, 4 were structurally right but failed for unrelated reasons, 1 was balanced but wrong: the model had written `'['` for a character literal, so the reader's error was far from the cause. This case led to the rule that refuses to repair text containing such foreign literals.
- Development runs with the first engine (E04–E07): one wrong repair in a failing run — a closing bracket moved out of the *middle* of a line by the Indent Mode port in use, which re-parents on any deeper-indented continuation line. The model noticed at once (the note showed the lines) and needed four turns to undo it. This led to the engine described in Section 5.3, which never moves a mid-line closer.

**Conclusion.** [M] Indentation-based repair restricted to line-end closers of unreadable forms is exact for closer errors and blind to errors that are not about closers; on the model's own errors it was right 159 times in 173 (63 of 67 on the standalone tasks, 72 of 80 on the development tasks of the larger project, 24 of 26 on its held-out tasks). The fourteen other cases cost 29 turns in 216 runs, and none reached final code. [J] That makes it safe enough to apply automatically *provided the change is shown*: in three of the fourteen the repaired code was valid and the tests green, and the note with the changed lines was the only thing that told the model; an unannounced repair would have turned those into the quiet errors this section started with.

[M] A repair is not free even when it is right. The model looks at the file again after more than half of them (56%, against 8% after a change without a repair), and it disputed four right repairs in 216 runs, at a cost of ten turns in one run and six or seven turns together in the three others. On the held-out tasks the turns connected with repairs (looking again, disputes, recovery from the two wrong ones) come to between 22 and 26 in 24 runs, against 37 turns on unreadable files saved in comparison with the baseline (Section 7.8). [J] The repair moves the cost of a delimiter slip from several turns later to about one turn now; the remaining turn is the price of the model's justified habit of checking what was done to its text, and a note that explains more is the way to lower it.
