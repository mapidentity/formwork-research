# Report: open items before the final build (state of 18:05)

State of the work, for whoever continues: the experiments run unattended (`bench/scripts/programme.sh`,
log `results/logs/programme.log`): E17 and E18 are complete; E16 + E11 are running side by side, then E13, E14,
E20; nothing is started after 21:00. Tables are regenerated when the programme ends (`bench/scripts/analyze_all.sh`
into `results/tables/`; run it by hand after an experiment ends if its reading is wanted earlier) and enter the
report through `{{table NAME}}` lines (`sh report/build.sh`). What is NOT automatic is every ⟨…⟩ still listed by
the build: the readings. For each experiment that has ended: read its tables, read every failed run
(`python3 bench/scripts/failures.py EXP`, then the traces), write the journal entry, fill the section named below.

Done:

- 7.7 (E17) and 7.8 (E18): complete, with the repairs of both read one by one (`results/repair-audit/`), the
  held-out verdict by the rule fixed in advance, every failed run read, and the bottom-line table (the checks alone
  against the baseline over the three task sets) at the end of 7.8.
- The held-out result changed the headline and was carried into the summary, 5.7, 7.2, 7.7, 8.11, 8.12, 9.1, 9.3,
  11.1 (questions 3 and 4), 11.2, 11.3, 12.1 and the proposal: fewer turns on unreadable files is found again;
  shorter or cheaper runs and a higher pass rate are not shown. Keep it that way in everything written later.
- Three independent number checks of earlier text (journal 15:54, 16:5x, 17:31); a fourth, of everything written
  from E18, was started at 18:03 — its findings must be re-derived before the text is changed.

Waiting for results:

- 7.6 (E11, E13): reading; 9.1 cells A; 7.4 row "⟨E11, E17⟩"; 5.8 Pi row; summary item 5; 12.1 collision count
  (`python3 bench/scripts/tmp_collisions.py e16-effort e11-cmcp-st`; E13 has no harness traces).
  Tool usage: `results/tables/e11-tool-usage.txt` (`scripts/tool_usage.py`).
- 7.3 (E16, E20): readings; 10.4 sentence on E16; 11.1 question 8; 11.3 row 11; summary item 6.
- 7.5 (E14): reading; 5.8 idiom row; 11.3 row 9.

Final assembly:

- 00 summary: "What was measured" status sentence (`python3 bench/scripts/totals.py --md` for the totals), delete
  the version note; 11: remove the draft marker and the note above the hypotheses table.
- Appendix C: rows E13 (one run per task), E14 (81 problems) against the generated status table.
- `/workspace/README.md`: state of the report.
- `sh report/build.sh --strict`; `bb test` in `formwork/` (after the experiments, it is CPU-heavy); results
  committed after a key check; proxy (8089) and Pi stub (8097) stopped (`bash bench/scripts/model_proxy.sh stop`);
  report sent to the user.
- Not independently checked, to be stated if it stays so: Sections 5, 6, 7.6, 10, the appendices, the two
  embedding rows of 7.9.

`bench/scripts/tmp_private.sh` must be running during any agent experiment (journal 16:13).
