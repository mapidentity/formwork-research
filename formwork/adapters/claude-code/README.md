# formwork hooks for Claude Code (and harnesses with the same hook protocol)

Status: **run inside Claude Code 2.1.346** as a plugin (the repository root holds
`.claude-plugin/plugin.json`, `.claude-plugin/marketplace.json` and `hooks/hooks.json`;
`claude plugin validate` passes), headless with a local model: diagnostics arrived as
`PostToolUse` context, opt-in verification as `PostToolBatch` context, and the hooks stayed
silent outside Clojure projects. See `test/harness/`.

Install: the plugin (see the main README), or merge `settings.json` into
`.claude/settings.json` of the project (or `~/.claude/settings.json`) with `formwork` on the
`PATH`. Automatic verification is off unless `.formwork.edn`, the user configuration or
`FORMWORK_VERIFY` switches it on.

What each hook does:

| event | action | result |
|---|---|---|
| `SessionStart` | remembers all Clojure files | nothing |
| `PostToolUse`, `PostToolUseFailure` (file tools, `Bash`) | delimiter repair where safe, clj-kondo findings the change introduced; for shell commands the same for every file that changed on disk — also when the command failed | `hookSpecificOutput.additionalContext` |
| `PostToolBatch` | when verification is on and Clojure files changed since the agent last saw a whole test run: runs the tests, reports what is new; formats first when `:format {:auto :batch}` | `hookSpecificOutput.additionalContext` |
| `Stop` | the same check; when tests fail, or a changed file does not read (also with verification off), keeps the agent working | `{"decision": "block", "reason": …}` (not repeated while `stop_hook_active`) |

Without a batch event (other harnesses), use `formwork hook --verify each` for `PostToolUse`:
the tests then run after every tool call that changed files.

If the harness waits only a limited time for a hook between tool calls, give that hook
`--batch-budget SECONDS`: a test run that would take longer is abandoned without being
recorded as seen, later batch hooks skip it, and the `Stop` hook still runs the tests.

Add `formwork guard on` once per user to get hang protection and short failure reports for
test runs the agent starts itself through the shell.
