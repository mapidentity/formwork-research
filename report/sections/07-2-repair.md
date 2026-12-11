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

Earlier engines, for the record:

- Single-shot generations (E01, thinking off): 8 unreadable generations repaired by the first engine — 3 then passed their tests, 4 were structurally right but failed for unrelated reasons, 1 was balanced but wrong: the model had written `'['` for a character literal, so the reader's error was far from the cause. This case led to the rule that refuses to repair text containing such foreign literals.
- Development runs with the first engine (E04–E07): one wrong repair in a failing run — a closing bracket moved out of the *middle* of a line by the Indent Mode port in use, which re-parents on any deeper-indented continuation line. The model noticed at once (the note showed the lines) and needed four turns to undo it. This led to the engine described in Section 5.3, which never moves a mid-line closer.

**Conclusion.** [M] Indentation-based repair restricted to line-end closers of unreadable forms is exact for closer errors and blind to errors that are not about closers; on the model's own errors it was right 63 times in 67, and the four other cases were visible at once and cost twelve turns in 120 runs. [J] That makes it safe enough to apply automatically *provided the change is shown*: an unannounced repair would have turned those four into the quiet errors this section started with.
