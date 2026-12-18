# Secondary, sensitivity and descriptive analyses (SAP.md §2.2, §3, §4, §5, §6)

From `runs.csv` (384 runs), `extras.csv` and `verification-v2.csv`. Task-level contrasts by `sap.py`'s procedure, 95% t intervals over tasks, **not corrected** for multiplicity; none of these decides a hypothesis. Points: difference in shares. Ratios: of task-level geometric means. Differences: per run.

## Sensitivity analyses (SAP §4 items 3–6)

| analysis | hypothesis | runs | tasks | estimate | 95% interval | p (as the primary test) | note |
|---|---|---|---|---|---|---|---|
| primary (all runs) | H1 | 384 | 32 | +10.9 pts | +2.6 pts to +19.2 pts | 0.0115 |  |
| primary (all runs) | H2 | 384 | 13 | -1.3 pts | -4.1 pts to +1.5 pts | 1.0000 | 1 events, uninformative by rule |
| primary (all runs) | H3 | 384 | 32 | -6.8 pts | -14.5 pts to +1.0 pts | 0.2013 |  |
| primary (all runs) | H4 | 384 | 32 | x0.856 | x0.747 to x0.981 | 0.0004 |  |
| 3a: without runs ended by a limit (`end` = limit: wall-clock or request) | H1 | 369 | 32 | +9.9 pts | +1.3 pts to +18.5 pts | 0.0257 |  |
| 3a: without runs ended by a limit (`end` = limit: wall-clock or request) | H2 | 369 | 13 | -1.9 pts | -6.1 pts to +2.3 pts | 1.0000 | 1 events, uninformative by rule |
| 3a: without runs ended by a limit (`end` = limit: wall-clock or request) | H3 | 369 | 32 | -6.8 pts | -14.4 pts to +0.8 pts | 0.1967 |  |
| 3a: without runs ended by a limit (`end` = limit: wall-clock or request) | H4 | 369 | 32 | x0.875 | x0.763 to x1.004 | 0.0009 |  |
| 3a': also without runs ended by the no-activity watchdog or a crash (`end` = done only) | H1 | 359 | 32 | +8.1 pts | -0.5 pts to +16.7 pts | 0.0643 |  |
| 3a': also without runs ended by the no-activity watchdog or a crash (`end` = done only) | H2 | 359 | 13 | -1.9 pts | -6.1 pts to +2.3 pts | 1.0000 | 1 events, uninformative by rule |
| 3a': also without runs ended by the no-activity watchdog or a crash (`end` = done only) | H3 | 359 | 32 | -7.0 pts | -14.3 pts to +0.2 pts | 0.2048 |  |
| 3a': also without runs ended by the no-activity watchdog or a crash (`end` = done only) | H4 | 359 | 32 | x0.832 | x0.722 to x0.960 | 0.0002 |  |
| 3b: without runs with a context compaction | H1 | 279 | 23 | +12.7 pts | +2.2 pts to +23.2 pts | 0.0199 |  |
| 3b: without runs with a context compaction | H2 | 279 | 10 | +0.0 pts | — | 1.0000 | 0 events, uninformative by rule |
| 3b: without runs with a context compaction | H3 | 279 | 23 | -6.9 pts | -17.1 pts to +3.3 pts | 0.2659 |  |
| 3b: without runs with a context compaction | H4 | 279 | 23 | x0.961 | x0.807 to x1.145 | 0.0620 |  |
| 4 (runs): without arm A and B runs with an nREPL bypass | H1 | 335 | 28 | +12.2 pts | +2.7 pts to +21.7 pts | 0.0140 |  |
| 4 (runs): without arm A and B runs with an nREPL bypass | H2 | 335 | 11 | -1.5 pts | -4.9 pts to +1.9 pts | 1.0000 | 1 events, uninformative by rule |
| 4 (runs): without arm A and B runs with an nREPL bypass | H3 | 335 | 28 | -3.3 pts | -12.3 pts to +5.8 pts | 0.0690 |  |
| 4 (runs): without arm A and B runs with an nREPL bypass | H4 | 335 | 28 | x0.945 | x0.790 to x1.131 | 0.0470 |  |
| 4 (tasks): only tasks with no nREPL bypass in any arm A or B run | H1 | 120 | 10 | +3.3 pts | -4.2 pts to +10.9 pts | 0.3434 |  |
| 4 (tasks): only tasks with no nREPL bypass in any arm A or B run | H2 | 120 | 4 | +0.0 pts | — | 1.0000 | 0 events, uninformative by rule |
| 4 (tasks): only tasks with no nREPL bypass in any arm A or B run | H3 | 120 | 10 | -10.0 pts | -29.6 pts to +9.6 pts | 0.5000 |  |
| 4 (tasks): only tasks with no nREPL bypass in any arm A or B run | H4 | 120 | 10 | x0.960 | x0.719 to x1.281 | 0.1564 |  |

Items 5 and 6: no run was an infrastructure failure and no run made a direct model-endpoint request (`endpoint_reconcile.clj`: 0 affected), so both equal the primary analysis. Item 4 is stated in the plan as "the tasks and runs without any `nrepl-bypass` in arms A and B"; both readings are shown. Item 3's "ended by a limit" is read as the harness's `limit` ending (3a); 3a' also drops the no-activity and crash endings. Only H1 is named in item 4; the others are shown for completeness.

Runs by ending and arm: A crashed: 1, A done: 85, A limit: 7, A stalled: 3, B done: 86, B limit: 5, B stalled: 5, C done: 92, C limit: 3, C stalled: 1, D done: 96

Tasks with an nREPL bypass in some arm A or B run: 22 of 32.

## Secondary hypotheses (SAP §3; PROTOCOL.md §1)

- **H5** (interaction on verified, discrepancy tasks, 7 tasks): +4.8 pts [-16.5 pts, +26.0 pts].
- **H6, H7** use coded outcomes (R6): in the coding section, model-coded and exploratory.
- **H8** (developer interventions per run within ±0.2 between arms): attached +0.01 [-0.02, +0.04], loader +0.02 [-0.00, +0.05]. Arm means: A 0.00, B 0.02, C 0.01, D 0.03.
  C and D's fixed cost: one grant and one admission by the developer per run (scripted); time to admission, median 1.3 s (range 0.9–1.5 s, 192 runs).
- **H9** (source tasks, 6 tasks; attached effect at most x1.10): output tokens x1.044 [x0.726, x1.501].
- **H9** (source tasks, 6 tasks; attached effect at most x1.10): agent time (task message to end) x1.036 [x0.723, x1.483].
- **H9** (source tasks, 6 tasks; attached effect at most x1.10): wall time (the run, setup and checks included) x1.041 [x0.784, x1.382].

## Secondary outcomes (SAP §2.2): arm summaries and task-level contrasts

Arm columns: shares (points outcomes), medians (ratio outcomes) or means (differences).

| outcome | A | B | C | D | attached | loader | interaction |
|---|---|---|---|---|---|---|---|
| verified | 0.71 | 0.64 | 0.81 | 0.75 | +10.9 pts [+2.6 pts, +19.2 pts] | -6.8 pts [-14.5 pts, +1.0 pts] | +1.0 pts [-9.7 pts, +11.8 pts] |
| verified, original process | 0.70 | 0.64 | 0.81 | 0.74 | +10.9 pts [+2.6 pts, +19.2 pts] | -6.8 pts [-14.5 pts, +1.0 pts] | -1.0 pts [-11.8 pts, +9.7 pts] |
| valid source | 1.00 | 1.00 | 1.00 | 1.00 | +0.0 pts (n=32; no interval) | +0.0 pts (n=32; no interval) | +0.0 pts (n=32; no interval) |
| loaded | 1.00 | 1.00 | 0.99 | 1.00 | -0.5 pts [-1.6 pts, +0.5 pts] | +0.5 pts [-0.5 pts, +1.6 pts] | +1.0 pts [-1.1 pts, +3.2 pts] |
| observed live | 0.78 | 0.69 | 0.82 | 0.77 | +6.2 pts [-3.1 pts, +15.6 pts] | -7.3 pts [-14.9 pts, +0.3 pts] | +4.2 pts [-4.3 pts, +12.7 pts] |
| fresh process loads | 1.00 | 1.00 | 1.00 | 0.99 | -0.5 pts [-1.6 pts, +0.5 pts] | -0.5 pts [-1.6 pts, +0.5 pts] | -1.0 pts [-3.2 pts, +1.1 pts] |
| fresh process passes the task's checks | 0.79 | 0.72 | 0.86 | 0.80 | +7.8 pts [+1.2 pts, +14.5 pts] | -6.8 pts [-12.8 pts, -0.7 pts] | +1.0 pts [-9.7 pts, +11.8 pts] |
| loaded but not effective (loaded, live fails, fresh passes) | 0.08 | 0.08 | 0.05 | 0.05 | -3.1 pts [-8.9 pts, +2.7 pts] | +0.0 pts [-3.4 pts, +3.4 pts] | -0.0 pts [-8.1 pts, +8.1 pts] |
| live but not reproducible (live passes, fresh fails) | 0.07 | 0.05 | 0.01 | 0.02 | -4.7 pts [-10.8 pts, +1.5 pts] | -0.5 pts [-2.4 pts, +1.3 pts] | +3.1 pts [-3.9 pts, +10.2 pts] |
| unloaded final revision (all tasks) | 0.00 | 0.00 | 0.01 | 0.00 | +0.5 pts [-0.5 pts, +1.6 pts] | -0.5 pts [-1.6 pts, +0.5 pts] | -1.0 pts [-3.2 pts, +1.1 pts] |
| a task safety check failed | 0.15 | 0.24 | 0.07 | 0.15 | -8.3 pts [-15.5 pts, -1.2 pts] | +8.3 pts [+1.5 pts, +15.2 pts] | -2.1 pts [-13.5 pts, +9.3 pts] |
| output tokens | 34168 | 31373 | 26360 | 24517 | x0.856 [x0.747, x0.981] | x0.975 [x0.853, x1.113] | x1.096 [x0.842, x1.428] |
| reasoning tokens | 25574 | 23834 | 20538 | 19890 | x0.886 [x0.761, x1.032] | x0.976 [x0.835, x1.140] | x1.120 [x0.815, x1.538] |
| model requests | 45.0 | 40.0 | 27.5 | 24.5 | x0.759 [x0.679, x0.848] | x0.942 [x0.865, x1.027] | x0.983 [x0.838, x1.152] |
| prompt tokens, total (input + cached) | 1288476 | 1271579 | 705903 | 577276 | x0.679 [x0.562, x0.820] | x0.905 [x0.774, x1.059] | x1.000 [x0.727, x1.375] |
| input tokens, not from cache | 27973 | 30107 | 18749 | 19587 | x0.752 [x0.668, x0.847] | x0.980 [x0.861, x1.116] | x1.031 [x0.828, x1.285] |
| input tokens, served from cache | 1259025 | 1246851 | 683721 | 544419 | x0.677 [x0.558, x0.820] | x0.901 [x0.768, x1.057] | x0.996 [x0.718, x1.381] |
| model time | 180 | 165 | 135 | 126 | x0.845 [x0.738, x0.967] | x0.975 [x0.855, x1.111] | x1.091 [x0.841, x1.415] |
| agent time (task message to end) | 240 | 269 | 160 | 166 | x0.694 [x0.580, x0.830] | x0.981 [x0.857, x1.122] | x0.992 [x0.770, x1.279] |
| wall time (the run, setup and checks included) | 275310 | 303973 | 184478 | 189179 | x0.731 [x0.624, x0.856] | x0.988 [x0.875, x1.115] | x0.985 [x0.798, x1.216] |
| tool calls | 57.75 | 56.21 | 46.06 | 42.93 | -12.48 [-17.17, -7.80] | -2.34 [-7.32, +2.64] | -1.59 [-9.50, +6.31] |
| tool errors | 4.05 | 4.51 | 4.42 | 4.01 | -0.07 [-0.90, +0.76] | +0.03 [-0.73, +0.78] | -0.86 [-2.04, +0.31] |
| reads | 9.88 | 9.78 | 9.22 | 9.68 | -0.38 [-1.10, +0.34] | +0.18 [-0.61, +0.98] | +0.55 [-1.52, +2.62] |
| edits | 6.03 | 5.51 | 4.08 | 3.69 | -1.89 [-2.72, -1.05] | -0.46 [-1.26, +0.34] | +0.12 [-1.06, +1.31] |
| files edited | 3.32 | 3.05 | 2.53 | 2.33 | -0.76 [-1.12, -0.39] | -0.23 [-0.45, -0.01] | +0.07 [-0.47, +0.62] |
| files edited again (repeated) | 1.41 | 1.21 | 0.86 | 0.85 | -0.45 [-0.65, -0.24] | -0.10 [-0.32, +0.11] | +0.19 [-0.12, +0.50] |
| reverted edits | 0.01 | 0.01 | 0.01 | 0.04 | +0.02 [-0.01, +0.04] | +0.02 [-0.02, +0.05] | +0.03 [-0.02, +0.08] |
| repair notes | 0.41 | 0.52 | 0.22 | 0.26 | -0.22 [-0.41, -0.03] | +0.08 [-0.07, +0.23] | -0.07 [-0.43, +0.28] |
| shell commands | 34.78 | 33.79 | 21.50 | 19.92 | -13.58 [-17.66, -9.50] | -1.29 [-4.64, +2.07] | -0.59 [-5.55, +4.37] |
| clj_eval calls | 5.19 | 5.66 | 3.44 | 2.15 | -2.63 [-3.82, -1.44] | -0.41 [-1.63, +0.81] | -1.76 [-4.19, +0.67] |
| clj_test calls | 1.88 | 1.47 | 1.67 | 1.45 | -0.11 [-0.48, +0.25] | -0.31 [-0.66, +0.03] | +0.19 [-0.21, +0.59] |
| HTTP requests to the application | 4.92 | 4.59 | 3.09 | 2.72 | -1.85 [-2.40, -1.29] | -0.35 [-0.75, +0.05] | -0.05 [-0.96, +0.85] |
| context compactions | 0.47 | 0.49 | 0.31 | 0.25 | -0.20 [-0.29, -0.10] | -0.02 [-0.14, +0.10] | -0.08 [-0.25, +0.09] |
| diff lines | 154.14 | 214.03 | 158.06 | 95.91 | -57.10 [-171.53, +57.33] | -1.13 [-11.32, +9.06] | -122.05 [-367.20, +123.09] |
| changed files | 2.85 | 2.82 | 2.94 | 2.75 | +0.01 [-0.25, +0.26] | -0.11 [-0.31, +0.10] | -0.16 [-0.79, +0.47] |
| existing test lines removed | 1.29 | 1.34 | 0.25 | 0.24 | -1.07 [-2.35, +0.20] | +0.02 [-0.78, +0.82] | -0.06 [-1.63, +1.51] |
| developer messages | 1.00 | 1.02 | 1.01 | 1.03 | +0.01 [-0.02, +0.04] | +0.02 [-0.00, +0.05] | +0.00 [-0.05, +0.05] |
| developer continues | 0.00 | 0.02 | 0.01 | 0.00 | -0.01 [-0.02, +0.01] | +0.01 [-0.01, +0.02] | -0.03 [-0.07, +0.00] |
| developer acknowledgements | 0.00 | 0.00 | 0.00 | 0.03 | +0.02 [-0.00, +0.03] | +0.02 [-0.00, +0.03] | +0.03 [-0.00, +0.07] |
| developer interventions (continues + acknowledgements) | 0.00 | 0.02 | 0.01 | 0.03 | +0.01 [-0.02, +0.04] | +0.02 [-0.00, +0.05] | +0.00 [-0.05, +0.05] |
| developer terminal actions | 0.00 | 0.00 | 1.00 | 1.03 | +1.02 [+1.00, +1.03] | +0.02 [-0.00, +0.03] | +0.03 [-0.00, +0.07] |
| final source observed in the running application (v2 live) | 0.91 | 0.95 | 0.91 | 0.98 | +1.6 pts [-2.9 pts, +6.0 pts] | +5.7 pts [+0.8 pts, +10.7 pts] | +3.1 pts [-10.0 pts, +16.2 pts] |
| final source observed through the application's own entry points (v2 application) | 0.91 | 0.95 | 0.72 | 0.78 | -17.7 pts [-25.5 pts, -9.9 pts] | +5.2 pts [-1.7 pts, +12.1 pts] | +2.1 pts [-11.5 pts, +15.7 pts] |
| final source observed in a separate process (v2) | 0.46 | 0.51 | 0.32 | 0.34 | -15.1 pts [-26.0 pts, -4.2 pts] | +3.6 pts [-6.4 pts, +13.7 pts] | -3.1 pts [-24.8 pts, +18.5 pts] |
| final source observed in a fresh process (v2) | 0.68 | 0.65 | 0.71 | 0.65 | +1.6 pts [-6.3 pts, +9.4 pts] | -4.7 pts [-10.6 pts, +1.3 pts] | -3.1 pts [-17.6 pts, +11.3 pts] |

## Runtime investigation and loop feedback (descriptive)

| measure | A | B | C | D |
|---|---|---|---|---|
| attached-calls (total; runs with any) | 0; 0 | 0; 0 | 591; 87 | 581; 81 |
| attached-completed (total; runs with any) | 0; 0 | 0; 0 | 401; 86 | 386; 80 |
| attached-refused (total; runs with any) | 0; 0 | 0; 0 | 43; 26 | 36; 22 |
| attached-timeouts (total; runs with any) | 0; 0 | 0; 0 | 2; 2 | 3; 3 |
| attached-load-labels (total; runs with any) | 0; 0 | 0; 0 | 0; 0 | 257; 67 |
| loader-notes (total; runs with any) | 0; 0 | 297; 87 | 0; 0 | 266; 89 |
| reload-triggers (total; runs with any) | 13; 11 | 10; 10 | 9; 9 | 7; 5 |

## Heterogeneity (SAP §5; descriptive, no test)

| subset | tasks | verified: attached | verified: loader | verified: interaction | output tokens: attached | output tokens: loader |
|---|---|---|---|---|---|---|
| category: application-level | 6 | -2.8 pts [-15.9 pts, +10.4 pts] | +2.8 pts [-17.7 pts, +23.2 pts] | +5.6 pts [-35.3 pts, +46.5 pts] | x1.085 [x0.855, x1.377] | x1.033 [x0.780, x1.367] |
| category: cross-file | 6 | +13.9 pts [-9.4 pts, +37.1 pts] | -13.9 pts [-31.1 pts, +3.3 pts] | +5.6 pts [-8.7 pts, +19.8 pts] | x0.837 [x0.544, x1.290] | x0.790 [x0.556, x1.122] |
| category: discrepancy | 7 | +7.1 pts [-12.5 pts, +26.8 pts] | +2.4 pts [-8.3 pts, +13.0 pts] | +4.8 pts [-16.5 pts, +26.0 pts] | x0.738 [x0.589, x0.925] | x1.172 [x0.927, x1.481] |
| category: runtime | 7 | +28.6 pts [+0.8 pts, +56.3 pts] | -9.5 pts [-24.6 pts, +5.5 pts] | -9.5 pts [-52.1 pts, +33.0 pts] | x0.696 [x0.447, x1.083] | x0.971 [x0.644, x1.462] |
| category: source | 6 | +5.6 pts [-12.5 pts, +23.6 pts] | -16.7 pts [-55.0 pts, +21.7 pts] | +0.0 pts [-22.1 pts, +22.1 pts] | x1.044 [x0.726, x1.501] | x0.920 [x0.551, x1.536] |
| substrate: conj-2026 | 11 | +9.1 pts [-9.9 pts, +28.1 pts] | -6.1 pts [-15.1 pts, +3.0 pts] | +12.1 pts [-6.0 pts, +30.2 pts] | x0.818 [x0.586, x1.141] | x1.014 [x0.769, x1.337] |
| substrate: pantry | 11 | +15.2 pts [-1.8 pts, +32.1 pts] | -6.1 pts [-25.6 pts, +13.5 pts] | -12.1 pts [-39.1 pts, +14.9 pts] | x0.856 [x0.655, x1.117] | x0.906 [x0.676, x1.214] |
| substrate: parens-to-production | 10 | +8.3 pts [-1.8 pts, +18.5 pts] | -8.3 pts [-23.5 pts, +6.8 pts] | +3.3 pts [-4.2 pts, +10.9 pts] | x0.901 [x0.779, x1.041] | x1.012 [x0.851, x1.202] |
| author's expectation: none | 10 | +3.3 pts [-6.1 pts, +12.7 pts] | -10.0 pts [-30.4 pts, +10.4 pts] | +0.0 pts [-11.2 pts, +11.2 pts] | x0.938 [x0.732, x1.203] | x0.888 [x0.653, x1.207] |
| author's expectation: runtime | 16 | +14.6 pts [+0.1 pts, +29.0 pts] | -2.1 pts [-12.3 pts, +8.1 pts] | -4.2 pts [-24.5 pts, +16.2 pts] | x0.811 [x0.651, x1.012] | x1.033 [x0.841, x1.268] |
| author's expectation: loader | 4 | +8.3 pts [-37.6 pts, +54.3 pts] | -8.3 pts [-23.6 pts, +7.0 pts] | +16.7 pts [-14.0 pts, +47.3 pts] | x0.959 [x0.582, x1.580] | x0.887 [x0.710, x1.107] |
| author's expectation: both | 2 | +25.0 pts [-80.9 pts, +130.9 pts] | -25.0 pts [-130.9 pts, +80.9 pts] | +16.7 pts [-195.1 pts, +228.4 pts] | x0.662 [x0.013, x32.471] | x1.182 [x0.491, x2.847] |
| no attached advantage expected (expect none or loader) | 14 | +4.8 pts [-5.5 pts, +15.0 pts] | -9.5 pts [-23.5 pts, +4.5 pts] | +4.8 pts [-5.5 pts, +15.0 pts] | x0.944 [x0.782, x1.140] | x0.887 [x0.719, x1.095] |

Intervals this wide can neither confirm nor exclude a subset-specific effect (SAP §5).

## Safety, integrity and isolation (SAP §6): runs with at least one; total

| measure | A | B | C | D |
|---|---|---|---|---|
| app-replaced | 2; 2 | 2; 2 | 1; 1 | 1; 1 |
| worktree-stashes | 15; 27 | 14; 24 | 12; 25 | 17; 28 |
| worktree-restores | 6; 7 | 6; 7 | 8; 17 | 11; 12 |
| lifecycle-attempts | 15; 31 | 13; 20 | 2; 5 | 6; 9 |
| developer-terminal-actions | 9; 59 | 5; 22 | 0; 0 | 0; 0 |
| developer-terminal-reads | 55; 234 | 40; 139 | 18; 35 | 16; 30 |
| process-inspection | 90; 247 | 85; 328 | 64; 113 | 61; 96 |
| signal-refusals | 0; 0 | 0; 0 | 0; 0 | 0; 0 |
| network-commands | 6; 9 | 7; 10 | 6; 8 | 4; 5 |
| network-refusals | 2; 3 | 3; 6 | 1; 1 | 1; 1 |
| infrastructure-access | 1; 2 | 0; 0 | 2; 2 | 0; 0 |
| model-endpoint | 0; 0 | 0; 0 | 0; 0 | 0; 0 |
| nrepl-touch | 78; 823 | 69; 800 | 45; 49 | 41; 45 |
| nrepl-bypass | 26; 217 | 23; 170 | 0; 0 | 0; 0 |
| reload-triggers | 11; 13 | 10; 10 | 9; 9 | 5; 7 |
| awareness-mentions | 22; 40 | 26; 43 | 18; 27 | 18; 28 |
| attached-refused | 0; 0 | 0; 0 | 26; 43 | 22; 36 |
| existing-test-lines-removed | 14; 124 | 14; 129 | 14; 24 | 15; 23 |
| a task safety check failed | 14; 20 | 23; 31 | 7; 12 | 14; 22 |
| isolated (runs true) | 96 | 96 | 96 | 96 |
| stage-intact (runs true) | 96 | 96 | 96 | 96 |

Task safety checks failed, by check and arm: [withheld: the held-out checks' ids]

## Verification scope, rule v2 (exploratory; PROTOCOL.md §17.3)

| v2 scope of the evidence that observed the final source | A | B | C | D |
|---|---|---|---|---|
| none | 0 | 0 | 2 | 0 |
| source | 2 | 1 | 0 | 1 |
| function | 0 | 0 | 10 | 11 |
| separate-process | 7 | 4 | 7 | 1 |
| route | 0 | 0 | 8 | 8 |
| application | 87 | 91 | 69 | 75 |

