# formwork hooks for Claude Code (and harnesses with the same hook protocol)

Status: **not run inside Claude Code.** `formwork hook` was tested with synthetic hook events
whose shape was taken from the Claude Code hooks documentation (event name, `cwd`,
`tool_name`, `tool_input.file_path` / `tool_input.command`, `tool_response`,
`stop_hook_active`); see `adapters/qwen-code/` for a harness in which it was actually run.

Install: merge `settings.json` into `.claude/settings.json` of the project (or
`~/.claude/settings.json`), with `formwork` on the `PATH`.

What each hook does:

| event | action | result |
|---|---|---|
| `SessionStart` | remembers all Clojure files | nothing |
| `PostToolUse`, `PostToolUseFailure` (file tools, `Bash`) | delimiter repair where safe, clj-kondo findings the change introduced; for shell commands the same for every file that changed on disk — also when the command failed | `hookSpecificOutput.additionalContext` |
| `PostToolBatch` | if Clojure files changed since the agent last saw a whole test run: runs the tests, reports what is new | `hookSpecificOutput.additionalContext` |
| `Stop` | the same check; when tests fail, or a changed file does not read, keeps the agent working | `{"decision": "block", "reason": …}` (not repeated while `stop_hook_active`) |

Without a batch event (other harnesses), use `formwork hook --verify each` for `PostToolUse`:
the tests then run after every tool call that changed files.

If the harness waits only a limited time for a hook between tool calls, give that hook
`--batch-budget SECONDS`: a test run that would take longer is abandoned without being
recorded as seen, later batch hooks skip it, and the `Stop` hook still runs the tests.

Add `formwork guard on` once per user to get hang protection and short failure reports for
test runs the agent starts itself through the shell.
