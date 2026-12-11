# formwork hooks for Qwen Code

Status: **run inside Qwen Code 0.29.9** (`npm install -g @qwen-code/qwen-code@0.29.9`, Node 22,
Linux), headless (`qwen --yolo --output-format stream-json -p "…"`, OpenAI-compatible endpoint),
on 2026-12-11: scripted sessions against a stub model server, and one session with a real model
(9 model requests, 3 test notes in its context, tests green at the end). Everything below was
observed in those runs unless marked *unverified*.

## Install

`settings.json` runs the tests after every batch of tool calls (`PostToolBatch`): use it when the
whole suite takes less than about 10 s. `settings.stop-only.json` runs them only when the agent
wants to stop.

- Project: copy one of them to `<project>/.qwen/settings.json` (or merge its `hooks`). Headless
  runs load project hooks only from a trusted folder, with or without `--yolo`: that takes both
  `{"security": {"folderTrust": {"enabled": true}}}` in `~/.qwen/settings.json` and
  `{"/absolute/path/of/project": "TRUST_FOLDER"}` in `~/.qwen/trustedFolders.json`. Otherwise
  stderr says `Project hooks in .qwen/settings.json were not loaded: the folder is not
  explicitly trusted` and no hook runs.
- User: merge `hooks` into `~/.qwen/settings.json`; these load without any trust setting.
- `command` is the path on the test machine: point it at your `bin/formwork`. Hooks get the
  environment of the `qwen` process, which needs `bb`, `clj-kondo`, `clojure`, `java` on `PATH`.
- Keep `"$version": 4`; without it Qwen Code rewrites the file (adds the key) when it starts.

## What the model sees

| situation | text | where |
|---|---|---|
| `edit` / `write_file` left unbalanced delimiters; the file is repaired on disk | ``Unbalanced delimiters were fixed automatically to match the indentation — line 28: added `)`. That line now reads:`` + the line | end of that call's tool result |
| a shell command that exited 0 did the same | the same after `src/sales/transform.clj: `, plus `(The command ran before this fix; run it again if it loaded that file.)` | end of that call's tool result |
| the change introduced a clj-kondo finding | `clj-kondo found 1 new problem in src/sales/extra.clj:` + `5:10 error: Unresolved symbol: y` | end of that call's tool result |
| Clojure files changed and tests fail, `settings.json` | `Tests were run automatically after your changes: 3 failures, 5 errors in 5 of 6 tests.` + the first failures (later `… all 6 pass (13 assertions).`) | end of the tool result of the last call of the batch; `Stop` then adds nothing |
| the same, `settings.stop-only.json` | the same text when the agent ends its turn; the turn continues | a new `user` message |

A note follows the tool's own text after an empty line, inside the `tool` message of the call.

## Limitations found

1. Qwen Code HTML-escapes hook text that goes into tool results: `<` and `>` arrive as `&lt;` and
   `&gt;` (`(->> xs …)` in a test report reads `(-&gt;&gt; xs …)`). The `Stop` text is verbatim.
2. Qwen Code waits 15 s for a `PostToolBatch` hook and drops what comes later. With a longer hook
   timeout the report of an 18 s suite was lost for good: formwork had recorded it as shown and
   `Stop` stayed silent. Hence `"timeout": 14` in `settings.json`: the test run is killed and the
   `Stop` hook reports instead; every batch then waits 14 s in vain, so prefer stop-only there.
3. A shell command that exits non-zero fires `PostToolUseFailure`, not `PostToolUse`, and
   `formwork hook` ignores that event. Files changed by such a command are not repaired or
   checked; if one of them does not read, the tests are skipped as well and the session can end
   with a broken file and no note. The agent's own failing `clojure -M:test` is not recognised as
   a test run it has seen: the batch hook runs the suite again and adds a second report.
4. `Stop` blocks once per prompt: `stop_hook_active` stays true afterwards, also after further
   edits, so the stop-only variant delivers exactly one test report.
5. A repair changes the file behind Qwen Code's back: the next `write_file` to it is refused
   ("has been modified since you last read it") until it is read again; the next `edit` is
   applied if `old_string` still matches, with a notice and an excerpt of the file.
6. `PostToolBatch` also fires after read-only batches: one formwork start (about 60 ms) each.

*Unverified:* the interactive UI, `SessionStart` on resume / compact / clear, sub-agents,
sandboxed tool execution, other versions. `formwork hook --verify each` on `PostToolUse` (instead
of `PostToolBatch`) was run and works; Qwen Code's wait limit there is 60 s by its source (not run).
