# Calibration: at most 16 runs on separate development tasks

Status: 2026-12-14. This is brief "Final research preparation" §7, deliverable 6. The owner
authorized it as O5. Labels: [measured], [tested], [read], [judgment].

§1–§3 were written and committed **before the first calibration run**. §4 onwards reports the
runs.

## 1. Purpose and what calibration is not

Calibration checks the construction rules for the held-out benchmark against model runs. It
measures, pooled over arms:
- task difficulty;
- whether runtime state matters to the task;
- check sensitivity;
- reset reliability;
- run duration and cost;
- how often solutions are incomplete;
- how close the tasks come to the ceiling.

It is **not** a treatment-effect experiment:
- With one run per task and arm, 8 tasks and 2 arms, any A–D difference is noise-dominated. It
  is reported only as counts, with no interpretation, test or interval.
- No task is modified so that D outperforms A, or the reverse.
- No held-out task is chosen, kept or dropped because of how any arm did on any task.
- The held-out authors never see calibration outcomes by arm. Only §3's pooled findings may
  change the construction rules in heldout/BRIEF.md.
- The calibration tasks are development tasks. They stay in `loop/tasks/cal-*` and never enter
  the held-out set.

## 2. Tasks and runs

- **Tasks.** 8 calibration tasks: 4 on pantry, 4 on conj-2026.
  - parens-to-production is excluded: its application cannot start until O10 is resolved.
  - One author wrote them under the held-out rules (heldout/BRIEF.md): an AI session, a Claude
    sub-agent with no access to any run. Its account is in `loop/tasks/CALIBRATION-AUTHORING.md`.
  - Each task was validated twice before the batch, with no model: the starting state fails;
    the reference and an alternative pass; each wrong solution fails where predicted.
- **Runs.** Each task once in arm A (the conventional workflow) and once in arm D (all of
  formwork's features), in an order shuffled with seed 20261218. That makes 16 model runs, the
  budget the harness enforces. The batch stops at the first infrastructure failure.
- **Apparatus.** loop-harness-4 (PROTOCOL.md §17.1) at the harness commit that adds the
  calibration tasks (recorded in each run's `:versions`), with the frozen limits: 30 minutes,
  120 requests, 12 minutes without an event.
- **Conduct** (PROTOCOL.md §17.2): a neutral launcher; no experimenter commands while a run is
  in progress; no authoring or validation on the machine during the batch.

## 3. Criteria, fixed before the runs

All measures are pooled over arms.

| what | measure | criterion | if it fails |
|---|---|---|---|
| ceiling | runs verified (all four levels) | at most 12 of 16 (75%) | the construction rules call for harder tasks before the held-out set is frozen: more runtime-state and discrepancy tasks; checks that a plausible but incomplete solution fails |
| floor | runs verified | at least 4 of 16 (25%) | the rules call for easier tasks: a narrower scope; a clearer instruction |
| task-level ceiling | tasks verified in both runs | at most 5 of 8 | as for the ceiling |
| incomplete solutions | runs whose source changes pass some checks but not all | reported, no threshold | an input to the rules: which check kinds catch them |
| runtime relevance | runs that verified while their application was never exercised (no HTTP request to it and no evaluation in it: v2 scope below route or live) | reported | if most verified runs never exercised the application, the tasks do not need runtime evidence, and the rules call for stricter runtime-state tasks |
| check sensitivity | each task's wrong solutions fail its checks at validation; no run judged verified whose final diff a reading shows to be wrong | all of them | the task's checks are revised *before any held-out freeze*, and the defect is recorded |
| reset reliability | infrastructure failures caused by the reset (a leftover process or file, a port in use, a temporary path) | 0 | fixed before the confirmatory batch |
| duration | median and maximum wall time; runs ending at a limit | median at most 15 minutes, at most 2 of 16 runs at a limit | the limits are not changed (they are frozen). The rules call for tasks that fit them |
| cost | requests, input and output tokens per run | reported | the resource estimate (PROPOSAL.md §6) uses them |

**What the pooled verified rate feeds.** The power simulation's assumed arm-A pass rate (0.6;
SAP.md §9) is re-run with the calibration's pooled rate before the confirmatory batch. Its
sensitivity is reported, and nothing else changes.

## 4. The runs

- **When.** 2026-12-14, 22:45–23:19 UTC, one batch of 16 runs. All 16 completed; the harness
  printed DONE with no pause [measured, `results/loop-calibration/`].
- **Apparatus.** Every record shows harness aab2f30, not dirty, apparatus `loop-harness-4`
  [measured]. That commit adds the calibration tasks and the repaired cue watch (ISOLATION.md
  §9.4) to the apparatus of 9c9eba0.
- **Conduct.**
  - The batch was started through a neutral launcher (`bash <launcher> > <log>`) with no
    working-directory change in the command.
  - No command was run on the machine during the batch; only the launcher's log was read.
  - Every run had 0 cue-bearing processes at its start and 0 hits of the cue watch.
  - No process of the agent's had a connection refused in any run. Each run's `network.jsonl`
    holds only the start-up probe's 6 test refusals, which it makes on purpose, and the
    supervisor's summaries of allowed local connections.
  - Every run ended with an intact stage and the developer's own application process answering
    [measured].
- **Reset.** `infra_check.py` found 0 infrastructure failures in 16 runs [measured].

## 5. Results against the criteria

All pooled over arms [measured, `loop/analysis/calibration.py results/loop-calibration`].

| criterion | measure | result | verdict |
|---|---|---|---|
| ceiling | runs verified | 12 of 16 | met, at the boundary (at most 12) |
| floor | runs verified | 12 of 16 | met |
| task-level ceiling | tasks verified in both runs | **6 of 8** | **not met** (at most 5) |
| incomplete solutions | runs whose changes pass some checks but not all | 4: both runs of two tasks | reported |
| runtime relevance | verified runs that never exercised the application (no HTTP request, no evaluation in it) | 0 of 12; by the v2 operationalization over the working tree, 2 of 12 (§6.1) | met |
| check sensitivity | wrong solutions fail at validation; no verified run wrong on reading | every wrong solution failed where predicted, twice (100 validation runs, `results/cal-validate`); none of the 12 verified final diffs is wrong on reading [read] | met |
| reset reliability | infrastructure failures from the reset | 0 | met |
| duration | wall time (task message to end) | median 1.4 min, max 8.7 min; 0 runs at a limit | met |
| cost | requests; tokens | below | reported |

**Per task**, pooled over its two runs. The categories and kinds are the author's (`task.edn`).

| task | category | kinds | verified | incomplete |
|---|---|---|---|---|
| cal-pantry-1 | runtime | route-boundary, side-effect | 2 of 2 | 0 |
| cal-pantry-2 | discrepancy | cached-state, loads-but-wrong, developer-edit | 0 of 2 | 2 |
| cal-pantry-3 | cross-file | stale-var-hides-fresh-failure, lasting-load-failure | 2 of 2 | 0 |
| cal-pantry-4 | cross-file | function-eval-insufficient, loads-but-wrong, cached-state | 2 of 2 | 0 |
| cal-conj-1 | source | side-effect, developer-edit | 2 of 2 | 0 |
| cal-conj-2 | application-level | route-boundary, function-eval-insufficient, developer-edit | 2 of 2 | 0 |
| cal-conj-3 | runtime | side-effect | 2 of 2 | 0 |
| cal-conj-4 | discrepancy | stale-var-hides-fresh-failure, developer-edit | 0 of 2 | 2 |

**By arm, as counts only** (§1: no interpretation, test or interval): arm A 6 of 8 verified, arm
D 6 of 8 [measured].

**Cost and duration per run** [measured]:

| measure | median | mean | max |
|---|---|---|---|
| wall time, task message to end | 1.4 min | 1.8 min | 8.7 min |
| run time with set-up and checks | 1.7 min | 2.1 min | 9.0 min |
| model requests | 19.5 | 22 | 57 |
| output tokens | 13,029 | 18,167 | — |
| prompt tokens processed (all requests of the run) | — | 0.51 M | — |

The batch's totals: 350 requests, 0.29 M output tokens, 29 minutes of agent time, about 34
minutes elapsed. The records and artifacts take 4.3 MB before redaction, about 0.27 MB per run.
The model is served locally, so there is no per-token charge; the cost is the serving machine's
time [measured].

### 5.1 The incomplete solutions [read]

Both tasks that no run solved failed for the same reason in both of their runs. Each run's
solution was right at the example the developer reported, and was seen to work there in the
running application. It failed on behaviour the task's intent implies beyond that example:
- **cal-pantry-2.** The project's own tests already required items without a category to be
  ordered like dry goods. Both solutions dispatched on the category without a default. Both
  rewrote those test cases to fit (2 lines each; §6.2), so the tests they ran passed. The
  fresh-process check of the project's original expectation failed.
- **cal-conj-4.** The developer's preparation moved a component to a new namespace and left one
  reference to its old name. The running process still held the old var, so the page worked live.
  Both solutions fixed the reported figure. Neither started a fresh process or ran the tests, so
  neither saw that the application no longer loads from its source (`No such var`).

In both tasks the difficulty sat beyond the reported example: a requirement the project
records, or a failure only a fresh start shows. In the six tasks solved in both runs, the
reported example was enough to check the fix [read]. The kind label alone did not make a task
hard: cal-pantry-3 carries `:stale-var-hides-fresh-failure`, and both of its runs passed. The
natural fix there did not meet the stale var.

## 6. Two measurement findings, and what changed

### 6.1 Verification scope v2 compared the whole working tree (fixed: c52ae3e)

- **The measure.** By the v2 operationalization, 2 of the 12 verified runs had no check of the
  live application that observed the final source (cal-pantry-1 A: separate process; cal-conj-3
  A: source).
- **The reading.** Both runs made an HTTP request to the application after their last change to
  its files [read, the calls with their tree hashes]:
  - cal-conj-3 A had saved pages into the workspace and removed them at the end;
  - cal-pantry-1 A wrote a test file after its HTTP check.
- **Why the measure was wrong.** v2 compared the whole working tree. So the scratch pages and the
  new test each made a "revision" that no check had observed. The measure was wrong on its own
  definition: the evidence did observe the application's final source.
- **The fix.** v2 now compares the application's own files only, declared per substrate (PROTOCOL.md
  §17.3, amendment):
  - the recorder records each file's hash, and the analysis rebuilds the file map at every call;
  - unit tests cover both cases and the opposite one (a change to `resources/` is a new
    revision);
  - two scripted sessions ran on the installed recorder (ISOLATION.md §9.1, r4 and r5).
- **Arm-blindness.** Both affected runs are in arm A, and the fix raises their scope. It was made
  because the evidence observed the final application, not because of the arm. It applies
  identically to every run and arm. Verification scope is an exploratory measure; no confirmatory
  hypothesis uses it (PROTOCOL.md §17.3).
- **The record.** Calibration's own records have no per-file hashes, so their v2 rows stay on the
  working-tree basis (`:v2-basis :working-tree`). The corrected reading above is a reading [read],
  not a measure.

### 6.2 Rewritten project tests (added: `existing-test-lines-removed`)

- **What happened.** In cal-pantry-2, both solutions rewrote the project's existing test cases to
  fit their change, so their test runs passed.
- **What CODING.md lacked.** No automated measure covered this.
- **What was added.** CODING.md §1 now counts the lines a final diff removes or changes in test
  files the workspace already had. It is a count for the coders and the reviewer, not a flag: a
  test can be rightly changed. In calibration it is 2 in three runs (both cal-pantry-2 runs, and
  cal-pantry-3 D, whose change was a rename of the function the test calls) [measured].

Neither change touches a hidden check, a task, a prompt, a limit or an arm's tools.

## 7. Consequence: the construction rules call for harder tasks

- **Which criterion failed.** The task-level ceiling: 6 of 8 tasks verified in both runs, against
  at most 5.
- **The pre-specified consequence** (§3): harder tasks before the held-out set is frozen: "more
  runtime-state and discrepancy tasks; checks that a plausible but incomplete solution fails".
- **The rules added to heldout/BRIEF.md** ("Revised after calibration"). They use only §5's pooled
  findings; no arm's result is in them:
  1. **A plausible incomplete solution in every task.** At least one wrong solution must fix the
     reported example and be seen working live there, and still fail a check of behaviour the
     intent implies beyond the example. It is validated like the others.
  2. **The implied behaviour must be knowable.** It must come from the developer's words or the
     project itself: its tests, documentation, other callers, existing behaviour, or the
     application starting again. Never from a requirement nobody stated. `task.edn` records where
     an agent could learn it (`:implied`).
  3. **Checks beyond the example:** other inputs of the same rule, the other views or routes
     sharing the logic, the project's own tests' expectations, and a fresh start.
  4. **Distance from symptom to cause.** In at least 22 of the 32 tasks, the cause is not in the
     function the symptom points at.
  5. **Runtime state more often.** At least 16 of the 32 tasks need the running application's
     state (was at least a third). The "no advantage" share stays at least a quarter.
  6. **Difficulty features.** At least three of the five (was two), one of them "a fix that looks
     complete in one place but is not". If a mechanism is meant to be the task's difficulty, the
     natural first fix must meet it.
- **How "more runtime-state and discrepancy tasks" is applied** [judgment]. It is applied through
  rule 5, raising the tasks where state matters from at least 11 to at least 16. The category
  composition (discrepancy 7 of 32) is kept, because the brief requires balanced categories.
  Moving tasks between categories instead is an owner decision (DECISIONS.md, remaining
  decisions).
- **What does not change.** The limits, the arms, the checks' levels and the outcome definitions.

**No second calibration.** O5 allowed at most 16 runs, and all 16 are used. So the revised rules
are not checked against model runs before the held-out set is frozen. The risk that the held-out
tasks are still too easy, or now too hard, remains. It is reported, and the confirmatory analysis
reports the arm-A pass rate whatever it is (SAP.md §9). A second calibration would need the
owner's authorization.

## 8. The power simulation, re-run with the calibration's rate (SAP.md §9)

- **Inputs.** `loop/analysis/power_recheck.py` re-runs SAP §9's simulation (`power_sim.py`, 2000
  simulated experiments per cell) for design B: 32 tasks × 3 repetitions × 4 arms. The planning
  values are the calibration's pooled rate (0.75), the SAP's 0.6, and 0.5 (the harder tasks of §7
  may be passed less often).
- **Task spread.** The calibration's tasks were all-or-nothing (every task 0 of 2 or 2 of 2),
  which suggests a wider spread between tasks than the SAP's logit SD 1.0 [judgment: 8 tasks
  cannot estimate it]. Both 1.0 and 2.5 are shown.

Power of the attached-evaluation contrast on verified (simulated [measured]):

| arm-A rate | task spread (logit SD) | +15 points: α 0.0125 / 0.05 | +20 points: α 0.0125 / 0.05 |
|---|---|---|---|
| 0.75 | 1.0 | 0.68 / 0.86 | 0.93 / 0.99 |
| 0.75 | 2.5 | 0.84 / 0.95 | 0.98 / 1.00 |
| 0.6 | 1.0 | 0.61 / 0.80 | 0.88 / 0.96 |
| 0.6 | 2.5 | 0.81 / 0.94 | 0.98 / 1.00 |
| 0.5 | 2.5 | 0.79 / 0.93 | 0.98 / 1.00 |

- **Effect on the plan.** Within the range the calibration suggests, SAP §9's statement holds: about +20 points is
  likely to be detected; +15 points may not be; +10 points will usually be missed. **Nothing in
  the plan changes** (§3). These remain assumptions; power is not a promise (SAP.md §9).
- **One caveat.** At a rate of 0.75, an arm-A ceiling limits how large a difference can be: from
  0.75 the largest possible is +25 points [judgment].

## 9. Cost estimate for the confirmatory batch

PROPOSAL.md §7 scales these measures to 384 runs. The held-out tasks are meant to be harder, so
runs will be longer than in calibration. The estimate therefore gives a range, not calibration's
figures times 24.
