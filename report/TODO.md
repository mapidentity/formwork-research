# Report: open items before the final build (state of 18:50)

State of the work, for whoever continues: the experiments run unattended (`bench/scripts/programme.sh`,
log `results/logs/programme.log`): E17, E18, E11 and E16 are complete; E13 (Pi) is running, then E14, E20;
nothing is started after 21:00. Tables are regenerated when the programme ends (`bench/scripts/analyze_all.sh`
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
- 7.6 (E11): reading, with every `paren_repair` call read; 9.1 cells A, 9.3, 7.4 row, summary item 5, 11.1
  questions 5 and 7.
- 7.3 (E16): reading, with the pooled table and all 13 failures; 8.6, 10.4, 11.1 question 8, 11.3 row 11, summary
  item 6, 12.1 collision count.
- Four independent number checks applied (journal 15:54, 16:5x, 17:31, 18:23); a fifth, of the E11 and E16 text
  and of the corrections of the fourth, was started at 18:48 — its findings must be re-derived before the text
  is changed.

Waiting for results:

- 7.6 (E13): reading; 5.8 Pi row; the rest of summary item 5.
- 7.3 (E20): table and reading by the rule fixed in advance; 11.1 question 8.
- 7.5 (E14): reading and the sentence on the style linter; 5.8 idiom row; 11.3 row 9.

Final assembly:

- 00 summary: "What was measured" status sentence (`python3 bench/scripts/totals.py --md` for the totals), delete
  the version note; 11: remove the draft marker and the note above the hypotheses table.
- Appendix C against the generated status tables.
- `/workspace/README.md`: state of the report.
- `sh report/build.sh --strict`; `bb test` in `formwork/` (after the experiments, it is CPU-heavy); results
  committed after a key check; proxy (8089) and Pi stub (8097) stopped (`bash bench/scripts/model_proxy.sh stop`);
  report sent to the user.
- Not independently checked, to be stated if it stays so: Sections 5, 6, 10, the appendices, the two
  embedding rows of 7.9, and whatever is written after the fifth check (E13, E14, E20).

`bench/scripts/tmp_private.sh` must be running during any agent experiment (journal 16:13).
