# Scenario scripts

Scripted end-to-end checks that were run by hand during development (no model involved).
They print what the agent would see; there are no assertions — the output was read. Unit
tests with assertions are in `test/formwork/` (`bb test`).

Each script works on a throw-away copy of a small `deps.edn` project with a failing test
suite (during development: the benchmark's `bench/tasks/_bases/minimal` plus
`bench/tasks/agentic/st-05-debug-sales/repo`, copied into an empty directory).

| script | what it exercises | run as |
|---|---|---|
| `hook_scenarios_1.sh DIR` | `formwork hook`: SessionStart, repair note after an edit, lint delta, shell edit, verification delta after a batch, no second report after the agent's own full test run, Stop block, `stop_hook_active`, malformed input | `bash hook_scenarios_1.sh /path/to/copy` |
| `hook_scenarios_2.sh DIR` | `PostToolUseFailure` (a failing shell command that changed a file; the agent's own failing test run), Stop with an unreadable file, `--batch-budget` with a slow suite | same |
| `hook_scenarios_3.sh DIR` | the budget flag survives the agent's own test run; position in the Stop message | same |
| `mcp_drive.clj` | `formwork mcp` over stdio: initialize, tool list, evaluation, pending checks in front of a tool result, form replacement with repair, one test, outline | `bb mcp_drive.clj` in a directory that contains the project copy as `proj/` |

The paths of the `formwork` launcher inside the scripts are those of the development machine.
