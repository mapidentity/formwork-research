# Report: open items before the final build (state of 15:56)

State of the work, for whoever continues: the experiments run unattended (`bench/scripts/programme.sh`,
log `results/logs/programme.log`): E17 -> selection -> E18 -> E16 + E11 -> E13 -> E14 -> E20, nothing after
21:00. Tables are regenerated automatically when E17, E18 and the programme end (`results/tables/`).
For each experiment that has ended: read its tables, read every failed run (`python3 bench/scripts/failures.py
EXP`, then the traces), write the journal entry, fill the section named below. The held-out task texts
(`bench/tasks/storefront/sf-03, 05, 07, 09, 11, 14, 15, 17`) may be read only after E18 has ended.

Waiting for results:

- 7.7 (E17): results, map, clojure-mcp, failures, selection, reading. Then: 7.9 largest prompt; 5.5 wording on
  retrieval; 5.7 storefront numbers (map arm, `clj_eval` usage); 8.4, 8.9, 8.11, 8.12 (map row); 7.4 last-but-one
  table row; 9.1 cells; 11 (questions 1, 3, 7, 8, 10).
- 7.8 (E18): tasks table (task texts may be read only after the runs), results, failures, reading. Then 9.3, 11, 00.
- 7.3 (E16, E20) + context-effect paragraph (`results/tables/context-effect-*.txt`); 10.4 sentence on E16;
  11 question 8.
- 7.6 (E11, E13); 9.1 cells A; 11 question 5.
- 7.5 (E14).
- 7.4 format-token row: `bb scripts/format_tokens.clj` when the slot is idle.

Independent of results:

- 00 executive summary: written; replace its ⟨SUMMARY-…⟩ passages and delete the version note at the end.
- 02: "about N million" output tokens -> `python3 scripts/totals.py --md`; appendix A totals table.
- 11.3 open-hypotheses table; remove the draft marker in 11.
- Appendix C: statuses of E11, E13, E14, E16, E17, E18, E20.
- PROPOSAL: roadmap identical to 11.2; §9 section references (7.6, 7.7); §6 defaults follow the E17 selection;
  item "wrapped but not re-indented" replaced by what the repair audit found (opener errors, removed closers).
- Repairs of E17/E18: `python3 bench/scripts/repair_audit.py --show all e17-sf-dev` and read each against the
  model's text, as done for the standalone tasks (`results/repair-audit/`); brief for a reader in the journal.
- 07-1: selection paragraph cites 7.3 (E16) and 7.7 (E17) — check wording when both are final.
- Section 8/11/12: automatic verification that switched itself off after a slow run — count over all experiments.
- Journal entries owed: E17, E18, E16, E11, E13, E14, E20, format tokens.
- Final: `sh report/build.sh --strict`; `bb test` in formwork; results committed after a key check; proxy (8089)
  and Pi stub (8097) stopped; report sent to the user.

Done since the last list: number check of the main tables of 4, 7.1, 7.4 (journal 15:54); invented-name counts
re-read (4.3 row 5, 10.2); 5.8 prototypes table; 11.3 open hypotheses; proposal roadmap aligned.

Done before that: Pi extension naming (5.2); README worker advice; 7.2 and 5.3 from the repair audit;
E09b closed as incomplete (7.4, appendix C); §14 tool-interface table (7.4); hard cases of structural editing
(7.4); task coverage (3.1); stopping rules as applied (3.4); training objectives (10.2); patterns table (8.12);
appendix A commands.
