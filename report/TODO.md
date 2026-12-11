# Report: state at the end of the work (19:52)

Nothing is open in the report: `sh report/build.sh --strict` passes (no ⟨…⟩ left). All experiments of the plan
have ended (`results/logs/programme.log`, "programme finished" 19:41); the tables under `results/tables/` were
regenerated after that (`bench/scripts/analyze_all.sh`).

Done since the state of 18:46:

- Fifth independent number check (E11 and E16 text) applied (journal 18:57).
- 7.6 (E13, Pi): reading, with all eight repairs and the one failure read; 5.8 Pi row; summary item 5; the
  definition of a passing run in 3.1 now says what the code does (a test file the run added counts).
- 7.5 (E14): reading against a control replicate of the plain request (journal 19:31 and 19:50); 5.8 idiom row;
  11.3 rows 9 and 18; the limitation on single-request results from different times of the day (12.1).
- 7.3 (E20): reading by the rule fixed in advance; 11.1 question 8.
- Summary: status sentence with the totals; version note removed; Section 11: draft marker removed.
- Appendix C and the status table; `bb test` in `formwork/` (20 tests, 187 assertions, 0 failures, 19:51).
- Proxy (8089), Pi stub (8097) and the helper loops stopped.

- Sixth independent number check (E13, E14 and E20 text, the new limitation, the totals) applied: no factual
  error in the readings, the request total corrected (13,002), ten wordings made exact (journal, last entry).

Not independently checked: Sections 5, 6, 10, the appendices, the two embedding rows of 7.9, and the corrections
of the sixth check themselves.

To reproduce a table: `cd bench && sh scripts/analyze_all.sh /workspace/results/tables`, then `sh report/build.sh`.
