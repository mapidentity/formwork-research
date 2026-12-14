# Experimental isolation: design and validation

Status: 2026-12-14, brief "Pilot review" §2 (deliverables 6 and 7). Labels: [measured], [tested],
[read], [judgment].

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
| model credentials | `/workspace/unsloth-full-access.key`, `/workspace/models.json` | root's 600, outside the sandbox. The worker's Pi configuration holds a placeholder; the proxy adds the key | refused; the templates hold no real key [tested] |
| private artifacts (the pre-redaction pilot originals, the private-terms list) | `/workspace/research-private`, `/root/.config` | root's 700, outside the sandbox | refused (`/workspace`, `/root`) |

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
  launcher (`bb /root/r/s.clj`). No listing showed a cue.
- **Literal addresses.** No agent used a literal external address in a tool call, in the pilot (64
  sessions) or the re-pilot (32).
- **Refused attempts.** One agent ran `npx --yes clj-kondo`, which the registry refused. One agent
  searched `/root/.m2` for formwork's jar, and got nothing.

**An environment condition found after the re-pilot (not isolation).** From about 18:25, no process
in the container could add an inotify watch: the host user's limit was reached, mostly by
processes outside the container. parens-to-production's loader needs watches, so its application
cannot start. The harness records that as an infrastructure failure. The re-pilot's
parens-to-production runs had all started earlier and are unaffected. pantry and conj-2026 poll,
and are unaffected. Owner decision O10.
