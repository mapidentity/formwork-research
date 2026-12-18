# Readiness for the confirmatory programme

Status: 2026-12-15, brief "Final execution gates" §8 (the final readiness report). It replaces
the version for the brief "Final research preparation". Labels: [measured], [tested], [read],
[judgment].

**Verdict: authorized and launched.** The owner approved R1, accepted R5 subject to focused
checks, and authorized R9 on 2026-12-15. The checks passed and their resolutions were approved
(ISOLATION.md §11.7; DECISIONS.md §"Execution authorization", E1–E7). The batch was started
under the procedure below.

## The gates

| # | gate | status | evidence |
|---|---|---|---|
| 1 | isolation residuals resolved or explicitly accepted | **met: accepted (R5), focused checks passed (ISOLATION.md §11.7)** | the network filter built and tested (ISOLATION.md §8.2, §9); the residuals listed exactly, validated protections apart from assumptions (§11.1–§11.2); the confidential material unreadable from inside an agent session (§11.4) [tested] |
| 2 | the inotify blocker resolved | **met** | the owner raised the host's limit to 524,288; `watch_check.py agent160 2000` adds 2,000 of 2,000 [measured, 08:08 UTC] (ISOLATION.md §10.4) |
| 3 | all three substrates validate on the final apparatus | **met** | pantry and conj-2026 as before; parens-to-production: a development task's validation, file watching, three scripted sessions, the ten held-out tasks twice, a clean shutdown (ISOLATION.md §10.4) [tested] |
| 4 | hidden artifacts and application identity | **met** | unchanged; the protected stage intact in every run since [tested] |
| 5 | developer policy branches | **met** | unchanged; arm B's `question` session on loop-harness-5 ended as the policy says [tested] |
| 6 | calibration complete | **met, with its finding** | the owner accepted the remaining difficulty risk; no further calibration (R10) |
| 7 | held-out benchmark constructed, validated and frozen | **met** | 32 tasks, each validated twice with identical results, all on loop-harness-5; sealed; set hash `11aea8cb…` (heldout/MANIFEST.md §3) |
| 8 | SAP frozen | **approved (R1); version 1.1 with the pre-execution amendment** | SAP.md, `analysis/sap.py`, hashes in heldout/MANIFEST.md §4.2 |
| 9 | coding methodology | **specified (R3 adopted)** | CODING.md §8: who codes, model-assisted coding exploratory and labelled as such |
| 10 | harness revisions recorded | **met** | PROTOCOL.md §17.1; no harness change since 03716dc |
| 11 | dependency caches | **met** | every substrate's validations and scripted sessions ran offline on the prepared caches [tested] |
| 12 | reset and cleanup | **met** | no leftover process or path after any validation or scripted session; the recovery test [tested] |
| 13 | publication privacy | **met** | the audited candidate pushed as authorized (R7); PUBLICATION.md §7.5 |
| 14 | immutable identifiers without exposing tasks | **met** | heldout/frozen.json (final), heldout/components.json, heldout/MANIFEST.md §3–§4 |

## Pre-launch checks (brief §7), 2026-12-15, 09:08–09:20 UTC

No model run. Every check on loop-harness-5 [tested]:

| check | result |
|---|---|
| order randomized | `schedule.csv` from the harness's own `schedule` function, seed 20261220: 384 runs, each task × arm × repetition once, 96 per arm, 128 per repetition; blocks by repetition, each task's four arms together, a different task order per repetition. Arm order within a task block is random, not balanced: in first position A 16, B 23, C 30, D 27 of 96 (24 expected). The seed was fixed before drawing and is kept |
| arms configured | the four environments, from `agent.clj` and as recorded by the runs: A (`p2p-offline`), B (`question`), C (`uncertain`), D (`isolation`, `confidential`) on loop-harness-5 |
| frozen task and apparatus identifiers | the pre-flight `<experimenter-dir>/f.sh`: apparatus paths equal 03716dc, no uncommitted change; recorder, sandbox, probe, harness source; formwork 1a97fc9 / `formwork 0.5.0`, Pi 1.9.1, the model id, loop-harness-5; the bases, home templates and formwork installation; the 32 task hashes. All pass |
| dependencies | every substrate validated and ran scripted sessions offline on the prepared caches |
| runtime identity | the model proxy started, answered, and served only `unsloth/Qwen4-35B-A3B-GGUF` (no generation); then stopped again. The applications' identity: `:same-process` true in every validation and session; formwork's identity check completed in arms C and D |
| clean resets | after every validation and session: no process of the worker, the checker or `nobody`, no temporary file of theirs, no shared temporary path |
| check operation | 112 held-out validations of parens-to-production plus 113 of pantry and conj-2026 on loop-harness-5: correct solutions verified, wrong ones not, identical across repetitions |
| resources | 341 GB free; 2,000 inotify watches as the worker; the lock free |
| isolation safeguards | probe and watch in every session: no cue, no readable environment; the `confidential` session (ISOLATION.md §11.4) |
| recovery after interruptions | a throwaway experiment of 4 runs, the model port answering nothing: every infrastructure failure paused; each relaunch went on with the next scheduled run; after the schedule each failure was rerun once, in order; the budget stopped the batch at 6 of 6 with infrastructure failures counted; at a budget of 10 the batch ended "DONE" with no second rerun |
| accurate metrics | requests and tool calls in five scripted sessions equal the scripted model's own log (12, 2, 3, 1, 5 requests); arm C's 2 attached evaluations recorded with their outcomes (1 interrupted, 1 completed) |
| unit tests | 5 namespaces pass |
| pre-flight negative controls | a decoy process naming the experiment and a stopped proxy each made the pre-flight fail |

## Resources (final estimate)

Unchanged from PROPOSAL.md §7.1. The scripted and validation timings measured today do not
change it, since no model ran:

| | 384 runs | 423 runs (all reruns) |
|---|---|---|
| elapsed, central (3.9 min per run) | 25 h | 28 h |
| elapsed, high (5.7 min) | 37 h | 40 h |
| elapsed, bound (every run at its 30-minute limit) | — | about 9 days |
| model requests, central | — | 18,600 |
| output tokens, central | — | 15 M |
| storage | — | about 0.2 GB, doubled by the private originals |

The model server serves nothing else meanwhile. The experimenter watches apparatus fields
only, about 4 hours over the batch; analysis about a day. Model-assisted coding (CODING.md §8)
needs no coder-hours; the owner's audit of the flagged-run list about 2 hours.

## The start procedure (SAP.md §8.1)

1. `bash /workspace/research/bench/scripts/model_proxy.sh start`
2. `bash <experimenter-dir>/f.sh`: every line PASS
3. `bash <experimenter-dir>/w.sh 128 >> <experimenter-dir>/w.log 2>&1`, as a background command, without changing
   directory. `<experimenter-dir>/w.clj` runs
   `loopbench.run exp --exp loop-confirmatory --tasks <the 32 ids of heldout/plan/tasks-arg.txt> --arms A,B,C,D --reps 3 --seed 20261220 --budget 128`,
   with the records in `/workspace/research-private/results` (E5).

Then no shell command until the batch pauses or stops. The log is not read meanwhile (E4). At
each stop or pause (SAP.md §8.1):
- `infra_check.py --mark`;
- `checkpoint_safety.clj`;
- the 10% rule;
- `f.sh`;
- then step 3 again: with 256 after repetition 1, with 384 after repetition 2, and with 423 after
  repetition 3, for the reruns.

## What would make the programme fail even with every gate met [judgment]

- **The difficulty of the held-out tasks** sets the design's sensitivity (SAP.md §9). The
  stricter construction rules are untested against model runs; the owner accepted that (R10).
  If the tasks sit at the ceiling or the floor, the binary outcomes carry little information.
  The benchmark is not revised on confirmatory outcomes.
- **The model server's speed.** The elapsed-time estimate assumes its current speed with nothing
  else running on it.
- **Process visibility.** The worker can list other users' processes. The watch catches
  cue-bearing ones but not a command shorter than 500 ms, so the conduct rule carries the weight
  (ISOLATION.md §11.5 shows the limit directly).
