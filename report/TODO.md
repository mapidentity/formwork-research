# Report: statements that depend on pending results (check before finalising)

- 02-subject: "the whole programme used about N million output tokens (Appendix A)" -> fill in.
- 03-method: configurations table lists auto/auto-repl/cmcp/pi/+map/@effort -> keep only what was run; held-out statement must be true (val/test never run before final evaluation).
- 05-design 5.1(1): "help the model has to decide to call is called inconsistently" -> cite tool-usage numbers from E08 (clj_test vs bash test runs; clj_replace_form usage share).
- 05-design 5.3: "the case did not cost runs" (wrap-without-reindent) -> verify in E08+ traces (:check-detail).
- 05-design 5.5: "exact-text edit lands most of the time (7.4)" -> E09 numbers; "one-page map (7.7)" -> only if the +map experiment is run; "after repair the reader-error rate left nothing for a grammar to win" -> E08 reader-repair turns.
- 05-design 5.4 examples: taken from real runs/scripts? stall example text is from scripted scenario (names from st-02 run) -> label as illustrative or replace by a real trace excerpt.
- Section 4 (baseline) to be written with pooled conv data (E02 + E08 conv).
- Section numbering: 7.2 repair accuracy, 7.4 edit interfaces, 7.6 Pi, 7.7 context/map, 8.2 wrong repair -> keep consistent.
