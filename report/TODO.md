# Report: statements that depend on pending results (check before finalising)

- 02-subject: "the whole programme used about N million output tokens (Appendix A)" -> fill in.
- 03-method: configurations table lists auto/auto-repl/cmcp/pi/+map/@effort -> keep only what was run; held-out statement must be true (val/test never run before final evaluation).
- 05-design 5.1(1): "help the model has to decide to call is called inconsistently" -> cite tool-usage numbers from E08 (clj_test vs bash test runs; clj_replace_form usage share).
- 05-design 5.3: "the case did not cost runs" (wrap-without-reindent) -> verify in E08+ traces (:check-detail).
- 05-design 5.5: "exact-text edit lands most of the time (7.4)" -> E09 numbers; "one-page map (7.7)" -> only if the +map experiment is run; "after repair the reader-error rate left nothing for a grammar to win" -> E08 reader-repair turns.
- 05-design 5.4 examples: taken from real runs/scripts? stall example text is from scripted scenario (names from st-02 run) -> label as illustrative or replace by a real trace excerpt.
- Section 4 (baseline) to be written with pooled conv data (E02 + E08 conv).
- Section numbering: 7.2 repair accuracy, 7.4 edit interfaces, 7.6 Pi, 7.7 context/map, 8.2 wrong repair -> keep consistent.
- 10-specialization 10.2: "rare in the traces (Section 8)" (unknown functions, arities, namespaces) -> confirm with taxonomy.py numbers; "What remains after tooling is (a) requirement misses, (b) exploration/verification turns" -> confirm from E08/E17/E18 failures and phase shares; 10.4 "reasoning-effort setting is a larger lever than any adapter reported" -> only if E16 supports it, else delete; section refs 4.3 (semantics probe), 7.2, 7.3, 8.
- PROPOSAL: §8 table Qwen Code row -> fill from sub-agent report; §9 "Measured comparison" section name; §12 roadmap items marked [H] must match the report's hypotheses.
- 06-prior-art: cross-references "Section 7", "Sections 5.3 and 7" -> make precise once numbering is final.
- 05-design 5.3: blind-spot sentence in ⟨⟩ -> final count of repairs and dropped-opener cases from the full repair audit; 'wrap without re-indent' claim -> check nesting notes/repairs in the audit.
- 07-2-repair: 'The model's own errors' paragraph -> from journal 'Repair audit on real runs' + final audit over all experiments; re-read rate after repair vs base rate.
- 12-risks: 'silent when nothing is wrong: cost near zero (7.1)' -> note frequency and characters per run from events.py; E08 per-half check.
- Section 8/11/12: verification self-disable after an idle deadline hit (journal 13:46; 1 of 35 E08b runs so far) — count over all experiments; roadmap item "keep verification on after an idle deadline hit"; also `tail`-piped shell test runs that time out without output (count).
