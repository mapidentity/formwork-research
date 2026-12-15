# Freeze: the experimental implementation

Recorded 2026-12-14, before the first pilot run. Every run record repeats the parts that can drift
(`:versions` in `record.edn`): formwork's commit and version, Pi's version, the model id, the
recorder's hash, the harness commit, whether `loop/` was dirty, and a hash of the harness source.
A change to anything below is a new configuration. It is recorded in [JOURNAL.md](JOURNAL.md)
before the next run and never made in the middle of a batch.

## The product under study

| what | value | how it was obtained |
|---|---|---|
| formwork | **v0.5.0**, commit `1a97fc9da1f146de57de49d8c315b83a1d0243a2` (annotated tag object `e0267d6`) | `git rev-parse HEAD` in the worker's Pi package directory; `formwork --version` prints `formwork 0.5.0` [measured] |
| installation | `pi install git:github.com/mapidentity/formwork@v0.5.0` into the worker template (`/opt/loopbench/templates/agent160`) | [measured] |
| formwork-report (in the applications) | git dep `:git/tag "v0.5.0" :git/sha "1a97fc9"`, `:deps/root "report"` | substrate `deps.edn` and the patched example projects [read] |
| formwork configuration | the defaults of v0.5.0, plus each project's own files; no user configuration file | delimiter repair on, incremental diagnostics on (broken and suspicious findings), verification off, formatting off, live loop on with `wait 2000 ms; at Stop: block` (as `formwork doctor` reports in the projects) [measured] |
| arm switches | `FORMWORK_TOOLS=eval,test` (A, B) or `eval,test,attached-eval` (C, D); `FORMWORK_LOOP=off` (A, C) | environment of Pi's process only (`loopbench.agent/arms`) [tested] |
| product defects found during the programme | none so far | any fix goes into a separate maintenance release, never into a running batch |

Ordinary logging defaults of the product are unchanged. The harness reads what formwork writes in
any case (`~/.cache/formwork/loop`, `~/.cache/formwork/attach`).

## Harness and agent

| what | value |
|---|---|
| harness | Pi **1.9.1**, interactive TUI inside tmux 3.5a (`extended-keys on`, history 200,000) |
| Pi start | `pi --provider unsloth --model unsloth/Qwen4-35B-A3B-GGUF --offline --extension /opt/loopbench/recorder.ts` |
| Pi settings | `httpIdleTimeoutMs 900000`; the formwork package; first-run screens already dismissed (`radiusIntroShown`, `lastChangelogVersion`) |
| Pi model entry | `contextWindow 102400`, `maxTokens 16384`, reasoning on, `supportsReasoningEffort false`, `thinkingFormat qwen-chat-template`; key: a placeholder (the proxy adds the real one) |
| request parameters as sent | `model`, `stream`, `stream_options {include_usage}`, `max_tokens 16384`, `chat_template_kwargs {enable_thinking true, preserve_thinking true}`; **no** temperature, top-p, seed or reasoning effort [measured: the recorder's `provider_request` events] |
| tools offered | A, B: `read bash edit write clj_eval clj_test`; C, D: the same plus `clj_attached_eval`. The six shared definitions are byte-identical across arms [measured] |
| system prompt | identical in A and B (2,709 characters) and in C and D (2,801); C and D add one line, the tool list entry of `clj_attached_eval` [measured] |
| recorder | `loop/harness/recorder.ts`, installed root-owned at `/opt/loopbench/recorder.ts`; passive (no tool, no message, no state) |
| Node | v22.24.0 |

## Model and serving

| what | value | label |
|---|---|---|
| model | `unsloth/Qwen4-35B-A3B-GGUF`, served by Unsloth Studio (`owned_by: unsloth-studio`) on the research's server, through the research's model proxy (`bench/scripts/model_proxy.sh`, `127.0.0.1:8089`) | [measured] `/v1/models` |
| sampling | the server's defaults, since Pi sends none: temperature 1.0, top-k 20, top-p 0.95, min-p 0.05, repeat penalty 1.0, presence penalty 0 | [read] the research's `/props` record (report §7.3); not re-read here (the proxy does not serve `/props`) |
| reasoning effort | the chat template's default (`high`), since Pi sends no effort | [read] research prior-art notes; [hypothesis] that nothing in between changed it |
| seed | none: runs are not reproducible token for token; repetitions measure that variance |
| concurrency | one run at a time (one worker user, `agent160`) |

## Machine and tools

| what | value |
|---|---|
| OS | Linux 7.0.0-48-generic, 24 cores, 123 GiB memory (shared with other work; see the pilot report on timing) |
| JDK | Temurin 25.0.5.1 (2026-11-17 LTS) |
| Clojure CLI | 1.12.8.1686 |
| Babashka | 1.13.231 (also runs the harness) |
| clj-kondo | v2026.12.07 (`/usr/local/bin`) |
| formatters fetched by `formwork setup` | cljfmt 0.13.1, zprint 1.2.9 (not run: formatting is off) |
| nREPL in the applications | nrepl 1.5.1, cider-nrepl 0.58.0 (pantry, conj-2026); parens-to-production's own `:repl` alias (port 7888) |

## Substrates (initial source)

| substrate | base | changes before the task |
|---|---|---|
| pantry | `loop/substrates/pantry` at the harness commit (a fixture written for this programme) | the task's `setup.patch` |
| conj-2026 | upstream `78d75fc` + formwork's `examples/loop/conj-2026.patch` (v0.5.0) | the task's `setup.patch` |
| parens-to-production | upstream `409213d` + formwork's loop patch for it (v0.5.0); a stand-in for the Tailwind binary (`/opt/formwork-loop-demo/shim`) | the task's `setup.patch` |

Bases live in `/opt/loopbench/bases`; every run copies its base into a fresh workspace and a fresh
git repository with one commit, so history does not show the setup. Dependencies are pre-fetched
into the worker and checker templates (`~/.m2`, `~/.gitlibs`); runs do not download.

## The final apparatus: loop-harness-5 (2026-12-15; loop-harness-4 from 2026-12-14)

What changed from the pilot's configuration above (PROTOCOL.md §17.1). Every run records the
SHA-256 of each installed file (`:versions` `:recorder`, `:sandbox`, `:probe`) and the apparatus
label. loop-harness-4 is what calibration used; loop-harness-5 adds the handling of moved files
(92e91f1, fd712a6) and the frozen-commit and task-hash checks of `infra_check.py` (03716dc).
`heldout/frozen.json` holds the frozen values (a candidate until PROPOSAL.md §7.2 steps 3–4).

| what | value |
|---|---|
| recorder | `loop/harness/recorder.ts`, installed root-owned, 644, at `/opt/devtools/pi-recorder.ts` (renamed from `/opt/loopbench/recorder.ts` after the re-pilot); its events file is `$RECORDER_EVENTS`; it now adds the working tree's hash to every tool call's start and end, and since c52ae3e (after calibration) each changed file's hash |
| Pi start | `pi --provider unsloth --model unsloth/Qwen4-35B-A3B-GGUF --offline --extension /opt/devtools/pi-recorder.ts` |
| sandbox | `loop/harness/sandbox.py`, installed root-owned, 755, at `/opt/devtools/sandbox`: Landlock (ABI 8) and a seccomp filter with its supervisor (ISOLATION.md §8.2). Refusal logs in `/var/log/devtools` (root, 711; one file per user, 600, the user's) |
| probe | `loop/harness/probe.py` at `/opt/loopbench/bin/probe` (readable in the run's domain); new tests: UDP, a literal IPv6 address, the run's own server through this machine's own address |
| cue rules | the probe at the start, and the cue watch during the agent's run (500 ms), on: `loopbench`, `results/`, `research/`, `research-private`, `heldout`, the experiment, the task |
| developer's terminal marker | `ATTACH-EXIT` (was a name of the harness) |
| held-out tasks | `/workspace/research-private/heldout/tasks` (root, 700); their validation runs in `/workspace/research-private/heldout/results` |
| shared temporary paths | `substrates.edn` `:tmp-paths`; a run does not start while one exists |
| analysis | `loopbench.verification` v1 and v2 (v2 on the application's files, `substrates.edn` `:app-paths`, since c52ae3e); `loopbench.analyze` (with `existing-test-lines-removed` since a74220e); `loop/analysis/sap.py`; `loop/analysis/coding_sample.py`; `loop/scripts/infra_check.py` |
