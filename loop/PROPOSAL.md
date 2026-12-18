# Revised resource proposal for the confirmatory programme

Status: **proposal for the owner** (2026-12-14), brief "Pilot review" §9 and §14 (deliverables 14
and 15). Nothing here is authorized: the design and the resources are owner decision O3
(DECISIONS.md). Labels: [measured], [tested], [judgment], [hypothesis].

## 1. What is proposed

| | |
|---|---|
| **recommended design** | **B: 32 held-out tasks × 3 runs × 4 arms = 384 factorial runs**, plus at most 10% reruns of infrastructure failures |
| alternatives | A 24 × 4 and C 48 × 2 (also 384 runs); smaller and larger designs in §3 and §5 |
| pointing | not part of this proposal (O7). If authorized later: 8 tasks × 4 conditions × 4 runs = 128 runs |
| model, harness, product | unchanged: the local Qwen model through the proxy, Pi 1.9.1, formwork v0.5.0 |
| runs | serial, one worker, each in its own sandbox (ISOLATION.md) |
| prerequisites | the owner decisions O1, O2, O4–O6, O9; held-out tasks written and validated without a model; the analysis plan and code frozen (PROTOCOL.md §13) |

**Why B** [judgment]:
- The three 384-run designs estimate the attached effect on correctness about equally well
  (±10 points). C is slightly better on every measure, because tasks vary more than runs do.
- C needs 48 held-out tasks and A needs 24. Each task needs a setup, the developer's preparation,
  hidden live and fresh checks, a reference and wrong solutions, all validated, by an author who
  has not seen the pilot. The pilot's eight took most of a day. Forty-eight is the largest
  authoring risk in the programme: weak tasks lower the quality of everything.
- B gets most of C's precision with two-thirds of its tasks. Three runs per cell also give every
  task-arm cell a within-cell variance, which the bootstrap's second stage and the diagnosis of
  run noise use.
- If an author can deliver 48 tasks of the brief's quality, C is better. If only 24, A is the
  fallback. It is not much worse at the same run count (§3).

## 2. Hypotheses and outcomes

From PROTOCOL.md §1 and §8, as revised in §16.

| | hypothesis | outcome | test | at 384 runs (§3) |
|---|---|---|---|---|
| **H1** | attached evaluation changes verified runs | verified (all five levels), per run | two-sided, task-level contrast, Holm over H1–H4 | detects about +15 points with power 0.6–0.65 at Holm's first step (0.80–0.83 at 0.05), +20 points with 0.87–0.91; **+10 points will usually be inconclusive** |
| **H2** | loader feedback reduces runs that end with an unloaded final revision | unloaded final revision, per run, on cross-file and discrepancy tasks | one-sided | depends on how many held-out tasks contain lasting load failures (heldout/BRIEF.md asks for at least two). With few events: **inconclusive**, reported as uninformative |
| **H3** | loader feedback does not lower verified runs by more than 10 points | verified | non-inferiority, one-sided | if the true effect is zero, non-inferiority is shown in about 35–39% of experiments: **likely inconclusive**, then reported as an estimate without a claim |
| **H4** | attached evaluation does not raise output tokens by more than 10% | output tokens per run (ratio of task-level geometric means) | non-inferiority, one-sided | interval about ×÷1.17; non-inferiority shown only if the true ratio is about 0.94 or lower: **likely inconclusive** unless attached evaluation saves tokens |

Secondary, uncorrected and reported with intervals:
- H5–H9;
- the loading outcomes complementary to H2 (post-pilot);
- efficiency: requests, input tokens processed and cached, reasoning tokens, model time, agent
  time, wall time;
- the safety and integrity taxonomy (PROTOCOL.md §8.5).

Exploratory:
- H10–H13 and P-H4;
- verification scope (ANCHORING.md).

## 3. Sensitivity of the candidate designs

By simulation, `loop/analysis/power_sim.py` → `results/loop-review/design-sim.md` (seed
20261215, 4000 simulated experiments per cell).

**What the simulation accounts for:**
- task-to-task variation in difficulty (logit SD 1.0) and in the effect (logit SD 0.5);
- within-task run variation:
  - output tokens: log SD 0.70;
  - requests: 0.35;
  - wall time: 0.60;
  - all from the pilot;
- between-task variation in efficiency effects, at the pilot's floor (0.10) and at a more varied
  set (0.25);
- pairing: all four arms within every task, with contrasts taken within tasks and intervals over
  tasks, never over runs;
- binary outcomes, by a logistic model;
- the interaction;
- heterogeneity: the whole effect in two of five categories only;
- 5% of runs lost to infrastructure failures;
- multiplicity: Holm's first step (0.0125), and 0.05 for reference.

**What it cannot know:**
- *The held-out pass rate.* The pilot was at its ceiling (60 of 64). The simulation assumes 0.6
  in arm A, the brief's target, with tasks spread around it. A pass rate near 0.9 would make every
  correctness column worse.
- *The size of the effects.* The pilot's estimates are at its ceiling, or are intervals that
  include zero.

Monte Carlo error is at most ±0.008 on a correctness share and ±0.011 on an efficiency share.

### Correctness (verified), the attached effect

Power is given as two shares: at Holm's first step (0.0125) / at 0.05.

| design | runs | 95% half-width | power +10 pts | power +15 pts | power +20 pts | power, +25 pts in 2 of 5 categories only | H3 shown, true effect 0 | interaction half-width | per-category half-width |
|---|---|---|---|---|---|---|---|---|---|
| n16 r2 | 128 | ±18 pts | 0.07 / 0.19 | 0.17 / 0.37 | 0.31 / 0.57 | 0.06 / 0.18 | 0.12 | ±35 pts | ±72 pts |
| n16 r4 | 256 | ±13 pts | 0.14 / 0.32 | 0.36 / 0.61 | 0.63 / 0.84 | 0.10 / 0.28 | 0.21 | ±24 pts | ±53 pts |
| n32 r2 | 256 | ±12 pts | 0.16 / 0.35 | 0.42 / 0.64 | 0.72 / 0.89 | 0.17 / 0.35 | 0.25 | ±24 pts | ±35 pts |
| **A: n24 r4** | **384** | ±10 pts | 0.24 / 0.45 | 0.57 / 0.77 | 0.87 / 0.96 | 0.18 / 0.39 | 0.34 | ±19 pts | ±36 pts |
| **B: n32 r3** | **384** | ±10 pts | 0.25 / 0.45 | 0.62 / 0.81 | 0.88 / 0.96 | 0.25 / 0.48 | 0.37 | ±19 pts | ±28 pts |
| **C: n48 r2** | **384** | ±10 pts | 0.28 / 0.48 | 0.65 / 0.83 | 0.90 / 0.98 | 0.27 / 0.49 | 0.37 | ±19 pts | ±25 pts |
| n32 r4 | 512 | ±9 pts | 0.36 / 0.57 | 0.74 / 0.89 | 0.96 / 0.99 | 0.32 / 0.57 | 0.45 | ±16 pts | ±25 pts |

### Efficiency, the attached effect

Between-task SD 0.10 (the pilot's floor) unless marked. "H4 shown" is the share of experiments
whose one-sided upper bound (0.0125) is below a ratio of 1.10.

| design | runs | output tokens: half-width | tokens: power at ratio 0.8 (0.0125 / 0.05) | tokens, sb 0.25: half-width | H4 shown, true ratio 1.0 / 0.9 | requests: half-width | requests: power at ratio 0.9 | wall time: half-width |
|---|---|---|---|---|---|---|---|---|
| n16 r4 | 256 | ×÷1.21 | 0.35 / 0.59 | ×÷1.26 | 0.09 / 0.37 | ×÷1.11 | 0.25 / 0.49 | ×÷1.18 |
| n32 r2 | 256 | ×÷1.21 | 0.42 / 0.63 | ×÷1.23 | 0.09 / 0.42 | ×÷1.10 | 0.32 / 0.54 | ×÷1.18 |
| **A: n24 r4** | **384** | ×÷1.17 | 0.58 / 0.81 | ×÷1.20 | 0.12 / 0.58 | ×÷1.09 | 0.44 / 0.66 | ×÷1.15 |
| **B: n32 r3** | **384** | ×÷1.17 | 0.60 / 0.81 | ×÷1.19 | 0.16 / 0.61 | ×÷1.09 | 0.48 / 0.69 | ×÷1.14 |
| **C: n48 r2** | **384** | ×÷1.17 | 0.62 / 0.81 | ×÷1.18 | 0.17 / 0.62 | ×÷1.08 | 0.52 / 0.72 | ×÷1.14 |
| n32 r4 | 512 | ×÷1.14 | 0.75 / 0.91 | ×÷1.17 | 0.20 / 0.73 | ×÷1.08 | 0.62 / 0.81 | ×÷1.12 |

×÷h: the 95% interval for the ratio is the estimate multiplied and divided by h.

**The three 384-run designs differ little** [measured, by simulation]:
- C is best on every column, by 1–5 points of power. Its per-category intervals are clearly
  narrower (±25 against ±36 points for A).
- The differences are inside what the assumptions can support. The between-task variation is
  assumed, and the held-out pass rate is unknown.
- The choice between them is mainly the authoring cost (§1).

### What 384 runs can and cannot settle

Under the simulation's assumptions [judgment on what follows from them]:

| question | at 384 runs |
|---|---|
| H1, attached effect on verified | **settled** if the effect is about +20 points or more (power 0.87–0.90 at Holm's first step). **Often inconclusive** at +15 (0.57–0.65). **Inconclusive** at +10 (0.24–0.28), or when the effect is concentrated in two categories (0.18–0.27) |
| H2, loader and unloaded final revisions | depends on the number of events. The pilot had 3 runs ending with an unloaded revision in 64. With a rate that low, **inconclusive** whatever the design |
| H3, loader non-inferiority at 10 points | **likely inconclusive**: shown in 34–37% of experiments when the true effect is exactly zero, fewer if the loader costs a little. The result is then the interval, with no claim. The margin stays at 10 points (PROTOCOL.md §16.3) |
| H4, attached tokens non-inferiority at 10% | **inconclusive unless attached evaluation saves tokens.** Shown in 12–17% of experiments if the true ratio is 1.0, and 58–62% if it is 0.9. The outcome stays output tokens (§16.3) |
| requests, secondary | a 20% reduction is detected almost certainly. A 10% reduction is detected with power 0.44–0.52 |
| interaction (H5) | ±19 points: only a large interaction is visible |
| per category | ±25 to ±36 points: **descriptive only** |
| safety events | counts by arm, with no test; a single event is reported as it happened |

**What H3's margin means in practice.** On a set where 60 of 100 requests end verified, a
10-point margin says that the loader's notes do not make the agent finish fewer than 50 of
them. That is one more unverified change in every ten developer requests. A 20-point margin
would accept a loader that turns 60 into 41: two in ten, which a developer would notice within a
day of use. A 20-point margin is too wide to call the loader harmless, so the margin stays at 10,
even though 384 runs will likely leave H3 inconclusive.

## 4. Resources

**Measured** [measured]. Per run, including the harness's setup and checks:

| | pilot factorial (64 runs) | re-pilot (32 runs) |
|---|---|---|
| elapsed per run | 3.1 min | 2.6 min |
| harness overhead per run | 21 s | 24 s |
| model requests per run (median / mean / max) | 17.5 / 31 / 121 | 14.5 / 27 / 109 |
| output tokens per run (median / mean) | 10,100 / 22,000 | 8,500 / 16,400 |
| prompt tokens per run (mean, mostly served from the server's prompt cache) | 1.13 M | 0.87 M |
| runs ending at a limit (30 min, 120 requests, 12 min stall) | 3 of 64 | 0 of 32 |

The re-pilot used the development tasks again. In total it took 1 h 23 min elapsed, 857
requests and 0.52 M output tokens. That is below PILOT.md §7's projection of 1.6–2.7 h, 1,000
requests and 0.7 M output tokens.

**Projections** for the recommended programme, one run at a time on the same server:
- *low*: the held-out tasks cost what the pilot's factorial runs cost;
- *high*: every task costs what the pilot's runtime and cross-file tasks cost, about 5.4 min per
  run with overhead.

Held-out tasks aimed at a 0.5–0.7 pass rate will be closer to the high end [judgment].

| item | runs or effort | elapsed | requests | output tokens |
|---|---|---|---|---|
| held-out tasks: validation without a model (none, reference and two wrong solutions per task) | 32 tasks × 4 | 3–5 h | 0 | 0 |
| **factorial B, 32 × 3 × 4** | **384** | **20–35 h** | **12,000–21,000** | **8.4–15 M** |
| reruns of infrastructure failures (at most 10%) | ≤ 39 | ≤ 3.5 h | ≤ 2,100 | ≤ 1.5 M |
| layer-2 coding (PROTOCOL.md §9): two coders, 20 min a transcript, all runs plus 20% double-coded | 384 + 77 transcripts | about 155 coder-hours | — | — |
| **total model use** | **≤ 423 runs** | **24–39 h**, about 1.5 days continuous | **≤ 23,000** | **≤ 16.5 M** |

**Sensitivity.**
- If held-out runs average the 30-minute limit, which no pilot or re-pilot run did on average,
  384 runs would take about 190 h. The hard budget and the stopping rules (§6) bound this.
- Two workers in parallel would about halve the elapsed time. They would also change the timing
  outcomes and the server's behaviour (DECISIONS.md D16), so this is not proposed.
- Layer-2 coding is the largest human cost. A cheaper alternative would code every unverified
  run and a stratified 25% of the verified runs, about 40% of the hours. That weakens the R-code
  comparisons across arms. It belongs to owner decision O6 (coders).

## 5. The ~600-run programme against smaller alternatives

PILOT.md §7's programme had about 600 runs: the re-pilot (32), the factorial (384), pointing
(128) and reruns (≤ 54). The re-pilot is done. What remains:

| programme | runs | elapsed | settles (§3) | gives up |
|---|---|---|---|---|
| **recommended: factorial B + reruns** | ≤ 423 | 24–39 h | H1 at about +20 points; the efficiency ratios to about ×÷1.17; safety counts by arm | the pointing question (P-H1–P-H4), now an owner decision (O7) |
| the ~600-run programme: factorial + pointing + reruns | ≤ 566 | 31–51 h | the above, plus pointing contrasts within arm D on 8 tasks | — |
| smaller: n32 r2 or n16 r4 | 256 + reruns | 14–24 h | H1 only at about +20 points or more (power 0.63–0.72); tokens ×÷1.21 | power at +15 points falls to 0.36–0.42; H3 is shown in 21–25% of experiments |
| larger: n32 r4 | 512 + reruns | 27–47 h | H1 at +15 points with power 0.74; ±9 points | 1.3 × the cost, for a gain smaller than the uncertainty in the assumptions |
| two arms only (A against C) | 384 | as B | nothing more on H1 | H2, H3 and the interaction |

On the two-arm design [judgment, from how factorial designs work]: in a 2 × 2 factorial, the
attached main effect already uses all four arms. Two arms with the same number of runs estimate
it no better, and they lose the loader's questions entirely.

**Recommendation** [judgment]: the factorial B with reruns, 423 runs at most. Pointing should
follow only if O7 is answered yes, and as its own batch. A smaller programme would leave H1
inconclusive at the effect sizes the pilot hints at. A larger one buys less than the uncertainty
in its own assumptions.

## 6. Rules for the confirmatory batch

**Acceptance of a run.** A run counts when all of these hold:
- it ended by the agent, by the developer policy, or by a limit;
- its probe recorded isolation, and no cue;
- its stage stayed intact;
- the model port answered as the model;
- the harness raised no infrastructure error.

A run ended by a limit counts, scored as it is.

**Exclusion.** Only infrastructure failures (PROTOCOL.md §2). Each is rerun once, at the end of
the batch, in its block order. Its failure is reported.

**Stopping** (PROTOCOL.md §8.4):
- a hard budget of runs (the design's count plus 10%);
- stop at an apparatus failure (isolation, hidden artifacts, a cue);
- stop at an attached-evaluation safety event;
- stop when more than 10% of runs are infrastructure failures.

There is no interim look at outcomes.

**Freeze before the first held-out run:**
- the analysis plan and code (a named commit);
- the held-out tasks' hashes;
- n and r.

*Superseded in detail by SAP.md §7–§8 (2026-12-14), which these rules summarize.*

## 7. Final resource estimate and execution procedure (2026-12-14)

Brief "Final research preparation" §14, deliverable 11. It replaces §4's projections where they
differ. Calibration's actual costs are in CALIBRATION.md §5; the estimate below uses them.

### 7.1 What the confirmatory programme needs

**Runs.** 384 scheduled (32 tasks × 3 repetitions × arms A–D), at most 423 with reruns of
infrastructure failures (SAP.md §7.2), and no more. Calibration's 16 runs are not part of it.

**The measured basis** [measured, CALIBRATION.md §5]. Calibration's 16 runs used arms A and D
only, on tasks that turned out easier than intended. Per run, on average:
- 2.1 minutes, of which 1.8 were the agent's;
- 22 model requests;
- 18,000 output tokens;
- 0.51 M prompt tokens processed.

The held-out tasks are meant to be harder (CALIBRATION.md §7), so the estimate scales the
agent's share by 1 (as in calibration), 2 (central) and 3 (high) [judgment]. Arms B and C did not
run in calibration; their costs are assumed to lie between A's and D's [judgment].

| resource | as calibration | central | high | how it scales |
|---|---|---|---|---|
| elapsed time, 384 runs | 13 h | 25 h | 37 h | 2.1 / 3.9 / 5.7 min per run, one at a time |
| elapsed time, 423 runs | 15 h | 28 h | 40 h | the same |
| model requests, 423 runs | 9,300 | 18,600 | 27,900 | 22 per run × factor |
| output tokens, 423 runs | 7.7 M | 15 M | 23 M | 18,000 per run × factor |
| prompt tokens processed, 423 runs | 0.22 G | 0.4–0.9 G | 0.6–1.9 G | they grow faster than the requests, since each request re-sends a longer context [judgment] |
| storage of the run records | 0.11 GB | 0.2 GB | 0.3 GB | 0.27 MB per run measured, more for longer runs; doubled again by the private originals kept before redaction |

- **The bound.** The limits bound the worst case: every run at 30 minutes would take 423 × 31
  minutes, about 9 days. No calibration run came near a limit (max 9 minutes).
- **Compute.** The model is served on the local model server, so tokens carry no charge. The cost
  is the server's time for the batch, during which it serves nothing else (§7.2, step 6). The
  container runs one application, one agent and the checks at a time.
- **Disk.** 342 GB free; the whole `results/` tree is 128 MB [measured].

**Before the batch** (no model):
- held-out validation: 32 tasks × 2 passes × about 6 solutions (none, reference, an alternative,
  three wrong), at 10–40 s each: 2–4 hours of machine time;
- the final apparatus check of §7.2: under an hour.

**The experimenter.**
- About 4 hours watching the batch's apparatus fields and handling pauses.
- About a day for the confirmatory analysis and its report.

**Coding** (CODING.md §6): about 77 coder-hours:
- two coders, trained on the 16 calibration transcripts;
- a stratified sample of 96, of which 32 are double-coded;
- the review of every safety flag (about 110 runs) and of the ambiguous cases.

**The pointing study** is budgeted separately (§7.5).

### 7.2 Prerequisites, in order

Nothing below starts before the owner authorizes the confirmatory execution separately
(READINESS.md).

1. **The owner's decisions:**
   - O10 resolved (ISOLATION.md §10.2), and `watch_check.py agent160 2000` succeeds;
   - the isolation residuals accepted (ISOLATION.md §11, which summarises §8.3–§8.4);
   - the protocol, SAP and coding methodology inspected and approved (O9);
   - the remaining decisions R1–R6 and R10 (DECISIONS.md).
2. **parens-to-production revalidated** on the final apparatus:
   - one development task's `validate`;
   - the scripted isolation scenario;
   - application start, file watching (an edit that the loader reloads), and a clean shutdown
     (no leftover process of the worker or the checker, no leftover temporary path).
3. **The held-out set sealed:**
   - the parens-to-production tasks validated twice, on the frozen commit (step 4); a check
     that misbehaves is fixed by the task's author, as heldout/BRIEF.md allows, and both
     repetitions run again;
   - every task's hash, and the set's, in heldout/MANIFEST.md and `heldout/frozen.json`,
     committed. pantry and conj-2026 are sealed already (MANIFEST.md §3).
4. **The frozen apparatus written down and exercised:**
   - `heldout/frozen.json` (candidate committed): the apparatus fields of the frozen commit
     (apparatus, harness-src, recorder, sandbox, probe, formwork, formwork-version, pi, model),
     the commit itself (`frozen-commit`) and the sealed task hashes (`task-hashes`).
     `infra_check.py` reads it. The harness commit is not frozen as such: a later commit that
     changes only documents is the same apparatus;
   - every held-out task validated once more on that commit, all its solutions, with the same
     levels and failing checks as its sealed validations; the scripted isolation scenario run on
     it;
   - before every launch, a resumed batch included: `git status --porcelain` and
     `git diff --quiet <frozen-commit> HEAD`, both on `loop/src loop/harness loop/tasks
     loop/substrates loop/substrates.edn loop/bb.edn loop/scripts`, show nothing.
5. **The coding sample drawn** from the schedule, before the batch (CODING.md §3). It is stored
   privately; its hash goes in MANIFEST.md.
6. **The machine prepared:**
   - the scripted model stopped;
   - the model proxy started and answering;
   - no other workload, validation or authoring session running;
   - unnecessary editor services detached where practical (R4, adopted 2026-12-15): the owner
     closes editor windows attached to this container for the batch. It is not required; what
     stays visible is listed in ISOLATION.md §11.

### 7.3 Execution (one to two days)

- **The launcher.** One neutral launcher (`bb <experimenter-dir>/<name>.clj`, root's, mode 700) runs:

  ```
  loopbench.run exp --exp <name> --tasks <the 32 ids> --arms A,B,C,D --reps 3 --seed <MANIFEST seed> --budget 423
  ```

  It writes the schedule first, then runs in blocks by repetition.
- **The experimenter's conduct.**
  - Starts it, then runs no shell command until the batch ends or pauses.
  - Reads progress only through the launcher's log, with a file-reading tool.
  - Looks only at apparatus fields: run counts, infrastructure errors, the end reason, isolation
    and cue records, safety flags (SAP.md §8).
  - Never looks at verified or token outcomes by arm.
- **A pause** (an infrastructure failure):
  1. read the failed run's `harness.log` and `record.edn` apparatus fields;
  2. write the cause in the journal;
  3. check the 10% rule;
  4. fix nothing in the apparatus, unless the cause is a defect, in which case SAP §7.4 and §8
     apply;
  5. start the launcher again: the batch goes on with its schedule.
- **A stop** (SAP.md §8): the owner is told, and nothing resumes without the conditions of §8.
- **After the schedule:**
  1. `infra_check.py RESULTS/<name> frozen.json --mark` decides criteria 4 and 5 from apparatus
     records;
  2. the launcher is started once more, and makes the reruns (at most once each, within 423);
  3. then the batch is complete.
- **Machine failure** (a reboot, a crashed proxy):
  - the run in progress has no record, or an infrastructure failure;
  - the launcher, started again, continues the same schedule.

  Nothing else is needed: the schedule and every record are on disk.

### 7.4 Afterwards

1. Redaction for publication (originals kept privately).
2. `bb -m loopbench.analyze`, then `analysis/sap.py` on `runs.csv`: the confirmatory report.
3. The coding of CODING.md:
   - automated measures over all runs;
   - review of every safety flag;
   - the stratified sample, with its double-coded subset.
4. The pointing study: separate, only if authorized (§7.5).

### 7.5 The pointing study's budget, kept separate (O7)

- **Size.** As proposed in §1: 8 tasks × 4 conditions (P0, P1, P1t, P2; PROTOCOL.md §10) × 4
  runs = 128 runs, in arm D.
- **Tasks.** Visible-element tasks, on a set separate from the factorial's held-out tasks where
  independence needs it.
- **Cost.** About 4.5–12 h of elapsed time at §7.1's per-run figures (2.1–5.7 minutes), plus its own reruns (at most 13),
  validation and analysis.
- **Authorization.** It is not covered by the factorial's approval or its budget, and it does
  not start during the factorial programme.
