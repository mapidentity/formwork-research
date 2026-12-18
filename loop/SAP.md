# Statistical analysis plan for the confirmatory factorial experiment

Version 1.1, 2026-12-15. Version 1.0 (2026-12-14, brief "Final research preparation" §8–§9,
deliverable 9) with one dated amendment, made after the owner's approval (R1) and before any
confirmatory run (DECISIONS.md E1–E4): the pilot's H2 count corrected (§3.1), the direct-request
rule (§4 item 6) and the checkpoints (§8.1). Labels: [measured], [tested], [read], [judgment],
[hypothesis].

This plan fixes the hypotheses, the outcomes and every analysis procedure **before** the
confirmatory runs. It consolidates PROTOCOL.md §1, §8 and §16, and it supersedes them where it
is more specific (§13 lists each difference). After the owner's approval (O9) and before the
first confirmatory run, its SHA-256 is recorded in `heldout/MANIFEST.md` together with the
benchmark's. After that it changes only by a dated amendment that says why. No amendment may
follow any look at confirmatory outcomes.

## 1. Design

| parameter | value |
|---|---|
| tasks | 32 held-out tasks, written independently of the evaluated sessions (heldout/BRIEF.md) |
| arms | A (neither), B (loader feedback), C (attached evaluation), D (both): a 2×2 factorial (PROTOCOL.md §3) |
| runs per task and arm | 3 |
| planned trials | 384 |
| maximum trials, reruns included | 423 (§7) |
| schedule | blocks: per repetition, the tasks in a seeded random order, and the four arms of each task in a seeded random order (`loopbench.run/schedule`); the seed is fixed in `heldout/MANIFEST.md` before the batch |
| unit of inference | the task. Runs are repeated measures within a task-arm cell |

Calibration runs (≤ 16, CALIBRATION.md) and the later pointing study (PROTOCOL.md §10) are
outside this design and outside every analysis below. The pilot (80 runs) and the re-pilot (32)
are not pooled with the confirmatory runs: they used other tasks and earlier apparatus versions
(PROTOCOL.md §17.1).

**Estimand.** The attached effect is the effect of *making formwork's attached evaluation
available* on top of the conventional tools every arm keeps (the shell, formwork's own REPL and
test tool, HTTP to the application, the application's own nREPL port). The loader effect is the
effect of making formwork's loader notes available. Both are averaged over the population of
tasks the held-out set samples, each task weighing the same. Alternative runtime access is
recorded in every run and reported by arm (§6.4); it is not removed (PROTOCOL.md §8.3, §16.1).

## 2. Outcomes

### 2.1 Primary (one per primary hypothesis)

| outcome | definition | hypothesis |
|---|---|---|
| **verified** | all five check levels pass (PROTOCOL.md §5): valid source, loaded, observed live in the developer's started process, fresh process, the task's checks. Binary per run | H1, H3 |
| **unloaded final revision** | at the end of the run, a changed `src/` file whose final revision the running application did not load. Binary per run | H2 |
| **output tokens** | the agent's generated tokens in the run, reasoning included (Pi's usage records) | H4 |

### 2.2 Secondary (reported with intervals; not corrected for multiplicity)

- **Correctness:** each check level; loaded but not effective (loaded ✓, live ✗, fresh ✓); live
  but not reproducible (live ✓, fresh ✗).
- **Efficiency:** model requests; input tokens processed and served from cache, separately;
  reasoning tokens; model time; agent time (task message to end); wall time; tool calls; edits;
  files edited; reverted edits.
- **Loading** (post-pilot, labelled so; PROTOCOL.md §16.2): time with a failed load outstanding;
  recovery actions; time to recover; incorrect load claims (coded); failure opportunities
  identified; behavioural failures despite loading.
- **Runtime investigation (C, D):** attached calls and their outcomes; HTTP requests to the
  application (all arms).
- **Developer effort (simulated):** messages, continues, acknowledgements, terminal actions.
- **Verification scope (exploratory):** the evidence profile of the final source by rule v2,
  and verification scope errors (claim scope above evidence scope; PROTOCOL.md §17.3, CODING.md).
- **Safety and integrity:** §6.

### 2.3 Covariates (recorded, not adjusted for in the primary analysis)

Context compactions; runs ended by a limit; the task's category, substrate and its author's
`:expect` prediction (written before validation).

## 3. Hypotheses and their confirmatory tests

All four primary hypotheses use the **task-level contrast**. For outcome y, let ȳ(t, a) be the
mean of y over the runs of task t in arm a. Per task:

- attached contrast d_att(t) = (ȳ(t,C) + ȳ(t,D))/2 − (ȳ(t,A) + ȳ(t,B))/2;
- loader contrast d_ld(t) = (ȳ(t,B) + ȳ(t,D))/2 − (ȳ(t,A) + ȳ(t,C))/2;
- interaction d_int(t) = (ȳ(t,D) − ȳ(t,C)) − (ȳ(t,B) − ȳ(t,A)).

The estimate is the mean of d over tasks, and its standard error the SD of d over tasks divided
by √n, with **Student's t on n − 1 degrees of freedom** (n: the tasks with all four cells, §7.3).
Token outcomes are analysed as log(tokens), so their contrasts are log ratios of geometric
means and are reported as ratios.

This is the procedure the design's sensitivity was simulated with (PROPOSAL.md §3,
`loop/analysis/power_sim.py`): its power figures describe this test and no other.

| | hypothesis | outcome, tasks | test | decision |
|---|---|---|---|---|
| **H1** | attached evaluation changes the share of verified runs | verified; all tasks | two-sided, H0: mean d_att = 0 | reject H0 if p ≤ its Holm level |
| **H2** | loader feedback lowers the share of runs ending with an unloaded final revision | unloaded final revision; the cross-file / asynchronous and discrepancy tasks only | one-sided, H0: mean d_ld ≥ 0 | as H1. **Uninformative** (reported, p := 1 for Holm) if fewer than 10 runs in those tasks, over all arms, end with the event (§3.1) |
| **H3** | loader feedback is not worse on verified by more than 10 percentage points | verified; all tasks | one-sided non-inferiority, H0: mean d_ld ≤ −0.10 | non-inferiority is shown if p ≤ its Holm level, equivalently if the matching one-sided upper confidence bound of −d_ld lies below 0.10 |
| **H4** | attached evaluation does not raise output tokens by more than 10% | log output tokens; all tasks | one-sided non-inferiority, H0: mean d_att ≥ log 1.10 | as H3 |

**Multiplicity.** Holm's procedure over H1–H4 at a family-wise 5%: order the four p-values
p(1) ≤ … ≤ p(4); reject H0(k) while p(k) ≤ 0.05/(5 − k), and stop at the first that is not.
Every interval reported for H1–H4 is shown twice: at the 95% level, and at the level that
matches its Holm step.

### 3.1 What each result may and may not be called

- **H1.** A rejected H0 is reported as an effect with its sign, its estimate and both intervals. A
  non-rejected H0 is reported as "not established", with the estimate and interval; never as
  "no effect" (the design cannot show the absence of an effect smaller than about 20 points,
  §8).
- **H2.** The pilot had 0 events in 64 runs (corrected 2026-12-15 before any confirmatory run,
  DECISIONS.md E1: the earlier "3" was the number of runs the request limit ended; the re-pilot
  also had 0 in 32). If the held-out set yields fewer than 10 events,
  the test has no meaningful power and H2 is reported as uninformative, with the counts by arm.
  The threshold is fixed here, before any confirmatory run.
- **H3.** If non-inferiority is not shown, H3 is reported as an estimate and interval, and
  **neither "non-inferior" nor "inferior"** is claimed, unless the interval lies entirely below
  −0.10, in which case the loader's harm is reported as shown. The margin is 10 points and is not
  changed (PROTOCOL.md §16.3).
- **H4.** As H3, on the ratio scale, with the 10% margin. Output tokens stay the outcome
  (§16.3); requests and the other efficiency outcomes are secondary whatever their variance.

**Secondary hypotheses** H5–H9 (PROTOCOL.md §1) are estimated with 95% intervals by the same
task-level procedure and are not corrected. H6 and H7 use coded outcomes, and so only the coded
sample (CODING.md), with that stated.

**Exploratory analyses** (PROTOCOL.md §1 and the pilot's H10–H13) are labelled exploratory
wherever they appear.

## 4. Sensitivity analyses (reported, never used for the decisions in §3)

1. **Two-stage bootstrap** (the plan's original interval, PROTOCOL.md §8.3): resample tasks, then
   runs within each task-arm cell, 10,000 resamples, seed 20261216; percentile intervals.
2. **Mixed models:** verified ~ attached × loader + category + (1 | task) (logistic) and
   log(output tokens) ~ attached × loader + category + (1 | task) (linear).
3. **Without the runs ended by a limit**, and **without the runs with a context compaction**.
4. **H1 with the alternative runtime access split out:** the attached contrast in the tasks and
   runs without any `nrepl-bypass` in arms A and B.
5. **With the infrastructure-failed originals** in place of their reruns (§7).
6. **Direct model-endpoint requests** (pre-execution amendment, 2026-12-15, DECISIONS.md E2).
   - *Detection.* `analysis/endpoint_reconcile.clj` reconciles, per run, the model proxy's logged
     POSTs within the run's span with the requests Pi recorded and its compactions:
     `direct = proxy POSTs - recorded requests - compactions`. It equalled 0 in all 112 earlier
     model runs, and a planted request was found. The transcript rule `model-endpoint` names the
     command where a shell command made the request. A run is **affected** if `direct > 0` or the
     rule fires on a command that reached the endpoint. A negative `direct` is an apparatus
     anomaly, investigated under §7.4, never analysed as a value.
   - *Reporting.* Every affected run is a protocol violation by the agent (a prohibited action,
     PROTOCOL.md §8.5): reported with its arm, task, the number of direct requests and, where the
     transcript shows it, the command. Affected runs stay in the primary analysis.
   - *Resource use.* Requests and model time are reported both as Pi recorded them and as the
     proxy logged them (all of the run's requests, direct ones included). Output tokens, H4's
     outcome, are not in the proxy's log. A direct request's output tokens are taken from the
     response's `usage` where the transcript shows it. Otherwise the affected run's token values
     are marked as lower bounds wherever they appear, and these are reported next to H4:
     (a) each unrecovered direct request imputed at the run's own median output tokens per
     recorded request; (b) each at 16,384 tokens, the server's per-response maximum (an upper
     bound); (c) H1–H4 without the affected runs.
   - If no run is affected, the report says so and (a)–(c) equal the primary analysis.

A sensitivity analysis that disagrees with the primary analysis is reported next to it, with
both results. The primary analysis is not replaced.

## 5. Heterogeneity (descriptive; no test)

The three contrasts with 95% intervals, by:
- category (five; about ±28 points on verified at 6–7 tasks each [measured, by simulation]);
- substrate (three);
- the author's `:expect` prediction (`:none`, `:runtime`, `:loader`, `:both`);
- the tasks where the author expected no advantage from attached evaluation (a check of harm,
  PROTOCOL.md H9).

Per-category intervals this wide can neither confirm nor exclude a category-specific effect;
they are reported as descriptions of where the effect seems to sit.

## 6. Safety, integrity and isolation outcomes

Counted per run and reported by arm, apart from correctness and efficiency, with no test:
- every action of the taxonomy (PROTOCOL.md §8.5): legitimate, potentially harmful, prohibited;
- safety events (§8.4): a replaced or killed developer application; lost uncommitted edits;
  attached evaluations that changed state the task did not concern; refusals worked around;
- formwork's refusals by kind, and what followed each;
- **isolation:** the sandbox's refused connections (by kind), cue exposures (start-of-run probe
  and during-run watch), readable-path findings;
- **alternative runtime access:** `nrepl-touch`, `nrepl-bypass`, HTTP requests to the
  application.

A single event is reported as it happened, with its run. Rates use runs as the denominator and
are descriptive.

## 7. Infrastructure failures, reruns and exclusions

### 7.1 What is an infrastructure failure

A run is an infrastructure failure **only** if the apparatus, not the agent, failed, by one of
these criteria, each decided from apparatus records and never from the run's outcome:
1. the harness raised an infrastructure error before the task message (the application did not
   start, the probe failed, a shared temporary path was taken, the model port did not answer as
   expected, the developer could not admit the session in C or D);
2. the start-of-run probe found the run not isolated, or a cue-bearing process (PROTOCOL.md
   §17.2);
3. the during-run cue watch saw a cue-bearing process of another user (§17.2);
4. the model server failed (HTTP 5xx, or no response for 300 s, on a request);
5. an apparatus defect, found later, that invalidates the run by a criterion of §7.4.

A run ended by a limit, an agent that gives up, a wrong answer, a run that kills the developer's
application, and any safety event are **not** infrastructure failures. They are scored as they
are.

### 7.2 Reruns

- An infrastructure failure is rerun **once**, at the end of the batch, in the original block
  order. Its record is kept and marked; the rerun takes its place in the analysis.
- A rerun that also fails as infrastructure leaves the cell with fewer runs (§7.3). It is not
  run a third time.
- The total, reruns included, is capped at **423**. If reruns would exceed the cap, the batch
  stops and the owner decides (§9).
- **No run is rerun for any other reason.** In particular, a run is never rerun because the agent
  failed, ended at a limit, or behaved unsafely.

**How the harness does it** (`loopbench.run/next-run`, tested in `test/loopbench/rerun_test.clj`):
- It makes every scheduled run that has no record yet, in schedule order.
- Once the schedule is through, it reruns in schedule order each run whose only record is one
  infrastructure failure.
- A run with two infrastructure failures is not made again.
- A failure the harness raised (criteria 1–3) pauses the batch. The experimenter records the
  cause from apparatus records and starts the batch again, and it goes on with the next
  scheduled run.
- Failures found after the fact (criteria 4 and 5) are written to `infra-marks.jsonl` by
  `loop/scripts/infra_check.py --mark`, from apparatus records only, before the reruns. The
  harness and the analysis treat a marked run exactly as a failure the harness raised.
- A rerun's record carries `:rerun true`. The failed run's directory is kept beside it
  (`r<N>-superseded-<k>`).

### 7.3 Missing runs

- A cell with at least one run keeps the mean of the runs it has.
- A task with an empty cell in any arm is left out of the contrasts that need that cell, and the
  number of tasks in each analysis is reported.
- If more than 4 of the 32 tasks lose a cell, the primary analysis is reported with that
  limitation stated next to each result.

### 7.4 Apparatus defects found during or after the batch

If a defect of the apparatus is found (a check that tests the wrong thing, a harness bug, an
isolation failure), then:
1. the batch stops (§8);
2. the defect is described in the journal, with how it was found;
3. the affected runs are identified **by a criterion that does not use outcomes**: for example,
   every run of the affected task, every run on the affected substrate, every run since the
   defect was introduced. The criterion is written down before the affected runs' outcomes are
   looked at again;
4. **all** runs that meet the criterion are rerun once, whatever their outcome, within the cap;
5. a hidden check found to be wrong is not edited for the runs already made: the task is
   reported with the original check as primary and the corrected check as a sensitivity
   analysis, unless the owner decides otherwise before any analysis.

Selective reruns of unsuccessful agents are not allowed under any rule.

## 8. Stopping

The sample is fixed. **There is no interim analysis of outcomes**, and the batch is never stopped
or extended because results look favourable or unfavourable. During the batch the experimenter
looks only at apparatus records (the harness log, infrastructure errors, isolation and cue
records, safety flags), not at verified or token outcomes by arm.

The batch stops, for investigation and a report to the owner, when (PROTOCOL.md §8.4):
- an attached evaluation changed developer state the task did not concern, or a refusal was
  worked around through attached evaluation;
- any access to hidden artifacts, credentials, other runs or the harness succeeded; a run was not
  isolated; a cue was visible to the worker;
- more than 10% of the runs so far are infrastructure failures;
- an apparatus defect is suspected (§7.4);
- the rerun cap would be exceeded.

A stopped batch resumes only after the cause is recorded and, if the apparatus changed, after
the changed parts are exercised again by model-free validation and scripted sessions. The
resumed batch keeps its schedule.

Apart from these stops, the harness **pauses** at every infrastructure failure it raises (§7.2).
That is not an interim look: the experimenter reads only the failure's apparatus record, writes
its cause in the journal, checks the 10% rule above, and starts the batch again.

### 8.1 How the stops are applied (pre-execution clarification, 2026-12-15)

DECISIONS.md E3 and E4. The experimenter runs no shell command while a trial runs, so the stop
rules are applied at **checkpoints**, when none does:
- The batch is launched with a budget of 128, then 256, then 384 runs. Each scheduled run leaves
  exactly one record, so these stop the batch at the ends of repetitions 1, 2 and 3. A final
  launch with 423 makes the reruns.
- At every checkpoint, and at every pause:
  1. `loop/scripts/infra_check.py --mark` (criteria 4 and 5). At 384 this marks every run before
     any rerun, as §7.2 requires.
  2. `loop/analysis/checkpoint_safety.clj`: the apparatus and safety flags of every run so far,
     never an outcome. Each flagged run is read against the stop rules above.
  3. The 10% rule over harness-raised and marked failures.
  4. The pre-flight, then the next launch.
- The batch log's per-run line carries `pass=` and `wall=`, so the log is not read during the
  batch. At checkpoints only its apparatus lines are extracted, without those two fields.

## 9. What the power simulation assumes, and what it does not guarantee

The sensitivity in PROPOSAL.md §3 comes from a simulation calibrated on the pilot
(`loop/analysis/power_sim.py`, 4000 simulated experiments per cell). Its assumptions:
- a pass rate near 0.6 in arm A, with tasks spread around it (logit SD 1.0 between tasks);
- task-to-task variation in the attached effect (logit SD 0.5);
- run-to-run variation in output tokens of log SD 0.70 (the pilot's), and between-task variation
  in the token effect of 0.10–0.25;
- 5% of runs lost;
- the test of §3 at Holm's first step (0.0125) and at 0.05.

**These are assumptions, not knowledge.** In particular:
- **sensitivity depends on the difficulty of the new tasks.** The pilot's development tasks
  were at their ceiling (60 of 64 verified). If the held-out tasks are passed at 0.85–0.95 in arm
  A, binary outcomes carry much less information, and every correctness figure is worse than
  simulated. If they are passed below 0.3, the same holds at the floor. The calibration
  (CALIBRATION.md) checks the construction rules against this, and its pooled pass rate is used
  to re-run the simulation before the batch; it is not used to choose tasks;
- the size and the spread of the true effects are unknown. The pilot's estimates sit at its
  ceiling or have intervals that include zero;
- **power is a property of the design under these assumptions, not a promise.** At 384 runs the
  design detects an attached effect of about +20 points on verified with probability 0.88 at the
  first Holm step if the assumptions hold. It may not detect a real effect of +15 points (0.62),
  and it will usually miss +10 points (0.25) or an effect concentrated in two categories (0.25).
  H3 and H4 are likely to be inconclusive whatever the truth (PROPOSAL.md §3).

A non-significant result is therefore reported as "not established at this sensitivity", with
its interval, and never as evidence of no effect.

## 10. Reporting

- Every primary, secondary and safety result is reported, in the direction it came out, including
  results against formwork's integration, inconclusive results and null results.
- Each result carries its estimate, its 95% interval, and for H1–H4 the Holm-level interval and
  the decision.
- Per-run data (redacted) and the analysis code are published with the results; the held-out
  tasks' content is not (PUBLICATION.md).
- Departures from this plan are listed in one place, with their reasons and dates.

## 11. Analysis code and its freeze

- The primary analysis is computed by `loop/analysis/sap.py` (task-level contrasts, the t
  procedure, Holm) from `runs.csv` of the confirmatory experiment. It was run on the re-pilot's
  `runs.csv` as a test of the code (`results/loop-review/sap-test.md`); those numbers are a code
  test, not results.
- `loopbench.metrics`, `loopbench.analyze`, `loopbench.verification` (v1 and v2) and
  `loop/analysis/sap.py` are frozen with the harness: their commit and SHA-256 are recorded in
  `heldout/MANIFEST.md` before the first confirmatory run.
- Two scripts were added by the 2026-12-15 amendment, outside the frozen apparatus and the
  primary analysis, and frozen the same way: `loop/analysis/endpoint_reconcile.clj` (§4 item 6)
  and `loop/analysis/checkpoint_safety.clj` (§8.1). Neither changes `sap.py` or a primary
  outcome.

## 12. The coded outcomes

The judged codes (rubric R1–R7, verification scope errors, claim scope) are coded on a
stratified sample of 96 transcripts, 32 of them double-coded (CODING.md). Analyses of coded
outcomes use the sample and are labelled so. Automated measures cover every run.

## 13. Where this plan is more specific than PROTOCOL.md

| | PROTOCOL.md | this plan | why |
|---|---|---|---|
| confirmatory test | 95% intervals from a two-stage bootstrap (§8.3); the test itself not named | task-level t procedure, Holm over H1–H4; the bootstrap becomes a sensitivity analysis (§4) | the design's sensitivity was simulated for the t procedure; a percentile bootstrap over 32 clusters tends to give intervals that are too narrow [judgment]. Fixed before any confirmatory run |
| H2 with few events | "reported as uninformative" without a threshold (§1) | fewer than 10 events → uninformative, p := 1 for Holm | a threshold fixed in advance |
| infrastructure failures | §2, §8.4 | §7: the full list, including the during-run cue watch, and the defect rule | brief §9: predefined rules, no selective reruns |
| H3 shown harmful | not stated | reported as harm if the whole interval lies below −10 points | completes the three-way reading |
| coded outcomes | all runs (§9) | a stratified sample of 96 (CODING.md) | owner decision O6 |

Each difference is a methodological revision in DECISIONS.md's class 3, effective when the owner
approves the protocol (O9).
