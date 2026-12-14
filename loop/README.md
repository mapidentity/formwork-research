# loop: the live development loop research programme

The apparatus, tasks and documents for the research programme on formwork's live development loop.
It studies three things, alone and combined: loader feedback, attached evaluation and pointing. The
questions, hypotheses and analysis are in [PROTOCOL.md](PROTOCOL.md), the pilot in
[PILOT.md](PILOT.md), the frozen configuration in [FREEZE.md](FREEZE.md), and the dated decisions
in [JOURNAL.md](JOURNAL.md).

## Layout

| path | what |
|---|---|
| `src/loopbench/` | the harness (Babashka): `run` (runs, batches, the developer policy), `app` (the developer's application), `agent` (Pi in tmux), `developer` (authorization, acknowledgement, the terminal), `checks` (the five evidence levels), `metrics`, `trajectory`, `analyze`, `transcript`, `nrepl`, `tmux`, `env` |
| `harness/recorder.ts` | a passive Pi extension that writes the session's events as JSON lines |
| `substrates.edn` | how each substrate's application starts (command, nREPL, init, HTTP) |
| `substrates/pantry/` | a small fixture application written for the programme |
| `tasks/` | one directory per task; `check_support.clj` (shared by the checks); `pointing-minimal.edn` (P2 messages) |
| `analysis/rubric.md` | the reasoning analysis: trajectory features and the judged codes |
| `scripts/setup.sh` | builds `/opt/loopbench` (users, bases, templates, recorder) |
| `scripts/as.sh` | runs a command as an unprivileged user with a clean environment |
| `scripts/patch_from.sh` | writes a task patch from an edit script, chaining from a previous state |
| `../results/loop-*` | results: `loop-validate` (checks without a model), `loop-try` (apparatus runs), `loop-pilot-*` (the pilot) |

## Setting up

As root on the research machine, with the research's model proxy running
(`bash ../bench/scripts/model_proxy.sh start`):

```sh
bash scripts/setup.sh
```

It clones formwork at v0.5.0 and the two example projects at the commits formwork's examples were
made for, applies formwork's loop patches to them, and copies the pantry fixture. Then it prepares
two users: `agent160` (the worker: the developer's application and Pi run as it) and `agent169`
(the checker: the fresh-process checks). Both get their dependencies fetched once and a home
template. Every run restores the user's home from its template. Model-written code runs only as
these users.

## Running

From `loop/`:

```sh
bb -m loopbench.run validate pantry-digest-order none reference wrong-1   # checks, no model
bb -m loopbench.run one pantry-units D --exp loop-try --rep 1              # one run
bb -m loopbench.run exp --exp loop-pilot-1 --tasks pantry-units,conj-tag-order \
   --arms A,B,C,D --reps 2 --seed 20261214                                 # a batch (resumable)
bb -m loopbench.run exp --exp loop-pilot-pointing --tasks pantry-digest-order \
   --arms D --pointings none,pointer,text --reps 1 --seed 20261215         # pointing conditions
bb -m loopbench.run status --exp loop-pilot-1
bb -m loopbench.analyze loop-pilot-1             # runs.csv and summary.md in results/loop-pilot-1
bb -m loopbench.analyze planning loop-pilot-1    # minimal detectable effects (planning.md)
bb -m loopbench.analyze pointing loop-pilot-pointing   # discovery effort (pointing.md)
bb -m loopbench.transcript loop-pilot-1 7        # blinded transcripts and a coding sheet
bb -cp src:../bench/src:test -m loopbench.developer-test   # the developer policy, no model
```

The pilot's report is [PILOT.md](PILOT.md).

A batch writes its schedule first (`schedule.edn`) and skips runs that are already done, so it
can be stopped and started again. Each run writes `results/<exp>/<task>/<arm>/r<rep>/`:

| file | what |
|---|---|
| `record.edn` | everything about the run: versions, arm, environment, the developer's actions, check results, levels, metrics |
| `events.jsonl` | the recorder's events (the trajectory: messages, tool calls and results, model requests and usage) |
| `pi-sessions/` | Pi's own session file |
| `harness.log`, `dev-terminal.txt`, `agent-pane.txt`, `app.log` | what the harness, the developer's terminal, Pi's screen and the application printed |
| `diff.patch` | the agent's changes against the state it was given |
| `live-check.txt`, `fresh-check.txt` | the hidden checks' output |
| `formwork-loop/`, `formwork-attach/` | formwork's loop reports and attach records as the run left them |

`runs.jsonl` beside them has one line per run.

## Secrets and privacy

The worker's Pi configuration holds a placeholder key, and the proxy adds the real one. Results
and commits contain no keys. Paths in results are the synthetic users' homes. Applications use
synthetic data and listen on 127.0.0.1.
