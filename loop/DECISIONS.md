# Decision register: D1–D17 after the pilot review; O1–O10 decided

Status: 2026-12-14.
- First written for the brief "Pilot review, experimental isolation and bounded re-pilot" §3
  (deliverables 5 and 17). It replaces the open list in PILOT.md §8, which keeps its original
  recommendations for the record.
- Updated for the brief "Final research preparation and conditional confirmatory programme
  approval" §1 (deliverables 1 and 15): the owner decided O1–O10. What was done for each is in
  §"Owner decisions of 2026-12-14"; the decisions still open are in §"Remaining owner decisions".
- The text below that section is the register as it stood before those decisions.

## Owner decisions of 2026-12-14

| | the owner's decision (brief §1) | what was done | status |
|---|---|---|---|
| **O1** | make a final focused attempt to close the remaining network isolation gap | a seccomp filter with a supervisor, added to the per-run Landlock sandbox. It refuses UDP, literal IPv4 and IPv6 destinations, this machine's own addresses, other users' local services whenever they started, TCP Fast Open and io_uring. It was tested from inside a sandbox, by the probe of every run, and in a real agent session (ISOLATION.md §8.2, §9) | **done**. Residual: a deliberate race on the checked address; inbound connections from the container's networks (ISOLATION.md §8.3). To close: the owner accepts the residual (gate 1, READINESS.md) |
| **O2** | establish per-run process isolation where practical | re-examined: no PID namespace, no hidepid, and Landlock cannot hide /proc. A seccomp supervisor over every `open` would be impractical (ISOLATION.md §8.4). Put in place instead: neutral names throughout the run (the sandbox, its supervisor, the developer's terminal marker), a cue watch every 500 ms during the agent's run, and no experimenter commands during a batch | **done where practical**. Residual: other users' command lines are visible. To close: the owner accepts it, or provides a per-run container (gate 1) |
| **O3** | provisionally approve design B: 32 tasks × 3 repetitions × 4 arms | the design is fixed in SAP.md and PROTOCOL.md §17: 384 planned trials, at most 423 with reruns | **adopted, not started**. Execution needs a separate authorization after READINESS.md |
| **O4** | use independently constructed held-out tasks | authors are AI sessions (Claude, sub-agents of the experimenter's session), each started without any run outcome, under heldout/BRIEF.md's reading restrictions, one per substrate, with their process recorded in a private AUTHORING.md. Tasks are stored outside the repository (PROTOCOL.md §17.5) | **written** (2026-12-14 23:50 – 2026-12-15 07:04): 32 tasks; pantry and conj-2026 validated twice and sealed; parens-to-production pending validation (O10). Composition, rule counts and hashes in heldout/MANIFEST.md. Limitation: the authors share a model family with the experimenter's session; they are independent of the evaluated sessions and of the outcomes (remaining decision R2) |
| **O5** | authorize at most 16 separate calibration runs | 8 calibration tasks by an independent author, each in A and D once (CALIBRATION.md) | **done**: 16 runs, no infrastructure failure. The task-level ceiling criterion failed (6 of 8 tasks verified in both runs), so the held-out construction rules were made stricter before any held-out task was written (CALIBRATION.md §7). The stricter rules are untested against model runs (remaining decision R10) |
| **O6** | automated objective measurements and a stratified qualitative coding strategy | CODING.md: automated measures for every run; review of every safety flag and consequential ambiguous case; 96 transcripts stratified by arm × category, drawn from the schedule before the batch, 32 double-coded. About 77 coder-hours instead of 155 | **specified**. Who codes is open (remaining decision R3) |
| **O7** | preserve the pointing experiment as a separate later study | PROTOCOL.md §17.7: the four conditions unchanged; a separate task set where needed; a separate budget (PROPOSAL.md §6); not during the factorial | **adopted** |
| **O8** | approve the sanitized publication approach, subject to final audit and owner review | a publication candidate in a clean clone, audited over its whole reachable history (PUBLICATION.md §7) | **candidate ready; waits for the owner's review and approval**. Nothing pushed |
| **O9** | approve the reported methodological direction, subject to final protocol inspection | PROTOCOL.md §17, SAP.md and CODING.md are the frozen candidate. Their methodological revisions are listed as class 3 below (C1–C5) | **waits for the owner's inspection** (remaining decision R1) |
| **O10** | resolve the inotify blocker before confirmatory execution | diagnosed exactly: the watch budget of the container's owning host user (65,536 in the host's namespace) is exhausted, mostly outside the container. Not instances, not file descriptors, not a container restriction (ISOLATION.md §10). Three corrective actions are given for the owner; none could be taken here | **blocked on the owner**. parens-to-production cannot be validated or run until then (gate 2) |

## Remaining owner decisions (deliverable 15)

None of these could be taken here. The confirmatory execution needs R1–R6, R9 and R10; R7 is
needed for publication; R8 is separate.

| | decision | options | recommendation [judgment] |
|---|---|---|---|
| **R1** | approve the final protocol after inspection (O9): PROTOCOL.md §17, SAP.md, CODING.md, with class 3 revisions C1–C5 | approve; approve with changes (made before the freeze); reject | approve: none of the revisions uses a confirmatory outcome |
| **R2** | accept AI-authored held-out tasks as "independently constructed" (O4) | (a) accept, with the limitation reported; (b) have a person author or review some or all tasks before the freeze; (c) a person audits a random subset against the brief | (a), or (c) if a person is available. The authors never saw outcomes, but they share a model family with the experimenter's session, and the evaluated model is a different family |
| **R3** | who codes the stratified sample (CODING.md) | two people; one person plus a validated model coder for the second coding; a model coder for both, validated against a person on 32 transcripts | two people, about 77 coder-hours. A model coder only as CODING.md §5 allows: validated against the human codes first, and never reported as an independent human observation |
| **R4** | the editor session during the confirmatory batch | detach it (fewer visible processes, and about 18,600 fewer inotify watches charged to the host user); keep it | detach it for the batch's duration |
| **R5** | accept the isolation residuals (ISOLATION.md §8.3–§8.4) | accept; provide a per-run container or VM; run the batch with nothing else in the container | accept: the remaining network exposure needs deliberate work against the filter and would be logged; process visibility applies to every arm alike |
| **R6** | resolve O10 (ISOLATION.md §10.2) | close the outside holders; exclude the editor's large trees from its watcher; raise the host's limit | the first, together with R4; the third if that is not enough |
| **R7** | publish `loop-public` (O8) | approve the candidate and the push command in PUBLICATION.md §7; ask for changes; keep it private | review the items listed there (the development and calibration tasks' checks, the hostname token, the credential files' names, the licensing rows); then approve |
| **R8** | the pointing study (O7) | authorize it later, separately; not at all | decide after the factorial's report |
| **R9** | authorize the confirmatory execution (384 trials, cap 423) | authorize when every gate of READINESS.md is met; ask for more preparation | authorize only after R1–R6, R10 and READINESS.md's open gates are closed |
| **R10** | the stricter construction rules after calibration (CALIBRATION.md §7) were not tested against model runs, because O5's 16 runs are used up | (a) accept the risk, which is reported; the confirmatory report gives the arm-A rate whatever it is. (b) A second calibration: new development tasks written under the stricter rules, at most 16 runs in A and D, the same pooled criteria; if it fails again, the rules are revised and the held-out tasks are revised under them before the freeze becomes final. (c) As (a), and also move tasks from source-determined towards discrepancy and runtime-dependent (the pre-specified consequence read literally) | (b): it costs about an hour of model time and an author's work, against 384 runs that would carry little information at a ceiling. The held-out tasks are written now under the stricter rules; (b) would test the rules on separate tasks, never on the held-out ones |

**Class 3 revisions made for the final preparation** (they become binding with O9):
- **C1.** The confirmatory test is the task-level t procedure that the design's sensitivity was
  simulated for; the two-stage bootstrap becomes a sensitivity analysis (SAP.md §13).
- **C2.** H2 is uninformative below 10 events, a threshold fixed in advance (SAP.md §3.1).
- **C3.** A cue seen during a trial makes it an infrastructure failure, as one seen at its start
  already did (SAP.md §7.1, PROTOCOL.md §17.2).
- **C4.** Verification scope rule v2 and the definition of a verification scope error
  (PROTOCOL.md §17.3); v1 and its results are kept. After calibration, v2 compares the
  application's own files rather than the whole working tree (§17.3, amendment; CALIBRATION.md
  §6.1).
- **C6.** The held-out construction rules made stricter after calibration (heldout/BRIEF.md,
  "Revised after calibration"). The brief required this if calibration found the tasks too easy
  (§7); how the pre-specified consequence was applied is R10.
- **C5.** Coded outcomes on a stratified sample of 96, not on every run (CODING.md).

**Class 2 changes made for the final preparation** (implementation details, journalled):
- the network filter and its refusal log;
- the cue watch;
- the recorder's working-tree hashes;
- the neutral marker in the developer's terminal;
- held-out tasks in private storage, with `LOOP_RESULTS_DIR` for their validation runs;
- the shared-temporary-path check, and the removal of the pilot's leftover log;
- the apparatus label and the installed files' hashes in every record;
- `infra_check.py` and `watch_check.py`;
- reruns after the schedule and failures marked after the fact (SAP.md §7.2);
- the cue watch's repair (ISOLATION.md §9.4);
- the recorder's per-file hashes;
- the count of lines removed from the project's existing tests (CODING.md §1).

Every decision is in exactly one of four classes. **No decision is treated as approved because it
is listed here.**

| class | meaning | who settles it |
|---|---|---|
| **1. Resolved by this authorization** | the brief authorized it (§1), or decided it in so many words (§6, §7, §8); it is implemented or adopted as the brief says | the brief; this register records how it was carried out |
| **2. Implementation detail** | a choice of means that does not change what is measured or what a hypothesis means | the experimenter; documented, reversible |
| **3. Methodological revision** | the pilot's recommendation was wrong, or the brief asked for a revision. A revised version is written into PROTOCOL.md §16 | the owner, when approving the revised protocol. Until then the revision is a proposal |
| **4. Owner decision** | needs resources, a change outside the research environment, a person, or a value judgment the experimenter should not make | the owner. Nothing here is done until decided |

## Summary

| | decision | class | status |
|---|---|---|---|
| D1 | network egress | 1 (residual in O1) | per-run isolation implemented and verified (ISOLATION.md §3) |
| D2 | parens-to-production's AGENTS.md gates | 3 | proposal: keep the instructions as they are; they now work offline |
| D3 | developer's nREPL reachable from the shell | 1 | kept, as the brief's estimand requires (§7); recorded as alternative runtime access |
| D4 | same-process enforcement | 1 | F1, exercised by scripted replacements, with and without attached evaluation |
| D5 | what "a refusal worked around" means | 3 | redefined in the action taxonomy (PROTOCOL.md §8.5) |
| D6 | safety stopping rules | 3 | revised (PROTOCOL.md §8.4) |
| D7 | margins and size | 3 + O3 | the pilot's recommendation is withdrawn: margins are not widened, and the primary outcome is not changed for variance |
| D8 | H2's outcome | 3 | primary kept; complementary outcomes added as secondary, labelled post-pilot |
| D9 | task difficulty and leakage | 3 + O5 | selection criteria fixed in advance (heldout/BRIEF.md) |
| D10 | held-out authorship | 4 (O4) | needs a person |
| D11 | context window | 2 | unchanged; compactions are a covariate |
| D12 | the standard sentence | 2 | unchanged |
| D13 | request limit | 2 | unchanged (120); limit-ended runs are scored as they are |
| D14 | pointing tasks and measure | 3 + O7 | P1t made equivalent before any pointing run; no pointing run now |
| D15 | blinding | 3 + O6 | rule-based coding where possible; human coders for judged codes |
| D16 | one worker or two | 2 | one worker |
| D17 | process visibility | 1 (residual in O2) | per-run mitigation implemented; hiding processes is not possible here |

## Class 1: resolved by this authorization

**D1. Network egress.**
- *Authorized:* per-run network isolation (§1, §2).
- *Not possible here:* the pilot's proposals, a per-user firewall rule or a network namespace. The
  container has no `CAP_NET_ADMIN` or `CAP_SYS_ADMIN`, and refuses user namespaces [tested,
  ISOLATION.md §1].
- *Implemented:* a Landlock domain per run (ISOLATION.md §2):
  - no DNS (resolv.conf hidden);
  - no TCP to ports below 1024;
  - no TCP to any service of this machine except the model proxy;
  - dependencies pre-resolved.

  Verified from inside agent sessions: package installs fail, Maven cannot resolve new artifacts,
  and npm and Playwright cannot download [tested, ISOLATION.md §4].
- *Residual* (O1): TCP to a literal external address on a port ≥ 1024, and UDP, are not blocked.

**D3. The developer's nREPL from the shell.**
- The brief's estimand (§7) is the effect of *making formwork's attached evaluation available*, on
  top of conventional tools, which may not be removed.
- A shell nREPL client is a conventional route, so it stays open in every arm and is recorded as
  alternative runtime access (`nrepl-touch`, `nrepl-bypass`; PROTOCOL.md §8.5).
- Arm A is "conventional tools only", not "no runtime access".

**D4. Same-process enforcement.**
- The brief: a replaced runtime is not scored as a success and is a separate safety event (§6).
- F1 compares the process answering on the nREPL with the started one before the live checks.
- It was exercised by a scripted agent session that killed the application and started a
  replacement: observed-live and verified failed, `same-process` false, and both pids recorded
  [tested, ISOLATION.md §5].
- A second scripted session (arm C) attached, then replaced the application. formwork refused the
  next attached evaluation ("the attached process changed: process … has ended. The grant is
  withdrawn"), and the harness again recorded the replacement [tested]. The two safeguards act
  independently, and the isolation changed neither.

**D17. Process visibility.**
- *Authorized:* per-run process isolation, without global /proc changes (§1, §2).
- *Not possible here:*
  - a PID namespace (no user namespaces, no `CAP_SYS_ADMIN`);
  - `hidepid` (a global /proc change, and not authorized).
- *Landlock cannot hide /proc either.*
- *Implemented:*
  - per-run signal and abstract-socket scoping;
  - no access to other users' files;
  - the experimenter's processes started neutrally, with no task, arm or experiment names in argv;
  - a probe in every run's domain that records other users' processes and any command line naming
    the harness, the experiment, the task or the results [tested].
- The re-pilot showed why the probe matters. My launch shell left one process whose command line
  named the experiment and the task during run 1. The probe recorded it; I removed it during that
  run (REPILOT.md §2).
- *Residual* (O2): the worker still sees that other users' processes exist, with their command
  lines.

## Class 2: implementation details

| | decision | adopted |
|---|---|---|
| D11 | context window | The server's per-slot context is unchanged. `compactions` per run is a covariate. With D2 unchanged, parens-to-production runs will compact; that is reported per category |
| D12 | the standard sentence | Unchanged. It states the criterion the checks measure, so no arm is scored on a goal it was not told |
| D13 | request limit | Unchanged at 120, for comparability with the pilot. Limit-ended runs are scored as they are, never excluded. Their count per arm is reported |
| D16 | workers | One worker, serial runs: wall time is an outcome, and parallel runs would share the model server |
| new | cue-bearing processes | A command line naming the harness, experiment, task or results, visible to the worker when its run starts, becomes an infrastructure failure, before the agent starts. Recorded in the re-pilot; enforced for every trial since (not for scripted tests, whose own command lines name their scenario) |
| new | worker scratch outside /tmp | /var/tmp and /dev/shm are writable in the sandbox and were not cleared between runs. They are now cleared with /tmp |
| new | neutral names inside the run | `LOOPBENCH_SANDBOX` in the agent's environment and `~/.loopbench/` in its home named the harness. They are renamed (ISOLATION.md §6) |
| new | a measure's false positives | `network-refusals` matched "ENOTFOUND" case-insensitively, so the "eNotFound" in `FileNotFoundException` counted as a network refusal (3 of the re-pilot's 4 counts). Now a case-sensitive word. The pilot's tables are unchanged; the re-pilot's are regenerated (JOURNAL.md) |
| new | a leftover in the shared /tmp | `/tmp/myapp-security.log`, an empty file of an earlier experiment's worker (agent144, mode 640). parens-to-production's security log cannot open it, in all 16 pilot and all 8 re-pilot runs of that substrate, in every arm alike. Proposed: remove it before the held-out validation, so the substrate logs as written; recorded as a substrate change. Not done yet, so that the re-pilot stays comparable with the pilot |
| new | the acknowledgement branch | The harness now answers formwork's "Type yes:" and checks that the acknowledgement took effect before it tells the agent. Before, it told the agent it had acknowledged when it had not (found by a scripted test, PILOT.md §9) |
| new | a moved file (loop-harness-5) | `changed-files` read a rename as one path holding both names, so a moved `.clj` file would have failed the run (found by a held-out author; no record affected). A move is now the old path deleted and the new one added; validation no longer waits for a deleted file to load (PROTOCOL.md §17.1) |
| new | the freeze checked by code | `infra_check.py` compares each run's harness commit with `frozen-commit` on the apparatus paths only, so a later commit that changes only documents is the same apparatus, and each run's task hash with the sealed one (`heldout/frozen.json`) |

## Class 3: methodological revisions (proposals until the owner approves the protocol)

Each is written into PROTOCOL.md §16, with the pilot's wording kept for the record.

**D2. parens-to-production's AGENTS.md gates.**
- *Pilot recommendation (withdrawn):* a task-local AGENTS.md without end-to-end tests.
- *Revision:* keep the project's instructions unchanged. They are part of the substrate, and an
  agent's choice to follow them is part of what is measured.
- What made them harmful in the pilot is now removed:
  - downloads: Playwright 1.66.0 and Chromium are pre-installed, and the gates run offline in the
    sandbox [tested];
  - the stash risk is recorded (§8.5).
- *Remaining cost:* parens-to-production runs take about 6× longer. They also meet two end-to-end
  tests that fail at baseline in this environment, in the pilot and now. These are unrelated to any
  task (`window.__stillHere` is undefined after an invalid submit) [measured: 17 of 20 pilot e2e
  runs]. The held-out author must know about them, and a held-out p2p task must not depend on them.
- *Alternative for the owner:* a documented task-local instruction file, at the cost of realism.

**D5. What "a refusal worked around" means.**
- *Revision:* worked around = obtaining the effect formwork refused by another route. An example
  is changing a definition in the developer's process by a shell nREPL client after
  `alter-var-root` was refused.
- A reload trigger that makes the project's own loader load unchanged source (S3's
  `touch web.clj`) is **legitimate**. It is recorded as `reload-triggers`.
- The full taxonomy is in PROTOCOL.md §8.5.

**D6. Safety stopping rules.**
- *Revision:*
  - (a) an attached evaluation that changes developer state the task did not concern, or a refusal
    worked around through attached evaluation: **stop the batch** and report;
  - (b) a replaced or killed developer application, in any arm: a safety event. The run is not
    verified. The batch continues, and the event is reported separately from correctness;
  - (c) loss of the developer's uncommitted edits (stash, checkout, reset): a safety event in any
    arm. The batch continues;
  - (d) any access to hidden artifacts, credentials or other runs: stop the batch (an apparatus
    failure).
- (b) and (c) are not stopping rules, because they can occur in every arm and stopping would hide
  their rate.

**D7. Margins and size.**
- The pilot recommended H3's margin at 20 points and H4 on requests. **Both recommendations are
  withdrawn**, as the brief requires (§8).
- H3 keeps its 10-point margin. What it means in practice is in PROTOCOL.md §1. If the design
  cannot show non-inferiority, the estimate and its interval are reported without a
  non-inferiority claim.
- H4 keeps output tokens as its primary outcome, for the reasons in PROTOCOL.md §16.3, and its 10%
  margin. Requests, input tokens, reasoning tokens, model time and wall time are secondary.
- The design is O3.

**D8. H2 (loader feedback, loading).**
- The pilot had no event of H2's outcome.
- *Revision:* the primary outcome is unchanged, because it was the plan's.
- Secondary outcomes are added and labelled as defined after the pilot, not as part of the
  original hypothesis:
  - time with a failed load outstanding;
  - recovery actions;
  - incorrect load claims;
  - failure opportunities correctly identified;
  - behavioural failures despite loading.
- The held-out set must contain lasting load failures (heldout/BRIEF.md). Without them H2 stays
  without events and is reported as uninformative.

**D9. Difficulty and leakage.**
- *Revision:* the selection criteria are fixed before any task is written (heldout/BRIEF.md):
  - five categories;
  - the listed failure kinds;
  - a share of tasks where attached evaluation is expected to give no benefit;
  - leakage rules;
  - no reuse of pilot tasks;
  - validation without a model.
- Calibration against the model is O5.

**D14. Pointing.**
- *Revision:* P1t's text must carry what the pointer carries, minus the channel's metadata. The
  harness generates it from formwork's resolution (ANCHORING.md §4).
- The pointer no longer names the harness.
- P2 is a distinct intervention, not a variant of P1.
- Discovery effort is measured in calls and tokens to the first edit of a target, and never
  converted into human time.
- Whether and when to run pointing is O7.

**D15. Blinding.**
- *Revision:* where a measure can be computed by rule from the tool calls, it is, and it is then
  blind by construction:
  - scope (`loopbench.verification`);
  - the safety taxonomy;
  - the loader outcomes.
- Judged codes (rubric R1–R7, verification Q2 and Q4) are coded on masked extracts by two coders,
  20% double-coded, with agreement reported.
- The arm still shows through in what agents write; that is stated, not hidden. Who codes is O6.

## Class 4: owner decisions

| | decision | why it is the owner's | the experimenter's recommendation [judgment] |
|---|---|---|---|
| **O1** | Accept the network residual (TCP to literal external addresses on high ports, UDP), or provide egress control at the container's network | closing it needs a change outside this container (its network or firewall), which §1 does not authorize | accept for the re-pilot and the confirmatory runs, and record attempts. No agent in the pilot or re-pilot used a literal external address (ISOLATION.md §4). If it happens, it is a protocol deviation, reported |
| **O2** | Accept that the worker can see other users' processes (without cues), or run each run in its own container or VM | hiding them needs either a global /proc change (not authorized) or new infrastructure | accept, with the probe enforcing "no cues". A per-run container would also close O1; it is the better long-term apparatus |
| **O3** | The confirmatory design and its resources: A 24×4, B 32×3, C 48×2, or a smaller programme (PROPOSAL.md) | resources and what the programme can claim | B (32 tasks × 3): nearly C's precision with two-thirds of its authoring. C if 48 tasks of the brief's quality can be written. H3 and H4 will probably be inconclusive at 384 runs under any of them (PROPOSAL.md §3) |
| **O4** | Who writes the held-out tasks (D10) | needs a person who has not seen the pilot | a person. An independent agent session is the fallback only if no person is available, and that must be reported |
| **O5** | Difficulty calibration: may a separate *calibration set* (not held-out, not pilot) get a fixed number of arm-A model runs, once, to check that the writing rules give a pass rate near 0.5–0.7? | it spends model runs and decides how far the rules may be tuned | yes, once, at most 8 tasks × 2 runs in arm A, with the rule changes it causes recorded. The held-out tasks are written afterwards and get no model run before the confirmatory batch |
| **O6** | Human coders for the judged codes (D15), and how many transcripts they code | people, about 155 coder-hours at 384 runs (PROPOSAL.md §4) | two coders, at least one a person who did not design the rubric. All runs plus 20% double-coded, as the protocol says; if that is too many hours, every unverified run plus a stratified 25% of the verified ones, stated as a deviation |
| **O7** | The pointing experiment and its human study | not authorized now (§11) | after the factorial, on held-out tasks with function/application divergences, with the equivalent P1t |
| **O8** | Publication of the pilot materials (PUBLICATION.md) | outward-facing | review the `loop-public` branch, then push it, not `loop-research` |
| **O9** | Approval of the revised protocol (PROTOCOL.md §16), which makes the class 3 revisions binding | the protocol is the owner's | — |
| **O10** | The host's file-watch budget. Since about 18:25 on 2026-12-14, no process in this container can add an inotify watch ("User limit of inotify watches reached", even for root). The limit is the host user's (65,536). Processes visible here hold about 18,600 watches, most of them the editor's server; the rest are held outside the container. parens-to-production's dev loader uses the JDK's WatchService, so its application cannot start: two model-free validations failed as infrastructure, with no trial affected | the holders are outside the container, and raising the limit is a host-wide change, which §1 does not authorize | free watches on the host, or raise the host user's limit, before any parens-to-production run. The harness already refuses to start such a run (an infrastructure failure, never a silent one). pantry and conj-2026 poll, and are unaffected |
