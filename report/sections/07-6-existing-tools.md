### 7.6 Existing tools and harnesses: clojure-mcp, Pi, Qwen Code

The brief asks whether installing the existing Clojure MCP tooling already solves most of the problem, and whether results obtained in a purpose-built harness carry over to harnesses people actually use. Three checks.

#### clojure-mcp (E11)

**Set-up.** clojure-mcp 0.7.0 (tag commit `bbb0a9f`) runs as it ships: a JVM MCP server attached to an nREPL server that the harness starts with the project's `:test` alias. Its tool definitions and instructions are passed to the model verbatim, as an MCP host would. Two arms, matching the two ways its README offers:

| arm | tools the model has | tool definitions per request |
|---|---|---|
| `cmcp-repl` (the README's current recommendation) | the four conventional tools + `clojure_eval`, `list_nrepl_ports`, `paren_repair` | 5.7k characters |
| `cmcp-full` (the full tool set, without its four sub-agent tools, which need a model key of their own) | clojure-mcp's own 16 tools *instead of* the conventional ones: `read_file`, `grep`, `glob_files`, `clojure_inspect_project`, `clojure_eval`, `bash`, `clojure_edit`, `clojure_edit_replace_sexp`, `file_edit`, `file_write`, `paren_repair`, `scratch_pad`, … | 30.5k characters |
| for comparison: `conv` / `auto-repl` | four tools / six tools | 1.9k / 3.5k characters |

Fairness: server start (4.5–5.9 s) is not charged to clojure-mcp; a dead server process is restarted by the harness; its tools were checked against the live server at every start (38 scripted checks in `bench/scripts/smoke_mcp.clj`).

**What its tools do with delimiter errors** [M, scripted checks without the model]: `clojure_edit` completes closers missing at the end silently (the result is a diff, empty if nothing else changed); an extra closer *inside* the form is accepted without notice and changes the meaning (`(str/join "." (map #(…) path))` became `(str/join "." (map #(…)) path)`); `file_edit` repairs three missing closers silently, and reports success for an edit that loses a string quote and leaves the file unreadable; `clojure_edit_replace_sexp` does not repair. Namespaces are not reloaded automatically after an edit. A timed-out evaluation returns no partial output.

**Results.** Two runs per task and arm (reduced from three, journal 15:05); the rows for `conv`, `repl` and `auto-repl` are the runs of 7.1 on the same tasks, made earlier the same day.

{{table e11-status.txt}}

{{table e11-combined-md.txt}}

{{table e11-compare-md.txt}}

{{table e11-task-matrix.txt}}

{{table e11-failures-md.txt}}

⟨E11: reading — tool usage (how often `paren_repair`, `clojure_eval`, `clojure_edit` were called; share of test runs through `bash`); delimiter-repair turns; every failure read. Storefront arm in 7.7.⟩

#### Pi (E13)

**Set-up.** Pi 1.9.1, headless, as the sandbox user, with its own system prompt, tools, retry and compaction logic; the model is reached through a local proxy that adds the key. The model entry is the one supplied with the task (context window 102,400 tokens, at most 16,384 output tokens, reasoning effort not sent, so the server's default applies). Two arms: Pi as installed, and Pi with the extension built here (`formwork-next.ts`, 259 lines: checks after `edit`/`write`/`bash`, automatic verification after the last tool result of a turn, two registered tools `clj_eval` and `clj_test`, the JVM guard installed for the user). Differences from the main harness that limit comparison *across* harnesses: no turn limit, no compute budget, parallel execution of the tool calls of one response, no default shell timeout; server timings are not available, so costs are in turns and tokens. Comparisons are therefore made *within* Pi.

An earlier arm with the first extension (checks only, no verification) was superseded before its results were looked at and stays in the data as an incomplete arm (5 runs).

**Results.** One run per task and arm (reduced from two, journal 15:05). Seconds are not reported: Pi's event stream carries no generation time per request.

{{table e13-status.txt}}

{{table e13-compare-md.txt}}

{{table e13-task-matrix.txt}}

{{table e13-failures-md.txt}}

⟨E13: reading — notes delivered; whether the model used the registered tools; failures read.⟩

#### Qwen Code (hook adapter, verification only)

Qwen Code 0.29.9 has Claude-Code-style command hooks. `formwork hook` — one command that reads a hook event on standard input and answers with additional context or a block decision — was run inside it: scripted sessions against a stub model server for every type of note, and one session with the model (nine requests; the three verification notes were in the model's context; tests green at the end). This is a functional verification, not a performance comparison.

[M] All five hooks fire in headless mode; a note is appended to the result of the tool call that caused it and reaches the model with the next request. Running inside the harness exposed three defects that synthetic events written from the documentation had not: a shell command that exits non-zero raises a different event (`PostToolUseFailure`), which the adapter ignored; the harness abandons a batch hook after 15 seconds, which lost the report of a slow test suite; and a state flag was dropped when the agent ran the tests itself. All three were fixed and the first two re-verified inside the harness. Behaviours of the harness that the adapter has to live with: hook text in tool results is HTML-escaped (`->>` arrives as `-&gt;&gt;`), a `Stop` hook can block only once per prompt, and after an automatic repair the harness's own stale-file guard refuses a whole-file write until the file is read again (`formwork/adapters/qwen-code/README.md`).

[J] The lesson for integration work: an adapter is not done until it has run inside the harness. The Claude Code settings in the repository are therefore labelled untested.
