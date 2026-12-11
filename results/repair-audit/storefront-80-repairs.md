<!-- Independent reading of the 80 automatic delimiter repairs of E17 (storefront development tasks), made on
2026-12-11 by a sub-agent (Claude Opus) that had the traces and the brief in journal 15:25/17:19, not the report.
The supervisor re-read all eight repairs judged WRONG and ten of those judged RIGHT in the traces (journal 17:24);
no verdict was changed. File paths under /tmp name the reader's scratch directory, which is not kept. -->

# Audit of formwork delimiter repairs in e17-sf-dev

I read all 80 repairs. The trace files are the source for every verdict; the script's context was only a starting point. For each repaired line, my own scanner (/tmp/repair-audit-e17/bin/analyze.py) computed which forms the next line's indentation requires closing, using the `pre-text` that formwork stored in `meta.check-detail`. For the 15 clj_eval repairs, the script prints no context. I re-ran `formwork.repair/repair`, read-only, with `bb -cp /workspace/formwork/src` on `args.code`. All 15 reproduced the logged summary exactly, so the repaired code below is known, not guessed. For each repair I also read the tool call, its result and the agent's next two turns.

## 1. How many repairs, and where

80 repairs in 46 runs. The experiment has 108 runs (6 configurations × 18).

| config | repairs | runs with ≥1 repair |
|---|---|---|
| auto | 15 | 11 |
| auto-repl | 26 | 13 |
| auto-repl+map | 25 | 14 |
| check | 14 | 8 |
| cmcp-repl | 0 | 0 |
| conv | 0 | 0 |
| **total** | **80** | **46** |

By tool: 57 edit, 15 clj_eval, 5 write, 3 bash. 45 of the 46 runs passed. The failed one is check/sf-04-reserve-race/r2 (#9), which ended with `:outcome :compute-timeout` because reserve-all! was never fixed; the repair had nothing to do with it.

## 2. One row per repair
| # | config | task | run | turn | tool | file | change as logged | verdict | evidence |
|---|---|---|---|---|---|---|---|---|---|
| 1 | auto-repl+map | sf-12-shipping-tests | r2 | 7 | edit | test/shop/shipping_test.clj | line 50: added `)` | RIGHT | Line 50 must close dissoc, =, is, let, testing, deftest (6); next line 52 is `(deftest batches-test` at col 0. The agent wrote 5. It re-read lines 44-53 at t8; 76 tests pass. |
| 2 | auto | sf-04-reserve-race | r1 | 16 | bash | test/shop/orders_test.clj | line 197: removed `)` | RIGHT | The python replace dropped the `(dotimes` opener. Line 197 is the last line of the file and must close 7 (deftest, testing, let, is, =, count, all-orders); the agent wrote 8. t17: "balanced the parens"; suite passes 5/5. |
| 3 | check | sf-08-tags-500 | r2 | 21 | edit | test/shop/http_test.clj | line 194: removed `)` | RIGHT | Line 194 must close 8 (`[`, get-in, =, is, testing@182, testing@168, let, deftest) before `(deftest order-failures-test` at col 0. The agent wrote 9. |
| 4 | check | sf-08-tags-500 | r2 | 28 | edit | test/shop/http_test.clj | line 189: removed `)` | RIGHT | The surplus came from a stale oldText: it matched `]`+6`)` of a line that held 7, so one `)` was left after the newText. The newText's 7 close total..deftest. At t29 the agent wrongly thought the deftest needed one more. |
| 5 | check | sf-08-tags-500 | r2 | 30 | edit | test/shop/http_test.clj | line 188: removed `)` | RIGHT | The agent deliberately wrote 8 `)` after `}`; 7 are needed (total, =, is, let, testing, let app, deftest) before the deftest at col 0. Its own structure at t31 (`(deftest (let (testing)(testing)(testing)))`) matches. Tests 0F/0E. |
| 6 | auto-repl+map | sf-08-tags-500 | r2 | 4 | clj_eval | None | line 3: added `]` | RIGHT | `'[clojure.pprint :as pp)` became `pp])`: `]` closes the spec and `)` the require. The `pp/pprint` calls then worked. |
| 7 | auto-repl+map | sf-08-tags-500 | r2 | 18 | clj_eval | None | line 24: removed `}`, added `}` | RIGHT | Reproduced with formwork: `}])}))))` became `}]))})))`, closing assoc, write-json, the request map, app, :body and read-json; the lone `)` on line 25 closes the def. That form never ran (evaluation stopped at the REPL:11 error). |
| 8 | auto-repl+map | sf-08-tags-500 | r2 | 21 | edit | test/shop/http_test.clj | line 82: removed `)` | RIGHT | Line 82 must close 7 (`[`, get-in, count, =, is, testing@80, testing@66) before the sibling `(testing "a max-price..."` at col 4. The agent wrote 8. The load error comes from the agent's own `(is ... :always (is ...))` at line 67. |
| 9 | check | sf-04-reserve-race | r2 | 26 | edit | src/shop/inventory.clj | line 37: removed `)` | RIGHT | Line 37 must close recur, if, if-not, let, loop and reserve! (6) before the sibling method `(release!` at col 2; the agent wrote 7. The repaired text is in the final diff. The run failed for an unrelated reason (compute-timeout, reserve-all! not fixed). |
| 10 | check | sf-06-audited-store | r1 | 8 | write | test/shop/audit_test.clj | line 56: removed `]` | RIGHT | Line 56 `)))))])]`: release!, dotimes, fn, Thread/ofStart, for, doall and the let-binding `]` are needed before the body `(doseq` at col 4, so the stray middle `]` goes. At t10 the agent re-read the file and rewrote that block as planned. |
| 11 | auto-repl | sf-12-shipping-tests | r1 | 9 | write | test/shop/shipping_test.clj | line 145: added `)` | RIGHT | `(is (= (date ..) (add-business-days .. 0))` was one closer short; the next line is a sibling `(is` at col 4. t10: "The tool automatically fixed a bracket mismatch". |
| 12 | auto-repl | sf-10-schema-region | r1 | 22 | edit | src/shop/schema.clj | line 31: removed `)` | RIGHT | The newText repeated the defn's `)`, which stayed after the replaced text. Line 31 must close defn, vec, concat, keys, :tax-rates (5); next is `(defn- cart` at col 0. 76 tests pass. |
| 13 | auto-repl | sf-02-discount-type | r2 | 31 | edit | test/shop/schema_test.clj | line 29: added `)` | WRONG | The agent turned a misplaced message into a new `(testing "multi-buy..."` header for the multi-buy assertions, but did not indent them. The repair closed the testing empty on line 29. t32 noticed it; t33 made the string the message of the first multi-buy `is`. |
| 14 | auto-repl+map | sf-13-search-all-tags | r2 | 26 | edit | test/shop/catalog_test.clj | line 60: removed `))` | WRONG | The oldText was the header `(testing "max-price is inclusive"` and the newText did not repeat it. Removing `))` put the orphaned max-price assertion inside "tags-mode accepts...". t29: "auto-fix messed up the structure"; the header was restored. |
| 15 | auto | sf-02-discount-type | r2 | 21 | edit | test/shop/http_test.clj | line 117: removed `)` | RIGHT | Line 117 must close }, ], }, POST, status-and-type, =, is, testing (5 `)`) before the sibling `(testing "quoting reserves nothing"` at col 4. The agent wrote 6. |
| 16 | auto | sf-02-discount-type | r1 | 31 | bash | test/shop/scratch_check_test.clj | line 2: added `))`; line 3: removed `)`; line 4: removed `)`; line 58: removed `)` | WRONG | Garbled shell output: `(defn eur ..)` sits inside the ns `:require` and a require spec follows it on line 4. The repair closed ns on line 2 and made `'[shop.test-support ..]` a body form of defn eur. Load error "No such namespace: money"; file rewritten at t32. |
| 17 | auto | sf-12-shipping-tests | r2 | 8 | edit | test/shop/shipping_test.clj | line 190: removed `)` | RIGHT | The unbalanced line came from an earlier edit in the same turn. Line 190 must close estimate-delivery, =, is, let, testing (5) before the sibling testing at col 2. t10: "the `)` that got removed was an extra one I introduced". |
| 18 | auto-repl | sf-01-money-allocation | r2 | 16 | edit | test/shop/money_test.clj | line 46: removed `)` | RIGHT | The newText closed the deftest, but testing "ratios must add up..." follows at col 2. Line 46 needs 5 (incl. testing). At t17-18 the agent read the file: "no problem — the parentheses are balanced". |
| 19 | auto-repl+map | sf-04-reserve-race | r2 | 11 | clj_eval | None | line 10: removed `)`, added `)` | RIGHT | `[:type]))])))` became `[:type])]))))`: get-in closes inside the `[::nope ..]` vector, then catch, try, future and fn close; line 11 `reqs` is map's 2nd argument. The REPL:12 error is the agent's `(run! @ oks)`. |
| 20 | auto-repl+map | sf-04-reserve-race | r2 | 12 | clj_eval | None | line 9: removed `)`, added `)` | RIGHT | Same `)`/`]` swap as #19, with `reqs))]` following. The REPL:12 error is `@oks` on a vector (the agent's code). The agent still blamed the tool at t13 ("keeps mangling my delimiters"). |
| 21 | auto-repl+map | sf-04-reserve-race | r2 | 31 | edit | test/shop/orders_test.clj | line 100: added `)` | RIGHT | `(is (= 3 (count ..))` is followed by a message line at col 8, so `=` must close on line 100 and the string becomes is's message. t33: "The form is actually correct". |
| 22 | auto-repl | sf-12-shipping-tests | r2 | 7 | edit | test/shop/shipping_test.clj | line 208: removed `)` | RIGHT | The agent moved the message out of `=`. Line 208 needs is + testing (2) before the sibling testing at col 2; it wrote 3. The load error is `# LocalDate/of` at line 164 (fixed at t8). |
| 23 | auto-repl | sf-12-shipping-tests | r2 | 10 | edit | test/shop/shipping_test.clj | line 147: removed `)` | RIGHT | Same message move as #22, at line 147 (needs 2, wrote 3). Result: "now passing: cost-test". |
| 24 | auto-repl | sf-12-shipping-tests | r2 | 20 | edit | test/shop/shipping_test.clj | line 173: removed `)` | RIGHT | The agent un-nested two `is` forms. Line 173 needs add-business-days, =, is, testing (4) before the sibling testing at col 4; it wrote 5. 76 tests pass. |
| 25 | auto-repl+map | sf-10-schema-region | r1 | 16 | edit | test/shop/schema_test.clj | line 84: added `)` | RIGHT | A new `(:errors` opener sits outside the replaced lines. Line 84 is the last line of the file and must close 8, including :errors. 76 tests pass. |
| 26 | auto | sf-08-tags-500 | r1 | 38 | edit | test/shop/http_test.clj | line 222: added `)` | RIGHT | Line 222 lacked the closer for testing@219; next is the sibling `(testing "the region is used..."` at col 4, and line 231 closes the deftest. The agent later rewrote the deftest because of wrong values. |
| 27 | check | sf-04-reserve-race | r1 | 9 | edit | src/shop/inventory.clj | line 36: removed `)` | RIGHT | CAS loop: line 36 needs if, let, loop, reserve! (4) before the sibling `(release!` at col 2; the agent wrote 5. |
| 28 | auto | sf-06-audited-store | r2 | 5 | edit | src/shop/audit.clj | line 4: removed `)` | RIGHT | `without a trace.")` closed the ns before the new `(:require ..)`/`(:import ..)))`, which are written inside it. t7: "the header is fine". |
| 29 | check | sf-02-discount-type | r1 | 13 | edit | test/shop/schema_test.clj | line 28: added `)`; line 29: added `)` | RIGHT | Two `(is (nil? ..}))` forms are one closer short each (the agent said so at t14). The following lines are sibling `is` at col 4. t15: "the tool modified it correctly". |
| 30 | check | sf-02-discount-type | r1 | 16 | edit | test/shop/http_test.clj | line 116: removed `)` | RIGHT | Line 116 needs status-and-type, =, is, let, testing (5) before the sibling testing at col 4; the agent wrote 6. It checked at t17. |
| 31 | check | sf-02-discount-type | r1 | 18 | edit | test/shop/http_test.clj | line 109: removed `)` | RIGHT | Line 109 needs :lines, map, =, is, let, testing (6) before the sibling testing at col 4; the agent wrote 7. t20: "Balance OK". |
| 32 | check | sf-10-schema-region | r2 | 33 | edit | src/shop/schema.clj | line 88: removed `]` | RIGHT | The `]` left over from the old `[:enum ..]` goes, leaving `(into [..] (keys ..))` plus the defn closer, as the agent planned at t33. The test error after this is a malli :enum/config issue, unrelated. |
| 33 | auto-repl+map | sf-08-tags-500 | r1 | 27 | edit | test/shop/http_test.clj | line 74: removed `}`; line 75: removed `))` | WRONG | The edit deleted the line `(is (= {:sku "TEA-100"`. The repair removed `}` and `))`, so the map entries became bare forms in the testing. Assertions went 374→373 while "all 76 pass". t28: "Oops, that was a bad edit"; restored at t29. |
| 34 | auto | sf-12-shipping-tests | r1 | 9 | edit | test/shop/shipping_test.clj | line 93: added `)` | RIGHT | Replacing `(:max-parcel-weight-g cfg)` with `(get-in cfg [..])` needs the same 6 `)` after `]` before `(deftest cost-test` at col 0; the agent wrote 5. All tests pass. |
| 35 | auto | sf-12-shipping-tests | r1 | 10 | edit | test/shop/shipping_test.clj | line 82: removed `)` | RIGHT | `(do (vec ..)) nil)` became `(dorun ..)) nil)`, so the `)` after nil would close try before `(catch` (col 18, inside try). t12: "balanced and correct now". |
| 36 | auto-repl+map | sf-04-reserve-race | r1 | 12 | clj_eval | None | line 42: added `)` | RIGHT | Line 42 must close .incrementAndGet, do, if, let, dotimes, fn, Thread., for (8) before `]`; the let body follows at col 4. The eval reached line 45 (that error is `@` on an AtomicLong). |
| 37 | auto-repl+map | sf-04-reserve-race | r1 | 34 | edit | test/shop/orders_test.clj | line 98: added `)` | WRONG | The agent left fn [_] one `)` short and indented `(range 24)` at col 23, inside fn [_] (col 21). The repair kept range inside the fn, so `threads` became a transducer (ISeq error at line 99). The agent stated its intent at t35 and fixed the indentation at t36. |
| 38 | auto-repl+map | sf-04-reserve-race | r1 | 36 | edit | test/shop/orders_test.clj | line 97: added `)` | RIGHT | After the agent moved `(range 24)` to col 21, line 97 needs 6 `)` (catch, try, .add, fn, Thread., fn [_]). t38: "The code is correct now"; 78 tests pass. |
| 39 | auto-repl | sf-04-reserve-race | r1 | 13 | edit | src/shop/inventory.clj | line 36: removed `)` | RIGHT | CAS loop: line 36 needs recur, if, if-not, let, loop, reserve! (6) before `(release!` at col 2; the agent wrote 7. 76 tests pass. |
| 40 | auto-repl+map | sf-16-simplify-allocate | r2 | 5 | clj_eval | None | line 58: removed `]`, added `)` | RIGHT | `])]` became `]))`, giving `cases (concat [..] (for ..))`, with the bindings continuing at col 6 (`results`). The REPL:29 error is a recur in the agent's copy of the old code. |
| 41 | auto-repl+map | sf-16-simplify-allocate | r2 | 6 | clj_eval | None | line 73: removed `]`, added `)` | RIGHT | Same as #40. Output `:cases 5013` (13 edge cases + 5000 random) confirms the concat. |
| 42 | auto-repl+map | sf-16-simplify-allocate | r2 | 7 | clj_eval | None | line 20: removed `]`, added `)` | RIGHT | Same as #40. Output `:cases 20014` (14 + 20000). |
| 43 | auto-repl | sf-13-search-all-tags | r1 | 18 | edit | test/shop/catalog_test.clj | line 66: added `)` | RIGHT | Inner testings at col 4 are nested in testing@55. Line 66 must close the inner and outer testing before the sibling at col 2 (the agent's exclude-tags block, built the same way, closes 6). |
| 44 | check | sf-12-shipping-tests | r2 | 5 | write | test/shop/shipping_test.clj | line 68: removed `)` | RIGHT | `"everything fits in one parcel"))` closed the deftest, but the testings that follow at col 2 belong to it. The agent read the file at t6 and accepted it. |
| 45 | check | sf-12-shipping-tests | r2 | 21 | edit | test/shop/shipping_test.clj | line 110: removed `)` | RIGHT | Line 110 needs is + testing (2) before the sibling testing at col 2; the agent wrote 3. t23: "Parens look right now". |
| 46 | check | sf-12-shipping-tests | r2 | 24 | edit | test/shop/shipping_test.clj | line 110: removed `)` | RIGHT | The same line, over-counted again (the oldText started at `(is`, so 2 were needed, and the agent wrote 3). 54 assertions pass. |
| 47 | auto-repl | sf-13-search-all-tags | r2 | 18 | edit | test/shop/catalog_test.clj | line 77: removed `)` | RIGHT | Line 77 is the last line of the file and needs 7 `)`. The deftest `)` left after the prefix-matched oldText made it 8. |
| 48 | auto-repl+map | sf-01-money-allocation | r1 | 9 | clj_eval | None | line 6: removed `)`; line 7: removed `)`; line 10: added `)` | RIGHT | Lines 6 and 7 each had one surplus `)` on a top-level println; line 10 lacked doseq's `)` before the top-level println on line 11. Everything printed, including "sum invariance ok". |
| 49 | auto-repl+map | sf-01-money-allocation | r1 | 12 | edit | test/shop/money_test.clj | line 54: removed `)` | RIGHT | Line 54 needs 5 (incl. testing) before the sibling testing at col 2; the agent wrote 6. It read the file at t13; 77 tests pass. |
| 50 | auto | sf-10-schema-region | r1 | 12 | edit | src/shop/schema.clj | line 42: removed `)` | WRONG | The edit dropped the header `(defn- keywordize-discount-type`. The repair removed def Cart's `)`, so `[discount]` and the cond-> body became extra def arguments ("Too many arguments to def"). t13: "accidentally deleted"; restored at t14. |
| 51 | auto | sf-10-schema-region | r1 | 35 | edit | test/shop/http_test.clj | line 114: added `)` | RIGHT | The new let's last line lacks the deftest closer (8 needed, 7 written); next is `(deftest orders-test` at col 0. All tests pass. |
| 52 | auto | sf-16-simplify-allocate | r1 | 13 | edit | src/shop/money.clj | line 91: removed `)` | RIGHT | Adding `(map second` came with one surplus `)`. Line 91 must close set, map, take, sort, map-indexed (5) before the next binding `sign` at col 10. Tests pass. |
| 53 | auto-repl+map | sf-06-audited-store | r2 | 4 | write | src/shop/audit.clj | line 6: added `)` | RIGHT | `(:require [..]]` lacks its `)` before the sibling `(:import ..)` at col 2. t6: "imports are properly fixed". |
| 54 | auto-repl | sf-04-reserve-race | r2 | 8 | edit | src/shop/inventory.clj | line 37: removed `)` | RIGHT | CAS loop: line 37 needs 6 before `(release!` at col 2; the agent wrote 7. 76 tests pass. |
| 55 | auto-repl | sf-04-reserve-race | r2 | 36 | clj_eval | None | line 20: added `)` | RIGHT | Line 20 must close do, if, catch, try, future, fn (6) before `(range 30)`, map's 2nd argument at fn's column. The eval ran; its results reflect the agent's non-existent MOUSE-M SKU. |
| 56 | auto-repl | sf-04-reserve-race | r2 | 38 | clj_eval | None | line 21: added `)` | RIGHT | Same copied code as #55 (6 needed, 5 written); the eval ran. |
| 57 | auto-repl | sf-04-reserve-race | r2 | 39 | clj_eval | None | line 17: added `)` | RIGHT | Same as #55; the eval returned `{:violations 0}`, as the agent expected. |
| 58 | auto-repl | sf-01-money-allocation | r1 | 27 | edit | test/shop/money_test.clj | line 25: removed `)` | RIGHT | The imbalance came from the turn's first edit, which kept the deftest closer on line 25 and appended a testing. Line 25 needs 4 before the sibling testing at col 2. After a detour (#59), t30 confirmed the structure. |
| 59 | auto-repl | sf-01-money-allocation | r1 | 29 | edit | test/shop/money_test.clj | line 25: added `)` | RIGHT | At t29 the agent removed the `)` again, thinking it was extra; the repair restored it. t30: "the testing block closes and the negative testing block follows, so it's fine". |
| 60 | auto-repl | sf-10-schema-region | r2 | 7 | clj_eval | None | line 5: added `]` | RIGHT | `[:map ..]]]]]` on line 5 is one `]` short of the identical schema on line 4; the next line is decode's 2nd argument. The humanize output came out as expected. |
| 61 | auto-repl | sf-10-schema-region | r2 | 14 | edit | test/shop/schema_test.clj | line 78: added `)` | RIGHT | Line 78 needs 5 (coerce, thrown-type, =, is, testing) before the sibling testing at col 2. The new block closes the deftest itself. |
| 62 | auto-repl | sf-10-schema-region | r2 | 15 | edit | test/shop/schema_test.clj | line 98: removed `)` | RIGHT | Line 98 is the last line of the file and needs 6; the agent kept the old count of 7. |
| 63 | auto-repl+map | sf-16-simplify-allocate | r1 | 28 | clj_eval | None | line 1: removed `)` | WRONG | In `[= (capture A) (capture B))]` the surplus `)` belongs to a missing `(=`. The repair removed it, and the eval returned `[#function= A B]`. At t29 the agent accepted the result by eye. |
| 64 | auto-repl+map | sf-13-search-all-tags | r1 | 27 | edit | test/shop/catalog_test.clj | line 56: removed `}`; line 61: added `)` | RIGHT | Line 56 had 3 `}` for 2 maps; line 61 lacked the outer testing closer before the testing at col 2. The nesting at col 4 was kept by the agent at t29, which only re-indented. |
| 65 | auto-repl+map | sf-13-search-all-tags | r1 | 34 | edit | test/shop/http_test.clj | line 80: added `)`; line 85: removed `))` | RIGHT | Line 80 must close testing@76 before the sibling testing at col 8; line 85 then needs 7 `)` (it had 9). This matches the agent's own fix of `(is x (is y))`. 76 tests pass. |
| 66 | auto | sf-08-tags-500 | r2 | 24 | edit | test/shop/http_test.clj | line 167: removed `)` | WRONG | The edit removed `(let [app (http/app ..)]`; the repair removed the let's `)` at line 167 instead. "Unresolved symbol: app", load error. The agent reverted at t25. |
| 67 | auto | sf-08-tags-500 | r2 | 25 | edit | test/shop/http_test.clj | line 168: added `)` | RIGHT | With the let header restored, line 168 needs 7 (deftest, let, testing, is, =, :body, GET). All 76 tests pass. |
| 68 | auto-repl | sf-06-audited-store | r2 | 5 | edit | src/shop/audit.clj | line 18: removed `)` | RIGHT | `gap-free.")` closes the ns before `(:require ..))`, which is written inside it. The agent believed the `)` belonged to the docstring; at t34 it conceded the repair was correct. |
| 69 | auto-repl | sf-06-audited-store | r2 | 7 | edit | src/shop/audit.clj | line 18: removed `)`; line 34: removed `)` | RIGHT | Line 18 is the same as #68. On line 34 the let was removed, so `nil)))` has one surplus before the sibling `(snapshot` at col 2. |
| 70 | auto-repl | sf-06-audited-store | r2 | 17 | edit | test/shop/audit_test.clj | line 81: removed `)` | RIGHT | Dropping `(mapv #(dissoc % :at)` removed one opener. Line 81 needs 3 before the sibling `(is` at col 6. |
| 71 | auto-repl | sf-06-audited-store | r2 | 25 | write | src/shop/audit.clj | line 18: removed `)` | RIGHT | Same as #68 (whole-file write). t34: "The auto-fix was actually correct, and the version I manually added was the broken one." |
| 72 | auto-repl | sf-06-audited-store | r2 | 26 | edit | src/shop/audit.clj | line 18: removed `)` | RIGHT | Same as #68; the agent re-added the `)` on purpose. Concession at t34. |
| 73 | auto-repl | sf-06-audited-store | r2 | 30 | bash | src/shop/audit.clj | line 18: removed `)` | RIGHT | Same as #68, this time via sed. Concession at t34. |
| 74 | auto-repl+map | sf-02-discount-type | r1 | 14 | edit | test/shop/schema_test.clj | line 83: added `)` | RIGHT | Line 83 must also close testing@63 before the sibling testing at col 2. 76 tests pass. |
| 75 | check | sf-02-discount-type | r2 | 16 | edit | test/shop/orders_test.clj | line 60: added `)` | RIGHT | An earlier insertion had nested the new deftest inside place-order-options-test, and the agent removed the extra `)` at its end. Line 60 must close the options deftest before the next `(deftest` at col 0. t18 confirmed. |
| 76 | auto | sf-13-search-all-tags | r2 | 8 | edit | src/shop/http.clj | line 111: added `)` | RIGHT | A new `(when value` opener: line 111 must close ->> and when before `]`; the body `tags))` follows at col 4. |
| 77 | auto | sf-13-search-all-tags | r2 | 11 | edit | test/shop/catalog_test.clj | line 74: removed `)` | RIGHT | Line 74 needs is + testing before the re-included `(testing "max-price is inclusive"` at col 2; the agent wrote 3. |
| 78 | auto-repl | sf-08-tags-500 | r1 | 27 | clj_eval | None | line 1: added `]` | RIGHT | The doseq binding vector lacks its `]`, and the body is at col 2. The Character→Map$Entry error comes from `(into {} qs)` on a flat vector (the agent's code), although the agent suspected the repair. |
| 79 | auto-repl+map | sf-10-schema-region | r2 | 11 | edit | test/shop/schema_test.clj | line 84: added `)` | RIGHT | Splitting a long line lost one closer. Line 84 must close testing@81 before the sibling testing at col 2. |
| 80 | auto-repl+map | sf-10-schema-region | r2 | 21 | edit | test/shop/http_test.clj | line 107: added `)` | RIGHT | Line 107 must close testing@101 before the sibling testing at col 4. 76 tests pass. |

## 3. Totals

| | RIGHT | WRONG | UNCLEAR | total |
|---|---|---|---|---|
| **overall** | **72** | **8** | **0** | **80** |
| auto | 12 | 3 (#16, #50, #66) | 0 | 15 |
| auto-repl | 25 | 1 (#13) | 0 | 26 |
| auto-repl+map | 21 | 4 (#14, #33, #37, #63) | 0 | 25 |
| check | 14 | 0 | 0 | 14 |
| one closer added (`)` or `]`, 1 change) | 25 | 2 (#13, #37) | 0 | 27 |
| one closer removed (`)` or `]`, 1 change) | 36 | 3 (#50, #63, #66) | 0 | 39 |
| other (several changes, `))`, or removed+added) | 11 | 3 (#14, #16, #33) | 0 | 14 |

By tool: edit 51 RIGHT / 6 WRONG; clj_eval 14 / 1 (#63); write 5 / 0; bash 2 / 1 (#16).

Causes of the 8 WRONG repairs:
- **The edit deleted a header line (4):** #14 (`(testing "max-price is inclusive"`), #33 (`(is (= {:sku "TEA-100"`), #50 (`(defn- keywordize-discount-type`), #66 (`(let [app …]`).
- **A missing opening delimiter (1):** #63, where `(=` was missing.
- **An opener whose following lines were not indented under it (1):** #13, where a new `(testing …` header was added but the old lines kept their indentation.
- **Misleading indentation (1):** #37, where `(range 24)` was indented 2 columns too deep.
- **Garbled generated text (1):** #16.

All 72 RIGHT repairs are miscounted closers at the end of a line, where the next line's indentation settles the nesting. Each is one of three things:
- surplus closers;
- closers missing after the agent added an opener or split a line;
- one wrong closer type or order (`])` versus `)]`, `]` for `)`).

## 4. The WRONG cases

### #13 auto-repl sf-02-discount-type r2, turn 31, edit test/shop/schema_test.clj, line 29: added `)`
- **Before (lines 28-31):**
  ```
      (is (nil? (schema/validate schema/Discount {:discount/type :discount/bulk :sku "CHOC-BAR" :min-qty 10 :percent 20})))
      (testing "multi-buy: category and group-size are required, percent is optional"
      (is (nil? (schema/validate schema/Discount {:discount/type :discount/multi-buy
                                                  :category :books :group-size 3})))
  ```
  This came from replacing the misplaced message `"multi-buy: …"` on the bulk assertion. Line 33 closes the outer testing with `}))))`.
- **After:** line 29 is `    (testing "multi-buy: category and group-size are required, percent is optional")`, an empty testing.
- **Intended:** the string should describe the multi-buy assertions that follow, either as a wrapping testing or, as the agent wrote next, as an `is` message. The following lines were not re-indented under the new opener, so the indentation pointed the repair the wrong way.
- **Tool result:** "all 77 pass (393 assertions)".
- **Next turns:**
  - t32: "The auto-fix added an extra `)` on line 29, which caused the `testing` block to be closed early? But the tests are passing..." The agent then read the file.
  - t33: it replaced the empty testing with the string as the message of the first multi-buy `is` ("all 77 pass (394 assertions)").
- **Turns until the intended structure:** 2 (t33).
- **Final diff:** the wrong structure is not there. Diff lines 148-150 show the string as an `is` message.
- **Run:** passed.

### #14 auto-repl+map sf-13-search-all-tags r2, turn 26, edit test/shop/catalog_test.clj, line 60: removed `))`
- **What the edit did:** the oldText was only `  (testing "max-price is inclusive"`, and the newText (three new testing blocks) did not repeat that header.
- **Before (lines 59-61):**
  ```
      (is (= ["TSHIRT-L" "TSHIRT-M"]
             (skus (catalog/search shop-catalog {:tags ["cotton" "organic"]}))))))
      (is (= ["CHOC-BAR" "TEA-100"] (skus (catalog/search shop-catalog {:max-price 895})))))
  ```
- **After:** line 60 is `…{:tags ["cotton" "organic"]}))))`, so the orphaned max-price assertion, together with the `)` that used to close its own testing, became part of testing "tags-mode accepts vectors and lists".
- **Intended:** a separate `(testing "max-price is inclusive" …)`.
- **Tool result:** "2 failures, 0 errors in 1 of 76 tests (newly failing: search-test)". Both failures are wrong expected values in the agent's new assertions (quoted symbols, strings); none is about the structure.
- **Next turns:**
  - t27: an exact-text edit missed ("Could not find the exact text").
  - t28: the agent read the file.
  - t29: "The auto-fix messed up the structure: the max-price test line ended up getting merged into my block." It rewrote the block and restored `(testing "max-price is inclusive"`.
- **Turns until the intended structure:** 3 (t29).
- **Final diff:** the wrong structure is not there. Diff lines 158-159 contain the restored testing.
- **Run:** passed.

### #16 auto sf-02-discount-type r1, turn 31, bash, test/shop/scratch_check_test.clj, lines 2/3/4/58: added `))`, removed `)`, removed `)`, removed `)`
- **Before:** generated with shell `echo`/`tail`/`sed`:
  ```
  1| (ns shop.scratch-check-test
  2|   (:require [clojure.test :refer [deftest is]]
  3| (defn eur [a] (money/money a :EUR))
  4|             '[shop.test-support :as support]))
  …
  58| )
  ```
- **After:**
  ```
  2|   (:require [clojure.test :refer [deftest is]]))
  3| (defn eur [a] (money/money a :EUR)
  4|             '[shop.test-support :as support])
  58|
  ```
  The ns is closed on line 2, and the quoted require vector became a second body form of `defn eur`.
- **Intended:** a ns form requiring test-support (and money), followed by a top-level `defn eur`. That cannot be reached by changing closers at line ends.
- **Tool result:**
  - clj-kondo: "3:16 error: Unresolved namespace money", plus two warnings about unused clojure.test refers;
  - "(The command above ran before this fix…)";
  - load error "Syntax error compiling at (shop/scratch_check_test.clj:3:15). No such namespace: money".
- **Next turns:** t32 rewrote the whole file with a heredoc, with a correct ns and requires.
- **Turns until the intended structure:** 1.
- **Final diff:** the scratch file is not in the final diff.
- **Run:** passed.

### #33 auto-repl+map sf-08-tags-500 r1, turn 27, edit test/shop/http_test.clj, line 74: removed `}`; line 75: removed `))`
- **What the edit did:** oldText `    (testing "a single product"\n      (is (= {:sku "TEA-100"` was replaced by `    (testing "a single product"`, deleting the assertion header.
- **Before:**
  ```
  74|               :tax-class "reduced"}
  75|              (:body (GET app "/products/TEA-100"))))
  ```
- **After:**
  ```
  74|               :tax-class "reduced"
  75|              (:body (GET app "/products/TEA-100"))
  ```
  The map entries became bare forms in the body of the testing.
- **Intended:** to insert a new testing block. The agent said so at t28: "Oops, that was a bad edit — I intended to insert a new testing block, not delete."
- **Tool result:** "all 76 pass (373 assertions)". The previous run in this trace had 374, so one assertion vanished silently, with no lint or test signal.
- **Next turns:**
  - t28: the agent read lines 60-81.
  - t29: it rewrote the block, restoring `(is (= {:sku "TEA-100" … :tax-class "reduced"}` and adding the new tag testing ("1 failure", a value).
  - t30: "all 76 pass (378 assertions)".
- **Turns until the intended structure:** 2 (t29).
- **Final diff:** the wrong structure is not there. Diff lines 108-110 show the restored assertion.
- **Run:** passed.

### #37 auto-repl+map sf-04-reserve-race r1, turn 34, edit test/shop/orders_test.clj, line 98: added `)`
- **Before:**
  ```
  97|                                        [:failed (:type (ex-data e))])))))
  98|                        (range 24))]
  ```
  `(range 24)` is at col 23, deeper than `(fn [_]` at col 21. Line 97 closes catch, try, .add, fn [] and Thread. (5) but not fn [_].
- **After:** `98|                        (range 24)))]`. `(range 24)` stays inside `fn [_]`, and `map` gets a single argument, so `threads` becomes a transducer.
- **Intended (agent, t35):**
  ```
          threads (map (fn [_]
                         (Thread.
                          (fn []
                            ...)))
                       (range 24))]
  ```
- **Tool result:** "0 failures, 1 error in 1 of 78 tests (newly failing: flash-sale-test) … java.lang.IllegalArgumentException: Don't know how to create ISeq from: clojure.core$map$fn__5952 … (orders_test.clj:99)".
- **Next turns:**
  - t35: "The auto-correction added `)` on line 98, breaking it." The agent read the file.
  - t36: it moved `(range 24)` to col 21 and removed the extra `)`; repair #38 then added the 6th `)` on line 97, which is right; "all 78 pass".
  - t37-38: it confirmed: "The code is correct now."
- **Turns until the intended structure:** 2 (t36).
- **Final diff:** the wrong structure is not there. Diff line 136: `                     (range 24))]`.
- **Run:** passed.

### #50 auto sf-10-schema-region r1, turn 12, edit src/shop/schema.clj, line 42: removed `)`
- **What the edit did:** the oldText covered `(def Cart …]])` plus the next line `(defn- keywordize-discount-type`; the newText dropped that header.
- **Before:**
  ```
  42|    [:items [:map-of Sku Quantity]]])
  43|   [discount]
  ```
- **After:** `42|    [:items [:map-of Sku Quantity]]]`. `def Cart` now swallows `[discount]` and the `cond->` body of the old defn.
- **Intended:** `def Cart` closed on line 42, followed by the unchanged `(defn- keywordize-discount-type [discount] …)`.
- **Tool result:**
  - clj-kondo: "39:1 error: Too many arguments to def", "39:1 error: clojure.core/def is called with 5 args but expects 1, 2 or 3", "43:4 error: Unresolved symbol: discount", "51:25 error: Unresolved symbol: keywordize-discount-type";
  - load error "Syntax error compiling def at (shop/schema.clj:39:1). Too many arguments to def".
- **Next turns:**
  - t13: "Damn, that edit was wrong — I accidentally deleted the beginning part of the discount function." The agent read the file.
  - t14: it restored `]])` and the defn header.
- **Turns until the intended structure:** 2 (t14).
- **Final diff:** the wrong structure is not there. Diff line 90 has `(defn- keywordize-discount-type` as an unchanged context line.
- **Run:** passed.

### #63 auto-repl+map sf-16-simplify-allocate r1, turn 28, clj_eval (no file), line 1: removed `)`
- **Sent:** `[= (capture old-allocate (money/money 100 :EUR) []) (capture money/allocate (money/money 100 :EUR) []))]`
- **Evaluated (reproduced with formwork):** `[= (capture old-allocate (money/money 100 :EUR) []) (capture money/allocate (money/money 100 :EUR) [])]`
- **Intended:** `[(= (capture …) (capture …))]`, an equality check of old against new. The surplus `)` is the closer of the missing `(=`.
- **Result:** `=> [#object[clojure.core$_EQ_ …] [:err "Ratios must add up to a positive number" {…}] [:err "Ratios must add up to a positive number" {…}]]`, so the function object `=` was returned and no comparison ran.
- **Next turns:** t29: "Wait, the first line got 'corrected' due to unbalanced parentheses, but the result seems fine. Empty ratios: both throw identical errors." The agent compared the two printed values by eye and never re-ran the `=`.
- **Turns until the intended structure:** never; not needed, because the information was read off the printout.
- **Final diff:** eval only, so not in the diff.
- **Run:** passed.

### #66 auto sf-08-tags-500 r2, turn 24, edit test/shop/http_test.clj, line 167: removed `)`
- **What the edit did:** the oldText was `(deftest order-failures-test\n  (let [app (http/app (support/test-system))]` and the newText was `(deftest order-failures-test`, so the let line was deleted.
- **Before:** `167|              (:body (GET app "/nope")))))))`.
- **After:** `167|              (:body (GET app "/nope"))))))`. The let's `)` was removed instead of the let being restored.
- **Intended:** to keep the let. The agent said "I accidentally deleted a line" at t25.
- **Tool result:** clj-kondo "156:28 error: Unresolved symbol: app"; load error "Unable to resolve symbol: app in this context".
- **Next turns:** t25 restored the let line; repair #67 then re-added the `)`, which is right, and "all 76 pass (380 assertions)".
- **Turns until the intended structure:** 1 (t25).
- **Final diff:** the wrong structure is not there; the final diff has no hunk at "/nope", so that code is unchanged from the base.
- **Run:** passed.

**Summary of the WRONG cases:** no wrong structure reached a final diff, and all 8 runs passed. The intended structure was back after 1-3 turns, except #63, which was never needed. 7 of the 8 were noticed by the agent from its own reading or from a lint/test signal. The exception is #63, where the agent accepted a wrong evaluation. #33 had no signal at all: the tests stayed green with one assertion fewer, and the agent noticed only because it re-read its edit.

Some RIGHT repairs still cost turns because the agent distrusted them:
- **#68, #69, #71, #72, #73 (auto-repl/sf-06/r2):** the agent believed an ns docstring needs `")`. It put the `)` back four times (t7, t25, t26, t30) and only conceded at t34: "The auto-fix was actually correct, and the version I manually added was the broken one."
- **#20 and #78:** the agent blamed the repair for errors that were in its own code.
- **#4 and #5:** the agent thought the deftest needed another `)` and added a surplus, which was removed again.
- **#58 and #59:** the agent removed a needed `)`, which was restored.

## 5. Where the audit script disagrees with the traces

1. **clj_eval repairs (15) are printed without context or change, and their status is always n/a.** The script looks for `\((line \d+: .*?), counted from`, but the notes read `;; note: unbalanced delimiters in the code were fixed before evaluation (line 3: added `]`)`, with no "counted from". So the change is printed as "new code repaired" and counted as "?" in "repairs by change" (the 15 "?"). The real changes:
   - #6, #60, #78: added `]`
   - #7: line 24 removed `}`, added `}`
   - #19: line 10 removed `)`, added `)`
   - #20: line 9 removed `)`, added `)`
   - #36: line 42 added `)`
   - #40, #41, #42: removed `]`, added `)`
   - #48: line 6 removed `)`; line 7 removed `)`; line 10 added `)`
   - #55, #56, #57: added `)`
   - #63: line 1 removed `)`
2. **"kept" is a substring test, so it does not mean the repair survived.** It checks `t.strip() in final`, and a line with fewer trailing closers is a substring of the same line with more. Both WRONG repairs it calls "kept" only look that way:
   - **#66:** `(:body (GET app "/nope"))))))` is a prefix of the restored `…"/nope")))))))`.
   - **#33:** the stripped lines `:tax-class "reduced"` and `(:body (GET app "/products/TEA-100"))` occur inside the restored text.
3. **"rewritten" does not mean the repair was wrong.** 7 RIGHT repairs are labelled "rewritten" (#3, #10, #31, #45, #47, #64, #69) because the agent later changed those lines for other reasons, such as expected values or restructuring. 4 WRONG ones are labelled "rewritten" (#13, #14, #37, #50). #16 and #63 are WRONG and labelled n/a.
4. **"run FAILED" for #9 is unrelated to the repair.** The run hit a compute-timeout, and the hidden tests failed because reserve-all! was not fixed. The repaired line is correct and is in the final diff.
5. **"next tests" ignores the test results attached to the repair's own tool result** ("Tests were run automatically after your changes: …"). It reports the next separate test command instead, which can be turns later and unrelated:
   - **#11:** shows "fail (1F 0E)" from a t11 run whose failure is a lazy-seq assertion, not the repair.
   - **#44, #10:** "no summary".
   - **#9:** "-".
6. **The repair is attributed to the last edit of a turn, even when an earlier edit in that turn caused it.**
   - **#17:** the repaired line 190 was not touched by the logged edit (`:zero-land`→`:zero`).
   - **#58:** the repaired line 25 came from the turn's first edit (the multiply-test), not the logged allocate-test edit.

   The "before" context (pre-text) is right, but the edit the script shows with it is not the one that produced the line. Formwork evidently checks once after the last edit of a turn.
7. **Stale oldText edits can leave a stray closer.** In #4 and #47 the surplus `)` was not typed in the newText; it was left behind because the oldText matched only a prefix of a line. The script cannot show this. More generally, the script's context is the file after the edit, so it cannot tell which closers the agent actually typed.
8. **The follow-up counts check out.** "3 next: exact-text edit that MISSED" refers to #10 (t9), #14 (t27) and #70 (t19).

Files:
- /tmp/repair-audit-e17/audit.txt — script output
- /tmp/repair-audit-e17/analysis.txt — per-line required-closer analysis
- /tmp/repair-audit-e17/rep/ — clj_eval code and formwork's repaired output
- /tmp/repair-audit-e17/bin/ — helper scripts, including verdicts.py
