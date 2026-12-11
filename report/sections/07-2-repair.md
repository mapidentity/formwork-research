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

**The model's own errors.** ⟨to be completed from the logged repairs of E08, E08b, E17, E18: n repairs; each read against the text the model wrote; right / wrong / ambiguous; what followed.⟩ So far [M]:

- Single-shot generations (E01, thinking off): 8 unreadable generations repaired by the first engine — 3 then passed their tests, 4 were structurally right but failed for unrelated reasons, 1 was balanced but wrong: the model had written `'['` for a character literal, so the reader's error was far from the cause. This case led to the rule that refuses to repair text containing such foreign literals.
- Development runs with the first engine (E04–E07): one wrong repair in a failing run — a closing bracket moved out of the *middle* of a line by the Indent Mode port in use, which re-parents on any deeper-indented continuation line. The model noticed at once (the note showed the lines) and needed four turns to undo it. This led to the engine described in Section 5.3, which never moves a mid-line closer.
- Which kind of error does the model make? Among the real cases that could be classified so far, none was a dropped opener: the model keeps indentation and openers right and miscounts closers — the case the repair handles exactly.

**Conclusion.** [M] Indentation-based repair restricted to line-end closers of unreadable forms is exact for closer errors and blind to opener errors; [J] with the model's actual error distribution that makes it safe enough to apply automatically *provided the change is shown*, and the refusal rules keep it from guessing.
