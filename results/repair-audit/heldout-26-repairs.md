<!-- Independent reading of the 26 automatic delimiter repairs of E18 (storefront held-out tasks, arm `check`),
made on 2026-12-11 by a sub-agent (Claude Opus) that had the traces and the brief in journal 17:46, not the report.
The supervisor re-read both repairs judged WRONG (#12, #19), the three disputed ones (#18, #20, #23) and #1 in the
traces (journal 17:57); no verdict was changed. File paths under /tmp name the reader's scratch directory, which is
not kept. The reader could not write its report file itself; this is its final message, unchanged. -->

# Audit of the 26 formwork delimiter repairs in e18-sf-heldout / check

**Method:**
- I found every repair straight from the 24 `trace.jsonl` files (`check-status` "repaired"), not from `listing.txt`.
- For each one I rebuilt the repaired text from `pre-text` plus the line printed in the tool result.
- A scanner (handles strings, `;` comments, `\x` character literals and `#"…"` regexes) listed which opener each closer on the changed line closes, before and after the repair.
- I read the edit's oldText/newText, the indentation of the following lines, the model's reasoning and the next 2–8 turns, and checked `diff.patch` where it mattered.

## 1. Counts

- **Repairs:** 26, all single-line changes.
- **Runs with at least one repair:** 11 of 24. All 11 end with `:pass true`.
  - sf-05: r1 (1), r3 (1)
  - sf-07: r1 (3), r2 (4), r3 (4)
  - sf-11: r3 (3)
  - sf-14: r1 (3), r2 (2), r3 (2)
  - sf-15: r3 (2)
  - sf-17: r3 (1)
- **By tool:** edit 25, bash 1 (#8, a `cat >> … <<EOF` heredoc).
- **By file kind:** test files 22, source files 4 (#1 report.clj, #6 and #10 pricing.clj, #7 orders.clj).
- **By kind of mistake:**
  - added: 18 (16 × `)`, 2 × `]`)
  - removed: 7 (6 × `)`, 1 × `]`)
  - other: 1 (#2: the model closed a map with `)`; the repair removed the `)` and added `}`)

## 2. Per-repair table

| # | task | run | turn | tool | file | change as logged | kind | verdict | evidence |
|---|---|---|---|---|---|---|---|---|---|
| 1 | sf-05 | r1 | 5 | edit | src/shop/report.clj | line 88: removed `)` | removed | RIGHT | The model ended the vector with `])` and put `separator)))` on the next line at col 5, which is inside `(csv-row` (col 4). The repair keeps `separator` as an argument of csv-row, and `)))` then closes csv-row, let and defn exactly. At turn 6 the model fixed its own argument order (separator must come first); it did not dispute the repair. |
| 2 | sf-05 | r3 | 23 | edit | test/shop/report_test.clj | line 110: removed `)`, added `}` | other | RIGHT | The model wrote `{:separator ";"))))`. The repaired line closes map, write-csv!, `=` and `is`. The next line `(finally` is a sibling inside `try`, and line 107 uses the same pattern correctly. The later test error (`doall` on a future) is unrelated. |
| 3 | sf-07 | r1 | 14 | edit | test/shop/pricing_test.clj | line 141: added `)` | added | RIGHT | The last line of the file closed up to the `let`, leaving the deftest open, so EOF requires it closed. The missing closer came from the turn's first edit; the repair is reported on the second (the ns edit). The model re-read at turn 16 and moved on. |
| 4 | sf-07 | r1 | 19 | edit | test/shop/orders_test.clj | line 83: removed `)` | removed | RIGHT | The model's oldText matched only 5 of the 6 closers on base line 60, so one `)` trailed the newText. That gave 8 closers where is/testing/let/deftest need 7. The next line is `(deftest` at col 0. The model moved on. |
| 5 | sf-07 | r1 | 39 | edit | test/shop/config_test.clj | line 18: added `)` | added | RIGHT | `(is (= N (.getTime …))` left `=` open. The string message on the next line, at col 10, is the second argument of `is`, the same layout as the oldText. Repaired: `(is (= N …) "msg")`. The model printed lines 10–20 and moved on. |
| 6 | sf-07 | r2 | 8 | edit | src/shop/pricing.clj | line 151: added `)` | added | RIGHT | The model wrapped the result map in `cond->` but kept the old 3-closer tail. At EOF all of assoc/cond->/let/arity/defn must close. The model moved on. |
| 7 | sf-07 | r2 | 14 | edit | src/shop/orders.clj | line 158: added `)` | added | RIGHT | Same `cond->` wrap, inside a `let` binding vector, with no closer for it. `))]` closes assoc, cond-> and the binding vector. The model re-read at turn 15 and moved on. |
| 8 | sf-07 | r2 | 32 | bash | test/shop/schema_test.clj | line 80: added `)` | added | RIGHT | A heredoc appended a deftest ending with 4 closers where 5 were needed; EOF. The command's own test run had used the unrepaired file, and the result said so. The model re-ran at turn 33. |
| 9 | sf-07 | r2 | 35 | edit | test/shop/schema_test.clj | line 79: added `)` | added | RIGHT | The rewritten `(is (some? …))` has the same one-short count as #8; EOF. At turn 36 the model noted the fix, ran the tests (131 assertions, 0 failures) and accepted. |
| 10 | sf-07 | r3 | 11 | edit | src/shop/pricing.clj | line 158: added `)` | added | RIGHT | Same `cond->` wrap without an extra closer as #6; EOF. The model ran `tail -50` and moved on. |
| 11 | sf-07 | r3 | 20 | edit | test/shop/pricing_test.clj | line 133: added `)` | added | RIGHT | A nested `(testing …` at col 4 ended with only the `is` closed. The next `(is (= (eur 500) …` is at col 4, a sibling, and line 135's closer count fits that reading. The model had copied the closer run from line 128, which is one level shallower. The 3 failures that followed are test-value bugs, which the model fixed. |
| 12 | sf-07 | r3 | 27 | edit | test/shop/orders_test.clj | line 86: removed `)` | removed | **WRONG** | oldText was the opener line `(deftest place-order-failures-test`, and the newText did not re-add it. The repair kept the new deftest open, so the orphaned failures-test body was merged into it. Fixed at turn 29. |
| 13 | sf-07 | r3 | 33 | edit | test/shop/http_test.clj | line 121: added `)` | added | RIGHT | The line closed up to the `let` (col 6). The next `(testing` at col 4 is a sibling of the enclosing testing, so that testing had to close. The model's counting got confused at turn 35, but it ran the tests (67 assertions, pass). |
| 14 | sf-11 | r3 | 4 | edit | test/shop/macros_test.clj | line 64: added `)` | added | RIGHT | `:done))` left the `is` open. The next `(is` is at col 6, a sibling. The model read the file and moved on. |
| 15 | sf-11 | r3 | 6 | edit | test/shop/macros_test.clj | line 52: added `)` | added | RIGHT | The rewritten testing ended with 4 closers where oldText had 5, dropping the deftest closer. A `(deftest` at col 0 follows. |
| 16 | sf-11 | r3 | 12 | edit | test/shop/macros_test.clj | line 43: added `)` | added | RIGHT | The model removed an inner `let` and wrote 4 closers where 5 were needed. A `(deftest` at col 0 follows. The model reasoned through the count at turn 13, read the file and accepted. |
| 17 | sf-14 | r1 | 15 | edit | test/shop/events_test.clj | line 45: added `)` | added | RIGHT | The line is outside this edit. At turn 11 the oldText cut replay-test's closer run, so its last `)` trailed the newText. The file was unreadable then, so nothing was repaired. Turn 15 replaced the tail and dropped that `)`, and the repair put it back where indentation says. `(def` at col 0 follows. |
| 18 | sf-14 | r1 | 17 | edit | test/shop/orders_test.clj | line 59: added `]` | added | RIGHT | The model expanded the event map but did not close the `[` of `(= [{…`. The next line `(events/events …)` at col 13 is the second operand of `=`. **Disputed**: at turn 18 the model said "the auto-fix is adding `]` in a wrong way", then miscounted and ran the tests at turn 19 (pass). |
| 19 | sf-14 | r1 | 25 | edit | test/shop/orders_test.clj | line 86: removed `]` | removed | **WRONG** | The model added the missing `]` after `}}` (said so explicitly) but left a stray `]` from turn 21. The next line at col 14 sits inside the vector, so the repair deleted the new `]`. That restored the vacuous `(= [{…} (-> …)])`. Fixed at turn 27. |
| 20 | sf-14 | r2 | 15 | edit | test/shop/events_test.clj | line 62: added `)` | added | RIGHT | The turn-13 edit was balanced but misnested, and the harness's nesting warning was dismissed by the model. Turn 15's correct rewrite exposed the gap, and the repair closed the testing where the next `(testing` at col 2 shows it belongs. **Disputed**: turn 16 "this is wrong"; turns 16–18 spent checking; accepted at 19. |
| 21 | sf-14 | r2 | 19 | edit | test/shop/orders_test.clj | line 59: added `]` | added | RIGHT | Same mistake as #18. The model said it would verify (turn 20), viewed the lines and moved on. |
| 22 | sf-14 | r3 | 13 | edit | test/shop/orders_test.clj | line 82: added `)` | added | RIGHT | 8 closers where 9 were needed; a `(deftest` at col 0 follows. The model's text also had a separate bug that does not affect balance: the `is` closer was missing on line 80 and the second `(=` had no `(is`, so it became an `is` message. The repair did not cause this and could not fix it. kondo flagged it and the model split it at turn 30 (380→381 assertions). Final diff is correct. |
| 23 | sf-14 | r3 | 24 | edit | test/shop/events_test.clj | line 77: removed `)` | removed | RIGHT | The turn-17 oldText cut replay-test's closer run, nesting the new deftest inside it, with a surplus at line 77 (kondo said "inline def"). At turn 24 the model added the missing closer, and the repair removed the matching surplus. A `(deftest` at col 0 follows. **Disputed**: turn 25 "auto-fix mangled it"; the model read the whole file and made a cosmetic reflow without undoing anything. |
| 24 | sf-15 | r3 | 9 | edit | test/shop/shipping_test.clj | line 57: added `)` | added | RIGHT | The testing was not closed after its last `is`. The next `(testing` at col 2 is a sibling. The model read the file and moved on. |
| 25 | sf-15 | r3 | 11 | edit | test/shop/shipping_test.clj | line 55: removed `)` | removed | RIGHT | The model's oldText was copied from its own pre-repair text, so it lacked the `)` that #24 had added. That `)` trailed the newText, which already closed the testing. The next `(testing` is at col 2. The model said it "probably unbalanced" the testing, read the file, and accepted. |
| 26 | sf-17 | r3 | 15 | edit | test/shop/pricing_test.clj | line 96: removed `)` | removed | RIGHT | After deleting the second `is`, the model wrote 8 closers where 7 were needed (up to testing). The next `(testing "region…"` at col 2 is still inside the deftest. The model read the file and the tests passed. |

## 3. WRONG repairs

**#12: sf-07 r3, turn 27, test/shop/orders_test.clj ("line 86: removed `)`")**
- **What the model wrote:** it wanted to insert a new `place-order-coupon-test` before `place-order-failures-test`. It used the opener line `(deftest place-order-failures-test` as oldText and did not re-add it. Its new deftest closed fully on its last line, which orphaned the old body (a `let` with 5 testing blocks), ending in a surplus `)` at line 105.
- **What the repair did:** the orphan was at col 2, so the repair removed a `)` at line 86 to keep the new deftest open. Result: a balanced file in which place-order-failures-test no longer exists and its body sits inside place-order-coupon-test.
- **Intended structure:** two separate deftests. Once the opener was deleted, no repair that only adds or removes closers could be right.
- **Signal:** the changed line printed in the result, plus a clj-kondo error (place-order called with 3 args). That error was the model's own unrelated mistake, but it made the model look. At turn 28 it wrote that it had "replaced the opening `(deftest place-order-failures-test` line, which left that body floating".
- **Recovery:** 2 turns (28 view, 29 restore the header).
- **Final diff:** not present.

**#19: sf-14 r1, turn 25, test/shop/orders_test.clj ("line 86: removed `]`")**
- **Background:** at turn 21 the model had written `(is (= [{…}\n              (-> …)]))`, with the second line at col 14 and the vector closed after the `->` form. That makes `=` single-operand, so the assertion always passes. clj-kondo reported "Single operand use of clojure.core/= is always true" at turn 22.
- **What the model wrote:** at turn 25 it diagnosed this correctly ("Fix: add `]` after `}}`") and added the `]`, but did not remove the stray `]` on line 89.
- **What the repair did:** the `(->` line at col 14 sits inside the `[` at col 13, so the repair deleted the `]` the model had just added. The edit became a no-op and the vacuous assertion came back.
- **Intended structure:** `(= [{…}] (-> …))`.
- **Signal:** none new. The kondo warning already existed, so it was not reported as new. The assertion count stayed at 384 before and after.
- **Recovery:** 2 turns. At turn 26 the model viewed the code and ran the tests; at turn 27 it saw that "`=` with only one operand silently passes" and rewrote the assertion with a `let`-bound event. kondo was clean at turn 28.
- **Final diff:** not present; the final version is the correct `let` form.

No repair was UNCLEAR.

## 4. Totals and observations

- **RIGHT 24, WRONG 2, UNCLEAR 0.**
- **Recovery cost:** 4 turns (2 + 2). Neither wrong structure reached a final diff, and both runs passed.
- **What the two wrong repairs have in common:** the model's text was more than one closer short or over. In #12 the edit deleted a form's opening line; in #19 the earlier indentation was wrong and a stray closer sat elsewhere. In both, closing "to match the indentation" kept or rebuilt a structure the model had not meant. In #19 the repair cancelled the model's correct edit.
- **Disputed right repairs: 3.** #18 (2 turns), #20 (3 turns), #23 (1–2 turns), about 6–7 turns in total. In no case did the model undo a right repair.
  - Milder doubt followed by a single check came after #9, #13, #16, #21 and #25; I don't count those as disputes.
  - After #19 the model called the fixer unreliable, and there it was right.
- **Recurring causes of the model's mistakes:**
  - oldText that stopped partway through a run of closers, leaving one to trail the newText: #4, #25, and the edits behind #17 and #23.
  - Wrapping an expression in `cond->` without adding a closer: #6, #7, #10.
  - Rewriting or shortening the last form of a deftest and dropping its closer: #3, #8, #9, #15, #16, #22.
  - Leaving a map or vector unclosed when expanding a literal: #18, #21.
- **Repeated repairs of one file in one run:**
  - sf-07 r2 schema_test.clj (#8, #9)
  - sf-11 r3 macros_test.clj (#14, #15, #16)
  - sf-14 r1 orders_test.clj (#18, #19)
  - sf-15 r3 shipping_test.clj (#24, #25). The surplus in #25 is the `)` the #24 repair added, because the model copied its next oldText from its own pre-repair text.
- **Delayed repairs, on lines the triggering edit did not touch:**
  - #17: the file had been unreadable since turn 11, so nothing was repaired until turn 15.
  - #20: the turn-13 edit was balanced but misnested; the harness's nesting warning was dismissed by the model.
  - #23: the turn-17 edit was balanced but misnested; only kondo's "inline def" hinted at it.

  In all three the repair fixed a problem the model had left earlier, and in #20 and #23 the model then disputed it.
- **One check per turn:** the check runs after the last edit to a file in a turn. In #3 the defect came from the turn's first edit, and the repair is reported on the second.
- **Shell-made change:** #8 is the only one. The heredoc's own test command ran on the unrepaired file, and the result said so. The model re-ran the tests the next turn.
- **Bugs a delimiter repair cannot catch:** in #22 the model's text had a structural bug that does not change the delimiter balance (a comparison swallowed as an `is` message). kondo caught it later.

**What I could not verify:**
- I ran no Clojure. Whether a file loaded, and all assertion and test counts, come from test output recorded in the traces.
- My scanner does not handle every reader edge case, e.g. `#_` discard forms; none appear in the affected lines.
- For #18/#21 and #24/#25 I reasoned from the file state shown in the trace, not from an independently replayed file.
