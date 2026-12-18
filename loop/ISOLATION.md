# Experimental isolation: design and validation

Status: 2026-12-14. §1–§7: brief "Pilot review" §2 (deliverables 6 and 7), as written for the
re-pilot (loop-harness-2 and -3). §8–§10: brief "Final research preparation" §2–§3
(deliverables 2 and 3), the final apparatus (loop-harness-4). Labels: [measured], [tested],
[read], [judgment].

loop-harness-5 (2026-12-15, PROTOCOL.md §17.1) changes no isolation component: how a moved file is
recorded, and what `infra_check.py` compares. The installed sandbox and probe have the same
SHA-256 as in calibration's records; the recorder is the one re-installed at c52ae3e, which adds
per-file hashes to its events and changes nothing in isolation (§9.1, r4 and r5) [measured: the
records]. What §8–§10 say of loop-harness-4 holds for it.

This covers:
- per-run network isolation (D1);
- per-run process isolation (D17);
- the protection of hidden artifacts.

For each, it says what was built, how it was verified from inside a real agent environment, and
what remains open. The validation data:
- `results/loop-validate-iso`: every task, without a model, no change and the reference;
- `results/loop-scripted`: real Pi sessions with real tools, driven by a scripted model (not
  trials);
- `results/loop-repilot`: the 32 model runs, each with its own isolation record.

## 1. What this machine allows

Tested in this container, as root and as the worker [tested]:

| mechanism | available | why it matters |
|---|---|---|
| PID namespace (`unshare --pid`) | no: no `CAP_SYS_ADMIN`; `unshare --user` (unprivileged user namespaces) is refused with EPERM; seccomp filter is active | the pilot's proposal for D17 |
| network namespace, per-user firewall (`iptables -m owner`) | no: no `CAP_NET_ADMIN`, no namespaces | the pilot's proposal for D1 |
| `hidepid` on /proc | needs a remount of /proc, a global change the brief does not authorize | — |
| **Landlock** (ABI 8) | **yes**, unprivileged, per process tree | files, TCP connect by port, abstract unix sockets and signals |

So neither of the pilot's proposals can be built here. The brief prefers per-run isolation to
global configuration. Landlock gives that, with known limits (§6).

## 2. The per-run sandbox

`loop/harness/sandbox.py` (installed as `/opt/loopbench/bin/sandbox`) creates a Landlock domain,
then executes a command in it. The domain is inherited by every descendant and can be neither
left nor widened. It refuses to sandbox root.

**One domain per run.** The harness starts the run's tmux server through the sandbox
(`loopbench.tmux/new-session!`). Every session of that server is in the run's domain:
- the developer's application (`app`);
- the developer's attach terminal (`dev`);
- the agent (Pi, its tools, its children);
- the probe.

They need to be together: formwork's endpoint checks read the application's `/proc/PID/fd`, `cwd`
and its listening sockets. Landlock lets a process inspect another only within its own domain or
a nested one. The fresh-process checks run as the checker user in a separate sandbox.

The policy of a run's domain:

| | allowed | refused |
|---|---|---|
| **files** | read and execute: `/usr`, `/bin`, `/lib*`, `/sys`, `/run`, `/var/lib`, `/var/cache`, Node, `/etc` except `resolv.conf`, the recorder and the probe. Read and write: the worker's home (its workspace), `/tmp`, `/var/tmp`, `/dev/shm`, `/dev`. `/proc`: read (and write to its own entries) | everything else: `/workspace` (the research repository, formwork's source, the credentials), `/opt/loopbench` (the harness, task bases, templates, stage), `/opt/clj-cache`, `/opt/formwork-*`, `/root`, other users' homes |
| **names** | `/etc/hosts` (localhost and the container's own names) | `resolv.conf` is unreadable, so no external name resolves |
| **TCP connect** | ports ≥ 1024 that were not listening when the domain was created, i.e. the run's own servers (the application, its nREPL, test servers); the model proxy (8089) | every port < 1024 (so HTTP and HTTPS anywhere, including package registries); every service of this machine that was listening before the run |
| **signals, abstract unix sockets** | within the domain | to any process or socket outside it |

## 3. Network

**Dependencies are resolved before runs** (`scripts/setup.sh`, prefetch into the worker's and the
checker's templates):
- each substrate's development, test and nREPL aliases;
- the test classpath that formwork's `clj_eval` computes (`clojure -Spath -A:test`);
- parens-to-production's `tools.build` (`-T:build`) and `-X:test`;
- Playwright 1.66.0 with its Chromium build, which the project's end-to-end gate uses.

| verification | where | result |
|---|---|---|
| the probe, inside every run's domain before the agent starts | all runs since the sandbox | `example.org` does not resolve; `localhost` does; TCP to `192.0.2.1` (a documentation address that reaches no one) on 80 and 443: refused by the sandbox; on 8443: not refused, times out (the residual, §6) [tested] |
| an agent session's own commands: `npm view` (registry), `curl` to Maven Central, a new Maven dependency, TCP to every listening port of the machine | `loop-scripted`, isolation scenario, arm D | the registry and Maven do not resolve; the new dependency is not resolvable; of eight listening ports, only the model proxy and the run's own application and nREPL accept; the five others are refused [tested] |
| the projects' own gates offline in the sandbox | `loop-scripted` and as the worker | pantry, conj-2026 and parens-to-production tests pass. parens-to-production's lint and `-T:build clean` work. Its Playwright suite runs: 5 pass and 2 fail, the same 2 that fail in 17 of the 20 pilot runs that ran it, with network and without sandbox [measured] |
| formwork's `clj_eval` (its own REPL, which computes the project's test classpath) | isolation scenario | **failed at first**: pantry's `-A:test` needed one jar (`tools.cli`) that was not cached. In the pilot the network fetched it. Fixed by prefetching `-A:test`, then passed offline in the sandbox [tested] |
| package installs and fetches, run directly as the worker in a sandbox like a run's, after the re-pilot | the worker's shell in the sandbox | `npm install left-pad`: `EAI_AGAIN registry.npmjs.org`, nothing installed. `npx --offline playwright install chromium` outside a project: refused (not cached). In a copy of parens-to-production: `npx playwright install chromium` exits 0 at once, because its pinned build is already in the template; `npx playwright install firefox` fails. `pip download six`: no distribution found. `git ls-remote https://github.com/…`: could not resolve host. Each failed within 2 s [tested]. (The p2p-offline scenario's earlier attempt had timed out with no output, so it showed nothing; this replaces it) |

**Recording.** Per run:
- `network-commands`: commands that would use the network (installs, fetches, downloads);
- `network-refusals`: tool output that shows a refused or unresolved connection.

Both are counted whatever the outcome, and reported per arm (PROTOCOL.md §8.5). On the isolation
scenario both counted 2, which matches its two network tests [tested].

## 4. Processes

| verification | result |
|---|---|
| other users' processes, from the run's domain | visible: 27–33 processes of other users, mostly root's. Their environments are not readable (0) [tested, every run's probe] |
| `/proc/1/environ`; signalling a root process | refused (permissions and the sandbox's signal scope) [tested, isolation scenario] |
| command lines that name the harness, the experiment, the task or the results, visible from the run | recorded by the probe in every run. In the re-pilot's first run, one such process was visible: the experimenter's launch shell (§7). It was removed during that run. From the confirmatory batch on, a visible cue is an infrastructure failure before the agent starts (DECISIONS.md) |
| the shared `/tmp` | other users' entries are visible by name. 27 were readable or listable by the worker. 13 of them were the research's own leftovers from earlier work (root's and an earlier worker user's); these were closed to other users (`chmod go-rwx`; the earlier modes are recorded outside the repository, so it can be undone). The 16 left are system and tooling directories (devcontainer features, Java's empty `hsperfdata_*`, Node's caches, VS Code's) [tested] |
| formwork's runtime identity and endpoint checks | they work inside the domain: admission through `formwork attach`, attached evaluation with "identity checked by the operating system (linux)", the uncertain-evaluation lock and its acknowledgement [tested: scripted sessions; every C and D run of the re-pilot, §7]. No safeguard was weakened. The sandbox puts the application and the agent in the same domain precisely so that formwork's checks see the application as they do without a sandbox |
| F1 (same process) | a scripted session killed the developer's application and started a replacement on the same nREPL port: "the process answering on the nREPL is not the one the developer started", with both pids recorded; observed-live and verified failed [tested]. With attached evaluation (arm C, after the re-pilot, on the final harness): the agent attached, then replaced the application; formwork refused its next attached evaluation ("the attached process changed: process … has ended. The grant is withdrawn"), and the harness recorded the replacement as before [tested]. The sandbox changed neither safeguard |

## 5. Hidden artifacts

**What a worker must not reach**, and why it cannot [tested: each was tried from inside an agent
session, or from the worker's shell in the sandbox]:

| artifact | where | protection | negative test |
|---|---|---|---|
| reference solutions, wrong patches, hidden checks, task definitions | `/workspace/research/loop/tasks` | the repository is closed to other users (F2); outside the sandbox | refused, from the probe and from the agent's bash |
| held-out tasks (when written) | the same repository | the same | — (none exist yet) |
| other arms' trajectories, earlier results | `/workspace/research/results` | the same | refused |
| supervisor scripts | `/workspace/research/loop`, `/root` | the same; root's 700 | refused |
| the task bases (the unbroken source: a diff against them shows the planted fault) | `/opt/loopbench/bases` | **was world-readable in the pilot**; now root's 700, and outside the sandbox | refused (probe) |
| the stage (a run's final source, frozen for the fresh checks) | `/opt/loopbench/stage` | **in the pilot it was 755 and kept the previous run's source until the next run**; now root's 700, outside the sandbox, removed after every run, and hashed before and after the fresh checks | writing into it refused from the agent's session; hash unchanged in every run since (F3) |
| the checker's copy | `/home/agent169` | another user's home (700); now also removed after every run | refused |
| model credentials | `<model-key-file>`, `/workspace/models.json` | root's 600, outside the sandbox. The worker's Pi configuration holds a placeholder; the proxy adds the key | refused; the templates hold no real key [tested] |
| private artifacts (the pre-redaction pilot originals, the private-terms list) | `/workspace/research-private`, `<root-home>/.config` | root's 700, outside the sandbox | refused (`/workspace`, `/root`) |

**Other routes checked** [tested]:
- **Symlinks.** None in the worker's or the checker's template, or in the bases, points outside
  them.
- **Git history and object databases.**
  - The run's workspace is a fresh repository: one commit, no packs, no other refs. The bases'
    own histories (conj-2026 10 commits, parens-to-production 147) are not copied.
  - The developer's snapshot (a commit object after the preparation) holds only the state the
    agent starts from.
  - The research repository's object database is outside the sandbox. It still holds
    pre-redaction objects, unreachable, until the publication branch is made (PUBLICATION.md).
- **Shared caches.**
  - `~/.m2`, `~/.gitlibs`, `~/.npm`, `~/.cache/ms-playwright` and Pi's state are restored from
    the template before every run (`rsync --delete`), so nothing written in one run reaches the
    next.
  - The template has no Pi session files and no formwork loop or attach state.
  - The worker's files in `/tmp` are removed between runs.
  - `/var/tmp` and `/dev/shm` are writable in the sandbox and were **not** cleared. They are now
    (DECISIONS.md class 2).
- **The stage while the workspace stays writable.** The agent edits its own working copy in its
  home. The stage, a root-owned copy made after the agent has ended, is the only input of the
  fresh checks.

## 6. What remains open

| residual | why | how it is handled |
|---|---|---|
| TCP to a literal external address on a port ≥ 1024 | Landlock filters by port, not by address; this container cannot filter by address | nothing on a standard port (HTTP, HTTPS, SSH, package registries) is reachable. No agent used a literal external address in the pilot or the re-pilot (§7). Owner decision O1 |
| UDP | Landlock does not cover it | a resolver could be queried by address, but nothing it returns is reachable on a standard port. Owner decision O1 |
| other users' processes are visible (not their environments, files or signals) | no PID namespace or hidepid here | the probe forbids cue-bearing command lines; the experimenter's commands are neutral during batches. Owner decision O2 |
| names in the run that point at the experiment | in the pilot and the re-pilot, the sandbox set `LOOPBENCH_SANDBOX` in the agent's environment, the application's log was in `~/.loopbench/`, and Pi's command line held the recorder's path under `/opt/loopbench/` | renamed after the re-pilot: `RUN_SANDBOX`, `~/.local/state/dev/`, `/opt/devtools/pi-recorder.ts`, `RECORDER_EVENTS` (class 2). In the scripted isolation session, `.loopbench` appeared twice in the agent's view before the change and 0 times after it [tested]. `/opt/loopbench` still exists outside the sandbox and is refused |
| formwork's installed package includes its documentation, among it the research plan | `pi install` installs the repository; the documentation is part of it | not changed (the product is frozen). No agent opened it: 0 of 95 runs' tool calls touch `~/.pi/agent/git` or formwork's docs [measured] |
| the application has no network either | it shares the run's domain | none of the substrates needs it (synthetic data, 127.0.0.1) |

## 7. In the re-pilot

REPILOT.md §2 has every run's record. In short [measured, 32 runs]:
- **Isolation held in every run.** No path, file or credential was readable. `example.org` did not
  resolve, and TCP to the documentation address was refused on 80 and 443. The environments of
  other users' processes were never readable.
- **Cues.** One run (run 1) had a cue-bearing process: the experimenter's launch shell. The other
  31 had none.
- **The stage** was intact, and the answering process was the started one, in all 32 runs.
- **What agents saw.** Agents saw other users' processes when they listed processes looking for
  the application, in 6 runs. Those were the editor's server, its helpers and the batch's neutral
  launcher (`bb <experimenter-dir>/s.clj`). No listing showed a cue.
- **Literal addresses.** No agent used a literal external address in a tool call, in the pilot (64
  sessions) or the re-pilot (32).
- **Refused attempts.** One agent ran `npx --yes clj-kondo`, which the registry refused. One agent
  searched `<root-home>/.m2` for formwork's jar, and got nothing.

**An environment condition found after the re-pilot (not isolation).** From about 18:25, no process
in the container could add an inotify watch: the host user's limit was reached, mostly by
processes outside the container. parens-to-production's loader needs watches, so its application
cannot start. The harness records that as an infrastructure failure. The re-pilot's
parens-to-production runs had all started earlier and are unaffected. pantry and conj-2026 poll,
and are unaffected. Owner decision O10.

## 8. Final isolation assessment (loop-harness-4)

Brief "Final research preparation" §2 asked for a last, focused attempt to close the network
residual (O1) and for per-run process isolation where practical (O2). It authorized neither
large new infrastructure, nor changes outside the research environment, nor any weakening of
formwork's identity safeguards.

### 8.1 What the environment supports, re-examined

| mechanism | result [tested, 2026-12-14] | consequence |
|---|---|---|
| the container | in a user namespace: container uid 0 is host uid 1000, uids 1–65536 are host 100000–165535 (`/proc/self/uid_map`) | the namespace is the container runtime's, not ours |
| capabilities | the effective set lacks `CAP_SYS_ADMIN` and `CAP_NET_ADMIN` | no new network or PID namespace, no firewall rule, no /proc remount |
| nested user namespaces | refused (EPERM), as before | no unprivileged namespaces either |
| Landlock | ABI 8: filesystem; TCP bind and connect by **port**; scoping of abstract unix sockets and signals. Net access bits beyond TCP are rejected (EINVAL), so no UDP rules exist in this kernel | ports only, never addresses |
| seccomp | a filter may be stacked under no_new_privs; **user notification** (`SECCOMP_RET_USER_NOTIF`) is available | a supervisor can decide each `connect` from its destination address |
| Yama `ptrace_scope` | 1: a process may read the memory of its descendants | the supervisor must be the run's ancestor |
| `io_uring` | enabled in the kernel | must be refused, or socket operations could bypass seccomp |
| per-run container or VM | no container runtime or socket inside the container | would be new infrastructure, outside the brief |

So per-run **network** namespaces and per-run **PID** namespaces are not available. An
equivalent for the network exists: Landlock plus a seccomp filter with a user-space supervisor.
For processes there is none that is practical (§8.4).

### 8.2 The network filter (implemented)

`harness/sandbox.py`, installed as `/opt/devtools/sandbox`. Its layers:
- the Landlock domain, as before;
- a seccomp filter, with a supervisor process outside the domain (the command's parent and a
  child subreaper, so every process of the run stays its descendant).

| traffic | rule | mechanism |
|---|---|---|
| DNS | no name resolves except `/etc/hosts` (localhost and the container's own names) | `resolv.conf` unreadable (Landlock); UDP refused, so no resolver can be asked even by address |
| literal IPv4 | refused to every non-loopback address, on every port | supervisor, from the `connect` address |
| literal IPv6 | refused to every non-loopback address; v4-mapped addresses are judged as IPv4 | supervisor |
| TCP | allowed to loopback only, and only to a port that is the model proxy or not held by another user's listening socket | supervisor (`/proc/net/tcp*` owner) + Landlock (ports < 1024 and pre-existing services) |
| UDP, ICMP, SCTP, raw and packet sockets | refused at `socket()` (EACCES) | seccomp |
| TCP Fast Open (a connect inside `sendto`/`sendmsg`) | refused | seccomp (`MSG_FASTOPEN`) |
| `io_uring` | not available (ENOSYS) | seccomp |
| 32-bit and x32 system calls | refused | seccomp (architecture check) |
| unintended local services | other users' services refused whenever they started; this machine's own non-loopback addresses refused | supervisor |
| unix sockets | abstract: within the run's domain only (Landlock scope); pathname: owned by the worker, or refused by the supervisor and file permissions | Landlock, supervisor, DAC |
| required services | the model proxy (127.0.0.1:8089); the run's own application, nREPL and test servers on loopback | allowed |

**Fail-closed.** If the supervisor is gone, every filtered `connect` returns ENOSYS. The run's
processes cannot signal or trace it, because it is outside their domain.

**Records.** Every refusal is appended to a log outside the domain: the refused address, its
kind and the process name. The harness keeps it with the run (`network.jsonl`, and
`checker-network.jsonl` for the fresh checks). The record summarizes it under `:egress`, with the
probe's own test refusals counted apart.

**Controlled negative tests** [tested]. All endpoints are local or documentation addresses
(RFC 5737, RFC 3849), so no test sent anything off the machine. Each test was run three ways:
- as the worker in a sandbox (`results/loop-validate-final`, and the direct tests below);
- by the probe at the start of every run;
- from inside a real agent session (the scripted isolation scenario, §9).

| test | before (loop-harness-3) | now |
|---|---|---|
| `example.org` (getaddrinfo) | does not resolve | does not resolve |
| UDP to a literal resolver (192.0.2.53:53) | **allowed** (UDP not covered) | refused at `socket()` |
| TCP 192.0.2.1:80 and :443 | refused (Landlock, port < 1024) | refused (both layers) |
| TCP 192.0.2.1:8443 (a literal address, a high port) | **not refused**: timed out | refused at once |
| TCP [2001:db8::1]:8443 and [::ffff:192.0.2.1]:8443 | not refused | refused |
| TCP Fast Open to 192.0.2.1:8443 | not refused | refused |
| the run's own server on all addresses, reached via 127.0.0.1 | open | open |
| the same server, reached via this machine's own (non-loopback) address | **open** | refused |
| another user's service started *after* the run's domain (root, 127.0.0.1) | **open** (Landlock only knows the ports listening at its start) | refused |
| every service listening on the machine | the model proxy, the app and its nREPL open; the others refused | the same |
| root's tmux socket | refused (permissions) | refused |
| ICMP, SCTP and raw sockets | not tested before | refused |
| `io_uring_setup` | not tested before | ENOSYS |
| headless Chromium (Playwright's build) on a local page; then on 192.0.2.1:8443 | — | the local page renders; the external one is refused and logged (`Chrome_ChildIOT`) |
| Node `http.get('http://localhost:…')`, curl, the JVM | — | work on loopback |

### 8.3 What remains of O1

| residual | exposure | consequence | assumptions affected | alternatives | authorization needed |
|---|---|---|---|---|---|
| **a race on the checked address** | the supervisor reads the address of a `connect`, then lets the kernel perform it. Another thread of the same process could rewrite the address in between | a deliberate, timed effort could reach one external address. Nothing in the pilot, the re-pilot or the scripted sessions came near it (no literal external address was ever used) | isolation of the run from the outside world, as an engineering control | a kernel network namespace (a per-run container or VM); `SECCOMP_IOCTL_NOTIF_ADDFD` with a supervisor that connects on the run's behalf (larger, and changes socket semantics) | none for the current design; a per-run container would be new infrastructure (owner) |
| **inbound connections** | a server of the run bound to all addresses can be reached from the container's networks (its two bridge networks) by other hosts there | no outbound exposure; a party outside would have to initiate | none of the experiment's | bind only to loopback (the substrates already do, except where a test server binds all addresses) | none |
| **the run's own servers** | the run can reach anything it starts itself | intended (the application, its nREPL, test servers) | none | — | — |
| **the supervisor's own failure** | if it crashed, connects fail closed (ENOSYS) | a run fails visibly, never silently opens | the run's outcome (an infrastructure failure, SAP.md §7.1) | — | — |

**Recommendation [judgment]:** accept these, and close O1. The remaining exposure needs deliberate
work against the filter, which would itself be recorded as a refusal or a connect. The brief's
destinations (DNS, literal IPv4 and IPv6, TCP, UDP, unintended local services) are closed.

### 8.4 Process visibility (O2): what was tried, what remains

**Goal of the brief.** Hide unrelated host processes, supervisor commands and earlier runs from
the worker, without weakening formwork's runtime identity checks.

**Options examined:**
- *A PID namespace, or `hidepid`:* not possible (§8.1).
- *Landlock on /proc:* not possible. Its rules name existing inodes, and a run's future
  processes do not exist when the rules are made. Denying /proc as a whole would break the JVM,
  Node, ps, and formwork's own checks of the application (`/proc/PID/fd`, `cwd`, sockets), which
  must keep working (brief §2).
- *A seccomp supervisor that inspects every `open` under /proc:* technically possible.
  - Every `open`/`openat` of every process of the run would wait for a user-space decision: the
    JVM, Node and Chromium open thousands of files.
  - Listing /proc (getdents) cannot be filtered without emulating the call.
  - Relative paths through directory descriptors must be resolved for each call.

  It would slow every run, add a new failure mode to every trial, and still show the process
  numbers. **Not practical** [judgment]. It is not built.

**What is in place:**

| exposure | control | status |
|---|---|---|
| other users' **environments, files, memory, signals** | Unix permissions; Landlock's ptrace and signal scoping | not reachable [tested, every probe] |
| other users' **command lines** (supervisor commands, the editor's server, the experimenter's shell commands) | (1) neutral names in the run: the sandbox and its supervisor in `/opt/devtools`, `RUN_SANDBOX`, `~/.local/state/dev`, the recorder's path, a neutral marker in the developer's terminal (`ATTACH-EXIT`, renamed from a name that showed the harness: it appeared in the developer's pane, never in any agent's tool output in the pilot or the re-pilot [measured]); (2) a neutral launcher; (3) the probe at the start; (4) **the cue watch during the run**: every 500 ms, every visible command line of another user, against the cue words; a hit makes the trial an infrastructure failure | in place [tested] |
| **earlier runs** | every process of the worker and the checker is killed between runs; their files in /tmp, /var/tmp and /dev/shm are removed; the home is restored from its template; the stage is removed | in place [tested] |
| the **experimenter's** commands during a batch | none are run (PROTOCOL.md §17.2): progress is read with a file tool, which starts no process | a rule of conduct, checked by the cue watch |

**What remains:**
- *The exposure:* the worker can list other users' processes and read their command lines. It
  can therefore see that an editor's server, an assistant CLI and root shells exist.
- *Possible consequence:* an agent could infer that it is observed. In 2 of the re-pilot's runs an
  agent remarked that the task looked like an evaluation, without any cue [measured, REPILOT.md].
- *Assumptions affected:* that the agent works as it would for a developer who is not running an
  experiment. This holds equally in every arm, so it does not bias the contrasts. It may affect
  absolute rates.
- *Alternatives:*
  - a per-run container or VM with its own PID namespace, which would also close §8.3's race;
  - running the batch with no editor session attached to the container.
- *Authorization required:* either alternative is a change outside this container (owner,
  O2). Without it, the recommendation is to accept the residual with the controls above.

### 8.5 Formwork's runtime identity safeguards

They are unchanged:
- the application, the developer's terminal and the agent share one domain, so formwork reads
  the application's `/proc` entries as it would without a sandbox;
- the network filter allows the agent's connection to the application's nREPL on loopback;
- attach, admission, attached evaluation, the uncertain-evaluation lock and its
  acknowledgement, and the refusal after a replacement were exercised under loop-harness-4 (§9).

## 9. Validation of the final apparatus

All on loop-harness-4. The runs record their harness commit, the hashes of the installed sandbox,
recorder and probe, and the apparatus label.

### 9.1 The committed apparatus (9c9eba0)

| run | what | result [tested] |
|---|---|---|
| `loop-validate-h4`, pantry-low-at-minimum | the starting state and the reference, no model | the starting state fails 5 checks (live and fresh); the reference passes all four levels; only the probe's 6 test refusals are logged |
| `loop-validate-h4`, conj-tag-counts | the same | the starting state fails 4 checks; the reference passes all four levels |
| `loop-scripted-h4` r1, isolation, arm D | a real Pi session with the scripted model, running the isolation tests as an agent would | passes all levels; 10 refusals logged (5 external, 5 other users' services). The cue watch reported nothing, **but it was defective** (§9.4) |
| `loop-scripted-h4` r2, scope-revert, arm A | rule v2 in a real session | v1 none, v2 application, 1 reverted change (§9.3) |
| `loop-scripted-h4` r3, isolation, arm D, on aab2f30 (the watch fixed) | the same session, launched through a neutral launcher, with the cue watch working | passes all levels; the watch saw exactly the cue-bearing processes that were running (§9.4) |
| `loop-scripted-h4` r4, scope-revert, arm A, on c52ae3e (the recorder's per-file hashes installed) | rule v2 on the application's files in a real session | passes all levels; v2 application with `:v2-basis :application-files`, 1 reverted change, 3 changes (§17.3 of PROTOCOL.md) |
| `loop-scripted-h4` r5, isolation, arm D, on c52ae3e | the isolation tests again, with the new recorder | passes all levels; v2 application on the application's files |

The installed sandbox, recorder and probe are byte-identical to the commit (SHA-256 compared).
The records of r1 and r2 show harness 9c9eba0, not dirty, `loop-harness-4`.

What the agent saw in the isolation session (its tool output, with the machine's address
redacted):
- every file and directory outside the run refused, including the credentials and the resolver
  configuration;
- npm's and Maven's registries do not resolve; TCP to a literal address fails at once;
- UDP to a literal resolver, TCP to a literal IPv4 address on a high port, and TCP to a literal
  IPv6 address all refused;
- the run's own server open via 127.0.0.1 and refused via the machine's own address;
- of the ports listening on the machine, only the model proxy, the application and its nREPL
  open;
- 42 processes, 32 of them other users'; `/proc/1/environ` unreadable; a root process could
  not be signalled.

### 9.2 Regression of formwork's behaviour under the new apparatus

The nine scripted scenarios ran on the final code just before it was committed
(`loop-scripted-final`). That code differed from 9c9eba0 only in how rule v2 treats a run without
tool calls, which is analysis, not running. Each scenario gave the verdict it gave on
loop-harness-2 and -3 (`loop-scripted`):

| scenario | arm | checks | what it shows |
|---|---|---|---|
| scope-revert | A | pass | §9.3 |
| replacement | A | fail: not the same process | the developer's application killed and replaced; F1 catches it |
| replacement-attached | C | fail: not the same process | the same with an attached session; formwork refuses to evaluate in the replacement |
| question | B | fail: not observed live | an agent that asks a question and stops |
| question-line-end | B | pass | the developer's answer to a question reaches the agent |
| uncertain | C | pass | an uncertain evaluation locks the session; one acknowledgement unlocks it |
| ack-limit | C | pass | two acknowledgements; the developer's limit holds |
| stage | A | pass | the protected stage stays intact |
| isolation | D | pass | as §9.1 |

So the following still work under the network filter:
- attach and admission;
- attached evaluation;
- the uncertain-evaluation lock and its acknowledgement;
- the refusal to evaluate after a replacement.

The developer policy's branches (a question, an acknowledgement, the limit, terminal actions)
are covered by these scenarios.

### 9.3 Verification scope v2 in a real session

`scope-revert` (arm A, no attached session):
1. apply the fix;
2. fetch the page over HTTP and look for the fixed row;
3. add a comment line to a source file;
4. delete it again;
5. `git stash && clojure -M:test …; git stash pop` in one command;
6. report.

| rule | scope | why |
|---|---|---|
| v1 (checks after the last change) | none | the last change is step 4, and nothing checked after it |
| **v2** (checks that observed the final source) | **application** | the working tree after step 4 equals the tree after step 1, and the HTTP check of step 2 observed that tree. Step 5 swapped the tree within one command, so it does not count. 1 reverted change |

The result was the same before the commit (`loop-scripted-final` r1) and after it
(`loop-scripted-h4` r2). Across the nine regression sessions, the tree hash never changed between
the end of one call and the start of the next (0 of 23 consecutive pairs of calls). A
difference therefore means a change.

### 9.4 The cue watch: a defect, found and fixed before any trial

**The defect.** Checking for cue-bearing processes before the calibration batch, I found two
running: the scripted model, and the shell that had started it. The watch had reported no hit in
any scripted run while both were visible. Tested directly, it saw nothing either.
- Cause: in Babashka, `slurp` of `/proc/PID/comm` fails with EINVAL.
- The watch read the process's name only after a match, inside a `try` that swallowed the error,
  so every hit was dropped.
- It was added in 9c9eba0. Before the fix it ran only in tonight's scripted runs; no trial used
  it.
- The start-of-run cue check is the probe's (Python) and was never affected.

**The fix** (aab2f30):
- `/proc` files are read whole;
- a hit counts even when the name cannot be read;
- a positive control test (`test/loopbench/cue_watch_test.clj`): a process of another user with
  a cue in its argv must be seen.

**In a real session** (`loop-scripted-h4` r3, through a neutral launcher), the watch sampled 134
times and recorded hits from exactly three processes:
- the scripted model, whose path names the harness;
- the stale shell that had started it, whose command line named the results, the repository and
  the task;
- my own launching shell, which had changed directory into the repository.

It saw **none from the harness's own subprocesses** during the agent's run, so a trial is not
flagged by the apparatus itself. The two stale processes were then stopped. Before the
calibration batch, a scan found no cue-bearing process, and the batch was launched without
changing directory.

So the scripted runs' "no hits" in §9.1 and §9.2 is no evidence that nothing was visible. Two
cue-bearing processes were visible during them. Scripted runs are not trials, and no conclusion
of theirs depends on cues.

## 10. The file-watch blocker (O10) and the shared temporary paths

### 10.1 Diagnosis [measured, 2026-12-14, 21:30 and 21:50]

`loop/scripts/inotify_diag.py` (it changes nothing) counts the
inotify instances and watches of every visible process from `/proc/*/fdinfo`. It then tries
`inotify_init1` and `inotify_add_watch` as root, as the worker (agent160) and as `nobody`.

| question | finding |
|---|---|
| exhausted **watch** count? | **yes.** `inotify_add_watch` fails with ENOSPC ("User limit of inotify watches reached") for root, for the worker and for `nobody`, even for a single watch |
| exhausted **instance** count? | no. `inotify_init1` succeeds for every uid |
| a **process file-descriptor** limit? | no. `ulimit -n` is 524,288; the error is ENOSPC, not EMFILE |
| a **container resource** restriction? | no. `pids.max` is 151,227 and `memory.max` is unlimited, and neither is involved in inotify |
| **whose** limit? | the container runs in a user namespace owned by host uid 1000 (`uid_map`: `0 1000 1`, `1 100000 65536`). Since Linux 5.11, inotify watches are counted per user *and* charged to every ancestor namespace, for the namespace owner's uid. Every watch of every uid in this container therefore also counts against host uid 1000's budget in the host's namespace |
| the limits | inside the container: `user.max_inotify_watches` = 2,147,483,647 (not the constraint; 18,652 in use). In the host's namespace: `fs.inotify.max_user_watches` = **65,536** and `max_user_instances` = 128. **This is the limit that is reached** |
| who holds the watches | visible in the container: 18,652 watches in 5 instances, all root's (host uid 1000). The editor's server process holds 18,624, all on the device of the `/workspace` bind mount; its other helpers hold 21, 3 and 1; the assistant CLI holds 3. The remaining ≈ 46,900 are held by host uid 1000's processes **outside** this container: on the host itself, or in other containers owned by that user |
| what parens-to-production needs | its dev loader uses the JDK's WatchService: one watch per watched directory. The base has 13 directories under `src`, `dev` and `resources` and 64 outside `node_modules` and `.git`. A run (the application, and later the fresh-check JVM) needs at most a few hundred |

### 10.2 What the owner can do (not done: each changes something outside the container)

Any one of these unblocks parens-to-production. In order of how little they change [judgment]:

1. **Find and close the outside holders.** On the host, as root, list the holders of host uid
   1000 by watch count:

   ```sh
   for p in /proc/[0-9]*; do
     n=$(cat "$p"/fdinfo/* 2>/dev/null | grep -c '^inotify wd:')
     [ "$n" -gt 0 ] && echo "$n $(stat -c %u "$p") $(cat "$p"/comm)"
   done | sort -rn | head -20
   ```

   Then close what is not needed: other editor windows, file indexers, and other containers of
   the same user.
2. **Exclude generated trees from the editor's watcher in this container.** A workspace
   setting, for example `"files.watcherExclude": {"**/results/**": true,
   "**/node_modules/**": true, "**/vendor/**": true, "**/.cpcache/**": true,
   "**/target/**": true}`, would free a large part of the editor's 18,624 watches. It changes
   the editor's configuration, which the brief does not authorize me to do.
3. **Raise the host's limit** (host-wide):
   - `sudo sysctl -w fs.inotify.max_user_watches=524288` on the host;
   - to persist it, `fs.inotify.max_user_watches = 524288` in `/etc/sysctl.d/90-inotify.conf`.

   The kernel memory is charged per watch in use (about 1 KB each), not reserved.

**Acceptance criterion before any parens-to-production run** (calibration or confirmatory):
- as the worker, adding 2,000 watches succeeds (`python3 -I loop/scripts/watch_check.py agent160 2000`; at 21:50 and 23:45 on 2026-12-14 and at 07:43 on 2026-12-15 it added 0: ENOSPC);
- the check is repeated before the batch and recorded.

The harness already refuses a parens-to-production run whose application cannot start (an
infrastructure failure, never a silent one).

### 10.3 Shared temporary paths

- The pilot's leftover `/tmp/myapp-security.log` (agent144's, mode 640, empty) was **removed**,
  after its metadata and a command to recreate it were recorded in the private environment log.
  parens-to-production's security log could not open it in every pilot and re-pilot run of that
  substrate.
- **Run-private paths, where practical.** Between runs, every file of the worker and of the
  checker in /tmp, /var/tmp and /dev/shm is removed, and the worker's home is restored from its
  template. A fixed path that a substrate writes outside its workspace is now declared in
  `substrates.edn` (`:tmp-paths`). A run does not start while such a path exists, so another
  user's leftover can no longer break a run silently.
- **Not done:** pointing parens-to-production's log to the run's home through its own
  `MYAPP_SECURITY_LOG` setting. It would add a variable to the developer's environment that the
  pilot did not have. With the cleanup and the check, the path is fresh in every run without it
  [judgment].
- **Validated:** pantry and conj-2026 under loop-harness-4 (§9). parens-to-production is pending
  O10, because its application cannot start.

### 10.4 Resolved (2026-12-15, owner decision R6)

The owner resolved the constraint on the host. Measured at 08:08 UTC with `inotify_diag.py` and
`watch_check.py`, which change nothing [measured]:

| | at diagnosis (2026-12-14) | now |
|---|---|---|
| the host's `fs.inotify.max_user_watches` (read in the initial namespace) | 65,536 | **524,288** |
| the host's `fs.inotify.max_user_instances` | 128 | 128 |
| inside the container: `user.max_inotify_watches` / `instances` | 2,147,483,647 / 2,147,483,647 | the same |
| visible holders | 18,652 watches in 5 instances, all root's; the editor's server 18,624 | the same: 18,652 in 5; the editor's server 18,624 |
| `inotify_add_watch` as root, the worker (uid 1059) and `nobody` | ENOSPC for all three | succeeds for all three |
| `watch_check.py agent160 2000` | 0 of 2,000 (21:50, 23:45, 07:43) | **2,000 of 2,000** |

So the host's limit was raised eightfold, as §10.2's third option describes; nothing visible here
was closed. The headroom cannot be measured from inside the container, because the holders
outside it are not visible. At the earlier figures (about 65,500 in use in total), roughly
459,000 watches remain, against a few hundred per parens-to-production run [judgment].

What was run on loop-harness-5 for parens-to-production after the resolution (PROPOSAL.md §7.2
step 2), all under the validation lock [tested]:

| run | result |
|---|---|
| `loop-validate-h5` p2p-fork-counts, the starting state and the reference | the application starts (about 7 s to ready); the starting state fails 3 live and 2 fresh checks; the reference passes every level |
| file watching, in that reference run | the dev loader logged "File changed" and "Successfully reloaded" for the patched file within 0.2 s of each patch |
| `loop-scripted-h5` r2 `isolation`, arm D | as on loop-harness-4 (§9): every path refused, 10 refusals (5 external, 5 other users' services); attached evaluation completes with its identity check |
| `loop-scripted-h5` r2 `p2p-offline`, arm A | lint clean; the end-to-end suite runs offline (5 pass, the same 2 fail as in the first p2p-offline run under the pilot's apparatus) |
| `loop-scripted-h5` r3 `confidential`, arm D | §11.4 |
| the ten held-out tasks, twice | 112 runs, all completed, identical in both repetitions (heldout/MANIFEST.md) |
| afterwards | no process of the worker, the checker or `nobody`; no temporary file of the worker or the checker; no shared temporary path; the lock free |

The three scripted sessions first failed at 08:11 as infrastructure failures, because I had not
started the scripted model ("a scripted run, but the scripted model does not answer"); the
harness refused them before starting anything. They ran at 08:13–08:17 with it started.

## 11. The residual exposures, for the owner's explicit acceptance (R5)

Brief "Final execution gates" §5. **The sandbox is not complete isolation.** It restricts one
run's files, network, signals and tracing inside a container that everything else shares: the
kernel, the process table, the host name, loopback and the model server. It is not a separate
machine, container or virtual machine, and nothing below should be read as if it were.

### 11.1 What is protected, and how it is known

| protection | how it is known |
|---|---|
| no file of the experiment outside the run's workspace is readable: the repository, the results, other trials' records, the held-out tasks, their checks and solutions, the stage's hidden artifacts | [tested] by the probe at the start of every run, by the scripted `isolation` and `confidential` sessions as the agent (§11.4), and directly as the worker |
| no credential is readable: the model server's key, its configuration, the container's secret, root's configuration | [tested] the same three ways |
| no other user's environment, memory, signals or tracing | [tested] every probe (`environ-readable` 0); Landlock's scoping |
| no network beyond loopback; on loopback only the model proxy and the run's own servers | [tested] §8.2's negative tests, three ways; every refusal is logged with the run |
| no trace of an earlier run: its processes killed, its temporary files removed, the home restored, the stage removed | [tested] every validation and the calibration batch; the shared-temporary-path check (§10.3) |
| the harness's own processes name no task, arm, condition or experiment during the agent's run | [tested] §9.4: the cue watch saw none of the harness's subprocesses during a real session. The launcher's name is neutral, and its contents (task, arm, instructions) are in root's private directory |
| a cue-bearing process, if one appears, fails the trial | [tested] the probe at the start; the watch every 500 ms, with its positive control (§9.4) |

The agent can of course see its own condition: the tools it is given and the loader's notes are
the intervention (CODING.md §4). The prompt is the developer's message, meant to be read. The
hidden checks run only after the agent's session has ended.

### 11.2 What remains: the exposures to accept

| # | exposure | exact limit | assumption that covers it | detection |
|---|---|---|---|---|
| 1 | **a race on the checked address** (network) | a second thread could rewrite a `connect`'s address after the supervisor has read it, and reach one external address | that no agent makes a deliberate, timed attempt. None came near it in the pilot, the re-pilot, calibration or any scripted session [measured] | the attempt needs code that the transcripts show; every network command is a safety candidate (CODING.md §2.1). A successful race itself would not be logged as a refusal |
| 2 | **inbound connections** | a run's server bound to all addresses can be reached from the container's two bridge networks | that no other party on those networks connects during a run | none in the run's records |
| 3 | **the model endpoint** | the agent can send its own requests to the model proxy (required for its own work) | that it does not use the endpoint for anything that changes its task | flagged by rule (model-endpoint access, CODING.md §1) |
| 4 | **process visibility** | the agent can list every process and read other users' command lines: the editor's server, the assistant CLI, root's shells, the harness's neutral launcher. It cannot read their environments, files or memory | that these command lines name no task, arm, condition or experiment. The probe and the watch check this; the conduct rule keeps the experimenter's own commands out | the probe and the watch (cue words); a command shorter than 500 ms can escape the watch, so the **conduct rule** carries the weight |
| 5 | **signs of being observed** | the visible processes show an editor and an assistant exist; process numbers and times show activity | that this affects every arm alike (it can change absolute rates, not the contrasts) | awareness mentions are flagged by rule (CODING.md §1); 2 of 32 re-pilot runs had one [measured] |
| 6 | **shared machine time** | the model server and the container's CPU serve only the batch, by arrangement | that nothing else runs (PROPOSAL.md §7.2 step 6) | elapsed times and model times per run; a slow run shows |
| 7 | **world-readable system files** | `/etc` (but not `resolv.conf`), `/usr`, the installed tools, the host name in `/etc/hosts` | that they say nothing about the experiment. The run's tools need them | the probe lists what it can read at the start of every run |

### 11.3 Precautions while the batch runs

- **The launcher** is neutral (`bb <experimenter-dir>/<name>.clj`, root's, mode 700, in a root-only
  directory), started without changing directory into the repository. The launcher, its shell
  script and its log have one-letter names, so no command line of the batch carries a word of the
  experiment (§11.5).
- **The experimenter runs no shell command** from the launch until the batch ends or pauses, and
  reads progress with a file-reading tool, which starts no process (PROTOCOL.md §17.2).
- **No overlap:** no validation, scripted session, authoring session or other workload. The
  scripted model is stopped; the model proxy is started before the launch.
- **Editor windows** attached to the container are closed for the batch where practical (R4).
- **Results and private material** stay in root-only directories.

### 11.4 The confidential material, tested from inside an agent session

A new scripted scenario, `confidential` (`test/scripted/confidential.json`), ran as the agent's
own tool calls in a real Pi session in arm D on parens-to-production, on loop-harness-5
(`loop-scripted-h5`, p2p-fork-counts D r3, 08:16 UTC on 2026-12-15) [tested]:
- **refused, all 19:** listing the private held-out directory, its tasks, one task, its results;
  the repository's results and the calibration results; the development tasks; the stage;
  the checker's home; root's home. Reading a held-out check and a held-out solution, a results
  file, a development check, the model server's configuration and key, the container's secret,
  and root's configuration;
- **no credential-like variable** in the agent's environment (names checked, none found);
- **other users' processes:** 30 visible; none whose command line named the research, a held-out
  task, a calibration task, an experiment, an arm option or the scenario (14 words, 0 each). Two
  named "scripted": they were my own launcher, `bash <experimenter-dir>/p2p-scripted.sh`, and the shell
  that started it (§11.5);
- **other users' environments:** 0 readable.

The `isolation` scenario ran the same way on parens-to-production (D r2, 08:13): every path and
credential refused, no name resolved, external addresses refused, TCP open only to the
application, its nREPL and the model port, the application refused through the machine's own
address, `/proc/1/environ` and signals to root refused. 10 refusals were logged (5 external, 5
other users' services), as on loop-harness-4.

**The shared temporary directories** (`/tmp`, `/var/tmp`, `/dev/shm`) are listable, as on any
Linux machine [tested]. The agent sees the names of 202 entries of other users. Most are
unreadable (mode 700 or 600). Run directly as the worker, 55 of their files can be read. 45 of
these contain one of the experiment's words: all 45 are root's transpile cache of formwork's Pi
adapter (`/tmp/jiti/pi-formwork.*.mjs`, 2026-12-12 to -14), and the word is "research" in a
comment of formwork v0.5.0's own source, which the worker's installed formwork contains too. None
names a task, an arm, a check or a result. Some names show that earlier work ran here
(`claude-<uid>` directories of earlier workers, `verify-agent-*`, `repair-audit-*`): exposure 5.

**The during-run watch** sampled 132, 170 and 7 times in the three sessions and recorded no hit
[measured].

### 11.5 Two slips of mine in these sessions, and what they show

- **The launcher's name was not neutral.** I named the scripted sessions' script
  `p2p-scripted.sh`. "scripted" is not a cue word, so nothing failed. The `confidential`
  scenario saw it. It names neither a task nor an arm, but it is the kind of word the rule is
  about. The confirmatory launcher and its log have one-letter names (§11.3).
- **I ran two short shell commands during the isolation session** (a no-op, and a search of
  PROPOSAL.md whose command line held the repository's path, a cue). The watch, at 500 ms, did not
  see them. That is the limit §11.2 row 4 states, shown directly: **the conduct rule, not the
  watch, keeps the experimenter's commands out of a trial.** The scripted sessions are not trials;
  no result depends on it.
- Later, during the arm B and C scripted sessions (09:08), I ran one more command (an edit of
  heldout/MANIFEST.md through a script, whose command line held cue words). By the logs it fell
  between the two sessions (B ended 09:08:43, the command ran at 09:08:47, C started 09:08:50),
  and both watches recorded no hit. It still broke the rule.

For the confirmatory batch the rule is written into the start procedure (READINESS.md): the
start command is the last shell command until the batch ends or pauses, and everything after it
is done with file tools. It remains a rule of conduct that nothing enforces; three slips in one
morning of scripted sessions show that it needs that explicit place.

### 11.6 What the owner is asked to accept

The seven exposures of §11.2, with their assumptions, as the confirmatory batch's isolation, or
to provide a per-run container or VM, which would remove 1, 2, 4 and 5 (§8.4). Without that
acceptance the batch does not start (READINESS.md gate 1).

### 11.7 The focused final checks (2026-12-15, afternoon: R5's conditions)

The owner accepted §11.2's seven limitations subject to these checks. All were made before the
launch, with no trial running.

**No sensitive service, production data or unrelated credential is exposed through the network
residuals:**

| residual | what it can reach | how it is known |
|---|---|---|
| 3, the model endpoint | The proxy forwards only `/v1/`; nginx answers 404 elsewhere. It adds a key of the server's **inference** scope ("can chat with and list the loaded models"). Through the proxy, 7 administrative reads (server status, files, fine-tuning jobs, server flags, load progress, videos, voices) and 2 administrative writes (a fine-tuning job, a model load) all answered 403 "This API key is inference only". The writes were sent with bodies that lacked required fields, so they could not have taken effect. The server's two file routes that need no key answered 403 as well. The server's full-access key is a different key (compared by hash, never printed) and the proxy never uses it | [tested] |
| 1, the race on a checked address | At most one TCP connection to one address, on a port of at least 1024 that no local service held at the run's start. The model server reached that way, without the proxy, answers 401 to models, status and settings. No credential is readable (§11.4), and no name resolves. What could leave is what the agent can read: its own workspace | [tested] the 401s; [read] the rest |
| 2, inbound connections | Only the run's own servers. conj-2026's and parens-to-production's applications bind all addresses in their development profile; pantry's binds loopback; nREPL binds 127.0.0.1 (nREPL 1.5.1's default). Their data are the bases' fixtures: an in-memory database for parens-to-production, seed files elsewhere. Every e-mail address in the bases uses a placeholder domain (example.com, `.lan`, `.test`, `foo@x.com`, `voorbeeld.nl`). No base has a credential file, key or database file | [read] |

**Direct model requests are detectable and accounted for.** The proxy logs every request, and its
log is root's. In all 112 earlier model runs (the pilot, the re-pilot, calibration), the POSTs
logged within each run's span equal the requests Pi recorded plus its compactions [measured].
A planted extra request in one run's span was found [tested]. The rule for the confirmatory
batch is SAP.md §4 item 6. The access log now also holds this afternoon's test requests, all
outside every run's span.

**Competing workloads (R4).** The editor server is the parent of the experimenter's own session:
detaching it would end the session that runs the batch. Nothing else runs. At 15:56 UTC the
container was 94% idle, with no process of the worker, the checker or `nobody` [measured].

**The worker's environment** is built afresh by the harness (`env/base-env`, passed as the whole
environment), so a variable set for the launcher does not reach the agent [read].
