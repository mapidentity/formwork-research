# Readiness for the confirmatory programme

Status: 2026-12-15, brief "Final research preparation" §13, deliverable 14. Labels:
[measured], [tested], [read], [judgment].

**Verdict: not ready to execute.** Of the 14 gates:
- **met:** 4, 5, 6 (with a finding, R10) and 10;
- **met for pantry and conj-2026:** 11, 12 and 14 (22 of the 32 held-out tasks sealed);
- **open on the owner:** 1 (R5), 2 (O10, R6), 8 (R1), 9 (R3) and 13 (R7);
- **open on work that gate 2 blocks:** 3 and 7, and the parens-to-production part of 11, 12 and 14.

Gate 2 holds most of the rest: parens-to-production cannot start an application until the host's
file-watch budget is freed, so its ten held-out tasks cannot be validated or sealed.

The brief approved design B provisionally. Execution needs a separate authorization from the
owner (R9) once every gate below is met. Nothing here starts the 384 runs.

## The gates

| # | gate (brief §13) | status | evidence | what closes it |
|---|---|---|---|---|
| 1 | O1 and O2 resolved, or residual risks explicitly accepted | **open: owner** | network filter built and tested (ISOLATION.md §8.2, §9); residuals listed (§8.3–§8.4) | the owner accepts the residuals or provides per-run containers (R5) |
| 2 | the inotify blocker resolved | **open: owner** | diagnosed exactly (ISOLATION.md §10.1); `watch_check.py agent160 2000` adds 0 watches [measured, 2026-12-14 21:50 and 23:45, 2026-12-15 07:43] | one of ISOLATION.md §10.2's actions (R6); then the check passes |
| 3 | all three substrates validate on the final apparatus | **2 of 3** | pantry and conj-2026: `loop-validate-h4`, calibration validations, the calibration batch itself (16 model runs), the held-out validations on 312b267 and once more on loop-harness-5 [tested]; parens-to-production: its application cannot start (gate 2) | gate 2, then PROPOSAL.md §7.2 step 2 |
| 4 | hidden artifacts and application identity validated | **met** | protected stage intact and the answering process the started one in every validation and scripted run; replacement detected (scripted `replacement`, `replacement-attached`) [tested] | — |
| 5 | developer policy branches covered | **met** | scripted scenarios: question, question at line end, uncertain evaluation, acknowledgement limit, terminal actions [tested] | — |
| 6 | calibration complete | **met, with a finding** | 16 runs on aab2f30, 0 infrastructure failures (CALIBRATION.md §4) [measured]. The task-level ceiling criterion failed (6 of 8 tasks verified in both runs), so the held-out construction rules were made stricter before any held-out task was written (§7). The stricter rules are untested against model runs | the owner decides R10 (accept the risk, or a second calibration) |
| 7 | held-out benchmark constructed, validated and frozen | **22 of 32 sealed** | 32 tasks written by three independent sessions, composition and every construction rule met (heldout/MANIFEST.md §2) [read]; pantry and conj-2026 validated twice with identical results and sealed [tested]; parens-to-production checked statically only | gate 2, then the parens-to-production tasks validated twice on the frozen commit and sealed (PROPOSAL.md §7.2 step 3) |
| 8 | SAP frozen | **frozen candidate; open: owner** | SAP.md and `analysis/sap.py`, hashes in heldout/MANIFEST.md; the code tested on the re-pilot (`results/loop-review/sap-test.md`, not results) | the owner approves (R1) |
| 9 | coding methodology specified | **specified; open: owner** | CODING.md, `analysis/coding_sample.py` (tested on a synthetic schedule) | who codes (R3) |
| 10 | harness revisions recorded | **met** | PROTOCOL.md §17.1 (loop-harness-1 to -5, with a labelling slip recorded), DECISIONS.md class 2 and 3 lists, JOURNAL.md, every record's `:versions` | — |
| 11 | dependency caches prepared | **met for pantry and conj-2026** | every validation and calibration run used the worker's prepared caches, without network [tested]; parens-to-production's caches were used by the re-pilot and are unchanged | rechecked with gate 3 |
| 12 | reset and cleanup procedures validated | **met for pantry and conj-2026** | each calibration task validated twice with the same levels; the calibration batch's 16 runs, 0 reset failures [measured]; no leftover process or path between runs; the shared-temporary-path check | parens-to-production with gate 3 |
| 13 | publication privacy preserved | **met for the candidate; open: owner** | PUBLICATION.md §7: the audit of every object the push would send | the owner approves the push (R7) |
| 14 | the held-out set has immutable hashes without exposing tasks | **met for 22; provisional for 10** | heldout/MANIFEST.md §3 and `heldout/frozen.json` (hashes and composition only); the tasks are in root-only storage that no worker can read [tested]; `infra_check.py` compares every run's task hash with the sealed one [tested on calibration] | the parens-to-production hashes become final when they are sealed (gate 7) |

## What would make the programme fail even with every gate met [judgment]

- **The difficulty of the held-out tasks** sets the design's sensitivity (SAP.md §9).
  - The calibration tasks were too easy at the task level. The held-out tasks are written under
    stricter rules, which no model run has tested (R10).
  - If the held-out tasks still sit at the ceiling, or now at the floor, the binary outcomes carry
    little information, and the 384 runs buy less than planned.
- **The model server's speed.** The elapsed-time estimate assumes the server's current speed,
  with nothing else running on it.
- **Process visibility.** The worker can still list other users' processes. The cue watch
  catches cue-bearing ones but cannot catch a command shorter than its 500 ms interval, so the
  conduct rule (no commands during a batch) carries the weight.
