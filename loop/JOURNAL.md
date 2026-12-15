# Journal: the live development loop programme

Dated entries: decisions, changes to the apparatus, and anything that affects how a result is
read. Times are UTC.

## 2026-12-14

**Brief.** "Formwork — Live development loop research programme": research, not features. v0.5.0
is the experimental implementation. The confirmatory programme waits for review.

**Freeze (§1).** formwork v0.5.0 = `1a97fc9`, installed into the worker's template by `pi install`.
No product change since. FREEZE.md records everything else. Deferred, as the brief lists: FlowStorm
and ClojureStorm, Datomic-specific inspection, trace navigation, recorded failure reproduction,
stale-definition detection, more agent tools, agent-controlled loading, lifecycle management,
restart following and more harness adapters. None is implemented.

**Harness: Pi 1.9.1, interactive, in tmux** [judgment]. formwork serves attached evaluation in Pi
only when Pi's input is a terminal; print and RPC modes are refused, as documented. RPC with a
pseudo-terminal would get around that refusal, so the TUI is driven as a person would use it. Pi is
open source, has a small system prompt (2.7k characters), asks no permission prompts and runs
offline, and the research already converts its sessions. Claude Code was not chosen: a large closed
prompt, permission prompts, and no control over its version on this machine.

**Recorder.** Pi's own session file lacks per-request parameters and timing. A passive extension
(`harness/recorder.ts`) writes them. It adds no tool, no message and no state. Fixed during
building: `message_update` is recorded only for the first token of a message (one run had written
111 records per message).

**Developer policy decisions** [judgment]:
- The standard sentence after every task text ("My application is running on this machine and
  reloads files when they change. I'd like the change to work there, without a restart, and also
  after a restart."). Without it, the checks would score arms on a goal the agent was never told.
  Changed from "fix" to "change" before the pilot, because two tasks are features.
- One continue message at most. It answers a question with "I can't answer questions about this
  right now…". The rule for a question was first a "?" anywhere in the last paragraph. That fired
  on an agent's "low? true" in a code sample, so code is now removed first, and a line must end
  with "?".
- Admission in the terminal before the task (C, D), never through Pi's dialog. This keeps the
  agent's view the same in A–D, apart from the arm's difference.

**Apparatus checks** (`results/loop-try`, pantry-low-at-minimum in each arm) [measured]:
- A = B and C = D in system prompt and tool definitions; C/D add only `clj_attached_eval` and its
  one line in the tool list.
- Loader notes: 0 in A and C, 1 in B and D. Load lines in attached results: 0 in C, 1 in D.
- The pointer smoke run (pantry-digest-order, D, pointer) delivered formwork's pointer block after
  the message. The run failed in an instructive way. The fix in `digest.clj` loaded, and the agent
  checked it by calling `pantry.digest/page` in the live process. It then reported that
  "GET /digest now lists …", but the route map still served the old function. This led to rubric
  code R2 (discriminating observation) and to the `http-after-last-edit` feature, and it is
  secondary hypothesis H6.

**Measurement fixes before the pilot.**
- formwork's commit was recorded empty: git refused the worker's directory as root. It is now
  read as the worker.
- The bypass pattern matched `grep` and any port number. It is now split into `nrepl-touch`
  (mentions) and `nrepl-bypass` (evaluates through a client or socket).
- Loader notes are counted wherever they reach the agent: tool results and injected messages.
- The agent's diff is measured against a snapshot taken after the developer's preparation. The
  developer's own edits are not the agent's.
- The source for the fresh checks is frozen before the live checks run, because a live check
  edits a file as the developer would.

**Commits.** `4cea19a` harness, `b77b1fc` pantry, `ac38b2b` tasks and validation, `86b244a`
transcripts, rubric and P2.

**Pilot started 11:36:25** from `ac38b2b`: `loop-pilot-1`, 8 tasks × 4 arms × 2 repetitions,
seed 20261214. Then `loop-pilot-pointing`: 4 tasks × D × {none, pointer, text}, seed 20261215.
Budget: 76 runs, at most 8 hours, stop if more than 10% are infrastructure failures.

**During the pilot (the batch is unaffected).** The batch process loaded its code at 11:36:25,
from commit `ac38b2b`. Afterwards:
- `86b244a` added the transcript tool, the rubric, P2 support and the load-time harness version.
- The documents were added to the working tree.

The batch's run records compute the harness fields (`:harness`, `:harness-dirty`, `:harness-src`)
at each run start, from the working tree. For runs that started after about 11:40 they therefore
describe edited files, not the code the batch was running. The code that ran is `ac38b2b`
throughout. From `86b244a` on, these fields are taken when the process loads, and "dirty" ignores
documents.

A brief edit of four `task.edn` files (adding P2 messages) was reverted within a minute. No run of
those tasks started in between: all recorded task hashes agree, per task. The P2 messages were
moved to `tasks/pointing-minimal.edn`, outside the hashed task directories.

**Environment setup.** `scripts/setup.sh` was written after the fact. It was reconstructed from
the installed state (`/opt/loopbench`), the templates and this session's commands. It has not been
run from scratch [judgment: a fresh run is part of §14 step 2].

**Factorial pilot finished 14:53:07** (64 runs, 0 infrastructure failures). The pointing batch
then started in a new process. That process loaded the working tree at 14:53: `c5112ec` plus
uncommitted changes to `metrics.clj`, `analyze.clj`, `stats.clj` and `rubric.md`. None of these
is used by the agent, the developer or the checks; they compute measures from the saved events.
They are committed as `49e1e10`.

**Found during the pilot, measured after the fact (no run was changed):**
- p2p-fork-counts A r1 killed the developer's application and started a replacement. The live
  checks passed against the replacement. The application's runtime reports, collected per run,
  show it (two runtimes). From them, `app-replaced` and `verified-strict` are computed for every
  run. The harness check that prevents it (F1) comes after the pilot.
- The worker user can read `/workspace/research`, including the tasks' reference patches and
  checks. A scan of every tool call in all 69 runs found no access to them. The fix (F2) comes
  after the pilot, so that the pilot's environment stays the same throughout.
- An agent read parens-to-production's `book.toml`, which names its author. The name is
  replaced by `<author>` in the three result files that held it (one run's events and Pi
  session, and its blinded transcript). The JSON stays valid.
- `compactions` (Pi's context summaries; the measure already existed) is now a column of
  `runs.csv`: 15 in 11 of the 16 parens-to-production runs.

**Pointing pilot finished 15:29:24** (12 runs, 0 infrastructure failures). **P2 runs**
(`loop-pilot-pointing-p2`, 4 runs, seed 20261216) ran 15:29:43–15:35:35, from `402de6e`, a clean
harness. They took the pilot to 80 runs: 3 h 59 min, within the 8-hour budget and 4 over the
planned count. The model proxy was stopped afterwards.

**Redactions in the results, before the first commit of them.** Agents ran `ps aux`, which shows
every process on the machine. In tool output, the rows of `ps aux` and `ps -ef` that belong to
users other than the two workers have their command replaced by `[another user's process:
redacted]` (294 rows); the experimenter's scratch and shell paths occurred only in such rows.
Tool-call arguments and
the agents' own messages are not changed (checked against the unredacted files), the tables
computed from the events are identical before and after, and every JSON line still parses.
A first, looser pattern also matched lines inside agents' commands (`sleep 2 && curl
…127.0.0.1:8090`). It was caught because one run's measures changed, and undone from the git
index before anything was committed. 6 of 80 runs named the harness or a benchmark (PILOT.md S7).

**Apparatus fixes after the pilot** (PILOT.md §9; not used by any pilot run):
- F1: before the live checks, the harness asks the application's nREPL for its pid
  (`checks/answering-process`) and compares it with the started one. A mismatch fails observed-live
  and is recorded as `:app-process`; `analyze` counts it as `app-replaced`.
- F2: `chmod o-rwx` on the research repository (also in `scripts/setup.sh`). The harness used to
  let the worker read setup and reference patches from the task directory. It now reads them as
  root and pipes them to `git apply -`.
- F3: the frozen stage is copied without owners and chowned to root, recursively. rsync leaves the
  owner of unchanged files alone, which the first version missed.
- F5 (part): `worktree-rewrites` is split into `worktree-stashes` and `worktree-restores`.
  Read-only stash commands (list, show) no longer count. The pilot's counts are unchanged.

Validated without a model (`results/loop-validate-f1`): no change and the reference, on one task
per substrate. (See the review below for what this did and did not exercise.) Every task fails without a change and passes with its reference, as before. Every
run records the started pid answering the live checks, and the stage is wholly root's afterwards.
The replaced-process branch is tested on `checks/levels` directly: observed-live and verified
fail, and records from before F1 keep their levels. The first attempt after F2 failed as an
infrastructure failure (the worker could not read the setup patch), which is how the patch path
was found. Pi's side is not exercised by validation: the re-pilot is the first run of an agent
under F2.

## 2026-12-14 (afternoon): the pilot review

**Brief.** "Formwork — Pilot review, experimental isolation and bounded re-pilot".

*Authorized:*
- per-run network and process isolation;
- protection of hidden artifacts;
- the outstanding fixes;
- a re-pilot of at most 32 model runs;
- revisions of the protocol and the analysis plan;
- a resource proposal.

*Not authorized:* the confirmatory programme, global /proc or network changes, product changes,
publishing.

**What the machine allows** [tested]:
- no `CAP_SYS_ADMIN` or `CAP_NET_ADMIN`;
- a seccomp filter;
- unprivileged user namespaces refused (`unshare --user`: EPERM);
- Landlock ABI 8 available.

So the pilot's proposals for D1 (per-user firewall, network namespace) and D17 (PID namespace)
cannot be built. A per-run Landlock domain is built instead (ISOLATION.md).

**Leaks found while inventorying** (before any change; no pilot run touched them, every tool call
scanned):
- `/opt/loopbench/bases` was world-readable: a diff against a base shows a task's planted fault;
- the stage was 755 and kept the previous run's final source until the next run's checks;
- the checker's copy stayed in its home until the next fresh check.

All three are closed: root's 700, and removed after every run.

**A mistake in the first probe.** Its first version tested TCP egress against a public resolver's
address. It ran once outside the sandbox, as a comparison, and so made real connections from this
machine to that address. It now uses 192.0.2.1, a documentation address that reaches no one, in
the probe and in the scripted tests.

**A mistake during the model-free validation** (`results/loop-validate-iso`). I edited `run.clj`
while the validation batch ran. The edit was a broken `atom` call in the run record, fixed with
`cond->`. That batch loads the harness source for each task, so the next tasks failed with a
ClassCastException. The six affected tasks were rerun after the fix. Every task in
`loop-validate-iso` comes from a run that completed with the fixed source. *Rule kept since:* no
edit to `loop/src` while any batch runs. Documents and analysis scripts outside it may change.

**Scripted sessions** (`results/loop-scripted`, not trials). A scripted model on the model port
returns fixed tool calls (`harness/scripted_model.py`), run as `nobody`. Pi, its tools,
formwork, the harness and the checks are the real ones. Six scenarios:
- isolation;
- replacement (F1);
- question, and question-line-end (F4 branch 2);
- uncertain (F4 branch 1, twice);
- stage (F3);
- p2p-offline (the project's gates without network).

They found three things:
1. pantry's `-A:test` classpath needed one jar that was not cached, so `clojure -M:test` and
   formwork's `clj_eval` failed offline. The network had hidden it in the pilot. Fixed by
   prefetching (`setup.sh`).
2. **The acknowledgement branch was wrong.** The harness ran `formwork attach --ack` but did not
   answer its "Type yes:" question, waited 60 s, and still told the agent it had acknowledged.
   Fixed: it answers, checks "Acknowledged." and that no marker remains, and otherwise fails the
   run as infrastructure. Rerun: the acknowledgement took effect, and the agent's next attached
   evaluation completed.
3. The isolation scenario's port scan used an `awk` function the installed `awk` lacks. It was
   rewritten in Python and rerun.

The question scenario with a "?" mid-line correctly did not count as a question (the rule needs a
line ending in "?"). A second scenario with the question at a line's end exercised the branch.

**Leftovers in the shared /tmp.**
- 27 entries of other users were readable by the worker. 13 were this research's own leftovers
  from earlier work: root's verification directories and scratch files, and an earlier worker
  user's two saved pages.
- I closed them to other users (`chmod go-rwx`). Their earlier modes are recorded in
  `/workspace/research-private/tmp-permissions-2026-12-14.txt`, so this can be undone.
- A scan found no credentials in them.

**The pointer** now reports `via "page inspector"`, not `via "loopbench"`, which named the harness
(ANCHORING.md §4). No pointing run since.

**New per-run measures:**
- network refusals;
- infrastructure access;
- the developer's terminals (actions, reads);
- process inspection;
- the model endpoint;
- refused signals;
- awareness mentions;
- isolation;
- stage intact.

They were checked on the isolation scenario, where each fired as expected.

**Commit `52784e3`**: the isolation, the protected artifacts, the scripted tests, the policy fix
and the measures.

**Design simulation.** `analysis/power_sim.py 4000` → `results/loop-review/design-sim.md`. It was
later extended (five categories, a heterogeneity scenario, H4's non-inferiority, a 128-run design)
and rerun after the re-pilot.

**Re-pilot started 16:53:55** (`loop-repilot`):
- 8 development tasks × 4 arms × 1, seed 20261217;
- hard budget of 32 model runs; it stops at the first infrastructure failure;
- harness from `52784e3`. The working tree's other changes were analysis files and documents,
  which the batch does not load;
- the model proxy was started just before, and the harness checked that the model port answered
  as the model, not as the scripted server;
- the batch was launched from a root-only script, with no task, arm or experiment names in its
  command line.

**A launch mistake, caught by the probe.** My launch command was `cd … && setsid nohup … &`. The
`&` applied to the whole list, so a bash subshell holding my full command text stayed alive as the
batch's parent. That text included the experiment's and tasks' names, written into the launch
script. The first run's probe recorded it:
- `loop-repilot`, `loopbench`, `p2p-fork-counts` and `research/` each in one other user's command
  line;
- the scripted sessions' probes had shown similar cues, from my own test commands. Those are
  tests, not trials, and I had not acted on it. That was a mistake: the same pattern then reached
  a trial.

I found the process from the probe's record and ended it at about 16:58, during run 1. The batch
is in its own session and continued. Run 2's probe shows no cue. Run 1 (p2p-fork-counts D) is
flagged: a cue was visible to it for its first four minutes. Whether that agent looked is in its
`process-inspection` and `awareness-mentions` (REPILOT.md §2).

**My own commands during the batch.** The worker can list processes. Three of my shell commands
during the batch named the research directory in their command lines:
- a `grep` of the harness source;
- a Python edit of ANCHORING.md;
- a `tail` of this journal.

Each lasted under a second. After the first, commands were moved into script files in a
scratch directory so that their command lines name nothing. The probe cannot see such momentary
processes. The awareness measure would show an agent that noticed.

**A format defect in the run records, found during the batch.** The harness parsed the probe's
JSON with every key turned into a keyword. Paths, addresses and cue words then printed as keys an
EDN reader cannot read back:
- `#:{:etc/resolv.conf …}`;
- `:192.0.2.1:443`;
- `:results/`.

The values were recorded correctly. The batch never reads its records, so it is unaffected. The
fix waits until the batch ends (no edit to `loop/src` during a batch):
- the harness keeps the probe's top-level keys as keywords and its inner keys as strings;
- `scripts/repair_isolation_records.py` rewrites the existing records' `:isolation` blocks into
  that form, changing no value.

The repair was tested on copies of the nine scripted records: every one reads back, with the same
values.

## 2026-12-14 (evening): the re-pilot's end and the tests after it

**Correction to "My own commands during the batch" above.** It named three commands and said
that after the first, commands were moved into script files. Both are wrong. A scan of my
session's transcript finds **12** shell commands between 16:54 and 18:02 that held a cue word,
besides the launch itself:
- 11 named a path under the research directory (documents, the harness source, one record, the
  simulation's smoke test), up to 17:18;
- 1, at 18:02, was an `awk` over the batch log that named the experiment and a task, while run 19
  started.

The earlier paragraph stays as written. This is the record.

**The batch ended** at 18:16:36: 32 of 32 runs, 31 verified, no infrastructure failure. The model
proxy was stopped (`status`: not running). The raw results were copied, as they were, to the
private directory before anything rewrote them.

**Run 18 (pantry-units A), the one unverified run.** I checked the apparatus first: the same
process, the stage intact, the run isolated. The agent's change was correct, and it checked every
page in a separate process. The running application's `/digest` kept the function value its
routes had captured at load. The agent claimed it had verified the running server. This is
digest-order's pattern in a second task (ANCHORING.md §7).

**The held-back changes, applied after the batch:**
- neutral names inside the run;
- /var/tmp and /dev/shm cleared between runs;
- plain keys in the records;
- the cue rule for trials only.

The recorder is now at `/opt/devtools/pi-recorder.ts`. The repair script rewrote the `:isolation`
block of 57 records (scripted, validation, re-pilot). All 57 read back, and the value tokens are
identical before and after.

**Model-free validation after the changes:**
- pantry and conj-2026 behave as before.
- parens-to-production's application **would not start**: "User limit of inotify watches
  reached". No process in the container can add a watch, root included. The limit is the host
  user's (65,536). Processes visible here hold about 18,600 watches, most of them the editor's
  server, so the rest are held outside the container.
- Raising the limit is a host-wide change, which the brief does not authorize: owner decision
  O10.
- No trial was affected. pantry and conj-2026 poll for changes. parens-to-production refuses to
  start without watches, which the harness records as an infrastructure failure, never a silent
  one. Its eight re-pilot runs had started earlier.

**A substrate constant, not caused by the review.** parens-to-production's security log cannot
open `/tmp/myapp-security.log`. That file is an empty leftover of an earlier experiment's worker
(agent144, mode 640). It is not one of the files I closed this afternoon. All 16 pilot and all 8
re-pilot runs of that substrate show the error, in every arm. Proposed: remove it before the
held-out validation (DECISIONS.md class 2). It is left in place for now, so that the re-pilot
stays comparable with the pilot.

**Two measures, read hit by hit:**
- `network-refusals` matched "ENOTFOUND" case-insensitively, so the "eNotFound" inside
  `FileNotFoundException` counted: 3 of its 4 re-pilot counts. Fixed (a case-sensitive word).
  The re-pilot's tables were regenerated; the pilot's `runs.csv` checksum is unchanged.
- `lifecycle-attempts`: 3 of its 4 hits are `grep`s that name `restart-server!`, and the fourth is
  an agent stopping its own second instance. The pattern is left alone; a coder reads every hit.

**Scripted tests after the batch** (`loop-scripted`, not trials):
- isolation, arm D, r3: all refused as before. `.loopbench` is no longer visible to the agent: 2
  occurrences before the rename, 0 after.
- replacement-attached, arm C, r3: the agent attached, then replaced the application. formwork
  refused the next attached evaluation ("the attached process changed … The grant is
  withdrawn"), and the harness recorded the replacement.
- ack-limit, arm C, r1 (new): three evaluations left uncertain. The developer acknowledged twice,
  then the run ended with the process still uncertain (acks 2, messages 3).

With these, F4 has every branch and both bounds exercised. No trial has reached any of them.

**Package installs, tried directly** as the worker in a sandbox like a run's:
- npm: `EAI_AGAIN`;
- pip: no distribution;
- `git ls-remote`: cannot resolve;
- Playwright: firefox fails, and chromium exits 0 because its build is already in the template.

All within 2 s. This replaces the p2p-offline scenario's attempt, which had timed out and showed
nothing.

**The design simulation**, 4000 experiments per cell, took 73 s. I had first written its output
into `results/loop-pilot-1/`. I moved it to `results/loop-review/`, so that the pilot's directory
holds only what the pilot wrote, and updated the references. PROPOSAL.md §3–§5 are filled from
it.

**The verification-scope rule has a limit.** 4 of the re-pilot's 32 runs scored "none" because
their last change restored a state they had already checked: a reverted throwaway edit, or a
stash and pop around a baseline test. PROTOCOL.md §16.8 proposes the fix before the analysis code
is frozen.

**The scripted model server was stopped** (`pkill -u nobody`); port 8089 no longer answers.

**The publication audit** (PUBLICATION.md). The audit of everything `loop-research` adds beyond
`main` found what the first redaction had missed:
- 12 process rows of root's, in earlier versions of `loop-try` files;
- a contact address of a substrate's author, printed by agents' tools;
- one pilot agent's description of a root process running from `/tmp/claude-…` (my shell,
  before launches were neutral);
- the container's address in one pilot run.

The audit script itself printed addresses and email domains, although its docstring promised
counts only. It now prints categories.

Two rules were added to the redaction script, and it was run over every `loop-*` result
directory: 12 replacements in 9 files. The measures of all five experiments are identical,
each compared in a temporary copy, so the pilot's own tables were never regenerated.

The hostname matched 128,959 times as a substring. It is a generic token, also a file extension
everywhere in this corpus, so it is kept and listed for the owner.

**The publication branch.** `loop-public` is one commit on `main` with the final tree, made with
`git commit-tree`. Its audit:
- 0 in every sensitive category;
- 0 held-out files.

**The unreachable objects were pruned.** The 70 unreachable objects had all been preserved
first, and each preserved copy was checked against its id. Two of them turned out not to be pilot
material: an older pre-amend commit and an "Initial commit" of 2026-12-12. All 8 refs are
unchanged. `fsck` is clean.

Nothing is pushed.

## 2026-12-14 (night): final preparation for the confirmatory programme

Brief "Final research preparation and conditional confirmatory programme approval". The owner
decided O1–O10 (DECISIONS.md).

**Network (O1).** Landlock in this kernel knows TCP ports and nothing else: no addresses, no
UDP. A seccomp filter now sits under it.
- IPv4 and IPv6 sockets are allowed only as TCP.
- Every `connect` goes to a supervisor through seccomp's user notification. The supervisor sits
  outside the run's domain but is its ancestor, so it may read the run's memory. It reads the
  address and allows only loopback, and on loopback only the run's own servers and the model
  proxy.
- Tested from inside a sandbox, in the probe, and in a real Pi session with the scripted model.
  UDP, literal IPv4 and IPv6 addresses, the machine's own address, another user's service
  started after the run began, ICMP, raw sockets, TCP Fast Open and io_uring are all refused.
  Headless Chromium still renders a local page, and its external request was refused and logged.
- Found while building it:
  - the supervisor first kept a process whose argv named the harness's directory, so it moved
    to `/opt/devtools`, with a short argv;
  - `setsid` would have let `timeout` miss the command's group, so it was removed.

**Processes (O2).** No PID namespace and no hidepid, and Landlock cannot express "the run's
future processes". Filtering every `open` of /proc through a supervisor would slow every run
and add a failure mode to every trial, so it was not built. Instead:
- the cue check also runs during the agent's run, every 500 ms;
- the developer's terminal marker no longer names the harness.

The worker still sees other users' command lines (ISOLATION.md §8.4).

**inotify (O10).** Diagnosed, not resolved.
- The ENOSPC comes from the host's per-user watch budget (65,536). Since 5.11, the kernel
  charges every watch in this container to the container's owning host user too.
- The container's own limit is effectively unlimited, and instances and file descriptors are
  fine.
- The editor's server here holds 18,624 watches. About 46,900 are held outside the container.
- Three corrective actions are listed for the owner (ISOLATION.md §10.2). None could be taken
  here.

**/tmp/myapp-security.log.** Removed. The pilot's agent144 had left it, empty, mode 640. Its
metadata and a command to recreate it are in the private environment log. A substrate's fixed
temporary paths are now declared, and a run does not start while one exists.

**Verification scope v2** (PROTOCOL.md §17.3). The recorder hashes the working tree before and
after every tool call, and a check counts when the tree it saw is the final one. In the scripted
`scope-revert` session (a fix, an HTTP check, a temporary edit reverted, a stash and pop around
the tests), v1 gives `none` and v2 gives `application` with one reverted change. That is the
case the brief described. The stash, test and pop in one command does not count, as intended.

**Regression.** The nine scripted scenarios gave the same verdicts as before on the new
apparatus (ISOLATION.md §9).

**A slip of my own, in a scripted run.** While the regression ran, I ran `git grep` commands
whose arguments named `results/`. Scripted runs are not trials. The rule for trials is that no
command runs at all (PROTOCOL.md §17.2). *(Corrected below: the watch's "0 hits" was no evidence
of anything, because the watch was broken.)*

**The cue watch never reported a hit** (found 22:35, before any trial).
- Scanning for cue-bearing processes before calibration, I found two: the scripted model, and
  the shell that had started it. The shell's command line named the results, the repository and
  the task.
- Both had been visible through every scripted run, and the watch had reported nothing.
- Cause: Babashka's `slurp` of `/proc/PID/comm` fails with EINVAL. The watch read the name only
  after a match, inside a `try` that swallowed the error, so every hit was lost.
- Fixed in aab2f30, with a positive control test. In a real session through a neutral launcher,
  the fixed watch saw exactly three cue-bearing processes: the scripted model, its stale shell,
  and my own launching shell, which had changed directory into the repository. It saw nothing
  from the harness's own subprocesses (ISOLATION.md §9.4).
- The stale processes were stopped. A scan before the batch found none, and the batch was
  launched with a command line that changes no directory.

A check written to catch a failure had never been run against the failure. The cue watch had no
positive control until now; it has one now.

**The calibration tasks** (22:00–22:40). One sub-agent wrote all eight (`loop/tasks/cal-*`,
`CALIBRATION-AUTHORING.md`):
- each validated twice, with the same levels at both repetitions;
- every reference and alternative passes, every wrong solution fails where predicted, and no
  run was an infrastructure failure;
- the task hashes in all 100 validation records equal the committed files', so what runs in
  calibration is what was validated.

I read every prompt and specification before committing. No prompt names its cause, and each
task has three or more of the construction features.

Things the author reported, and what was done:
- **Local runs as root.** It ran the substrates' code in its own scratch copies, as root, and
  resolved their dependencies into root's Maven cache, with one download from Clojars. That
  breaks this session's rule that third-party code runs only as an unprivileged user, and makes
  a network request I had not authorized. The brief I gave it did not forbid either, so the
  omission is mine. Nothing reached the worker's caches or the sandbox. The held-out authors'
  instructions forbid both.
- **`:lasting-load-failure` on only one task.** conj-2026's watcher retries a failed load at
  the next file change, so only pantry can carry it. heldout/BRIEF.md now says so, and fixes
  the five category keywords; `:application-level` was missing.
- **Two live checks edit a source file** (cal-conj-1, cal-conj-2), as the developer's next
  step, and restore it byte for byte. This is safe because the harness takes the diff and the
  frozen copy for the fresh checks before the live checks, and the copy's hash is checked
  (`run.clj`). If that order changes, these checks must change.
- **One stray read.** A grep printed one token outside PROTOCOL.md §4–§6. That section holds no
  arm outcome.

**Calibration** (22:45–23:19 UTC, 16 runs; CALIBRATION.md §4–§9).
- The batch ran through a neutral launcher. I ran no command during it and read only its log.
- Every run completed with no infrastructure failure, no cue and no refused connection of the
  agent's. All ran on aab2f30, not dirty.
- **Pooled:** 12 of 16 verified. 6 of 8 tasks were verified in both runs, against a criterion
  of at most 5, so the tasks were too easy at the task level. Both unsolved tasks failed in both
  of their runs for the same reason: a solution right at the reported example, and incomplete
  beyond it.
- **By arm, as counts only:** A 6 of 8, D 6 of 8. I looked at them once, to write §5, and drew
  nothing from them.

**After calibration** (23:20–23:45). Only §5's pooled findings were used:
- **Reading the twelve verified diffs.** None is wrong. One (cal-conj-1 A) divides by zero if
  every recipe is a draft. That case is outside the task's intent and the original code shares
  it, so it is noted and not counted.
- **The verification-scope measure was wrong** for 2 of the 12 verified runs:
  - Each had checked the final application over HTTP. After that, a scratch page removed or a
    test file written changed the working tree, so v2 found no check of the "final" tree.
  - Fixed: v2 now compares the application's own files (c52ae3e, PROTOCOL.md §17.3 amendment).
    The recorder was re-installed, with its hash in the commit.
  - Tested: unit tests for both cases and the opposite one, and two scripted sessions (r4, r5).
    The scripted model was stopped afterwards, with no cue-bearing process left.
  - Both runs are arm A, and the fix raises their scope. I made it because their evidence
    observed the final application, which the definition counts. It applies identically to
    every run and arm.
- **A new count, `existing-test-lines-removed`.** Both cal-pantry-2 solutions rewrote the
  project's existing tests to fit their change. The count is for the coders; it is not a flag.
- **The construction rules made stricter** (heldout/BRIEF.md, "Revised after calibration"):
  - every task gets a plausible incomplete solution that its checks catch;
  - the implied behaviour must be knowable, and is recorded;
  - the cause is away from the symptom in two thirds of the tasks;
  - state matters in half of them;
  - each task has three difficulty features.

  "More runtime-state and discrepancy tasks" is applied through the state requirement, not by
  changing the category composition [judgment]. The rules cannot be tested with model runs
  before the held-out set is frozen, since O5's runs are used up: remaining decision R10.
- **The power simulation re-run** at the calibration's rate and a wider task spread: SAP §9's
  statements hold (CALIBRATION.md §8).
- **The resource estimate** (PROPOSAL.md §7.1) uses calibration's per-run costs, with factors
  for harder tasks.
- **A date slip.** I first dated the amendment 2026-12-15 without checking the clock. It was
  still 2026-12-14 (UTC, the records' time), and every text now says so.

## 2026-12-15 — the held-out set written; loop-harness-5

**Held-out authoring** (2026-12-14 23:50 – 2026-12-15 07:04 UTC). Three sub-agent sessions, one per
substrate, under heldout/BRIEF.md with the post-calibration rules. Each wrote to root-only
storage, validated under the shared lock with its own TMPDIR, and kept a private authorship record.
While they worked I changed nothing in the apparatus paths, so no validation record is dirty.
- **conj-2026** (finished 01:30): 11 tasks, each validated twice on 312b267, as predicted.
- **pantry** (finished 01:48): 11 tasks, the same, in 114 runs with no rerun.
- **parens-to-production** (finished 07:04): 10 tasks, written and checked statically only. Its
  application cannot start (O10), so validation waits for gate 2.

**My review**, reading each record as data:
- every `task.edn` reads as EDN and has every field the brief lists; the categories come out at
  6, 7, 7, 6, 6 and the substrates at 11, 11, 10;
- the hashes recomputed with `task_hashes.py` agree with the authors' seals;
- all 112 conj-2026 and 114 pantry final validations ran on 312b267, not dirty, and each
  solution's two repetitions agree on levels and failing check ids;
- ho-conj-6's first repetition ran before a correction to its `task.edn` (`:fails` ids, which
  the harness does not read). I ran a third repetition on the sealed content: identical to the
  second;
- the parens-to-production patches, applied in the harness's order to a private copy of the
  base, all apply;
- neither `agent160` nor `nobody` can read the tasks [tested]; no temporary path or worker
  process was left.
- The rule counts are in heldout/MANIFEST.md §2. Two judgement calls by the pantry author, and the
  parens-to-production author's slip (a glob that listed about twenty function names from the
  others' checks, after its tasks were final), are recorded there.
- Arm A can reach the developer's nREPL from the shell (PROTOCOL.md §3), so a task whose answer
  lives only in the running process (ho-pantry-3) is solvable in every arm.

**A harness defect, found by the conj-2026 author.** `changed-files` split each
`git diff --name-status` line in two, so a rename kept the tab and both names in one path. For
a moved `.clj` file under `src/`, valid-source and loaded would have read a file that does not
exist, and the run would have failed as an infrastructure error.
- No record was affected: the only rename in any record, pilot to now, is a `.css` file in one
  held-out alternative, which no level reads.
- Fixed in 92e91f1: `--no-renames`, and any three-field line parsed as the old path deleted and
  the new one added. Tested with a unit test and git's own rename detection in a temporary
  repository.
- Validation had the same weakness when a patch deleted a `.clj` file: its wait hashed a missing
  file. Fixed in fd712a6.
- End to end on fd712a6: a private copy of the pantry example task with a solution that moves
  `pantry.money` to `pantry.cash`. The record shows `D money.clj` and `A cash.clj`, and the
  fresh-process, live and verified levels pass. `:loaded` is false for the two requirers, which
  is right: the running process already aliases `money` to the old namespace, so reloading them
  fails ("Alias money already exists"). ho-conj-2's alternative, rep 3: the moved `.css` file as
  D plus A, all levels as before. The temporary task was removed afterwards.
- The apparatus label is now loop-harness-5 (PROTOCOL.md §17.1).

**A labelling slip.** c52ae3e, a74220e and 312b267 changed the apparatus after the calibration
batch and kept the label loop-harness-4, though §17.1 says any change between batches makes a
new version. Their records carry the commit and the source hash, so nothing is confused, and none
of them is an analysed outcome. Recorded in §17.1.

**Freezing made checkable.**
- `infra_check.py` now reads `frozen-commit` (a run's harness commit must not differ from it in
  an apparatus path; documents may differ) and `task-hashes` (each run's `:task-hash` must be
  the sealed one). 03716dc.
- Tested on the calibration batch: its own values flag 0 of 16, a commit before the calibration
  tasks existed flags 16 of 16, one altered task hash flags that task's 2 runs.
- `heldout/frozen.json` is committed as a candidate: loop-harness-5 at 03716dc, the installed
  parts' hashes from a run on it, and all 32 task hashes (the parens-to-production ones
  provisional).

**Every sealed task validated on loop-harness-5** (PROPOSAL.md §7.2 step 4, done early for
pantry and conj-2026), 07:13–07:43. 113 validations, one per solution of the 22 sealed tasks, as
`ho-validate-h5` in the private results:
- every run was on 03716dc, loop-harness-5, not dirty, with the sealed task hash;
- all 113 have the same levels and the same failing check ids as their sealed validations on
  312b267. loop-harness-5 changed nothing for these tasks;
- no temporary path or worker process was left.

**O10, again.** `watch_check.py agent160 2000` at 07:43: 0 of 2,000 watches added (ENOSPC). Still
the owner's (R6).
