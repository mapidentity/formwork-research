# Runs inside real harnesses

The integration suite (`bb test:integration`) drives formwork's launcher directly. These two
scripts run it the way users will: installed into a harness, with a model making the tool
calls.

| script | harness | installed with |
|---|---|---|
| `pi_harness.clj` | Pi 1.9.1, headless (`--mode json`) | `pi install /opt/formwork-pkg` (the package from the working tree) |
| `cc_harness.clj` | Claude Code 2.1.346, headless (`-p`, stream-json with hook events) | `claude plugin marketplace add /opt/formwork-pkg` + `claude plugin install formwork@formwork` |

Both run as an unprivileged sandbox user with an empty home, against the local model behind
the key-injecting proxy (`bench/scripts/model_proxy.sh start`). Claude Code uses a placeholder
key and no account. They need the research repository's `bench/` (sandbox users, proxy, Pi
installation), run as root from the repository root, `pi_harness.clj` first:

```sh
bash bench/scripts/model_proxy.sh start
bb --config bench/bb.edn formwork/test/harness/pi_harness.clj /tmp/formwork-harness
bb --config bench/bb.edn formwork/test/harness/cc_harness.clj /tmp/formwork-harness
```

The scripts print what reached the model; a person reads it. Results of 2026-12-11 (model
`unsloth/Qwen4-35B-A3B-GGUF`):

| case | Pi | Claude Code |
|---|---|---|
| a. defaults: a written file with an unresolved symbol | clj-kondo findings in the `write` result | findings as `PostToolUse` additional context; the model mentioned them |
| b. `.formwork.edn` `{:verify {:auto :batch}}` | "Tests were run automatically …: all 1 pass" appended after the edit | the same from `PostToolBatch`; the model cited it |
| c. a directory that is not a Clojure project | nothing added; no state written | every hook silent; no state written |
| d. `.formwork.edn` `{:tools #{:eval :test}}` (Pi) | `clj_eval` registered and used: `=> 3` | — |

Found by these runs and fixed: a set in `.formwork.edn` (`#{:eval :test}`) was read as two
broken tool names, and the Pi extension's start-up query wrote discovery state for
non-Clojure directories.

Not covered: installation from GitHub (`pi install git:…`, `claude plugin marketplace add
mapidentity/formwork`), since the repository was not published when these ran; only the
local-path forms of the same commands.
