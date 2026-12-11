# 03 — Coding-agent harnesses: extension points, edit tools, headless operation

Research date: 2026-12-11. Method: shallow clones of each project at HEAD on that date (see Appendix A for
commits), plus registry metadata and vendor docs. Everything below is cited to a file path under
`/workspace/vendor/<repo>/` or to a URL. Nothing was installed or executed (Node is not available in the
sandbox), so command lines are taken from docs/source and are **not run-tested here**; places where I am
inferring rather than quoting are marked *(inference)*. Token figures marked "est." are `chars / 4`
estimates computed from source strings, not tokenizer counts.

Placeholders used in all recipes: `$BASE_URL` (OpenAI-compatible root, normally ending in `/v1`),
`$API_KEY`, `$MODEL` (model id as the server reports it), `$WORKDIR` (task directory).

## Executive summary

1. **A portable Clojure toolkit should be built as four thin layers over one command-line core.** The same
   Babashka commands (delimiter repair, clj-kondo lint, nREPL eval, structural edit) can be surfaced as:
   (i) plain CLIs on `PATH` — usable by every harness, including the tool-less ones (Aider `--lint-cmd`,
   mini-swe-agent); (ii) **Claude-Code-style hook scripts** (JSON on stdin, JSON on stdout: `PreToolUse` →
   `updatedInput`, `PostToolUse` → `additionalContext`) — the same wire format is implemented by Claude Code,
   Qwen Code and Codex CLI; ECA has the same mechanism under its own event and field names, and crush uses
   the same event names (its field names were not checked) (§7.2, §4.5, §8.4, §6.3, §9);
   (iii) `SKILL.md` + `AGENTS.md` — read by Pi, Psi, OpenCode, Qwen Code, ECA, Claude Code and Codex;
   (iv) an MCP server — supported by Pi, OpenCode, Qwen Code, ECA, Claude Code, Codex, goose and crush (not
   Psi, Aider or mini-swe-agent), but **hidden behind an indirection by default** in Pi (`codemode`),
   OpenCode V2 (`execute`), Qwen Code (`tool_search`) and Claude Code (tool search); each needs an explicit
   opt-out for a small model (table C.2).
2. **Deepest in-process integration points**: Pi extensions (TypeScript; can replace `edit`/`write`, mutate
   arguments in `tool_call`, modify results in `tool_result`, reshape context and provider requests; §1.5),
   ECA modules (Clojure under SCI; `:replaces`, `:tool/before-call`, `:tool/after-call`,
   `:llm/before-request`; §6.3), and OpenCode plugins (V1 `tool.execute.before/after`; V2 `ctx.tool.hook`;
   §3.4). Psi is Clojure-native and already ships a structural `edit-clj`, but cannot rewrite built-in tool
   arguments, has no one-shot mode and is pre-1.0 (§2).
3. **Pi is the recommended primary target**: the project already has a Pi `models.json`; Pi has the smallest
   measured fixed prompt among the harnesses with dedicated file tools (≈1.3k tokens), no approval prompts,
   complete JSON/RPC event streams with per-message token usage, and the most complete interception API. The strongest outside evidence that this works for small local
   Qwen models is *little-coder*, a Pi-extension scaffold that reports moving a 9.7B Qwen from 19% to 45% on
   Aider Polyglot (self-reported; §10.3).
4. **Edit tools differ mainly in how forgiving the match is** (table C.1). Fuzzy tiers that tolerate
   differences in the *middle* of a block (OpenCode V1's `BlockAnchorReplacer`/`ContextAwareReplacer`) are
   risky for Lisp code because that is where a miscounted paren lives; the conservative designs (Pi, OpenCode
   V2, Qwen Code, Claude Code) only forgive Unicode punctuation and trailing whitespace. The ideas most worth
   reusing: OpenCode V2's "closest lines" miss hint, goose's and Aider's "Did you mean", SWE-agent's
   reject-revert-show-both lint gate, ECA's delimiter-token regex tier, Psi's form-equality `edit-clj`, and
   enforced read-before-edit (Qwen Code, crush, Claude Code).
5. **Easiest headless benchmark arms**, in order: Pi (`pi --mode json`), OpenCode (`opencode run --format
   json --auto`), Qwen Code (`qwen -p --yolo --output-format stream-json`), ECA (`eca-cli -p --trust
   --output-format stream-json`), mini-swe-agent (`mini -t … -y`) and Aider (`aider --message … --yes-always`,
   text output only). Codex CLI now speaks only the OpenAI Responses API and Claude Code only Anthropic-format
   APIs (`/v1/messages`); llama.cpp documents both endpoints, but both arms depend on the local server/proxy
   exposing them, and Anthropic states it does not support routing Claude Code to non-Claude models (§7.6,
   §8.3).
6. **Tool calling on local Qwen models is build- and template-sensitive** (§10.2): 2026 llama.cpp issues
   document invalid JSON arguments, tool calls swallowed by thinking blocks, loops with optional parameters
   beyond ~30k tokens of context, and premature stops. Benchmark metadata must record the server build, chat
   template, quantisation and thinking setting; tools exposed by the toolkit should have few, required
   parameters.
7. **Nothing in this report was executed.** Commands and configs are assembled from current source and docs
   (versions in Appendix A) and need a smoke test; items I could not verify are marked as such.

## C. Cross-cutting comparison

### C.1 Edit tools

"Exact+" = exact match first, then only Unicode-punctuation and trailing-whitespace normalisation.
RBE = read-before-edit.

| Harness / tool | Parameters | Matching | Uniqueness | Failure feedback to the model | RBE | Multi-edit |
|---|---|---|---|---|---|---|
| Pi `edit` (§1.3) | `path`, `edits[{oldText,newText}]` | Exact+ (NFKC, quotes, dashes, spaces, trailing ws); indentation never relaxed | required per edit; overlaps rejected | "Could not find the exact text in … must match exactly including all whitespace and newlines."; "Found N occurrences …"; no near-match hint | no | yes — all edits matched against the original file |
| Psi `edit` (§2.2) | `path`, `oldText`, `newText` | exact, then line-window match after quote/dash/trailing-ws normalisation | **not checked on the exact path (first occurrence wins)**; fuzzy path refuses ambiguity | "oldText not found in file"; "Fuzzy match is ambiguous" | no | no |
| Psi `edit-clj` (§2.2) | `filename`, `old-string`, `new-string`, `start-line?`, `end-line?` | **structural**: one parsed form, matched by `sexpr` equality (rewrite-clj); unparseable input rejected before any write | required; line window disambiguates | JSON `no-match` / `ambiguous-match` with hints and a `matches` list (`line`, `column`, `text`) | no | no (one whole form) |
| OpenCode V1 `edit` (§3.3) | `filePath`, `oldString`, `newString`, `replaceAll` | chain of 9 replacers incl. indentation-flexible and Levenshtein block-anchor (0.65) tiers | required unless `replaceAll` | generic "Could not find oldString …"; guard against disproportionate fuzzy spans; LSP errors appended on success | prompt-only | no |
| OpenCode V2 `edit` (§3.3) | `path`, `oldString`, `newString`, `replaceAll` | Exact+ (3 tiers) | required unless `replaceAll` | "The closest lines in the file:" (≤12 numbered lines) or "newString is already in the file …" | no | no |
| Qwen Code `edit` (§4.3) | `file_path`, `old_string`, `new_string`, `replace_all` | Exact+ plus `\uXXXX` un-escaping; "Leading whitespace (indentation) is always preserved" | required unless `replace_all` | "Failed to edit, 0 occurrences found … Use read_file tool to verify." | **enforced** (session read cache + staleness check) | no |
| Aider `diff` format (§5.2) | text `SEARCH/REPLACE` blocks (no tool call) | exact → leading-whitespace-flexible → drop leading blank line → `...` elision | "will *only* replace the first match occurrence" | "SearchReplaceNoExactMatch … Did you mean to match some of these actual lines …"; up to 3 reflections | n/a (file contents are in the chat) | yes (many blocks per reply) |
| ECA `eca__edit_file` (§6.2) | `path`, `original_content`, `new_content`, `all_occurrences` | exact → CRLF/trailing-ws → line-trimmed with re-indent → tokenised regex on delimiters | every tier refuses ambiguity | "Original content not found in %s"; "Ambiguous match - content appears %d times …" | prompt-only (+ changed-since-read check) | no |
| Claude Code `Edit` (§7.3) | `file_path`, `old_string`, `new_string`, `replace_all` | exact only ("A single character of whitespace or indentation difference is enough to miss") | required unless `replace_all` | not documented verbatim | **enforced** (model-dependent relaxation) | no |
| Codex `apply_patch` (§8.1) | one patch envelope (`*** Begin Patch` … `*** End Patch`) | context lines: exact → trailing ws → both-side ws → Unicode punctuation | positional (context + optional `@@` scope) | "Failed to find expected lines in {path}:\n…"; "Failed to find context '…'" | no | yes — multi-hunk, multi-file, add/delete/move |
| goose `edit` (§9) | `path`, `before`, `after` | exact | required | "No match found …" + "Did you mean:" + "File preview:"; "Found N matches …" with line numbers | no | no |
| crush `edit` / `multiedit` (§9) | `file_path`, `old_string`, `new_string`, `replace_all` / `file_path`, `edits[]` | exact → whole-line whitespace-normalised with `new_string` re-indented (announced in the result) | required unless `replace_all` | "old_string not found in file …" + mismatch diagnosis; LSP diagnostics appended | **enforced** ("you must read the file before editing it") | yes (`multiedit`, sequential) |
| Cline `editor` (§9) | `path`, `old_text`, `new_text`, `insert_line` | exact (line endings normalised) | required | "No replacement performed: text not found in {path}." | no | parallel calls |
| Roo `apply_diff` (§9, project shut down) | SEARCH/REPLACE blocks with `:start_line:` | exact by default; optional Levenshtein threshold, searched middle-out from the hinted line | best match above threshold | "No sufficiently similar match found … (N% similar, needs M%)" + "Best Match Found:" | — | yes |
| SWE-agent `edit` (§9) | `<start_line>:<end_line>` + replacement text | line numbers (no text matching) | n/a | **lint gate**: reject, revert, show applied-vs-original windows | file must be open | no |
| mini-swe-agent (§9) | none (`sed`, heredocs via `bash`) | — | — | shell output | — | — |

Observations:

- Only three designs go beyond text: Psi `edit-clj` (forms), SWE-agent (line ranges + lint gate), Codex
  (context-anchored patches). None of the mainstream harnesses validates the *result* of an edit syntactically
  before writing; that gap is what a Clojure toolkit fills.
- Whitespace tolerance is safe for Clojure (insignificant apart from strings); **token-level fuzziness is not**.
  ECA's tokenised-regex tier is the most Lisp-appropriate relaxed matcher because every delimiter must still
  appear in order.
- Read-before-edit enforcement exists in three harnesses and is added by little-coder on top of Pi
  (`read-guard-edit`); it is cheap to add through a hook where missing.

### C.2 Extension capabilities

| Harness | (a) custom tools without MCP | (b) MCP (default exposure) | (c) intercept / rewrite built-in tool calls and results | (d) dynamic context | (e) AGENTS.md / skills |
|---|---|---|---|---|---|
| Pi 1.9.1 | `pi.registerTool` (TS, in-process); same-name registration **replaces** built-ins | yes since 0.99.0; default `codemode` → set `"exposure": "direct"` | `tool_call` (mutate `event.input` or block), `tool_result` (replace content), `prepareArguments` | `before_agent_start`, `context`, `before_provider_request`, `promptGuidelines` | `AGENTS.md`/`CLAUDE.md` (+ `AGENTS.override.md`); Agent Skills incl. `.agents/skills` |
| Psi | `:register-tool` (Clojure, in-process) | none found | `tool_call` **block only**; `tool_result` modify; post-tool processors append | prompt contributions, turn augmenters | `AGENTS.md`/`CLAUDE.md`; `.psi/skills`, `.agents/skills` |
| OpenCode V1 1.19.6 | `.opencode/tools/*.ts` (filename = tool name; overrides built-ins) | yes, direct | plugin `tool.execute.before` (mutable `output.args`), `tool.execute.after` (mutable `output.output`), `tool.definition` | `experimental.chat.system.transform`, `experimental.chat.messages.transform` | `AGENTS.md`; skills (§3.6) |
| OpenCode V2 2.5.1 | `Plugin.define` → `ctx.tool.transform(editor.add …)` | yes; behind `execute` (Code Mode) by default → `codemode: false` | `ctx.tool.hook("execute.before" \| "execute.after")` (writable `input` / `result`) | `ctx.session.hook("context")` | `AGENTS.md`; skills (§3.6) |
| Qwen Code 0.29.9 | `tools.discoveryCommand` / `tools.callCommand` (shell-command tools) | yes; deferred behind `tool_search` → `"alwaysLoadTools": true` | hooks: `PreToolUse` `updatedInput`; `PostToolUse` `additionalContext` (append) or `decision: "block"`; matchers use Qwen tool ids (`edit`, `write_file`) | `SessionStart` / `UserPromptSubmit` hooks | `QWEN.md` + `AGENTS.md`; `.qwen/skills`, `.agents/skills` |
| Aider 0.86 | no tools at all | no | n/a — built-in lint (`--lint-cmd`) and test (`--test-cmd`) reflection loop instead | `--read` files, repo map | no (pass a conventions file with `--read`) |
| ECA 0.178 | `customTools` (command templates); SCI module `:tools` (Clojure), `:replaces` built-ins | yes, direct (tool search off by default) | hooks `preToolCall` `updatedInput`, `postToolCall` `replacedOutput` / `additionalContext`; module events `:tool/before-call`, `:tool/after-call` | `:llm/before-request`, `:chat/started`, rules | `AGENTS.md`; skills; rules; plugins |
| Claude Code 2.1 | no (MCP, or a CLI in a plugin's `bin/`) | yes; deferred by tool search → `ENABLE_TOOL_SEARCH=false` or `"alwaysLoad": true` | hooks: `PreToolUse` `updatedInput`; `PostToolUse` `updatedToolOutput` / `additionalContext` | `SessionStart`, `UserPromptSubmit`, `PostToolBatch`, `Stop` hooks; skill `` !`cmd` `` injection | `CLAUDE.md`, `AGENTS.md` (≥ 2.1.277); skills; plugins; subagents |
| Codex 0.177 | no (MCP) | yes (`[mcp_servers.*]`) | hooks: `PreToolUse` `updatedInput` (patch text for `apply_patch`); `PostToolUse` `additionalContext`; output replacement for MCP tools only | `SessionStart`, `UserPromptSubmit` hooks | `AGENTS.md` (+ `AGENTS.override.md`); skills; plugins |
| goose 1.63 | no (extensions are MCP servers) | yes | not investigated | `.goosehints` / recipes (not investigated in depth) | hints files; not investigated |
| crush 1.0 | not verified | yes | hooks `PreToolUse` (rewrite input), `PostToolUse` (replace output) | hooks add context | skills, hooks (README) |
| mini-swe-agent 2.4 | n/a (bash only; edit the YAML prompt) | no | subclass the ~100-line agent | prompt templates | no |

Reading the matrix for the two concrete Clojure use cases:

- *Auto-repair delimiters before a write*: native argument rewriting in Pi, OpenCode V1/V2, ECA, Claude Code,
  Qwen Code, Codex and crush. Not possible in Psi (block only — there the toolkit would register its own
  write/edit tools) or Aider (use `--lint-cmd` after the fact).
- *Append lint diagnostics to an edit result*: possible everywhere except Aider/mini-swe-agent, either by
  replacing the result (Pi, OpenCode, ECA, Claude Code, crush) or by adding context next to it (Qwen Code,
  Codex, Psi post-tool processors). OpenCode V1 and crush already append LSP diagnostics themselves when a
  language server is running.

### C.3 Install and one headless task against an OpenAI-compatible endpoint

Full recipes with config files are in the per-harness sections; all are untested here.

| Harness | Install | Requirements | Endpoint config | One non-interactive task in `$WORKDIR` | Machine-readable output / tokens | Auto-approve |
|---|---|---|---|---|---|---|
| Pi (§1.7) | `npm install -g --ignore-scripts @earendil-works/pi-coding-agent` | Node ≥ 22.19 | `models.json` provider with `api: "openai-completions"`, `baseUrl`, `apiKey`, `compat` | `cd $WORKDIR && pi --mode json --no-session --approve --provider <p> --model $MODEL "task"` | JSONL events; `usage` on every assistant `message_end`; RPC `get_session_stats` | none needed (no approval system) |
| Psi (§2.5) | `bbin install org.hugoduncan/psi --as psi --mvn/version …` | Java 22+, Babashka, bbin | `.psi/models.edn` (`:api :openai-completions`) | `psi --cwd $WORKDIR --rpc-edn` + EDN requests on stdin (no one-shot mode) | EDN events; `get_session_stats` | none found |
| OpenCode V1 (§3.7) | `npm i -g opencode-ai@1.19.6` or `curl -fsSL https://opencode.ai/install \| bash` | npm or the install script | `opencode.json`: `provider.<id>.npm = "@ai-sdk/openai-compatible"`, `options.baseURL/apiKey` | `opencode run --dir $WORKDIR --model <id>/$MODEL --format json --auto "task"` | NDJSON; `tokens` on `step_finish` | `--auto` |
| OpenCode V2 (§3.7) | `npm i -g @opencode/cli@latest` or `curl -fsSL https://opencode.ai/v2/install \| bash` | as above | `providers.<id>.package = "@opencode/ai/providers/openai-compatible"`, `settings.baseURL/apiKey` | `cd $WORKDIR && opencode run --standalone --model <id>/<model> --format json --auto "task"` | NDJSON; `tokens` on `step_finish` | `--auto` |
| Qwen Code (§4.6) | `npm install -g @qwen-code/qwen-code@latest` | Node ≥ 22 | `OPENAI_API_KEY`, `OPENAI_BASE_URL`, `OPENAI_MODEL` or `modelProviders.openai[]` | `cd $WORKDIR && qwen -p "task" --yolo --output-format stream-json --max-session-turns 40` | NDJSON; `usage` on assistant messages and final `result` | `--yolo` |
| Aider (§5.6) | `python -m pip install aider-install && aider-install` | Python 3.10–3.12 | `OPENAI_API_BASE`, `OPENAI_API_KEY`, `--model openai/$MODEL`, `.aider.model.settings.yml` | `cd $WORKDIR && aider --model openai/$MODEL --message "task" --yes-always --no-stream <files>` | none (text "Tokens: … sent, … received"; `--llm-history-file`) | `--yes-always` |
| ECA (§6.6) | `bash <(curl -fsSL https://raw.githubusercontent.com/editor-code-assistant/eca-cli/main/install)` | self-contained binary (downloads `eca`) | `.eca/config.json`: `providers.<id>` with `api: "openai-chat"`, `url`, `key`, `models` | `cd $WORKDIR && eca-cli -p "task" --model <id>/$MODEL --trust --ephemeral --output-format stream-json` | NDJSON + final result with `usage`, `durationMs` | `--trust` |
| Claude Code (§7.5–7.6) | `curl -fsSL https://claude.ai/install.sh \| bash` or `npm install -g @anthropic-ai/claude-code` | native binary, or Node ≥ 22; 4 GB RAM | needs **Anthropic** `/v1/messages`: `ANTHROPIC_BASE_URL`, `ANTHROPIC_AUTH_TOKEN`, `--model` | `cd $WORKDIR && claude -p "task" --output-format stream-json --verbose --max-turns 40 …` | NDJSON (`system/init` … result with usage, `total_cost_usd`) | `--dangerously-skip-permissions` (refused as root outside a recognised sandbox) or `--permission-mode dontAsk --allowedTools …` |
| Codex (§8.5) | `npm install -g @openai/codex` | Node ≥ 16 (wraps a native binary) | needs **Responses** `/v1/responses`: `[model_providers.<id>]` `base_url`, `env_key`, `wire_api = "responses"` | `codex exec --json -C $WORKDIR -m $MODEL -c model_provider=<id> --skip-git-repo-check --yolo "task"` | JSONL; `usage` on `turn.completed` | `--dangerously-bypass-approvals-and-sandbox` (`--yolo`) |
| mini-swe-agent (§9) | `pip install mini-swe-agent` (or `pip install uv && uvx mini-swe-agent`) | Python ≥ 3.10 | YAML `model.model_kwargs: {custom_llm_provider: "openai", api_base: …}` | `cd $WORKDIR && mini -m openai/$MODEL -t "task" -y --exit-immediately -o run.traj.json` | trajectory JSON (messages, `api_calls`) | `-y` |
| goose (§9) | `curl -fsSL https://github.com/aaif-goose/goose/releases/download/stable/download_cli.sh \| bash` | native binary | `GOOSE_PROVIDER=openai`, `GOOSE_MODEL`, `OPENAI_HOST`, `OPENAI_BASE_PATH`, `OPENAI_API_KEY` | `cd $WORKDIR && goose run -t "task" --no-session --output-format stream-json` | `json` / `stream-json` | `GOOSE_MODE=auto` (default) |
| crush (§9) | `npm install -g @charmland/crush` or `brew install charmbracelet/tap/crush` | native binary | `crush.json` provider `type: "openai-compat"`, `base_url`, `api_key`, `models` | `crush run -c $WORKDIR -y "task"` | plain text only (no JSON flag in `internal/cmd/run.go`) | `-y` / `-yy` |

---

## 1. Pi (`pi` coding agent)

### 1.1 Identity and current names (changed in 2026)

| Item | Current value | Evidence |
|---|---|---|
| Repo | `github.com/earendil-works/pi` (old `badlogic/pi-mono` 301-redirects there) | `curl -I https://github.com/badlogic/pi-mono` → `301 https://github.com/earendil-works/pi` |
| npm package | `@earendil-works/pi-coding-agent` **1.9.1** (2026-12-10) | npm registry `latest`; `vendor/pi/packages/coding-agent/package.json` |
| Old npm package | `@mariozechner/pi-coding-agent` frozen at 0.73.1, **deprecated**: "please use @earendil-works/pi-coding-agent instead going forward" | npm registry `deprecated` field |
| Binary | `pi` (`dist/bundle/cli.js`) | `package.json` `bin` |
| Node | `>=22.19.0` | `package.json` `engines` |
| Sibling packages | `@earendil-works/pi-ai` (provider layer), `pi-agent-core` (loop), `pi-tui`, `pi-mcp`, `pi-codemode`, `pi-schema` | `vendor/pi/packages/` |
| Docs | `vendor/pi/packages/coding-agent/docs/*.md` (also https://pi.dev) | |

Legacy import names still resolve inside extensions: "The legacy `@mariozechner/*` and `@sinclair/typebox`
names map to the same modules" (`docs/extensions.md`, "Available Imports").

Self-description (`packages/coding-agent/README.md`): "Pi is a minimal, extensible agent harness that you
can make your own. … Pi ships with powerful defaults but skips features like sub-agents and plan mode."

### 1.2 `models.json`: location and fields

- **Location**: `<agent-dir>/models.json`, where the agent dir "defaults to `~/.pi/agent`" and is overridden by
  `PI_CODING_AGENT_DIR` or `--agent-dir <dir>` (`docs/configuration.md`, `docs/cli.md`). There is no
  project-level `models.json` (the project `.pi/` table in `docs/configuration.md` lists only
  `settings.json`, `mcp.json`, `SYSTEM.md`, `APPEND_SYSTEM.md`, `extensions/`, `skills/`, `prompts/`, `themes/`).
- Optional `"$schema": "https://pi.dev/schemas/models.schema.json"`.
- "Opening `/model` reloads the file." `apiKey` / header values accept a literal, `$NAME` / `${NAME}` env
  interpolation, or a leading `!command` (run at request time) (`docs/models.md`).
- Provider fields (`docs/models-configuration.md`, generated from TypeScript): `name`, `baseUrl`, `apiKey`,
  `api` (`"openai-completions"`, `"openai-responses"`, `"anthropic-messages"`, `"google-generative-ai"`, …),
  `headers`, `compat`, `authHeader` (default `false`; "Whether to send the resolved API key as
  Authorization: Bearer"), `models[]`, `modelOverrides`.
- Model fields: `id` (required, "Model ID sent to the API"), `name`, `api`, `baseUrl`, `reasoning` (default
  `false`), `thinkingLevelMap`, `input` (default `["text"]`), `cost.*`, `contextWindow` (default `128000`),
  `maxTokens` (default `16384`), `samplingParams` ("Fields merged into every request body. Applies only to
  OpenAI-compatible APIs" — this is where `temperature`, `top_p`, `top_k`, `min_p`, `presence_penalty` for a
  local Qwen go), `samplingParamsByThinkingLevel`, `headers`, `compat`.

The supplied `/workspace/models.json` is exactly this shape (provider `unsloth`, `api: "openai-completions"`,
`authHeader: true`, one model with `reasoning: true`, `contextWindow: 102400`, `maxTokens: 16384`).

#### `compat` fields used in our file (API `openai-completions`)

Quoted from `docs/models-configuration.md` § Compatibility; behaviour verified in
`packages/ai/src/api/openai-completions.ts` `buildParams()`:

| Field | Our value | Documented meaning | What the code does |
|---|---|---|---|
| `supportsStore` | `false` | "Whether the provider supports the store field. Default: auto-detected from URL." | `if (compat.supportsStore) params.store = false;` — with `false` the `store` key is simply not sent |
| `supportsDeveloperRole` | `false` | "Whether to send system messages of reasoning models … with the developer role instead of system. Default: true only for api.openai.com." | system prompt goes out as role `system` |
| `supportsReasoningEffort` | `false` | "Whether the provider supports reasoning_effort. Default: auto-detected from URL." | no `reasoning_effort` field is sent |
| `maxTokensField` | `"max_tokens"` | `"max_completion_tokens" \| "max_tokens"` — "Which field to use for max tokens." | `params.max_tokens = options.maxTokens` (comment: "Deprecated by OpenAI, but some OpenAI-compatible providers only accept max_tokens") |
| `thinkingFormat` | `"qwen-chat-template"` | see below | sends `chat_template_kwargs: { enable_thinking: !!reasoningEffort, preserve_thinking: true }` |

`thinkingFormat` — full value list and semantics (doc string, verbatim): `"openai" | "openrouter" | "deepseek"
| "ant-ling" | "together" | "baseten" | "zai" | "qwen" | "chat-template" | "qwen-chat-template" |
"string-thinking"` — "Format for reasoning or thinking parameters. When omitted, Pi auto-detects the format
from the provider URL. "openai" uses reasoning_effort, "openrouter" uses reasoning.effort, "deepseek"
(deprecated alias: "ant-ling") uses thinking.type plus reasoning_effort when supported, "together" uses
reasoning.enabled plus reasoning_effort when supported, "baseten" uses configurable chat_template_args plus
reasoning_effort when supported, "zai" uses thinking.type, "qwen" uses top-level enable_thinking,
"qwen-chat-template" uses chat_template_kwargs.enable_thinking and preserve_thinking, "chat-template" uses
configurable chat_template_kwargs, and "string-thinking" uses top-level thinking."

The exact branch for our setting (`openai-completions.ts` ~L824):

```ts
} else if (compat.thinkingFormat === "qwen-chat-template" && model.reasoning) {
    (params as any).chat_template_kwargs = {
        enable_thinking: !!options?.reasoningEffort,
        preserve_thinking: true,
    };
}
```

Consequences for our benchmark: thinking is a **binary switch** driven by Pi's thinking level
(`--thinking off` → `enable_thinking: false`; any other level → `true`); the level itself is not transmitted
because `supportsReasoningEffort` is `false`. `preserve_thinking: true` is always sent, i.e. earlier
reasoning is replayed to the template. If per-level control is wanted, the alternative is
`thinkingFormat: "chat-template"` with `chatTemplateKwargs` ("Use $var with "thinking.enabled",
"thinking.effort", or "thinking.budget" for pi-controlled values"), and `thinkingTokenBudgetField:
"thinking_budget_tokens"` ("is llama.cpp") caps reasoning tokens — the doc warns "Reasoning and the answer
share max_tokens on these endpoints".

Other `openai-completions` compat fields worth knowing for a llama.cpp endpoint: `supportsUsageInStreaming`
(default `true`; sends `stream_options.include_usage` — needed for token accounting), `supportsFinishReason`,
`requiresToolResultName`, `requiresAssistantAfterToolResult`, `requiresNonNullAssistantContent`,
`requiresThinkingAsText`, `requiresReasoningContentOnAssistantMessages`, `supportsStrictMode` (default
`false`; whether `strict` is put on tool definitions), `supportsOpenAIGrammarTools`,
`supportsMidConvoSystemMessages` (default `false`: "later system messages are folded into the leading system
message").

Pi also ships a **built-in `llama.cpp` provider** for the llama.cpp *router* server (`docs/llama-cpp.md`):
`/login llama.cpp`, or `LLAMA_BASE_URL` / `LLAMA_API_KEY`; it reads each model's thinking support from the
chat template through `/props`. For a fixed single-model OpenAI-compatible endpoint the `models.json` route
above is the documented one ("Use `models.json` when an endpoint speaks an API Pi already supports. This
includes most Ollama, LM Studio, vLLM, SGLang, and proxy deployments").

Pi does **no client-side parsing of textual tool calls** (no `<tool_call>` handling anywhere under
`packages/ai/src`); it depends on the server returning OpenAI-style `tool_calls`, i.e. llama.cpp must run
with its Jinja chat template / tool-call parser enabled.

### 1.3 Default tool set (names, schemas, descriptions — verbatim)

Source: `packages/coding-agent/src/core/tools/*.ts`. "Default enabled tools are `read`, `bash`, `edit`, and
`write`, unless `defaultTools` changes them" (`docs/cli.md`). Available but off by default: `grep`, `find`,
`ls`, `powershell`; built-in extensions add `codemode` and `tool_search` (also off by default).
Truncation constants: `DEFAULT_MAX_LINES = 2000`, `DEFAULT_MAX_BYTES = 50 * 1024`, `GREP_MAX_LINE_LENGTH = 500`
(`tools/truncate.ts`). Parameters are TypeBox → JSON Schema.

**`read`** — "Read the contents of a file. Supports text files and images (jpg, png, gif, webp, bmp). Images
are sent as attachments. For text files, output is truncated to 2000 lines or 50KB (whichever is hit first).
Use offset/limit for large files. When you need the full file, continue with offset until complete."
- `path: string` — "Path to the file to read (relative or absolute)"
- `offset?: number` — "Line number to start reading from (1-indexed)"
- `limit?: number` — "Maximum number of lines to read"

**`bash`** — "Execute a bash command in the current working directory. Returns stdout and stderr. Output is
truncated to last 2000 lines or 50KB (whichever is hit first). If truncated, full output is saved to a temp
file. Optionally provide a timeout in seconds."
- `command: string` — "Shell command to execute"
- `timeout?: number` — "Timeout in seconds (optional, no default timeout)"

**`write`** — "Write content to a file. Creates the file if it doesn't exist, overwrites if it does.
Automatically creates parent directories."
- `path: string` — "Path to the file to write (relative or absolute)"
- `content: string` — "Content to write to the file"

**`edit`** — "Edit a single file using exact text replacement. Every edits[].oldText must match a unique,
non-overlapping region of the original file. If two changes affect the same block or nearby lines, merge
them into one edit instead of emitting overlapping edits. Do not include large unchanged regions just to
connect distant changes."
- `path: string` — "Path to the file to edit (relative or absolute)"
- `edits: array` — "One or more targeted replacements. Each edit is matched against the original file, not
  incrementally. Do not include overlapping or nested edits. If two changes touch the same block or nearby
  lines, merge them into one edit instead."
  - `edits[].oldText: string` — "Exact text for one targeted replacement. It must be unique in the original
    file and must not overlap with any other edits[].oldText in the same call."
  - `edits[].newText: string` — "Replacement text for this targeted edit."

**`grep`** (off by default) — "Search file contents for a pattern. Returns matching lines with file paths and
line numbers. Respects .gitignore. Output is truncated to 100 matches or 50KB (whichever is hit first). Long
lines are truncated to 500 chars." Params: `pattern`, `path?`, `glob?`, `ignoreCase?`, `literal?`,
`context?`, `limit?` (default 100).

**`find`** (off by default) — "Search for files by glob pattern. Returns matching file paths relative to the
search directory. Respects .gitignore. Output is truncated to 1000 results or 50KB (whichever is hit
first)." Params: `pattern`, `path?`, `limit?`.

**`ls`** (off by default) — "List directory contents. Returns entries sorted alphabetically, with '/' suffix
for directories. Includes dotfiles. Output is truncated to 500 entries or 50KB (whichever is hit first)."
Params: `path?`, `limit?`.

All four default tools carry `constrainedSampling: { type: "json_schema", strict: "prefer" }`; on
`openai-completions` this only turns into `strict` on the function definition when
`compat.supportsStrictMode` is enabled (default `false`).

#### `edit` semantics in detail (`tools/edit.ts`, `tools/edit-diff.ts`)

1. **Argument repair before validation** (`prepareEditArguments`): comment in source — "Some models (Opus
   4.6, GLM-5.1) send edits as a JSON string instead of an array. Others send a single edit object instead
   of a one-element edits array." Pi JSON-parses a string `edits`, wraps a single object into an array, and
   folds legacy top-level `oldText`/`newText` into `edits`. Separately, Pi coerces loose arguments for every
   tool: "numeric strings to numbers, `"true"` to `true`, a single value to a one-item array, `null` in an
   optional property dropped" (`docs/extensions.md`).
2. BOM is stripped and line endings are normalised to LF for matching; untouched lines keep their original
   endings on write.
3. **Matching** (`fuzzyFindText`): exact `indexOf` first. If that fails, both file and `oldText` are passed
   through `normalizeForFuzzyMatch`, which does exactly: Unicode NFKC; strip **trailing** whitespace per
   line; smart single/double quotes → ASCII; Unicode dashes (U+2010–2015, U+2212) → `-`; special spaces
   (NBSP, U+2002–200A, U+202F, U+205F, U+3000) → space. **Leading indentation is not normalised** and there
   is no similarity/Levenshtein matching. When any edit needed the fuzzy path, replacements are widened to
   whole lines and only touched lines are rewritten.
4. All edits are matched against the **original** file (not sequentially), sorted, checked for overlap, and
   applied in reverse order.
5. **No read-before-edit requirement** — the tool reads the file itself; nothing tracks prior `read` calls.
6. Per-file serialisation via `withFileMutationQueue` because "tool calls run in parallel by default".

Error messages (verbatim, `edit-diff.ts`; single-edit / multi-edit variants):

| Condition | Message |
|---|---|
| not found | `Could not find the exact text in ${path}. The old text must match exactly including all whitespace and newlines.` / `Could not find edits[${i}] in ${path}. The oldText must match exactly including all whitespace and newlines.` |
| not unique | `Found ${n} occurrences of the text in ${path}. The text must be unique. Please provide more context to make it unique.` / `Found ${n} occurrences of edits[${i}] in ${path}. Each oldText must be unique. Please provide more context to make it unique.` |
| empty | `oldText must not be empty in ${path}.` / `edits[${i}].oldText must not be empty in ${path}.` |
| overlap | `edits[${a}] and edits[${b}] overlap in ${path}. Merge them into one edit or target disjoint regions.` |
| no-op | `No changes made to ${path}. The replacement produced identical content. This might indicate an issue with special characters or the text not existing as expected.` / `No changes made to ${path}. The replacements produced identical content.` |
| bad input | `Edit tool input is invalid. edits must contain at least one replacement.` |
| missing file | `Could not edit file: ${path}. Error code: ${code}.` |

Success text returned to the model: `Successfully replaced ${edits.length} block(s) in ${path}.` (the diff
goes into `details`, which is for the UI, not the model). Note the not-found error gives the model **no
hint** about near matches — a likely pain point for a small model, and exactly what a `tool_result` hook can
improve.

### 1.4 System prompt (size and structure)

Built in `packages/coding-agent/src/core/system-prompt.ts` as named, XML-tagged sections joined with blank
lines: preamble, `<tools>`, `<rules>`, `<docs>`, optional `<addendum>` (append-system-prompt),
`<project_context>` (AGENTS.md etc.), `<skills>`, `<model>`, `<cwd>`, plus extension sections.

- Preamble (verbatim): "You are a coding assistant running inside pi, a coding agent harness. Help users
  inspect files, run commands, and modify code."
- `<tools>`: one line per active tool that has a `promptSnippet` (`- read: Read file contents`, `- bash:
  Execute bash commands (ls, grep, find, etc.)`, `- edit: Make precise file edits with exact text
  replacement, including multiple disjoint edits in one call`, `- write: Create or overwrite files`) then
  "Additional tools may be available."
- `<rules>` with defaults: "Use bash for file operations like ls, rg, find"; "Use read to examine files
  instead of cat or sed."; "You can inspect PI_* environment variables for current model and session
  details."; "Use edit for targeted changes. Batch changes to one file in a single call."; "Each
  edits[].oldText must exactly and uniquely match the original file. Keep matches short and non-overlapping;
  merge nearby changes without including large unchanged regions."; "Use write only for new files or
  complete rewrites."; "Be concise in your responses"; "Show file paths clearly when working with files".
- `<docs>`: ~1.2 kB pointer list to Pi's own docs.
- `<model>`: `You are powered by the model ${name} (id: ${id}, provider: ${provider}).` — source comment:
  "**Some models (Qwen4) reason far less on agent turns when the prompt does not name them.**" (relevant to
  our model family.)

Size (est., default four tools, no AGENTS.md, no skills): system prompt ≈ 2.36 kB ≈ **590 tokens**; the four
tool definitions serialised as OpenAI `tools` JSON ≈ 2.96 kB ≈ **740 tokens**; total ≈ **1.3k tokens** of
fixed overhead. (Computed by `scratchpad/scripts/pi_prompt_size.py` from the source strings; the `<docs>`
section alone is ~300 tokens and disappears when `--system-prompt` replaces the default prefix.)

Replacement / extension of the prompt: `--system-prompt <text|path>` ("Replaces the default system prompt"),
`--append-system-prompt <text|path>` (repeatable), `<agent-dir>/SYSTEM.md` / `.pi/SYSTEM.md` (replace),
`APPEND_SYSTEM.md` (append), and the `before_agent_start` extension event (§1.5).

### 1.5 Extension API

Source of truth: `docs/extensions.md` (160 kB), types in `packages/coding-agent/src/core/extensions/types.ts`,
~75 examples in `packages/coding-agent/examples/extensions/`.

**What an extension is**: "TypeScript modules that extend Pi's behavior … loaded via jiti, so TypeScript
works without compilation." It "runs inside the Pi process with the same operating-system permissions." It
default-exports a (sync or async) factory `(pi: ExtensionAPI) => void`.

**Where it loads from**: `~/.pi/agent/extensions/*.ts|*.js`, `~/.pi/agent/extensions/*/index.ts`, a
subdirectory `package.json` with a `pi.extensions` field, the same layouts under project `.pi/extensions/`
(only after project trust), `settings.json` `"extensions": [...]` / `"packages": [...]`, or ad hoc `pi -e
./path.ts` (repeatable; also `-e npm:@scope/pkg`). `/reload` hot-reloads auto-discovered ones.

**Imports available**: `@earendil-works/pi-coding-agent` (types, helpers such as `isToolCallEventType`,
`isBashToolResult`, `withFileMutationQueue`, `defineTool`, `create*ToolDefinition`), `typebox`,
`@earendil-works/pi-ai` (`StringEnum`), `@earendil-works/pi-tui`, Node built-ins, and any npm deps next to
the extension.

**Registration methods** (`docs/extensions.md` § ExtensionAPI Methods): `pi.on(event, handler)`,
`pi.registerTool(def)`, `pi.registerCommand(name, opts)`, `pi.registerShortcut`, `pi.registerFlag`,
`pi.registerProvider` / `unregisterProvider`, `pi.registerVirtualModel`, `pi.registerMcpServer` /
`unregisterMcpServer` / `getMcpServers`, `pi.registerMessageRenderer`, `pi.registerEntryRenderer`,
`pi.registerToolRenderer`, `pi.registerMarkdownTransformer`, `pi.sendMessage(message, options?)`,
`pi.sendUserMessage(content, options?)`, `pi.appendEntry(customType, data?)` (persist extension state in the
session), `pi.appendUsage`, `pi.exec(command, args, options?)` (no shell; returns `{stdout, stderr, code,
killed, truncated}`), `pi.getActiveTools()` / `getAllTools()` / `setActiveTools(names)`, `pi.setModel`,
`pi.getThinkingLevel` / `setThinkingLevel`, `pi.events` (inter-extension bus), `pi.getSettings()`.

**Custom tools** (`pi.registerTool`): fields `name`, `label`, `description`, `parameters` (TypeBox/JSON
Schema), `execute(toolCallId, params, signal, onUpdate, ctx)` returning `{ content: [{type:"text",text}],
details, isError?, terminate?, usage?, structuredContent? }`; optional `promptSnippet` (one line in
`<tools>`), `promptGuidelines` (bullets appended to `<rules>` while the tool is active — "Each guideline must
name the tool it refers to"), `prepareArguments(args)` (runs before validation — a hook for repairing a weak
model's argument shape), `executionMode: "sequential"`, `defaultActive`, `exposure`
(`direct|model-only|codemode|deferred|hidden`), `outputSchema`, `constrainedSampling`, `renderCall` /
`renderResult`. Errors: "throw an error from `execute`, or return a result with `isError: true`."
**Overriding built-ins**: "Extensions can override built-in tools (`read`, `bash`, `powershell`, `edit`,
`write`, `grep`, `find`, `ls`) by registering a tool with the same name. The extension tool replaces the
built-in without a warning." Built-in factories (`createEditToolDefinition(cwd, {operations})` etc.) are
exported so an override can wrap rather than reimplement.

**Events** (complete list from the docs' headings): `project_trust`, `resources_discover`,
`mcp_servers_change`, `session_start`, `session_info_changed`, `session_before_switch`,
`session_before_fork`, `session_before_compact` / `session_compact` / `session_compact_failed`,
`session_before_tree` / `session_tree`, `session_shutdown`, `before_agent_start`, `agent_start` /
`agent_end` / `agent_before_settle` / `agent_settled`, `ui_prompt_start` / `ui_prompt_end`, `turn_start` /
`turn_end`, `message_start` / `message_update` / `message_end`, `tool_execution_start` / `_update` / `_end`,
`context`, `context_with_system`, `before_provider_headers`, `before_provider_request`,
`after_provider_response`, `provider_stream_event`, `cache_warming_decision`, `model_select`,
`thinking_level_select`, `tool_call`, `tool_result`, `user_bash`, `input`.

Per tool call the order is: "1. `tool_execution_start` 2. `tool_call` (can block or mutate input) 3.
`tool_execution_update` while the tool executes 4. `tool_result` (can modify the result) 5.
`tool_execution_end`".

The hooks that matter for a Clojure toolkit:

| Need | Hook | Documented contract |
|---|---|---|
| Rewrite a tool call before it runs (e.g. repair delimiters in `write.content` / `edit.edits[].newText`) | `tool_call` | "`event.input` is mutable. Mutate it in place to patch tool arguments before execution." "Mutations to `event.input` affect the actual tool execution"; "No re-validation is performed after your mutation"; return `{ block: true, reason?, terminate? }` to block. "`tool_call` errors block the tool (fail-safe)". |
| Append lint/compile diagnostics to an edit result | `tool_result` | "**Can modify result.**" Handlers "chain like middleware"; "can return partial patches (`content`, `details`, `structuredContent`, `isError`, or `usage`); omitted fields keep their current values". Event carries `toolName`, `toolCallId`, `input`, `content`, `details`, `isError`. |
| Inject dynamic context once per user prompt | `before_agent_start` | "Can inject a message and/or modify the system prompt." Return `{ message: { customType, content, display }, systemPrompt }`; or mutate `event.systemPromptOptions` (`sections`, `promptGuidelines`, `selectedTools`, `contextFiles`, `skills`, …) — "Prefer changing `sections`, `selectedTools`, or `promptGuidelines`: Pi diffs the resulting prompt sections … and appends one system message patching only the changed sections." |
| Rewrite/prune the message list before every LLM call | `context` | "Fired before each LLM call. Modify messages non-destructively." Return `{ messages }`. `context_with_system` additionally owns the system message and tool declarations. |
| Inspect/replace the raw HTTP payload | `before_provider_request` | "Returning any other value replaces the payload" (e.g. force `temperature`, add `chat_template_kwargs`). |
| Custom compaction | `session_before_compact` | Return `{ cancel: true }` or `{ compaction: { summary, firstKeptEntryId, tokensBefore } }`. Settings: `compaction.enabled` (true), `compaction.reserveTokens` (16384), `compaction.keepRecentTokens` (20000). |
| Transform user input | `input` | Return `{ action: "transform", text }`, `{ action: "handled" }`, or `{ action: "continue" }`. |
| Wrap shell execution | `createBashTool(cwd, { spawnHook })`, `user_bash` | `examples/extensions/bash-spawn-hook.ts`. |
| Steer mid-run | `pi.sendMessage(..., { triggerTurn })`, `pi.sendUserMessage`, `turn_end` continuation | |

Nested calls made by tools (`ctx.executeTool`) and **MCP tool calls also pass through `tool_call` /
`tool_result`** ("Every MCP call passes through Pi's tool pipeline", `docs/mcp.md` § Permissions).

**UI**: `ctx.ui.confirm/select/input/notify/editor/custom`, `setStatus`, `setWidget`, `setFooter`,
`setHeader`, custom editor components, overlays. Mode behaviour table (verbatim): Interactive → `ctx.mode
"tui"`, `hasUI true`; RPC → `"rpc"`, `hasUI true` ("Dialogs and notifications via JSON protocol"); JSON →
`"json"`, `hasUI false` ("Event stream to stdout; UI methods are no-ops"); Print → `"print"`, `hasUI false`
("Extensions run but can't prompt"). So **extensions (tools and hooks) are fully active in headless runs**;
only dialogs are unavailable.

**Error handling**: "Extension errors are logged, agent continues"; in RPC mode an `extension_error` event is
emitted.

#### Minimal example extension (sketch for our use case; API calls as documented, not executed here)

```ts
// .pi/extensions/clojure.ts   (or: pi -e ./clojure.ts)
import { type ExtensionAPI, isToolCallEventType } from "@earendil-works/pi-coding-agent";
import { Type } from "typebox";
import { execFileSync } from "node:child_process";

const isClj = (p: string) => /\.(clj[sc]?|edn|bb)$/.test(p);

export default function (pi: ExtensionAPI) {
  // (a) custom tool, no MCP involved
  pi.registerTool({
    name: "clj_eval",
    label: "clj eval",
    description: "Evaluate Clojure code in the project's running nREPL and return the result.",
    promptSnippet: "Evaluate Clojure code in the project REPL",
    promptGuidelines: ["Use clj_eval to test Clojure code before and after editing it."],
    parameters: Type.Object({ code: Type.String({ description: "Clojure forms to evaluate" }) }),
    async execute(_id, params, signal) {
      const r = await pi.exec("bb", ["nrepl-eval", params.code], { signal, timeout: 60_000 });
      return { content: [{ type: "text", text: r.stdout || r.stderr }], details: {}, isError: r.code !== 0 };
    },
  });

  // (b) rewrite a built-in tool call before it executes: repair delimiters
  pi.on("tool_call", async (event) => {
    const repair = (s: string) => execFileSync("bb", ["paren-repair"], { input: s, encoding: "utf8" });
    if (isToolCallEventType("write", event) && isClj(event.input.path)) {
      event.input.content = repair(event.input.content);
    } else if (isToolCallEventType("edit", event) && isClj(event.input.path)) {
      for (const e of event.input.edits) e.newText = repair(e.newText);   // policy decision: see §11
    }
  });

  // (c) append lint diagnostics to the result of a built-in edit/write
  pi.on("tool_result", async (event) => {
    if ((event.toolName !== "edit" && event.toolName !== "write") || event.isError) return;
    const path = (event.input as { path: string }).path;
    if (!isClj(path)) return;
    const lint = await pi.exec("clj-kondo", ["--lint", path], { timeout: 30_000 });
    if (lint.code === 0) return;
    return { content: [...event.content, { type: "text", text: `\nclj-kondo:\n${lint.stdout}` }] };
  });

  // (d) dynamic context at the start of every run
  pi.on("before_agent_start", async (event) => {
    event.systemPromptOptions.sections.clojure = "This is a Clojure project. Prefer REPL-driven checks.";
  });
}
```

`bb nrepl-eval` / `bb paren-repair` are placeholders for whatever our toolkit exposes on the command line.

### 1.6 Skills, prompt templates, AGENTS.md, packages

- **Skills** (`docs/skills.md`): "Pi implements the Agent Skills specification" (agentskills.io). A skill is a
  directory with `SKILL.md` whose YAML frontmatter has `name` (lowercase letters, digits, hyphens; ≤64
  chars) and `description` (≤1024 chars); optional `license`, `compatibility`, `metadata`, `allowed-tools`
  ("parsed but ignored by Pi"), `disable-model-invocation`. Progressive disclosure: "Pi scans configured
  skill locations and adds each skill's name, description, and path to the system prompt. It does not add
  the full instructions. When a task matches, the model reads `SKILL.md`" (with the `read` tool). Force with
  `/skill:name [args]`. Discovery: `<agent-dir>/skills/`, `.pi/skills/` (recursive), plus the cross-agent
  locations `~/.agents/skills/` and `.agents/skills/` (walked from cwd up to the repo root); `--skill
  <path>` (repeatable), `--no-skills`; settings and packages. Caveat quoted from the doc: "A model might
  fail to load a relevant skill" — with a small model, expect to need explicit invocation or to put the
  essentials in AGENTS.md / a prompt section instead.
- **Prompt templates** (`docs/prompt-templates.md`): Markdown files in `<agent-dir>/prompts/` or
  `.pi/prompts/`; filename = slash command; frontmatter `description`, `argument-hint`; substitutions `$1`,
  `$@` / `$ARGUMENTS`, `${1:-default}`, `${@:N}`, `${@:N:L}`. `--prompt-template <path>`.
- **Context files** (`docs/configuration.md`, `src/core/resource-loader.ts` L215): candidates per directory, in
  order, `AGENTS.override.md`, `AGENTS.md`, `AGENTS.MD`, `CLAUDE.md`, `CLAUDE.MD`; loaded "from the agent
  directory, the working directory, and its parent directories"; rendered into `<project_context>` as
  `<project_instructions path="…">` blocks. "Context-file discovery does not require project trust."
  Disable with `-nc` / `--no-context-files`.
- **Pi packages** (`docs/packages.md`): bundle extensions + skills + prompts + themes. Install:
  `pi install npm:@example/pi-tools@1.0.0`, `pi install git:github.com/example/pi-tools@v1`, `pi install
  ./local-package` (add `-l` for project scope); try once with `pi -e npm:@example/pi-tools`; `pi list`,
  `pi remove`, `pi update --extensions`. Layout: conventional `extensions/`, `skills/`, `prompts/`,
  `themes/` dirs, or a `package.json` manifest `"pi": { "extensions": [...], "skills": [...], "prompts":
  [...], "themes": [...] }`; keyword `pi-package` lists it in the gallery (https://pi.dev/packages).
  Host-provided packages go in `peerDependencies` with `"*"`.

### 1.7 Headless: print mode, JSON mode, RPC, SDK

(`docs/cli.md`, `docs/cli-integration.md`, `docs/json.md`, `docs/rpc.md`, `docs/sdk.md`.)

| Mode | Invocation | Output |
|---|---|---|
| Print | `pi -p "task"` / `pi --print "task"`; also selected automatically when stdin or stdout is not a TTY | "write the final assistant text to stdout, then exit"; non-zero exit on `error`/`aborted`/`length` stop reasons |
| JSON | `pi --mode json "task" > events.jsonl` | "one session header followed by session events", strict LF-delimited JSONL; exit status does **not** reflect a failed assistant turn ("Inspect the events") |
| RPC | `pi --mode rpc --no-session` | long-lived JSONL command/response/event protocol on stdin/stdout |
| SDK | `createAgentSession()` from `@earendil-works/pi-coding-agent` | in-process `AgentSession`, `session.subscribe(event => …)`, `session.prompt()` |

JSON event types: `session` header; `agent_start`, `agent_end {messages, willRetry}`, `agent_settled
{aborted}`; `turn_start`, `turn_end {message, toolResults}`; `message_start`, `message_update {usage,
assistantMessageEvent}` (deltas: `text_*`, `thinking_*`, `toolcall_start|delta|end`), `message_end
{message}`; `tool_execution_start {toolCallId, toolName, args}`, `tool_execution_update`,
`tool_execution_end {toolCallId, toolName, result, isError, durationMs}`; `queue_update`,
`compaction_start|end`, `auto_retry_start|end`. Completion signal: "`agent_settled` means Pi has no
remaining automatic work".

**Token usage**: "Assistant messages always contain usage" — `Usage { input, output, cacheRead, cacheWrite,
reasoning?, totalTokens, cost{…} }` on every assistant `message_end.message.usage` (`docs/message-types.md`);
"When present, `reasoning` is already included in `output`". In RPC, `{"type":"get_session_stats"}` returns
totals (`tokens.input/output/cacheRead/cacheWrite/total`, `toolCalls`, `contextUsage`). Usage depends on
the server honouring `stream_options.include_usage` (llama.cpp does).

RPC commands (`docs/rpc-commands.md`): `prompt`, `steer`, `follow_up`, `abort`, `new_session`, `get_state`,
`get_messages`, `set_model`, `set_thinking_level`, `compact`, `set_auto_compaction`, `set_auto_retry`,
`bash`, `get_session_stats`, `export_html`, `switch_session`, `fork`, `get_entries`, `get_tree`,
`get_last_assistant_text`, `get_commands`, … A ~25-line Python client is given in `docs/rpc.md` (plain
`subprocess` + LF-split JSON), so a Babashka/Clojure driver is straightforward.

**Tool selection from the CLI** (`docs/cli.md` § Tools):
- `-t, --tools <list>` — "Replaces the default selection with a comma-separated allowlist of built-in,
  extension, or custom tools"; `+name` / `-name` entries modify the defaults instead (`pi --tools
  +grep,-write`).
- `-xt, --exclude-tools <list>`; `-nbt, --no-builtin-tools` ("Disables default built-in tools while retaining
  extension and custom tools"); `-nt, --no-tools`.
- `-e <path>`, `-ne/--no-extensions`, `--no-mcp`, `--skill <path>`, `-ns/--no-skills`,
  `-nc/--no-context-files`, `--system-prompt`, `--append-system-prompt`.
- Setting equivalent: `"defaultTools": [...]` in `settings.json`.

**Permissions**: Pi has no approval system — "it does not ask for approval before every tool call"
(`docs/security.md`); it is "yolo" by design and expects containment from the sandbox. The only gate is
*project trust* for `.pi/` resources; in non-interactive modes "`defaultProjectTrust: "ask"` or `"never"`
skips them", so pass `-a/--approve` when a benchmark task directory carries `.pi/extensions` etc.

#### Recipe: one headless task against the local endpoint

```bash
# install (not run here)
npm install -g --ignore-scripts @earendil-works/pi-coding-agent      # Node >= 22.19
#   or: curl -fsSL https://pi.dev/install.sh | sh

export PI_CODING_AGENT_DIR=/path/to/agent-dir     # contains models.json (the supplied file) ; default ~/.pi/agent
export PI_OFFLINE=1                               # no pi.dev version/catalog requests
cd "$WORKDIR"
pi --mode json --no-session --approve \
   --provider unsloth --model "$MODEL" --thinking off \
   --tools read,bash,edit,write \
   -e /path/to/clojure-extension.ts \
   "Implement the function described in TASK.md and make the tests pass" \
   > events.jsonl 2> pi.stderr
# final text:   jq -rs '[.[]|select(.type=="message_end" and .message.role=="assistant")]|last|.message.content' events.jsonl
# token usage:  jq -s '[.[]|select(.type=="message_end" and .message.role=="assistant")|.message.usage]' events.jsonl
```

Minimal `models.json` (equivalent to the supplied one):

```json
{ "providers": { "local": {
    "baseUrl": "$BASE_URL", "api": "openai-completions", "apiKey": "$API_KEY", "authHeader": true,
    "models": [ { "id": "$MODEL", "reasoning": true, "contextWindow": 102400, "maxTokens": 16384,
      "compat": { "supportsStore": false, "supportsDeveloperRole": false, "supportsReasoningEffort": false,
                  "maxTokensField": "max_tokens", "thinkingFormat": "qwen-chat-template" } } ] } } }
```

### 1.8 MCP stance

Pi's long-standing position was "no MCP in core" (use CLI tools + skills, or an extension). **This changed in
0.99.0 (2026-09-29)**: `CHANGELOG.md` — "Added codemode, tool search, and MCP support as built-in extensions
… MCP servers over stdio or streamable HTTP, with OAuth, come from `mcp.json` (global, or per project once
trusted) or `pi.registerMcpServer()` and are managed with `/mcp` and `pi mcp add|remove|list|login|logout`."
Details (`docs/mcp.md`):

- Config: `~/.pi/agent/mcp.json`, `.pi/mcp.json`, standard `{"mcpServers": {name: {command, args, env, cwd} |
  {url, headers, oauth}}}` shape. "The legacy SSE transport is not supported."
- Tools are named `mcp__<server>__<tool>`.
- **Default exposure is `codemode`, not direct**: "Callable from `codemode` scripts, but not declared to the
  model." The model must write JavaScript for a QuickJS sandbox that calls `tools.<name>(args)`. Other
  exposures: `deferred` (found via `tool_search`), `direct` ("Declared to the model like a built-in tool"),
  `hidden`. Per-tool override with `toolExposure`. **For a small local model set `"exposure": "direct"`**
  for a compact Clojure server; codemode adds a code-writing indirection (and prompt overhead — the
  changelog cites "about 5,300 to 3,300 tokens" for a GPT-5.6 request with codemode active).
- MCP support is a replaceable built-in extension (`builtin:mcp`); `--no-mcp` disables it; SDK sessions must
  add `createMcpExtension()` explicitly.

---

## 2. Psi (ψ) — Hugo Duncan's Clojure agent harness

### 2.1 Identification

"Psi" in the brief is unambiguous: **`hugoduncan/psi`** — "ψ Psi — A Clojure AI Agent. Psi is an AI coding
agent harness built in Clojure. Inspired by pi-mono" (`vendor/psi/README.md`). No competing candidate with
that name and a Pi lineage turned up (a web search for a Pi-inspired Clojure agent returns only this
project's cljdoc pages; other Pi-inspired projects in the results, e.g. `mukel/pijota`, `rcarmo/gi`, are not
called Psi).

| Item | Value | Evidence |
|---|---|---|
| Repo | https://github.com/hugoduncan/psi (default branch `master`) | GitHub API |
| Author | Hugo Duncan (pallet, criterium) | repo owner; Clojars group `org.hugoduncan` |
| Language | Clojure (JVM), Polylith-style `bases/` + ~45 `components/`; Babashka launcher | repo tree |
| Created / last push | 2026-02-27 / 2026-11-30 | GitHub API |
| Popularity | 57 stars, 7 forks; Clojars `org.hugoduncan/psi` latest `0.1.2166`, 344 total downloads | GitHub API; `clojars.org/api/artifacts/org.hugoduncan/psi` |
| Maturity | "Psi is pre-1.0 and under active development. It is usable but not yet stable: interfaces, configuration, and behaviour may change between releases without a compatibility layer." Also: "Psi is developed with substantial AI-agent assistance, including its own agent. Review code and documentation before relying on them." | README |
| License | **No LICENSE file in the repo and GitHub reports `license: null`** — clarify before depending on it | repo root listing; GitHub API |
| Requirements | "Java 22+ (Java 25 recommended) — the TUI requires the Java FFM API"; "Babashka — for the launcher" | README, `doc/cli.md` |
| Design | "statechart-driven", EQL-queryable runtime (Pathom3), event log, dispatch pipeline; UIs: console, TUI (charm.clj), Emacs via EDN RPC | README, `AGENTS.md` |

Our sandbox already has Java, Clojure and Babashka, so Psi is the one harness here that needs **no Node**
(it needs `bbin`, which was not checked/installed).

### 2.2 Built-in tools

"`read` `bash` `edit` `write` `psi-tool`" (README). Schemas from
`components/agent-session/src/psi/agent_session/tools.clj`:

| Tool | Description (verbatim) | Parameters |
|---|---|---|
| `read` | "Read the contents of a file. Returns the file text." | `path` (req), `offset` (int, "1-indexed line number to start reading from"), `limit` (int) |
| `bash` | "Execute a bash command. Returns stdout and stderr combined." | `command` (req), `timeout` (int, "Timeout in seconds (default 30)") |
| `edit` | "Replace exact text in a file. oldText must match exactly." | `path`, `oldText` ("Exact text to find"), `newText` ("Replacement text") — all required; **single edit per call** |
| `write` | "Write content to path, overwriting it, or creating it if it does not exist." | `path`, `content` |
| `psi-tool` | live runtime introspection: actions `query` (EQL), `eval` (in-process Clojure eval), `mutate`, `reload-code`, `project-repl` ("managed project REPL status/start/attach/stop/eval/interrupt"), `scheduler`, `operation`, `workflow` | action-based |

Each tool also carries a `:lambda-description` (e.g. edit: `λ{path oldText newText}. find_exact(path,
oldText) → replace(path, oldText, newText)`), used by the default **`:prompt-mode :lambda`** — "Lambda-calculus
compressed system prompt (default)"; the alternative is `:prose` (`doc/configuration.md`). *(Inference: a
small Qwen model should be benchmarked with `:prose`; the lambda notation is tuned on frontier models.)*

**`edit` semantics** (`execute-edit`, same file): normalise CRLF→LF, preserve BOM and dominant line ending;
try exact `index-of`; on an exact hit it does `str/replace-first` — i.e. **no uniqueness check on the exact
path; the first occurrence is replaced**. If no exact hit, a line-window fuzzy match where each line is
compared after smart-quote/dash normalisation and trailing-whitespace trimming; errors are `oldText not
found in file` (ex-data carries the first 80 chars of `oldText`) and `Fuzzy match is ambiguous`
(`:match-count`). Success: `Successfully replaced text in <path>.` No read-before-edit rule.

**`edit-clj` (bundled extension, `extensions/edit-clj/`) — directly relevant prior art.** README: "structural
Clojure/EDN editing tool that replaces whole forms by structural equality". Tool definition (verbatim):

- name `edit-clj`; description: "Replace text in a file. old-string is matched by structural equality
  (whitespace does not matter); old-string and new-string must each be one complete, parseable form."
- params: `filename` ("Path to the Clojure (.clj, .cljc, .bb .edn, etc) source file; relative paths resolve
  against the session worktree."), `old-string` ("Exactly one complete Clojure form; matched against file
  nodes by sexpr equality."), `new-string` ("Exactly one complete Clojure form; replaces the matched node
  verbatim."), optional `start-line` / `end-line` (1-indexed match window).
- Implementation (`core.clj`, 127 lines, rewrite-clj): parse both strings as exactly one form
  (`parse-error` naming the argument, e.g. "new-string must be exactly one form; found N top-level forms"
  or "could not parse new-string: …" — so **unbalanced delimiters are rejected before any write**); walk
  the file zipper depth-first collecting nodes whose `sexpr` equals the target's; filter by line window;
  0 matches → `{"status":"error","code":"no-match","hint":"Try adding or widening the
  `start-line`/`end-line` range, or verify that `old-string` appears in the file."}`; >1 →
  `"ambiguous-match"` with `match-count` and a `matches` list of `{line, column, text}` plus hint "Narrow
  the `start-line`/`end-line` range to isolate the intended occurrence."; exactly 1 → `z/replace` and
  write, returning `{status:"ok", location:{line,column}, old, new}` as JSON.
- Limitations visible in the code: matching by `sexpr` equality ignores comments/metadata differences and
  skips nodes whose `sexpr` throws (reader conditionals, `#_`), and there is no insert/delete operation —
  only whole-form replacement.

Psi's own `AGENTS.md` tells its agents to use `clj-paren-repair <file>` ("repair after edit … fixes
delimiters, formats code") and `clj-nrepl-eval` from clojure-mcp-light and to lint after every write/edit —
i.e. the project relies on the same repair/lint loop this research is about, but as prompt policy rather
than as an enforced hook.

### 2.3 Extension model

(`doc/extensions.md`, `doc/extension-api.md`, `doc/extensions-install.md`.)

- "An extension is a `.clj` file with a namespace that exports an `init` function. The loader calls `init`
  with an API map". In-process, JVM Clojure — **a Clojure toolkit can be used as a plain library
  dependency**, with no subprocess/MCP hop.
- Install: deps-shaped manifests `~/.psi/agent/extensions.edn` (user) and `.psi/extensions.edn` (project),
  merged by lib key with project precedence; entries are `:local/root`, `:git/url`+`:git/sha|:git/tag`, or
  `:mvn/version`, plus `:psi/init my.ns/init` and optional `:psi/enabled`. Legacy drop-in:
  `~/.psi/agent/extensions/hello_ext.clj`.
- API map keys: `:register-tool`, `:register-command`, `:register-flag`, `:register-shortcut`, `:on`,
  `:query` / `:mutate` (EQL against the runtime; `psi.extension/*` mutations), `:query-session` /
  `:mutate-session`, `:create-session`, `:switch-session`, `:get-api-key`, managed services
  (`:ensure-service` for long-lived subprocesses), `:register-prompt-contribution` (id, `:section`,
  `:content`, `:priority`, `:enabled`), `:register-turn-augmenter`, `:events` (inter-extension bus), `:ui`
  ("or `nil` when headless"), `:path`.
- Tool registration: `((:register-tool api) {:name … :description … :parameters … :execute (fn [args] {:content … :is-error false})})`.
- Events (table in `doc/extensions.md`): `session_switch`, `session_before_switch` (cancel),
  `session_before_compact` ("Return `{:result CompactionResult}` to override"), `session_compact`,
  `session_before_fork`, `session_fork`, `model_select`, `tool_call`, `tool_result`, plus
  `session_turn_finished`, `git_commit_created`.
- **Tool interception**: "A `"tool_call"` handler returning `{:block true}` prevents execution. A
  `"tool_result"` handler may return `:content`, `:details`, or `:is-error` to modify the result."
  Confirmed in `components/agent-session/src/psi/agent_session/extensions.clj`:
  `dispatch-tool-call-in` returns only `(first (filter :block results))`, and
  `modifiable-tool-result-keys` is `#{:content :details :is-error}`. So, unlike Pi, **Psi cannot rewrite the
  arguments of a built-in tool call** (block only); result rewriting is supported.
- **Post-tool processors**: a second, purpose-built mechanism —
  `psi.extension/register-post-tool-processor` with `{:name :match {:tools […]} :timeout-ms (default 500)
  :handler}`; contributions are additive: `:content/append`, `:details/merge`, `:enrichments`
  (`components/agent-session/src/psi/agent_session/post_tool.clj`, `spec/post-tool-processing.allium`).
  This is the natural place for "append clj-kondo diagnostics after `edit`/`write`"; note the short
  default timeout.
- **Dynamic context**: prompt contributions (system-prompt layer) and *turn augmenters* (pre-turn context
  blocks; the bundled `context-manager` extension injects `Project context` and a `Resolved entities` block
  computed by a local-model helper session).
- Skills: `.psi/skills/`, `.agents/skills/`, `~/.psi/agent/skills/`, `~/.agents/skills/` (`SKILL.md` in
  subdirectories). Context files: `AGENTS.md` / `CLAUDE.md` "discovered up directory tree"
  (`components/prompt-assets/.../system_prompt.clj`). Prompt templates and workflows (`/delegate`) exist.
- **MCP**: no MCP client found in the source or docs (the `mcp-tasks-run` extension is a task-runner
  integration, not a generic MCP client). Unverified beyond a source grep.
- Permissions: no approval prompts were found in the docs; tools run directly (grep for approval/permission
  in `doc/configuration.md` and `doc/extensions.md` returns nothing relevant).

### 2.4 Local-model support

`doc/custom-providers.md`: custom providers in `~/.psi/agent/models.edn` or `<worktree>/.psi/models.edn`,
APIs `:openai-completions` | `:anthropic-messages` | `:openai-codex-responses`. `:base-url` is "the API root
… without a trailing slash. Psi concatenates the protocol's path suffix onto it verbatim (… `/chat/completions`
for `:openai-completions`)". Local-model affordances that Pi lacks:

- **Textual tool-call recovery**: `{:capabilities {:textual-tool-calls #{:xml}}}` — "Some local model runners
  emit tool-call markup as assistant text instead of returning provider-native tool-call events." The strict
  form recognised is the Qwen-Coder style
  `<tool_call><function=bash><parameter=command>pwd</parameter></function></tool_call>`; "malformed, partial,
  unsupported, or oversized markup remains ordinary assistant text and does not execute a tool".
- "For local `:openai-completions` models, psi also projects the normal session `/thinking` control onto a
  local-only compatibility extension when thinking is set to `off`: the request body includes
  `{:chat_template_kwargs {:enable_thinking false}}`."
- "Models may also declare `:parallel-tool-calls false`. … useful for local OpenAI-compatible servers whose
  streaming tool-call support is more reliable when the model emits at most one tool call per turn."

### 2.5 Headless operation

There is **no one-shot print mode**. `-main` (`bases/main/src/psi/main.clj`) selects `--tui`, `--rpc-edn`, or
the default interactive console loop. Flags: `--model <key>` / `PSI_MODEL`, `--thinking-level`,
`--log-level`, `--nrepl [port]`, launcher flag `--cwd <path>`, `--rpc-trace-file <path>`.

Programmatic driving is via **EDN-lines RPC on stdin/stdout** (`components/rpc/src/psi/rpc/transport.clj`,
protocol version `"1.0"`): request `{:id "1" :kind :request :op "handshake" :params {:client-info
{:protocol-version "1.0"}}}`; responses `{:id :kind :response :op :ok :data}`; events `{:kind :event :event
… :data … :seq :ts}`. Ops include `handshake`, `prompt`, `steer`, `follow_up`, `abort`, `subscribe`,
`set_model`, `set_thinking_level`, `compact`, `get_state`, `get_messages`, `get_session_stats`, `query_eql`.
Event topics (`rpc/events.clj`): `assistant/delta`, `assistant/message`, `tool/start`, `tool/executing`,
`tool/update`, `tool/result`, `session/updated`, `footer/updated`, `error`. A handshake example is in
`bases/main/test/psi/rpc_smoke_test.clj`. Being EDN, this is trivially driven from Babashka.

Recipe *(assembled from the docs above; untested — expect to iterate)*:

```bash
bbin install org.hugoduncan/psi --as psi --mvn/version 0.1.2166     # needs Java 22+, bb, bbin
mkdir -p "$WORKDIR/.psi" && cat > "$WORKDIR/.psi/models.edn" <<'EDN'
{:version 1
 :providers
 {"local" {:base-url "$BASE_URL"            ; e.g. http://host:port/v1  (no trailing slash)
           :api      :openai-completions
           :auth     {:api-key "env:LOCAL_API_KEY"}
           :models   [{:id "$MODEL" :name "local qwen" :supports-reasoning true :supports-text true
                       :context-window 102400 :max-tokens 16384
                       :parallel-tool-calls false}]}}}
EDN
cat > "$WORKDIR/.psi/project.edn" <<'EDN'
{:version 1 :agent-session {:model-provider "local" :model-id "$MODEL" :thinking-level :off :prompt-mode :prose}}
EDN
LOCAL_API_KEY="$API_KEY" psi --cwd "$WORKDIR" --rpc-edn --rpc-trace-file trace.ndedn
#  then on stdin, one EDN map per line:  handshake → subscribe → {:id "3" :kind :request :op "prompt" :params {:message "…"}}
#  read events until session/updated reports the turn finished; {:op "get_session_stats"} for token totals
```

Unknowns to resolve by running it: the exact `subscribe` params and `prompt` param key names (`:message` is
what `rpc/session/prompt.clj` destructures), the idle/completion signal, and whether `:model-provider` accepts
custom provider ids (the doc table says `"anthropic"` or `"openai"`; custom models are otherwise selected
with `/model <provider> <id>` in-session or the `set_model` RPC op).

**Assessment**: architecturally the best *native* host for a Clojure toolkit (in-process Clojure extensions,
a structural `edit-clj` already present, textual tool-call recovery, managed project nREPL), but pre-1.0,
tiny user base, unlicensed, and without a one-shot CLI. Treat as a secondary target and a source of design
ideas rather than the benchmark workhorse.

---

## 3. OpenCode

### 3.1 Identity: two live major versions (verify which one you install)

- Repo moved: `github.com/sst/opencode` now redirects to **`github.com/anomalyco/opencode`** (HTTP 301 checked
  2026-12-11). Default branch `dev`.
- **Two lines exist side by side on npm**:
  - **V1**: npm `opencode-ai` **1.19.6** (published 2026-11-17, not deprecated; git tag `v1.19.6`, code under
    `packages/opencode/`). This is the version most blog posts, plugins and the "9 replacer" edit tool refer to.
  - **V2**: npm **`@opencode/cli` 2.5.1** (published 2026-12-09; `dev` branch, code under `packages/core`,
    `packages/cli`, `packages/plugin`, `packages/ai`; binaries `opencode` / `opencode2`). Install:
    `curl -fsSL https://opencode.ai/v2/install | bash` or `npm i -g @opencode/cli@latest`. The v2 migration
    guide says "OpenCode 1 and OpenCode 2 both use the `opencode` command and are no longer installed side by
    side by default" (`vendor/opencode/services/site/src/docs/content/migrate-v1.mdx`).
- V2 is a rewrite with **three breaking surfaces** (same doc): plugin API, server API/clients, TUI config. V2
  also **removed LSP** (see 3.5) and rewrote the edit tool (3.3). For a Clojure toolkit this split matters
  more than anything else in this section: a V1 plugin does not load in V2 ("V1 plugin implementations do not
  run in V2").
- Both distribute platform binaries through npm `optionalDependencies`, so **Node is not required at runtime**
  for the npm-installed binary beyond the npm client itself; the curl installer needs no Node at all.

Sources: V2 docs in `vendor/opencode/services/site/src/docs/content/*.mdx`; V1 docs in
`vendor/opencode-v1/packages/web/src/content/docs/*.mdx`.

### 3.2 Custom OpenAI-compatible provider

**V1** (`opencode.json` in project root, or `~/.config/opencode/opencode.json`; docs `providers.mdx` "llama.cpp"
and "Custom provider"):

```json
{
  "$schema": "https://opencode.ai/config.json",
  "model": "local/$MODEL",
  "provider": {
    "local": {
      "npm": "@ai-sdk/openai-compatible",
      "name": "llama-server (local)",
      "options": { "baseURL": "$BASE_URL", "apiKey": "{env:LOCAL_API_KEY}" },
      "models": {
        "$MODEL": { "name": "Qwen local", "limit": { "context": 102400, "output": 16384 } }
      }
    }
  }
}
```

V1 doc text: "**npm**: AI SDK package to use, `@ai-sdk/openai-compatible` for OpenAI-compatible providers (for
`/v1/chat/completions`). If your provider/model uses `/v1/responses`, use `@ai-sdk/openai`." The V1 docs ship
a ready llama.cpp example with `qwen3-coder:a3b`.

**V2** (`providers`, plural; `package` instead of `npm`; `settings` instead of `options`; docs `providers.mdx`
"Custom" and `models.mdx` "Compatible"):

```jsonc
{
  "$schema": "https://opencode.ai/config.json",
  "model": "local/coder",
  "providers": {
    "local": {
      "name": "Local server",
      "package": "@opencode/ai/providers/openai-compatible",
      "settings": { "baseURL": "$BASE_URL", "apiKey": "{env:LOCAL_API_KEY}" },
      "compatibility": { "maxTokensField": "max_tokens", "reasoningField": "reasoning_content" },
      "models": {
        "coder": {
          "modelID": "$MODEL",
          "capabilities": { "tools": true, "input": ["text"], "output": ["text"] },
          "limit": { "context": 102400, "output": 16384 }
        }
      }
    }
  }
}
```

- V2 `compatibility` fields read by the OpenAI-Chat protocol (`models.mdx` "Compatibility"): `reasoningField`
  (default: "the field seen in the stream, else `reasoning_content`"), `requireReasoning`, `maxTokensField`
  (`max_completion_tokens` default; `max_tokens` auto-detected only for named providers), `requireFinishReason`
  (default `true` — a stream ending without `finish_reason` is an error), `requireAssistantAfterTool`,
  `supportsPromptCacheKey`, `streamUsage` (default `true`, sends `stream_options.include_usage`), `cacheFormat`.
- Extra request-body fields: `body` on provider, model or variant ("JSON fields merged into request bodies") —
  this is where llama.cpp-specific fields such as `chat_template_kwargs` would go; sampling parameters go on a
  model **variant** selected as `provider/model#variant`.
- V2 auto-discovers Ollama (`127.0.0.1:11434`), LM Studio (`:1234`) and vLLM (`:8000`); "vLLM … discovery cannot
  infer tool support, so discovered vLLM models start with tools disabled". llama.cpp has no auto-discovery in
  V2: "For another OpenAI-compatible runtime, use the custom provider recipe and list its models explicitly."
- Timeouts (V2): 5 min to response headers, 15 min between chunks, 3 retries; `settings.headerTimeout`,
  `settings.chunkTimeout`, `settings.timeout`.

### 3.3 Default tools and the edit tool

**V1.19.6 built-ins** (`vendor/opencode-v1/packages/opencode/src/tool/registry.ts`): `invalid`, `question`
(client-dependent), `bash` (`tool/shell/id.ts`: `ToolID = "bash"`), `read`, `glob`, `grep`, `edit`, `write`, `task`,
`webfetch`, `todowrite`, `websearch` (provider-gated), `skill`, `apply_patch`, plus flag-gated `execute`
(Code Mode), `lsp` (`experimentalLspTool`), `plan`. Model switch in the registry:

```ts
const usePatch = input.modelID.includes("gpt-") && !input.modelID.includes("oss") && !input.modelID.includes("gpt-4")
if (tool.id === ApplyPatchTool.id) return usePatch
if (tool.id === EditTool.id || tool.id === WriteTool.id) return !usePatch
```

So a Qwen model gets `edit` + `write`, never `apply_patch`.

**V1 `edit`** (`tool/edit.ts`, 737 lines; prompt `tool/edit.txt`, 1369 chars):

| Parameter | Description (verbatim) |
|---|---|
| `filePath` | "The absolute path to the file to modify" |
| `oldString` | "The text to replace" |
| `newString` | "The text to replace it with (must be different from oldString)" |
| `replaceAll` | "Replace all occurrences of oldString (default false)" |

Matching is a **chain of nine "replacers" tried in order**; each yields candidate substrings of the file, and
the first candidate that is found and unique (or any, with `replaceAll`) wins:

| # | Replacer | What it tolerates |
|---|---|---|
| 1 | `SimpleReplacer` | nothing (exact substring) |
| 2 | `LineTrimmedReplacer` | per-line leading/trailing whitespace differences |
| 3 | `BlockAnchorReplacer` | first and last line must match (trimmed); middle lines compared by Levenshtein similarity; thresholds `SINGLE_CANDIDATE_SIMILARITY_THRESHOLD = 0.65`, `MULTIPLE_CANDIDATES_SIMILARITY_THRESHOLD = 0.65` |
| 4 | `WhitespaceNormalizedReplacer` | runs of whitespace collapsed |
| 5 | `IndentationFlexibleReplacer` | uniform indentation shift |
| 6 | `EscapeNormalizedReplacer` | `\n`, `\t`, `\"` etc. written as escape sequences |
| 7 | `TrimmedBoundaryReplacer` | leading/trailing blank space around the whole block |
| 8 | `ContextAwareReplacer` | first/last line anchors with at least 50% of middle lines matching |
| 9 | `MultiOccurrenceReplacer` | yields all exact occurrences (for `replaceAll`) |

Guards and messages (verbatim):

- Not found: "Could not find oldString in the file. It must match exactly, including whitespace, indentation,
  and line endings."
- Ambiguous: "Found multiple matches for oldString. Provide more surrounding context to make the match unique."
- Identical: "No changes to apply: oldString and newString are identical."
- Empty `oldString` on an existing file: "oldString cannot be empty when editing an existing file. Provide the
  exact text to replace, or use write for an intentional full-file replacement." (empty `oldString` on a
  missing file creates it).
- Over-greedy fuzzy match (`isDisproportionateMatch`): "Refusing replacement because the matched span is much
  larger than oldString. Re-read the file and provide the full exact oldString for the intended replacement."
- Success: "Edit applied successfully." followed, when a language server reports errors, by
  "LSP errors detected in this file, please fix:" and a `<diagnostics file="…">` block (see 3.5).

Read-before-edit: the prompt says "You must use your `Read` tool at least once in the conversation before
editing. This tool will error if you attempt an edit without reading the file.", but **no enforcement code
exists at v1.19.6** (no `FileTime`/"must read" check anywhere under `packages/opencode/src`). Treat it as
prompt-only. Multi-edit: none (one replacement per call; `replaceAll` for repeated identical text).

Design note for Clojure: replacers 3 and 8 can match a block whose *middle* differs from what the model
quoted. With Lisp code that is exactly where a mis-counted closing paren lives, so a fuzzy match can silently
accept an `oldString` with wrong delimiters and splice in a `newString` whose delimiters were balanced against
the model's wrong picture of the file.

**V2 `edit`** (`vendor/opencode/packages/core/src/tool/plugin/edit.ts`, 393 lines) dropped the nine-replacer
chain in favour of three conservative tiers plus a diagnostic hint:

| Parameter | Description (verbatim) |
|---|---|
| `path` | "File to edit" |
| `oldString` | "Exact text to find and replace" |
| `newString` | "Text to replace oldString with (must differ from oldString)" |
| `replaceAll` (optional) | "Whether to replace every occurrence of oldString. When false, oldString must match exactly once. Defaults to false." |

Tool description (verbatim): "Edit the contents of a file by finding and replacing exact text. When editing
text from Read output, preserve the exact indentation (tabs or spaces) and omit the line-number prefix, such
as `1: `. Never include the prefix in oldString or newString. Write line breaks as \n; the file's existing
CRLF or LF line endings are matched and preserved. To change line endings themselves, make oldString and
newString differ only in \r; that edit applies to the exact bytes. If there is no exact match, the edit
retries while ignoring typographic quote, dash, and space variants, then trailing whitespace on each line. The
edit fails if oldString is not found. By default, oldString must identify a UNIQUE location. Multiple matches
FAIL unless replaceAll is true. Add more surrounding context to disambiguate, or set replaceAll to true to
replace every occurrence. Use replaceAll when the change should apply to every occurrence, such as renaming a
variable."

- Tiers: (1) exact on an LF-normalised view; (2) Unicode-normalised (smart quotes, dashes, special spaces);
  (3) line-wise with trailing whitespace trimmed. No indentation-flexible or similarity matching any more.
- Errors (verbatim): "Could not find oldString in ${path}. It must match exactly, including whitespace and
  indentation." plus an optional **miss hint**: either "newString is already in the file, so this edit may
  already be applied." or "The closest lines in the file:" followed by up to 12 numbered lines (chosen by
  whitespace-insensitive line voting, shown only if `read` is permitted). "Found ${n} matches for oldString,
  but expected exactly one. Add more surrounding context to make oldString unique, or set replaceAll to true
  to replace every occurrence." "No changes to apply: oldString and newString are identical." "oldString must
  not be empty. Use write to create or overwrite a file."
- Success: "Edited ${resource} (${n} replacement(s))". No read-before-edit enforcement. Source carries
  "TODO: Add LSP notification and diagnostics after LSP runtime exists."
- The "closest lines" miss hint is the most reusable idea here for small models: it turns a failed edit into
  a corrective read without a second round trip.

**V2 tool list** (`tools.mdx`): `read`, `glob`, `grep`, `edit`, `write`, `patch` ("OpenCode exposes `patch`
for supported GPT models; other models receive `edit` and `write` instead"), `shell`, `webfetch`, `websearch`,
`generate_image`, `question`, `skill`, `subagent`, `execute` (Code Mode: the model writes JavaScript that calls
tools; **MCP tools are reachable only through `execute` by default**). A built-in plugin
`opencode.tool.input.repair` (`packages/core/src/plugin/tool-input-repair.ts`) coerces malformed tool input
when the schema makes the fix unambiguous (stringified JSON objects/arrays, numeric/boolean strings, `null`
placeholders) and aliases `bash`/`Bash` to `shell`, appending a `<tool-repair>` note to the result — direct
evidence that the maintainers see these failure modes often enough to handle them in core.

### 3.4 Plugins, custom tools, hooks

**V1** (`@opencode-ai/plugin`; docs `plugins.mdx`, `custom-tools.mdx`; types in
`vendor/opencode-v1/packages/plugin/src/index.ts`):

- Custom tools without MCP: a TS/JS file in `.opencode/tools/` (project) or `~/.config/opencode/tools/`
  (global); "The **filename** becomes the **tool name**"; "the tool definition can invoke scripts written in
  **any language**"; "If a custom tool uses the same name as a built-in tool, the custom tool takes
  precedence" (so a built-in `edit` can be **replaced**).

  ```ts
  import { tool } from "@opencode-ai/plugin"
  export default tool({
    description: "Evaluate Clojure code in the project nREPL",
    args: { code: tool.schema.string().describe("Clojure code") },
    async execute(args) { /* shell out to bb / clj-nrepl-eval */ return "…" },
  })
  ```
- Plugins: files in `.opencode/plugins/` or npm packages listed under `"plugin"`. Hook signatures (verbatim
  from the `Hooks` interface):

  ```ts
  "tool.execute.before"?: (input: { tool: string; sessionID: string; callID: string }, output: { args: any }) => Promise<void>
  "tool.execute.after"?:  (input: { tool: string; sessionID: string; callID: string; args: any },
                           output: { title: string; output: string; metadata: any }) => Promise<void>
  "tool.definition"?:     (input: { toolID: string }, output: { description: string; parameters: any }) => Promise<void>
  "chat.params"?:         (input: {...}, output: { temperature; topP; topK; maxOutputTokens; options }) => Promise<void>
  "experimental.chat.system.transform"?:   (input: { sessionID?; model }, output: { system: string[] }) => Promise<void>
  "experimental.chat.messages.transform"?: (input: {}, output: { messages: { info: Message; parts: Part[] }[] }) => Promise<void>
  "experimental.session.compacting"?:      (input: { sessionID }, output: { context: string[]; prompt?: string }) => Promise<void>
  "permission.ask"?:      (input: Permission, output: { status: "ask" | "deny" | "allow" }) => Promise<void>
  "shell.env"?:           (input: { cwd; sessionID?; callID? }, output: { env: Record<string, string> }) => Promise<void>
  ```

  `output.args` is mutable in `tool.execute.before` (rewrite the arguments, or throw to block — the docs'
  ".env protection" example throws) and `output.output` is mutable in `tool.execute.after`. That is exactly
  the pair needed for "repair delimiters before the write" and "append lint diagnostics to the result".

**V2** (`@opencode/plugin`; docs `build/plugins/server.mdx`; types in
`vendor/opencode/packages/plugin/src/promise/tool.ts`):

```ts
import { Plugin } from "@opencode/plugin"
export default Plugin.define({
  id: "clojure.toolkit",
  async setup(ctx) {
    await ctx.tool.transform((editor) => {
      editor.add({
        name: "clj_eval",
        description: "Evaluate Clojure code in the project nREPL",
        input: { type: "object", properties: { code: { type: "string" } }, required: ["code"], additionalProperties: false },
        options: { codemode: false },                       // list it directly, not behind `execute`
        execute: async (input, context) => ({ content: "…" }),
      })
    })
    await ctx.tool.hook("execute.before", (event) => {      // event.tool and event.input are writable
      if (event.tool === "write") { /* repair event.input.content */ }
    })
    await ctx.tool.hook("execute.after", (event) => {       // event.result writable when status === "completed"
      if (event.status === "completed" && event.tool === "edit") { /* append diagnostics to event.result */ }
    })
    await ctx.session.hook("context", (event) => {          // per model call: system, messages, tools, options
      event.system.push({ type: "text", text: "Clojure project: prefer clj_eval over shell for evaluation." })
    })
  },
})
```

- Hook event types (verbatim field lists): `"execute.before"`: `{ tool: string; readonly info?; readonly
  codemode: boolean; readonly sessionID; readonly agent; readonly messageID; readonly id; input: unknown }`;
  `"execute.after"`: same read-only fields plus `{ status: "completed"; result: Tool.Result } | { status:
  "error"; error: Tool.Error }`.
- Other V2 hooks: `ctx.session.hook("prompt" | "context" | "compaction" | "generate" | "title" | "fork")`,
  `ctx.shell.hook("create.before")` (mutable `command`, `cwd`, `timeout`, `shell`, `env`), permission hooks,
  freeform tool input (`{ type: "text" | "regex" | "lark" }`, i.e. grammar-constrained tool arguments where the
  provider supports it). The `compaction` hook can set `event.result = { summary }` to replace the model call.
- Loading: `.opencode/plugins/*.ts|js` or package directories auto-load; others via the `plugins` array;
  `opencode plugin add <npm-or-git-spec>`.

### 3.5 LSP integration and formatters

- **V1 feeds LSP diagnostics back after edits.** `tool/edit.ts` calls `lsp.touchFile(filePath, "document")`
  then `lsp.diagnostics()` and appends, for severity-1 (error) diagnostics only, capped at `MAX_PER_FILE = 20`
  (`lsp/diagnostic.ts`):

  ```
  LSP errors detected in this file, please fix:
  <diagnostics file="/abs/path/core.clj">
  ERROR [12:3] Unresolved symbol: foo
  </diagnostics>
  ```

  `tool/write.ts` additionally reports "LSP errors detected in other files:".
- **clojure-lsp is built in to V1** (`lsp/server.ts`, one of 38 server definitions; doc table row
  "clojure-lsp | .clj, .cljs, .cljc, .edn | `clojure-lsp` command available"). Root detection: nearest
  `deps.edn`, `project.clj`, `shadow-cljs.edn`, `bb.edn`, `build.boot`. It runs `clojure-lsp listen` and is
  **not auto-downloaded** — the binary must already be on `PATH`, otherwise the server is silently absent.
  Because clojure-lsp embeds clj-kondo, unbalanced delimiters and unresolved symbols surface as error
  diagnostics in the edit result. (Only errors are forwarded; clj-kondo warnings such as unused bindings are
  dropped.)
- **V2 has no LSP at all**: "V2 accepts and preserves `lsp` configuration, but it does not run language
  servers, expose LSP tools, or produce LSP diagnostics. Replace workflows that depend on those capabilities
  with the project's lint, typecheck, or compiler commands." (`migrate-v1.mdx`). In V2 the equivalent feedback
  must come from an `execute.after` hook (3.4).
- Formatters: both versions know **`cljfmt`** for `.clj/.cljs/.cljc/.edn` (V2:
  `packages/core/src/formatter/builtins.ts`, command `cljfmt fix --quiet $FILE`; V1: `format/formatter.ts`),
  run after `edit`/`write` when the executable is found. In **both** current versions "Formatters are disabled
  by default" (`"formatter": true` to enable; V1.19.6 `formatters.mdx`: "If `formatter` is omitted, all
  formatters are disabled"). Custom formatter commands are configurable, so
  `clj-paren-repair`-style tools could be wired in as a "formatter" — but a formatter runs *after* the write and
  cannot report back to the model.

### 3.6 MCP, skills, AGENTS.md

- MCP: V1 `"mcp": { "<name>": { "type": "local", "command": [...], "enabled": true } }`; V2
  `"mcp": { "servers": { "<name>": { "type": "local", "command": [...], "disabled": false, "codemode": false } } }`.
  In V2 "Code Mode is the default. Set `codemode` to `false` when a server's tools must stay on the provider's
  native tool list" — for a small local model set `codemode: false` (otherwise the model must write JavaScript
  to reach each MCP tool). CLI: `opencode mcp add <name> -- <command…>`.
- Skills: `.opencode/skills/<id>/SKILL.md` plus compatibility locations `.claude/skills`, `.agents/skills`
  (project and global); advertised by description and loaded with the `skill` tool.
- Instructions: `AGENTS.md` (global `~/.config/opencode/AGENTS.md`, then from cwd upward), with **`CLAUDE.md`
  fallback** per directory; nested `AGENTS.md` files are loaded lazily as the agent reads below the workspace.

### 3.7 Headless mode and output

Both versions: `opencode run [flags] "<message>"`.

| | V1.19.6 (`cli.mdx`) | V2.5.1 (`run --help` fixture in `packages/cli-rs/crates/cli/tests/fixtures/cli/help/run.txt`) |
|---|---|---|
| Model | `--model provider/model`, `--variant` | `--model provider/model#variant` |
| Working dir | `--dir <path>` | no `--dir`; run from the directory |
| Output | `--format default\|json` ("raw JSON events") | `--format default\|json` (NDJSON) |
| Auto-approve | `--auto` ("Auto-approve permissions that are not explicitly denied") | `--auto` |
| Server | spawns a private server; `--attach <url>` to reuse `opencode serve` | uses a **background service** by default; `--standalone` "Run with a private server instead of the background service" (recommended for CI in the docs) |
| Other | `--agent`, `--file`, `--session`, `--continue`, `--thinking` | same, plus `--archived`, `--worktree` |

JSON event types (both; V2 `packages/cli/src/run/noninteractive.ts`, V1 `packages/opencode/src/cli/cmd/run.ts`):
`step_start`, `text`, `reasoning`, `tool_use`, `step_finish`, `error` (V2 adds `retry`, `background_wait`).
Each line is `{ "type", "timestamp", "sessionID", "part": {…} }`. **Token usage is on `step_finish`**: the part
carries `reason`, `cost`, and `tokens` (V2 code: `{ reason: data.finish, snapshot: data.snapshot, cost:
data.cost, tokens: data.tokens }`).

Permissions: V1 "Most permissions default to `allow`"; `doom_loop` and `external_directory` default to `ask`.
V2 base policy is `{ "action": "*", "resource": "*", "effect": "allow" }` with `.env` reads set to `ask`, and
"If no rule matches, OpenCode uses `ask`". `--auto` covers the residual asks in both.

```bash
# V1 (most third-party docs and plugins target this)
npm i -g opencode-ai@1.19.6            # or: curl -fsSL https://opencode.ai/install | bash
cd "$WORKDIR" && cat > opencode.json   # … provider block from 3.2 (V1 form)
LOCAL_API_KEY="$API_KEY" opencode run --dir "$WORKDIR" --model "local/$MODEL" --format json --auto \
  "Fix the failing test in test/foo_test.clj" > events.jsonl
jq -c 'select(.type=="step_finish") | .part.tokens' events.jsonl

# V2
npm i -g @opencode/cli@latest          # or: curl -fsSL https://opencode.ai/v2/install | bash
cd "$WORKDIR" && LOCAL_API_KEY="$API_KEY" opencode run --standalone --model local/coder --format json --auto \
  "Fix the failing test in test/foo_test.clj" > events.jsonl
```

(Commands assembled from the docs above; not executed here.)

### 3.8 Prompt and schema overhead

- V1 picks a system prompt by model id (`session/system.ts`): GPT, Gemini, Claude, Kimi, Trinity, Muse each get
  their own file; **anything else, including Qwen, gets `prompt/default.txt` (8,528 chars, est. 2.1k tokens)**.
  Tool descriptions are separate `.txt` files totalling 15,729 chars across all tools (est. 3.9k tokens if all
  were sent); the largest are `task.txt` 2,305, `todowrite.txt` 2,012, `edit.txt` 1,369, `shell.txt` 1,269,
  `read.txt` 1,158. Plus JSON schemas, environment block, AGENTS.md and the skill list. A realistic V1 floor is
  therefore roughly 5–6k tokens before the first user message (estimate from source sizes, not measured on
  the wire).
- V2's baseline is far smaller: `packages/core/src/session/runner/prompt/system.txt` is **1,093 chars (est. 270
  tokens)**; model-specific prompts *override* it for GPT/Trinity and *append* for Claude/Muse
  (`plugin/optimize.ts`), so a Qwen model gets the baseline only. Tool descriptions in
  `packages/core/src/tool/plugin/*.ts` sum to about 6.5k chars (est. 1.6k tokens; `shell` 1,723 and `edit`
  1,502 are the largest). With Code Mode on, MCP tool schemas are not listed individually.

### 3.9 Assessment

- V1 is the only mainstream harness that gives **clojure-lsp diagnostics after every edit with zero
  integration work** (install `clojure-lsp`, done), and its plugin hooks allow argument rewriting and result
  augmentation. Its fuzzy edit chain is permissive in ways that are risky for Lisp delimiters.
- V2 is where development is happening, has a cleaner hook API and a tiny baseline prompt, but has no LSP and
  defaults (Code Mode for MCP, background service) that suit frontier models and long-lived desktops more than
  a small local model in a benchmark container; each needs an explicit opt-out (`codemode: false`,
  `--standalone`).
- A toolkit that wants to support both must ship two plugin entry points or stay at the MCP/CLI level.

---

## 4. Qwen Code (`QwenLM/qwen-code`)

### 4.1 Identity

- Repo `github.com/QwenLM/qwen-code` (commit `02af715b`, 2026-12-11); npm **`@qwen-code/qwen-code` 0.29.9**, bin
  `qwen`, **Node >= 22.0.0** (`package.json` `engines`). Originally a fork of Google's Gemini CLI (source files
  still carry "Copyright 2025 Google LLC" headers next to "Copyright 2025 Qwen Team"), now far diverged: daemon
  (`qwen serve`), SDKs for TypeScript/Python/Java (`packages/sdk-*`), ACP bridge, channels, Code Mode.
- Install (README): `npm install -g @qwen-code/qwen-code@latest`, `brew install qwen-code`, or a standalone
  installer script (`curl -fsSL https://qwen-code-assets.oss-cn-hangzhou.aliyuncs.com/installation/install-qwen-standalone.sh | bash`).
- Docs: `vendor/qwen-code/docs/users/**`, `docs/developers/**`.

### 4.2 Local OpenAI-compatible endpoint

Two routes (`docs/users/configuration/auth.md`, `model-providers.md`):

1. **Environment only** — protocol table row: "OpenAI-compatible | `openai` | `OPENAI_API_KEY`,
   `OPENAI_BASE_URL`, `OPENAI_MODEL` (alias: `QWEN_MODEL`)". CLI flags `--openai-api-key`, `--openai-base-url`,
   `--auth-type`, `--model` exist (`packages/cli/src/config/parse-arguments.ts`) and take highest precedence
   ("CLI flags (`--openai-api-key`) | Always wins"). `.env` is auto-loaded from `.qwen/.env`, `.env`,
   `~/.qwen/.env`.
2. **`modelProviders` in `~/.qwen/settings.json` or `<project>/.qwen/settings.json`** — an array of model
   entries per protocol key. This is the route that allows per-model reasoning and context settings:

```json
{
  "env": { "LOCAL_API_KEY": "$API_KEY" },
  "modelProviders": {
    "openai": [
      {
        "id": "$MODEL",
        "name": "Qwen local (llama.cpp)",
        "envKey": "LOCAL_API_KEY",
        "baseUrl": "$BASE_URL",
        "capabilities": { "reasoning": { "profile": "qwen-chat-template" } },
        "generationConfig": {
          "contextWindowSize": 102400,
          "timeout": 300000,
          "streamIdleTimeoutMs": 600000,
          "maxRetries": 1,
          "samplingParams": { "temperature": 0.7, "top_p": 0.8, "max_tokens": 16384 }
        }
      }
    ]
  },
  "model": { "name": "$MODEL" }
}
```

Facts that matter for a local Qwen behind llama.cpp (all from `model-providers.md`, section "Qwen3.x served
under a custom model name"):

- "Thinking control and the context window are inferred from the model id. If a vLLM or SGLang server exposes
  a Qwen3.x model under an id that does not start with `qwen` … neither applies: side requests such as the
  auto-mode permission classifier keep thinking on, and the context window falls back to the 200K default."
  Our model id starts with `unsloth/`, so **both must be declared explicitly**.
- "`qwen-chat-template` sends `chat_template_kwargs.enable_thinking`, which these servers pass to the Qwen chat
  template; a top-level `enable_thinking` field is not read by them." Same mechanism and same name as Pi's
  `thinkingFormat: "qwen-chat-template"`. Other chat profiles: `openai-effort`, `openai-reasoning`,
  `deepseek-openai`, `dashscope-effort`, `dashscope-thinking`.
- "Qwen Code sends tool definitions on every request, so the server also needs tool calling and a reasoning
  parser enabled; on vLLM that is `--enable-auto-tool-choice`, a `--tool-call-parser` for the model (for
  example `qwen3_xml`) and `--reasoning-parser qwen3`. Parser names change between server releases".
- `extra_body` is supported for OpenAI-compatible providers only; `samplingParams` carries OpenAI sampling
  fields.

### 4.3 Tools and the edit tool

Tool names (`packages/core/src/tools/tool-names.ts`): core set `read_file`, `write_file`, `edit`,
`grep_search`, `glob`, `run_shell_command`, `todo_write`, `agent`, `skill`, `web_fetch`, `web_search`,
`ask_user_question`, `exit_plan_mode`/`enter_plan_mode`, `save_memory`; plus `list_directory` (disabled by
default: "`glob` covers directory listing in most cases"), `lsp` (experimental), `notebook_edit`, `monitor`,
`exec` (Code Mode), `tool_search` + `tool_call` (deferred-tool bridge), cron/task/team/worktree/goal tools.
Legacy aliases are accepted: `replace` → `edit`, `search_file_content` → `grep_search`, `task` → `agent`.
`tools.mode` is `direct` by default ("The model calls tools directly"); `code_mode` and `repl` are opt-in.

**Deferred tools**: many built-ins and **all MCP tools** are registered with `shouldDefer = true`
(`tools/mcp-tool.ts`: "MCP tools use ToolSearch + ToolCall to keep the initial tool-declaration list small
when many MCP servers are attached"). The model must call `tool_search` first, then invoke through `tool_call`.
Opt out per server with `"alwaysLoadTools": true`, or globally by raising `tools.toolSearch.threshold`
(default `0`). For a small model this indirection is a likely failure point; set `alwaysLoadTools`.

**`edit`** (`packages/core/src/tools/edit.ts`, 1,338 lines; helpers `utils/editHelper.ts`,
`tools/priorReadEnforcement.ts`):

Description (verbatim, `${ReadFileTool.Name}` = `read_file`): "Replaces exact text in a file. Read the file's
current contents with read_file before replacing text. Use an absolute path and pass literal old and new
text, preserving whitespace and indentation.\n\nBy default, include enough context for one exact match. No
match is an error. Multiple matches are an error unless `replace_all` is true, which replaces every
occurrence.\n\nThe user may modify `new_string`. The response reports any such change."

| Parameter | Description (verbatim) |
|---|---|
| `file_path` (required) | "The absolute path to the file to modify. Must start with '/'." |
| `old_string` (required) | "The exact literal text to replace, preferably unescaped. For single replacements (default), include enough context to uniquely identify the target, matching whitespace and indentation precisely. If this string is not the exact literal text (i.e. you escaped it) or does not match exactly, the tool will fail." |
| `new_string` (required) | "The exact literal text to replace `old_string` with, preferably unescaped. Provide the EXACT text. Ensure the resulting code is correct and idiomatic." |
| `replace_all` | "Replace all occurrences of old_string (default false)." |
| `record_as_artifact` | "Refresh existing only." |

- **Matching** (`editHelper.ts` header: "we first try literal substring matches, then gradually relax
  comparison rules (smart quotes, em-dashes, trailing whitespace, etc.) until we either locate the exact slice
  from the file or conclude the edit cannot be applied"): (1) literal `indexOf`; (2) Unicode-normalised
  (hyphen/quote/space variants mapped to ASCII); (3) line-based with trailing whitespace trimmed, then
  normalised + trimmed; a variant that tolerates a spurious trailing newline; (4) a `\uXXXX`-escape decoding
  pass (`findUnicodeEscapeMatch`). Explicit design comment: "Leading whitespace (indentation) is always
  preserved to avoid matching at incorrect scope levels." There is **no similarity/fuzzy matching** and the
  older Gemini-CLI "LLM edit corrector" is gone (no `editCorrector.ts` in the tree).
- **Read-before-edit is enforced in code** against a session `FileReadCache` (dev/inode/mtime/size):
  - never read: "File ${filePath} has not been read in this session. Use the read_file tool first to load the
    current content (a partial read with offset / limit is fine — you only need to have seen the bytes you
    intend to edit) before editing it." (`ToolErrorType.EDIT_REQUIRES_PRIOR_READ`; for `write_file` the hint is
    "(read the full file — overwriting replaces every byte, so any unseen bytes would be discarded)")
  - stale: "File ${filePath} has been modified since you last read it (mtime or size changed). Re-read it with
    the read_file tool before editing it to ensure your changes are based on current content."
    (`FILE_CHANGED_SINCE_READ`). If `old_string` still matches uniquely the edit can be applied anyway with a
    note: "Note: The file had been modified since it was last read in this session, but `old_string` still
    matched uniquely and the edit was applied. …"
- **Errors (model-facing `raw`)**: "Failed to edit, 0 occurrences found for old_string in ${file_path}. No edits
  made. The exact text in old_string was not found. Ensure you're not escaping content incorrectly and check
  whitespace, indentation, and context. Use read_file tool to verify."; "Failed to edit. Found ${occurrences}
  occurrences for old_string in ${file_path} but replace_all was not enabled."; "No changes to apply. The
  old_string and new_string are identical in file: ${file_path}"; "File not found: ${file_path}" (display:
  "File not found. Cannot apply edit. Use an empty old_string to create a new file."); "File already exists,
  cannot create: ${file_path}".
- Success: "The file: ${file_path} has been updated." / "Created new file: ${file_path} with provided content."
- Multi-edit: none in `edit` (one replacement or `replace_all`).
- **LSP**: experimental and off by default (`tools.lspEnabled` / `--experimental-lsp`), configuration-driven via
  `.lsp.json` (no built-in server table, so clojure-lsp needs an explicit entry such as
  `{"clojure": {"command": "clojure-lsp", "extensionToLanguage": {".clj": "clojure", …}}}`); the model pulls
  diagnostics through the `lsp` tool (`diagnostics`, `workspaceDiagnostics` operations). `tools/edit.ts` and
  `tools/write-file.ts` contain no LSP/diagnostic references, so **diagnostics are not appended to edit
  results automatically** — use a `PostToolUse` hook for that.

### 4.4 Qwen tool-call format handling

- Wire format is standard OpenAI `tool_calls`. `core/openaiContentGenerator/streamingToolCallParser.ts`
  reassembles fragmented/interleaved streamed arguments ("Tool calls may lack IDs, names, or have inconsistent
  indices … Index collisions … JSON arguments are fragmented across multiple chunks") and can repair
  ("auto-closed unclosed strings").
- **Textual fallback** (`core/xml-tool-call-fallback.ts`, used in `core/llm-chat.ts`): "some models (e.g.
  qwen3.8-max-preview in very long contexts) occasionally emit tool calls as raw XML in the content field
  instead of using the structured tool_calls array. Detect and recover these so the agent loop is not broken."
  Recognised shapes: `<invoke name="…"><parameter name="…">…</parameter></invoke>` and the Qwen-Coder form
  `<function=NAME><parameter=KEY>value</parameter></function>`. Details worth copying: XML entities in values
  are decoded ("without decoding, an `edit` old_string never matches the file and a `write_file` content writes
  literal `&lt;` into the user's source"), and only the single newline after the open tag/before the close tag
  is stripped ("the indentation that makes an `edit` old_string unique" must survive). The Hermes JSON form
  (`<tool_call>{"name":…}</tool_call>`) is *not* matched by the recovery regex (`TOOL_CALL_PATTERN`), so that
  form must be parsed by the inference server's chat-template parser or it reaches the user as plain text.
- **Few-shot examples in the system prompt follow the model's native syntax** (`core/prompts.ts`,
  `getToolCallExamples`): ids matching `/qwen[^-]*-coder/i` or `/coder-model/i` get examples written as
  `<tool_call>\n<function=run_shell_command>\n<parameter=command>\n…`; `/qwen[^-]*-vl/i` gets Hermes JSON
  `<tool_call>\n{"name": "run_shell_command", "arguments": {…}}\n</tool_call>`; `/gemma[-_]?4/i` gets a Gemma
  form; **any other id gets no examples** (returns `''`). Override with
  `QWEN_CODE_TOOL_CALL_STYLE=qwen-coder|qwen-vl|gemma4|general`. A GGUF served as `unsloth/Qwen4-…` matches
  none of the patterns, so the override is the only way to get examples — and choosing the wrong style would
  teach the model a syntax its chat template does not emit. Verify against the model's actual template first.

### 4.5 Hooks, skills, extensions, MCP, subagents

- **Hooks** (`docs/users/features/hooks.md`, 127 KB) are a superset of Claude Code's design, configured under
  `"hooks"` in `settings.json` with `matcher` + `hooks: [{ "type": "command" | "http" | "prompt", … }]`;
  events: `PreToolUse`, `PostToolUse`, `PostToolUseFailure`, `PostToolBatch`, `UserPromptSubmit`,
  `UserPromptExpansion`, `SessionStart`, `SessionEnd`, `Stop`, `StopFailure`, `SubagentStart`, `SubagentStop`,
  `PreCompact`, `PostCompact`, `Notification`, `PermissionRequest`, `PermissionDenied`, `InstructionsLoaded`,
  `FileChanged`, `TodoCreated`, `TodoCompleted`, `MessageDisplay`, `SessionDelete`. Command hooks get JSON on
  stdin and reply on stdout; `QWEN_PROJECT_DIR`, **`CLAUDE_PROJECT_DIR`** and `GEMINI_PROJECT_DIR` are all set.
  - `PreToolUse` output: `hookSpecificOutput.permissionDecision` (`allow`/`deny`/`ask`),
    **`hookSpecificOutput.updatedInput`** ("replaces the tool's entire input. It is not merged with the
    original" — runs "before its input is validated … A replacement can therefore correct an input that would
    have been rejected"), and `hookSpecificOutput.additionalContext` ("text appended, after a blank line, to
    this call's tool result that the model sees next").
  - `PostToolUse` input includes `tool_input`, `tool_response`; output `hookSpecificOutput.additionalContext`,
    or `decision: "block"` + `continue: false` to replace the result with an error.
  - Matcher targets are Qwen tool ids (`write_file`, `edit`, `run_shell_command`), not Claude's `Write`/`Edit`.
- **Custom tools without MCP**: `tools.discoveryCommand` + `tools.callCommand` (inherited from Gemini CLI): a
  shell command prints function declarations; the call command "must take function `name` … as first command
  line argument … read function arguments as JSON on `stdin` … return function output as JSON on `stdout`".
  A Babashka script can implement both ends. No in-process plugin API in the Pi/OpenCode sense; SDK-registered
  function hooks exist for embedders.
- **Skills**: `SKILL.md` directories in `.qwen/skills/` and `~/.qwen/skills/`, also `.agents/skills/` and
  `~/.agents/skills/`; model-invoked via the `skill` tool or `/<skill-name>`.
- **Extensions**: `qwen extensions install <git-url|path|npm|marketplace>`; "Extensions and plugins from Gemini
  CLI Extensions Gallery, Claude Code Marketplace, Qoder, and the portable Agent Plugins v1 format can be
  directly installed into Qwen Code" — i.e. **a Claude Code plugin is installable as-is**.
- **MCP**: `mcpServers` in `settings.json` or project `.mcp.json`; `qwen mcp add [--scope user] [--transport
  http] <name> <command-or-url>`; tool names `mcp__<server>__<tool>`; deferred by default (4.3).
- **Context files**: `QWEN.md` (`~/.qwen/QWEN.md`, project root); "If your repository already has an
  `AGENTS.md` file for other AI tools, Qwen reads that too."
- **Subagents**: the `agent` tool with built-in and custom agent definitions.

### 4.6 Headless mode

`docs/users/features/headless.md`:

| Need | Flag |
|---|---|
| One-shot | `qwen -p "<prompt>"` (or stdin) |
| Output | `--output-format text\|json\|stream-json` (+ `--include-partial-messages`); `--input-format stream-json` for SDK-style bidirectional use |
| Auto-approve | `--yolo` / `-y`, or `--approval-mode plan\|default\|auto-edit\|auto\|yolo` ("`--yolo` does not enable a sandbox") |
| Budgets | `--max-session-turns N` (exit 53), `--max-tool-calls N`, `--max-wall-time 10m` (exit 55) |
| Prompt | `--system-prompt`, `--append-system-prompt`; `QWEN_SYSTEM_MD` to replace the base prompt from a file |
| Tools | `--exclude-tools a,b`, `--core-tools`, `--allowed-tools`, `--allowed-mcp-server-names` |
| Clean room | `--safe-mode` / `--bare` (no context files, hooks, extensions, skills, MCP) |

`--output-format json` prints one JSON array: a `system`/`session_start` message, `assistant` messages (with
`message.usage`), and a final `{"type":"result","subtype":"success","is_error":false,"duration_ms":…,
"result":"…","usage":{…}}` (successful runs also carry `stats`). `stream-json` emits the same objects as
NDJSON. Caveat from the docs: after the result is written "the CLI normally waits for tracked extraction,
dreaming, and scheduled skill-review tasks before finishing", so a process may linger; totals "do not guarantee
complete token or API accounting".

```bash
npm install -g @qwen-code/qwen-code@latest          # Node >= 22
cd "$WORKDIR"
OPENAI_API_KEY="$API_KEY" OPENAI_BASE_URL="$BASE_URL" OPENAI_MODEL="$MODEL" \
  qwen -p "Fix the failing test in test/foo_test.clj" \
       --yolo --output-format stream-json --max-session-turns 40 --max-wall-time 20m > events.jsonl
jq -c 'select(.type=="result") | {is_error, duration_ms, usage}' events.jsonl
```

For thinking control and the correct context window use the `modelProviders` entry from 4.2 instead of the
bare environment variables (recipe assembled from docs; not executed here).

### 4.7 Prompt overhead and assessment

- The main system prompt template in `core/prompts.ts` (sections "Using Your Tools", "Core Mandates", "Primary
  Workflows", "Operational Guidelines", sandbox note, "Final Reminder") spans roughly 16.8k characters of
  source including interpolation scaffolding, i.e. an estimated 3–4k tokens before tool schemas, plus 0.5–0.7k
  tokens of tool-call examples when a style applies. The docs acknowledge the problem for small contexts ("Tool
  schemas in small context windows": `--max-tool-calls 0` "does not remove tool schemas from the model
  request"; use `tools.eager` or `--exclude-tools`). Not measured on the wire.
- Assessment: the most complete **headless/benchmark** surface of all the harnesses (budgets with distinct exit
  codes, JSON result with usage, safe mode), Qwen-specific reasoning and tool-call handling, enforced
  read-before-edit, and a hook system that is wire-compatible in spirit with Claude Code's (`updatedInput`,
  `additionalContext`). Weaknesses for our purpose: heavy prompt, tool ids differ from Claude Code's so hook
  matchers are not portable verbatim, MCP tools hidden behind `tool_search` by default.

---

## 5. Aider

### 5.1 Identity and status

- Repo `github.com/Aider-AI/aider` (redirect from `paul-gauthier/aider`). HEAD of the default branch at clone
  time is `5dc9490b` dated **2026-05-22**, version string `0.86.3.dev`; PyPI `aider-chat` latest is **0.86.2
  (2026-02-12)**, the previous release 0.86.1 dates from 2025-08-13. `requires_python: >=3.10,<3.13`. So the
  project is alive but **slow-moving** compared with every other harness here; its model tables stop around
  mid-2025 models.
- Aider is a different paradigm: **no tool calling at all**. The model replies in text; aider parses edit
  blocks out of the reply and applies them. There is no MCP client, no plugin/hook API and no `AGENTS.md`
  handling (no occurrence of "mcp" in `aider/*.py` or `aider/coders/*.py`; conventions are loaded with
  `--read CONVENTIONS.md`). File selection is the user's job (`/add`, CLI args) assisted by the repo map.
  This makes it immune to tool-call-format failures and useless as a host for custom tools.

### 5.2 Edit formats

`--edit-format` values (`aider/coders/*_coder.py`; docs `aider/website/docs/more/edit-formats.md`):

| Format | Shape | Docs' stated use |
|---|---|---|
| `whole` | file path line, then a fenced block with the **entire** updated file | "the simplest possible editing format … can be slow and costly"; **default for unknown models** (`models.py`: `edit_format: str = "whole"`) |
| `diff` | path line, then fenced `<<<<<<< SEARCH` / `=======` / `>>>>>>> REPLACE` blocks | "efficient format, because the model only needs to return parts of the file which have changes" |
| `diff-fenced` | same, path inside the fence | "primarily used with the Gemini family of models, which often fail to conform to the fencing approach specified in the diff format" |
| `udiff` | simplified unified diff, `@@ ... @@` hunks without line numbers | "mainly used to the GPT-4 Turbo family of models, because it reduced their 'lazy coding' tendencies" |
| `editor-diff`, `editor-whole` (also `editor-diff-fenced`) | same syntax, "a simpler prompt that is more narrowly focused on just editing the file" | for the editor model in architect mode (`--editor-edit-format`) |
| `architect` | a reasoning model describes the change in prose; a second "editor" model turns it into edits | two-model mode |
| `patch` | Codex-style `*** Begin Patch` format (`patch_coder.py`) | undocumented in edit-formats.md |
| `udiff-simple`, `func`, `ask`, `context`, `help` | variants / non-editing modes | |

**SEARCH/REPLACE matching** (`coders/editblock_coder.py`, `replace_most_similar_chunk`): (1) exact line-sequence
match; (2) match "but for leading whitespace" (uniform indentation offset, re-applied to the replacement);
(3) retry after dropping a spurious leading blank line; (4) `...` elision handling (`try_dotdotdots`);
(5) an edit-distance fallback (`replace_closest_edit_distance`, `SequenceMatcher`) **exists but is dead code**
— the function `return`s just before it. If the named file fails, aider tries the block against every other
file in the chat.

**Failure feedback** sent back to the model (verbatim template):

```
# 1 SEARCH/REPLACE block failed to match!

## SearchReplaceNoExactMatch: This SEARCH block failed to exactly match lines in {path}
<<<<<<< SEARCH
{original}=======
{updated}>>>>>>> REPLACE

Did you mean to match some of these actual lines from {path}?
{fence}{did_you_mean}{fence}

Are you sure you need this SEARCH/REPLACE block?
The REPLACE lines are already in {path}!

The SEARCH section must exactly match an existing block of lines including all white space, comments, indentation, docstrings, etc

# The other N SEARCH/REPLACE blocks were applied successfully.
Don't re-send them.
Just reply with fixed versions of the blocks above that failed to match.
```

("Did you mean" uses `find_similar_lines` with `threshold=0.6`; the "already in" paragraph appears only when
the replacement text is present.) Up to `max_reflections = 3` automatic retries (`base_coder.py`).

**udiff application** is deliberately permissive (docs `unified-diffs.md`, "Be flexible when applying edits"):
normalise the hunk, apply with "relative leading white space", "Break a large hunk apart into an overlapping
sequence of smaller hunks", "Vary the size and offset of the 'context window'".

### 5.3 Published findings on edit formats (primary sources in the repo's website tree)

- *Function-call edits are worse than plain text* — `docs/benchmarks.md` (2023, GPT-3.5/4): "**Plain text edit
  formats worked best.**" and "**Function calls performed worse.** Using the new functions API for edits
  performed worse than the above whole file method, for all the models. GPT-3.5 especially produced inferior
  code and frequently mangled this output format."
- *Code in JSON* — `_posts/2024-08-14-code-in-json.md`: "LLMs produce lower quality code if they're asked to
  return it as part of a structured JSON response. This seems to be true for many top models, including those
  with specialized support for JSON. Benchmarks show that models struggle with syntax errors in the code they
  write, related to quoting and escaping it into JSON." This applies directly to every tool-calling harness in
  this report: an `edit`/`write` call carries Clojure source inside a JSON string, where `"` and `\` in the
  code must be escaped.
- *Unified diffs and laziness* — `docs/unified-diffs.md` ("Unified diffs make GPT-4 Turbo 3X less lazy",
  2023-12): on an 89-task refactoring benchmark "GPT-4 Turbo only scored 20% as a baseline using aider's
  existing 'SEARCH/REPLACE block' edit format. It outputs 'lazy comments' on 12 of the tasks"; "Aider's new
  unified diff edit format raised the score to 61%"; "It's worse to add a prompt that says the user is blind,
  has no hands, will tip $2000". Design rules stated there: **FAMILIAR** ("Choose an edit format that GPT is
  already familiar with"), **SIMPLE** ("avoids escaping, syntactic overhead and brittle specifiers like line
  numbers or line counts"), **HIGH LEVEL** (whole-function hunks; "Experiments without 'high level diff'
  prompting produce a 30-50% increase in editing errors"), **FLEXIBLE** ("Experiments where flexible patching
  is disabled show a 9X increase in editing errors"). Also: "GPT is terrible at working with source code line
  numbers."
- *Per-model format data for Qwen-class models* (YAML under `aider/website/_data/`; "well-formed" =
  `percent_cases_well_formed`, the share of tasks without edit-format errors):

  | Model (source file) | Format | Pass rate | Well-formed |
  |---|---|---|---|
  | Qwen2.5-Coder-32B-Instruct (`polyglot_leaderboard.yml`, 2024-12) | diff | 8.0% | 71.6% |
  | same | whole | 16.4% | 99.6% |
  | QwQ-32B (`polyglot_leaderboard.yml`, 2025-03) | diff | 20.9% | 67.6% |
  | Qwen3-32B, vLLM bf16, `/no_think` (`qwen3_leaderboard.yml`, 2025-04) | whole | 45.8% | 100% |
  | same | diff | 41.3% | 94.2% |
  | Qwen3 32B, OpenRouter, thinking on (2025-05) | diff | 40.0% | 83.6% |
  | Qwen3-235B-A22B, vLLM bf16, `/no_think` | whole / diff | 65.3% / 61.3% | 100% / 94.7% |
  | Qwen3-235B-A22B, llama.cpp Q5_K_M (unsloth), `/no_think` | whole | 59.1% | 100% |
  | Qwen2.5-Coder-32B, Ollama fp16 **with default 2k context** (`quant.yml`) | diff | 51.9% | 46.2% |
  | same, proper context | diff | 71.4% | 90.2% |

  Reading: for 32B-class open-weight models, `whole` consistently beats `diff` because 6–30% of tasks hit a
  malformed search/replace block; a silently truncated context window destroys format conformance. The
  troubleshooting page states it bluntly: "Most local models are just barely capable of working with aider, so
  editing errors are probably unavoidable" and "Above about 25k tokens of context, most models start to become
  distracted and become less likely to conform to their system prompt" (`docs/troubleshooting/edit-errors.md`).
  These numbers are for 2024–2025 models; nothing in the repo covers Qwen 3.5+/Qwen4.
- *Heuristic defaults* (`models.py`, `apply_generic_model_settings`): names containing `qwen`+`coder`+`2.5`+`32b`
  → `diff` + repo map; `qwq`+`32b` → `diff`, `reasoning_tag: think`, temperature 0.6, `top_p` 0.95;
  `qwen3`+`235b` → `diff`, `system_prompt_prefix = "/no_think"`, temperature 0.7,
  `{"top_p": 0.8, "top_k": 20, "min_p": 0.0}`. **Anything else falls through to `whole` with the repo map
  off** — which is what a `Qwen4-…-GGUF` id will get unless configured.

### 5.4 Repo map

- `aider/repomap.py`: tree-sitter extracts definition and reference tags per file; files are nodes of a graph,
  ranked with **`networkx` PageRank** using a personalisation vector that boosts files in the chat and
  identifiers mentioned in the conversation; the ranked tag list is rendered and binary-searched to fit the
  token budget (`map_tokens=1024` default, `--map-tokens`; multiplied by `map_mul_no_files=8` when no files are
  in the chat). Docs: "a graph ranking algorithm, computed on a graph …" (`docs/repomap.md`).
- **Clojure is supported**: `aider/queries/tree-sitter-language-pack/clojure-tags.scm` (there is no Clojure
  query in the older `tree-sitter-languages` directory) and `docs/languages.md` lists `.clj`, `.cljc`, `.cljs`,
  `.edn` with both "Repo map" and "Linter" ticked. The query is minimal:

  ```scheme
  (list_lit
    meta: _*
    . (sym_lit name: (sym_name) @ignore)
    . (sym_lit name: (sym_name) @name.definition.method)
    (#match? @ignore "^def.*"))

  (sym_lit name: (sym_name) @name.reference.call)
  ```

  i.e. the second symbol of any list whose head matches `^def.*` is a definition (covers `def`, `defn`,
  `defmacro`, `defmulti`, `defprotocol`, `deftest`, …; misses `ns` forms, `defmethod` dispatch values,
  protocol method bodies, and anything behind a custom non-`def*` macro), and **every symbol is a reference**
  (so locals, keywords-as-symbols and core functions all count as edges; namespace aliases are not resolved).
  Good enough for a ranked outline, weaker than clj-kondo analysis data for real cross-reference.

### 5.5 Lint and test loop

- "By default, aider will lint any files which it edits" (`--auto-lint` default True). The built-in linter
  (`aider/linter.py`, `basic_lint`) parses the file with tree-sitter and reports every `ERROR` or missing node,
  rendered with surrounding context — so for Clojure it **catches unbalanced delimiters out of the box** but
  nothing semantic. Python additionally gets `compile()` and flake8.
- `--lint-cmd "clojure: clj-kondo --lint"` (form `--lint "language: cmd"` in the docs) swaps in a real linter:
  "If there are linting errors, aider expects the command to print them on stdout/stderr and return a non-zero
  exit code." `--test-cmd <cmd>` + `--auto-test` (default False) run tests after each edit and feed failures
  back. Both loops are bounded by `max_reflections = 3`. Interactive mode asks "Attempt to fix lint errors?";
  `--yes-always` answers yes.
- This is the cleanest published implementation of "edit → lint → reflect" and the model for what a
  `tool_result`/PostToolUse hook should do in the tool-calling harnesses.

### 5.6 Headless use against an OpenAI-compatible endpoint

```bash
python -m pip install aider-install && aider-install     # or: uv tool install --force --python python3.12 --with pip aider-chat@latest
cd "$WORKDIR"                                            #     or: pipx install aider-chat
cat > .aider.model.settings.yml <<'YAML'
- name: openai/$MODEL
  edit_format: diff            # or whole; benchmark both
  use_repo_map: true
  use_temperature: 0.7
  extra_params:
    max_tokens: 16384
    top_p: 0.8
YAML
cat > .aider.model.metadata.json <<'JSON'
{ "openai/$MODEL": { "max_tokens": 16384, "max_input_tokens": 102400, "max_output_tokens": 16384,
                     "input_cost_per_token": 0, "output_cost_per_token": 0,
                     "litellm_provider": "openai", "mode": "chat" } }
JSON
OPENAI_API_BASE="$BASE_URL" OPENAI_API_KEY="$API_KEY" \
aider --model "openai/$MODEL" --message "Fix the failing test in test/foo_test.clj" \
      --yes-always --no-stream --no-auto-commits --no-show-model-warnings --no-check-update --analytics-disable \
      --lint-cmd "clojure: clj-kondo --lint" --test-cmd "clojure -M:test" --auto-test \
      --llm-history-file .aider.llm.history src/foo.clj test/foo_test.clj
```

- "Aider takes a `--message` argument … It will do that one thing, apply the edits to the files and then exit"
  (`docs/scripting.md`); `--message-file` likewise. A Python API exists (`Coder.create(...).run("…")`), marked
  as not officially supported in the docs.
- **No machine-readable event stream.** Token counts are printed as text ("Tokens: … sent, … received");
  `--llm-history-file` logs raw prompts/completions. For a benchmark, parse stdout or take usage from the
  inference server's logs.
- The files to edit must be passed explicitly (or the model must ask for them, which `--yes-always` grants);
  there is no autonomous exploration by tool calls, so tasks that require discovery favour the agentic
  harnesses.
- Prompt overhead is small: `editblock_prompts.py` is 5.7 KB of Python source including few-shot examples
  (est. about 1.2k tokens), `wholefile_prompts.py` 1.9 KB; plus the repo map (1k tokens by default) and the
  full text of every file in the chat.

### 5.7 Assessment

Aider is the control condition for the research question "does tool-calling machinery help or hurt a small
model?": same model, no JSON, no tool schemas, edits as text, built-in syntax lint with reflection. Its own
data says the edit format choice changes outcomes by double-digit percentages for 32B-class models. It
cannot host a Clojure toolkit, but `--lint-cmd`/`--test-cmd` accept any CLI the toolkit ships.

---

## 6. ECA (Editor Code Assistant)

### 6.1 Identity

- Repo `github.com/editor-code-assistant/eca` (commit `c815a32a`, 2026-12-10), written in **Clojure**, shipped
  as a GraalVM native binary (and a JVM jar). `resources/ECA_VERSION`: **0.178.0**; the changelog is updated
  almost daily. Apache-2.0.
- Architecture: an editor-agnostic **server** speaking JSON-RPC over stdio (LSP-style `Content-Length` framing;
  `docs/protocol.md`, 113 KB), with thin clients: eca-emacs, eca-vscode, eca-nvim, eca-intellij, eca-desktop,
  eca-web (through the `eca/remote` module) and **eca-cli** (terminal client, see 6.6). CLI of the server itself
  (`src/eca/main.clj`): `eca server` ("Start eca as server, listening to stdin"), `eca read-chat` ("Stream chat
  history from the DB cache as JSONL"), flags `--config-file`, `--log-level`, `--verbose`, **`--module <PATH>`**
  ("Load the module at <PATH> … it reloads on save. Repeatable."), **`--repl`** ("Start an nREPL on ECA's module
  runtime").
- Install the server manually: `brew install editor-code-assistant/brew/eca`, `mise use -g eca`, an install
  script in the repo (`install`, modelled on Babashka's), or GitHub releases; the editor plugins and eca-cli
  download it automatically.

### 6.2 Tools

Native tools are prefixed `eca__` (prompt files in `resources/prompts/tools/*.md`, 18,951 chars in total;
definitions in `src/eca/modules/tools/*.clj`): `eca__read_file`, `eca__write_file`, `eca__edit_file`,
`eca__preview_file_change`, `eca__move_file`, `eca__directory_tree`, `eca__grep`, `eca__shell_command` (+
background jobs `bg_job`), `eca__git`, `eca__editor_diagnostics`, `eca__editor_definition`,
`eca__editor_references`, `eca__ask_user`, `eca__task`, `eca__skill`, `eca__fetch_rule`, `eca__spawn_agent`,
`eca__view_image`, `eca__search_tools`, `eca__compact_chat`.

**`eca__edit_file`** (`modules/tools/filesystem.clj`; matching in `filesystem/text_match.clj` and
`filesystem/smart_edit.clj`):

| Parameter | Description (verbatim) |
|---|---|
| `path` (required) | "The absolute file path to do the replace." |
| `original_content` (required) | "The exact content to find and replace" |
| `new_content` (required) | "The new content to replace the original content with" |
| `all_occurrences` | "Whether to replace all occurrences of the file or just the first one (default)" |

Prompt (`edit_file.md`, verbatim excerpts): "You must use your `eca__read_file` tool at least once in the
conversation before editing."; "`original_content` must be exact (including whitespace); include enough
surrounding context for a unique match."; "Requires exactly one match; otherwise it fails. Add context to
disambiguate, or set `all_occurrences` to true to update all matches."; "If the edit fails, you must reread the
file and call eca__edit_file again."

- **Four matching tiers** for single replacement (`apply-smart-edit` docstring): "1. Exact match … 2. Normalized
  match … 3. Flexible match (whitespace-agnostic) 4. Regex match (tokenized)". Normalised = CRLF→LF and trailing
  whitespace trimmed. Flexible = compare lines after `trim`, then re-indent the replacement with the matched
  block's indentation. Tokenised regex ("similar to Gemini CLI") splits the search text on whitespace and the
  delimiters `( ) : [ ] { } > < = , ;` and joins the quoted tokens with `\s*`. Every tier refuses ambiguity
  (`{:error :ambiguous}`). With `all_occurrences` only exact/normalised matching is used "for predictability".
  For Clojure this is a good fit: whitespace and line-break differences are forgiven, but **every delimiter
  token must still be present in order**, so a mis-counted paren fails instead of fuzzy-matching.
- Errors (verbatim): "Original content not found in %s"; "Ambiguous match - content appears %d times in %s.
  Provide more specific context to identify the exact location."; "File changed since it was read: %s. Re-read
  the file and retry the edit so we don't overwrite concurrent changes." Success: "Successfully replaced
  content in %s."
- Read-before-edit: prompt-only (no enforcement found in the handler; a `:file/before-access` event exists that
  modules can use to enforce one). Edits are serialised per path with a lock and an optimistic re-read.
- `eca__editor_diagnostics`: "Return the editor diagnostics (including LSP ones) for a file path or all
  workspaces. Useful to check for errors/warnings after a batch of file edits/changes." It is a **request to
  the connected editor client** (protocol "Editor diagnostics (↪)"), so it returns clojure-lsp findings when
  ECA runs inside Emacs/VS Code with a Clojure LSP, and nothing useful in a headless eca-cli run. It is
  pull-based: not appended to edit results automatically.

### 6.3 Extension surfaces (three levels)

**(a) Config-only custom tools** (`customTools`, `docs/config/tools.md`): shell command templates.

```json
{
  "customTools": {
    "clj-eval": {
      "description": "Evaluate Clojure code in the running nREPL and return the result.",
      "command": "clj-nrepl-eval {{code}}",
      "schema": { "properties": { "code": { "type": "string", "description": "Clojure code" } }, "required": ["code"] }
    }
  }
}
```

"Placeholders in the format `{{argument_name}}` within the `command` string will be replaced by the values
provided by the LLM." (How arguments are quoted for the shell was not verified here; multi-line code through a
command template deserves a test.)

**(b) Shell hooks** (`hooks`, `docs/config/hooks.md`): types `sessionStart`, `sessionEnd`, `chatStart`,
`chatEnd`, `chatStatusChanged`, `subagentStart`, `preRequest`, `postRequest`, `subagentPostRequest`,
`preToolCall`, `postToolCall`, `preCompact`, `postCompact`. JSON on stdin, JSON on stdout (exit 0) or stderr
with exit 2 to block.
- `preToolCall` honours **`updatedInput`** ("merged into the tool arguments (across hooks, later keys win)"),
  `approval` (`allow`/`ask`/`deny`), `additionalContext`.
- `postToolCall` honours **`replacedOutput`** ("replace the tool result") and **`additionalContext`**
  ("appended (wrapped as XML) to the tool result for the LLM"); `runOnError: true` to run on failures.
- Matchers use ECA tool names (`"matcher": "eca__shell_command"`).

**(c) Modules — in-process Clojure extensions run with SCI** (`docs/config/modules.md`): "All ECA features are
built-in modules … You can turn any module off, and write your own in Clojure. ECA runs them with SCI, a
Clojure interpreter, so there's nothing to build or install." Load locations: `eca server --module <path>`,
`modules.<id>.source` in config, **`.eca/modules/` in each workspace**, `~/.config/eca/modules/`, plugin
`modules/` folders.

```clojure
;; .eca/modules/clj_toolkit.clj  — sketch following docs/config/modules.md (not executed here)
(ns acme.clj-toolkit
  (:require [eca.api :as eca]
            [clojure.string :as str]))

(def module
  {:id :acme/clj
   :description "Clojure-aware edit guard and lint feedback."
   :tools {"eval" {:description "Evaluate Clojure code in the project nREPL."
                   :parameters {:type "object" :properties {"code" {:type "string"}} :required ["code"]}
                   :handler (fn [ctx {:strs [code]}]
                              ;; code goes on stdin, so no shell quoting of the model's text
                              (let [{:keys [exit out err]} (eca/shell! ctx "bb .eca/bin/nrepl-eval.clj" {:input code})]
                                (if (zero? exit) out (eca/error (str out err)))))}}
   :event-handlers
   {:tool/before-call {:match {:tool #{"eca__write_file" "eca__edit_file"}}
                       :handler (fn [_ctx {:keys [arguments]}]
                                  ;; return {:arguments repaired} to rewrite, or {:block "reason"} to refuse
                                  nil)}
    :tool/after-call  {:match {:tool #{"eca__write_file" "eca__edit_file"}}
                       :handler (fn [ctx {:keys [arguments]}]
                                  (let [{:keys [out exit]} (eca/shell! ctx (str "clj-kondo --lint " (pr-str (get arguments "path"))))]
                                    (when-not (zero? exit)
                                      {:additional-context (str "clj-kondo:\n" out)})))}}})
```

(`eca/shell!` per `src/eca/api.clj`: `(shell! ctx command)` / `(shell! ctx command {:cwd :env :input
:timeout-ms})`, returns `{:exit :out :err}`, default timeout 60 s. Event names, keys and accepted changes are
from the docs table. `.eca/bin/nrepl-eval.clj` is a placeholder for the toolkit's own script.)

- Tool definition keys: `:description`, `:parameters` (JSON Schema), `:handler (fn [ctx args])`,
  `:enabled-fn`, `:require-approval-fn`, `:normalize-arguments-fn`, **`:replaces`** ("A built-in tool it takes
  over, like `"eca__read_file"`"). Tool full name `<prefix>__<name>`.
- Events relevant to a toolkit (kind → accepted changes): `:tool/before-call` (transform → `:arguments`,
  `:approval`, `:block`, `:stop`, `:additional-context`); `:tool/after-call` (transform → `:result`,
  `:additional-context`, `:stop`); `:llm/before-request` (transform → the request's messages, `:instructions`,
  `:tools`: "This changes what the model sees, not the chat history"); `:chat/started` (→
  `:additional-context`); `:chat/before-request` (→ `:prompt`, `:additional-context`, `:block`);
  `:shell/before-exec` (→ `:command`, `:cwd`, `:env`); `:file/before-access` (→ `:block`);
  `:chat/before-compact`, `:chat/compact` (handle: replace compaction), `:chat/after-compact`;
  `:llm/request-failed` (handle: `{:retry true}`); `:models/resolve`; `:config/resolve`.
- `eca.api`: `config`, `state`, `chat`, `messages`, `chat-state`/`swap-chat-state!`, `send-prompt!`,
  `add-context!`, `checkpoint!`, `request-compaction!`, `notify!`, `confirm`, `tools`, `call-tool!`,
  `complete!` (LLM call from a module), `background!`, `shell!`, `http`, `error`; test helpers in
  `eca.api.test` (`mock-ctx`, `run-tool`, `run-event`). Inside SCI: `babashka.fs`, `cheshire.core`,
  `clojure.string/set/walk/edn`, basic Java interop — **not arbitrary JVM libraries**, so rewrite-clj or
  clj-kondo-as-a-library are unavailable in-process; shell out to `bb`/`clj-kondo` instead.
- Limits: "Event handlers of external modules time out after 10 seconds, unless they set `:timeout-ms`"; "A
  module that fails 5 times in a row is turned off for the session"; "Modules run with ECA's permissions. A
  workspace's modules load without asking".
- `eca/repl` module: "runs an nREPL inside ECA … Code evaluated there runs in the modules' SCI context" —
  module development is itself REPL-driven (`repl/install!`, `repl/trace!`).

**Also**: MCP (`mcpServers`; `mcpToolSearch` deferral "is off until you turn it on" — MCP tools are direct by
default, the right default for a small model); skills per agentskills.io in `.eca/skills/`, `.agents/skills/`,
`~/.config/eca/skills/`, `~/.agents/skills/`; `AGENTS.md` (module `eca/agents-md`: "the workspaces', their
parents' and the global one, in every chat"); path-scoped rules; custom commands (Markdown); custom agents and
subagents (Markdown/config); plugin marketplaces (`eca/plugins`) that can bundle modules.

### 6.4 Custom OpenAI-compatible provider

`~/.config/eca/config.json` or `<workspace>/.eca/config.json` (`docs/config/models.md`, "Custom providers"):

```json
{
  "providers": {
    "local": {
      "api": "openai-chat",
      "url": "${env:LOCAL_API_URL}",
      "key": "${env:LOCAL_API_KEY}",
      "fetchModels": false,
      "models": {
        "$MODEL": {
          "limit": { "context": 102400, "output": 16384 },
          "extraPayload": { "temperature": 0.7, "top_p": 0.8, "chat_template_kwargs": { "enable_thinking": false } }
        }
      }
    }
  },
  "defaultModel": "local/$MODEL",
  "chat": { "defaultTrust": true }
}
```

- `api`: `"openai-responses"`, `"openai-chat"`, or `"anthropic"`. "url and key will be searched as envs
  `<provider>_API_URL` and `<provider>_API_KEY`". `thinkTagStart`/`thinkTagEnd` (default `<think>`/`</think>`)
  parse inline reasoning for openai-chat; `reasoningHistory` (`all`/`turn`/`off`) controls replay;
  `extraPayload` is merged into the request body (the place for `chat_template_kwargs`); `variants` switch
  payloads (reasoning effort) at runtime.
- llama.cpp-specific care visible in the changelog: "Discover model context limit from llama.cpp/llama-swap
  `/models` `meta.n_ctx`/`n_ctx_train`, enabling usage limit and auto-compaction for local providers";
  "Fix context-overflow auto-recovery not triggering for llama.cpp's `llama-server`"; cursor context moved out
  of the system prompt "avoiding llama.cpp full prompt re-processing"; "Fix tool calls with invalid JSON
  arguments ending the turn silently …: the LLM now gets the error as the call's result and can retry";
  "Compaction prompt: weak models skip `compact_chat` far less".
- URL form: for `openai-chat` ECA appends `/chat/completions` ("so its `url` usually ends with `/v1`");
  override with `completionUrlRelativePath`. `defaultModel` is a top-level key (`introduction.md`). The docs
  carry a `llama.cpp` provider tab (`docs/config/models.md`) that uses `"api": "openai-responses"` with
  `"url": "http://localhost:1234/v1"` and `"models": {}` (models discovered); for a server where only
  `/v1/chat/completions` is trusted, `openai-chat` as above is the conservative choice. Also, "llama.cpp/llama-swap's `meta.n_ctx` /
  `meta.n_ctx_train`" limits reported by `/models` are "discovered and preferred over models.dev".

### 6.5 Approvals

Default: "Globally ECA allows its read-only builtin tools and asks for everything else" (`toolCall.approval`
with `byDefault: "ask"`). Trust mode "auto-accepts all tool calls in a chat (it never overrides `deny`)";
`"chat": {"defaultTrust": true}` makes new chats start trusted.

### 6.6 Headless: `eca-cli`

`github.com/editor-code-assistant/eca-cli` (README fetched 2026-12-11; not cloned): "a single self-contained
`eca-cli` binary, no Babashka or JVM needed" for Linux/macOS x86_64/arm64 (also `bb eca-cli.jar`); "This CLI
will auto download `eca` and manage the process."

```bash
bash <(curl -fsSL https://raw.githubusercontent.com/editor-code-assistant/eca-cli/main/install)
cd "$WORKDIR"       # with .eca/config.json as in 6.4
LOCAL_API_URL="$BASE_URL" LOCAL_API_KEY="$API_KEY" \
  eca-cli -p "Fix the failing test in test/foo_test.clj" \
          --model "local/$MODEL" --trust --ephemeral --output-format stream-json > events.jsonl
```

- "With `-p` (and whenever stdin or stdout isn't a terminal), eca-cli runs the prompt, prints the answer and
  exits". `--output-format text|json|stream-json`: "`json`: one result object (`chatId`, `result`, `isError`,
  `error`, `model`, `usage`, `durationMs`, `rejectedToolCalls`). `stream-json`: an `init` line, the server's
  chat events as they come (`{"type":"chat/contentReceived","params":…}`, see ECA's protocol), then the result".
- "`--trust` | Approve the tool calls that would ask. Without it, eca-cli rejects them". Exit codes `0`, `1`
  (turn failed), `2` (bad options), `130`. `--config-file` replaces global and project config.
- Alternatives: drive `eca server` directly over stdio JSON-RPC (`initialize` → `chat/prompt` → stream of
  `chat/contentReceived` notifications, approve with `chat/toolCallApprove`), or post-process a finished chat
  with `eca read-chat --workspace <path> --chat-id <id>` (JSONL).

### 6.7 Assessment

- For a **Clojure** toolkit ECA is the most natural host: the extension language is Clojure, the event model
  covers argument rewriting, result augmentation, request shaping, compaction and file-access gating, tools can
  replace built-ins, and development happens against a live nREPL. It is mature (0.178, daily releases), has a
  usable headless client with JSON usage output, and its own codebase is the largest open example of a
  Clojure coding agent (useful as reference code for nREPL, SCI and tool plumbing).
- Constraints: modules run in SCI (no arbitrary deps); LSP diagnostics come only from an attached editor;
  prompt overhead is mid-range (`code_agent.md` 3.7 KB plus up to 19 KB of tool descriptions before schemas,
  est. 4–6k tokens with all tools on; trim with `disabledTools`).

---

## 7. Claude Code

Closed-source; everything below is from the current documentation (fetched 2026-12-11 as markdown from
`https://code.claude.com/docs/en/<page>.md`; page names given per item) and the npm registry
(`@anthropic-ai/claude-code` 2.1.341, `engines.node >=22.0.0`). No source inspection is possible, so the
system prompt and tool schemas are **not measured** here.

### 7.1 Why it matters for a Clojure toolkit

Claude Code is the reference design that Qwen Code, Codex CLI and ECA have copied for hooks, skills and
plugins (§4.5, §6.3, §8.4). A toolkit that ships (a) a `SKILL.md` directory, (b) shell-command hooks reading
JSON on stdin and writing JSON on stdout and (c) an MCP server therefore reaches four harnesses with small
adapters. The hook wire format below is the de-facto common denominator.

### 7.2 Hooks (`hooks.md`)

- **Where**: `~/.claude/settings.json`, `.claude/settings.json`, `.claude/settings.local.json`, managed
  settings, a plugin's `hooks/hooks.json`, skill frontmatter, subagent frontmatter. Structure: event →
  matcher group → handlers:

  ```json
  {
    "hooks": {
      "PreToolUse": [
        { "matcher": "Edit|Write",
          "hooks": [ { "type": "command", "command": "${CLAUDE_PROJECT_DIR}/.claude/hooks/paren-repair.sh" } ] }
      ],
      "PostToolUse": [
        { "matcher": "Edit|Write",
          "hooks": [ { "type": "command", "command": "${CLAUDE_PROJECT_DIR}/.claude/hooks/clj-lint.sh" } ] }
      ]
    }
  }
  ```
- **Handler types** (five): `command` ("Your script receives the event's JSON input on stdin and communicates
  results back through exit codes and stdout"), `http`, `mcp_tool`, `prompt`, `agent`.
- **Events** (current list of headings): `SessionStart`, `Setup`, `InstructionsLoaded`, `UserPromptSubmit`,
  `UserPromptExpansion`, `PreSkillShellCommand`, `MessageDisplay`, `PreToolUse`, `PermissionRequest`,
  `PostToolUse`, `PostToolUseFailure`, `PostToolBatch`, `PermissionDenied`, `Notification`, `SubagentStart`,
  `SubagentStop`, `TaskCreated`, `TaskCompleted`, `Stop`, `StopFailure`, `Interrupt`, `TeammateIdle`,
  `ConfigChange`, `CwdChanged`, `DirectoryAdded`, `FileChanged`, `WorktreeCreate`, `WorktreeRemove`,
  `PreCompact`, `PostCompact`, `PreModelSwitch`, `PostModelSwitch`, `SessionEnd`, `Elicitation`,
  `ElicitationResult`.
- **PreToolUse** input: common fields plus `tool_name`, `tool_input`, `tool_use_id`; for file tools
  "`tool_input.file_path` is always absolute". Output (`hookSpecificOutput`): `permissionDecision`
  (`allow|deny|ask|defer`), `permissionDecisionReason`, **`updatedInput`** ("Modifies the tool's input
  parameters before execution. Replaces the entire input object, so include unchanged fields alongside
  modified ones"), `additionalContext` ("String added to Claude's context alongside the tool result").
  Precedence across hooks: "`deny` > `defer` > `ask` > `allow`".
- **PostToolUse** output: `decision: "block"` + `reason` ("adds the `reason` next to the tool result"),
  **`additionalContext`**, **`updatedToolOutput`** ("Replaces the tool's output with the provided value before
  it is sent to Claude. The value must match the tool's output shape"), `updatedMCPToolOutput` (MCP only;
  "Prefer `updatedToolOutput`"). Caveat: "`updatedToolOutput` only changes what Claude sees. The tool has
  already run".
- **Exit codes**: 0 = success (JSON on stdout applies); 2 = blocking error ("Your stderr is the reason"; for
  `PostToolUse`: "Shows stderr to Claude; the tool already ran"); other = non-blocking error.
- Limits: "A hook's `additionalContext`, `systemMessage`, and `initialUserMessage` strings, and its plain
  stdout, are capped at 10,000 characters"; matching hooks run in parallel; hooks also fire inside subagents.
- Context injection points: `SessionStart` (`additionalContext` "at the start of the conversation, before the
  first prompt"), `UserPromptSubmit` (plain stdout or `additionalContext`), `PostToolBatch`, `SubagentStart`,
  `Stop` (`additionalContext` keeps Claude working, e.g. "Please run the test suite before finishing").
- `FileChanged` fires for any on-disk change but "they have no decision control"; a `PostToolUse` hook matching
  `Edit|Write` does not see files rewritten through `Bash`.

Mapping to the Clojure use cases:

| Use case | Mechanism |
|---|---|
| Repair delimiters before a write | `PreToolUse` on `Edit\|Write` returning `updatedInput` with the repaired `content`/`new_string` (must echo `file_path` and the other fields). Existing implementation: `clj-paren-repair-claude-hook` ("PreToolUse hooks run before Write/Edit operations, fixing content before it's written"; `/workspace/vendor/clojure-mcp-light/README.md`) |
| Repair after the write | `PostToolUse` on `Edit\|Write` running a fixer on `tool_input.file_path`, then `additionalContext` describing what changed (same tool: "PostToolUse hooks run after Edit operations, fixing any issues introduced") |
| Append clj-kondo diagnostics | `PostToolUse` → `additionalContext` (or exit 2 with diagnostics on stderr) |
| Force a test/lint gate before finishing | `Stop` hook with `decision: "block"` or `additionalContext` |
| Inject REPL/project state | `SessionStart` / `UserPromptSubmit` `additionalContext` |

### 7.3 Built-in tools and the Edit tool (`tools-reference.md`, `hooks.md`)

Tool names seen in the docs: `Bash`, `PowerShell`, `Edit`, `Write`, `Read`, `Glob`, `Grep`, `Agent`,
`Workflow`, `WebFetch`, `WebSearch`, `AskUserQuestion`, `ExitPlanMode`, `NotebookEdit`, `LSP`, `Monitor`,
`ToolSearch`, task-tracking tools, `EnterWorktree`, `SendFeedback`, `EndConversation`. On macOS/Linux/WSL "the
default set leaves out `Glob` and `Grep`" (search goes through `Bash`).

Edit tool input (hooks reference): `file_path` (absolute), `old_string`, `new_string`, `replace_all`
(boolean, default `false`). Behaviour (quoted from "Edit tool behavior"):

- "The Edit tool performs exact string replacement."
- "**Read-before-edit**: Claude reads the file in the current conversation before editing it, and a read cut
  short with a `PARTIAL view` notice doesn't count. Claude Opus 4.6, Claude Haiku 4.5, and older models always
  require the read. Newer models can edit an unread file when reading it wouldn't need a permission prompt and
  the Read tool is available." Viewing with `cat`, `head`, `sed -n 'X,Yp'`, `grep`, `rg` … through Bash also
  counts.
- "**Match**: `old_string` must appear in the file exactly as written. A single character of whitespace or
  indentation difference is enough to miss."
- "**Uniqueness**: `old_string` must appear exactly once. When it appears more than once, Claude either
  supplies a longer string … or sets `replace_all: true`".
- Stale files: an edit still applies "when `old_string` matches the current content exactly and unambiguously".
- `Write`: full-content overwrite; older models must have read an existing file first ("a Write to an unread
  existing file fails with an error").
- No multi-edit tool is documented in the current tools reference (single replacement or `replace_all`).

So Claude Code sits at the strict end of the spectrum: exact match only, uniqueness enforced, read-before-edit
enforced by the harness (for an unrecognised model id the docs do not say which rule applies — test it).

**LSP**: "After each file edit, it automatically reports type errors and warnings so Claude can fix issues
without a separate build step", but "Claude Code keeps the tool inactive until you install a code intelligence
plugin for your language". The official list (`plugins/code-intelligence.md`) covers C/C++, C#, Go, Java,
Kotlin, Liquid, Lua, PHP, Python, Ruby, Rust, Swift, TypeScript/JavaScript — **no Clojure plugin**. A plugin
can declare its own server in `.lsp.json` / `lspServers` (`command`, `args`, `extensionToLanguage`,
`diagnostics` "Whether to push diagnostics into context after edits. Defaults to `true`"), so a Clojure plugin
could register `clojure-lsp` with `{".clj": "clojure", ".cljs": "clojurescript", ".cljc": "clojure", ".edn":
"clojure"}` (not tested here).

### 7.4 Skills, plugins, subagents, MCP, AGENTS.md

- **Skills** (`skills.md`): `SKILL.md` directories following "the Agent Skills open standard"
  (agentskills.io); locations `~/.claude/skills/<name>/SKILL.md`, `.claude/skills/<name>/SKILL.md`, nested
  `<subdir>/.claude/skills/…`, plugin `skills/`. Frontmatter: `name`, `description` (+ `when_to_use`; listing
  capped at 1,536 characters), `argument-hint`, `disable-model-invocation`, `user-invocable`, `allowed-tools`,
  `disallowed-tools`, `model`, `effort`, `context: fork`, `agent`, `hooks`, `paths` (glob-activated), `shell`.
  Dynamic context: "The `` !`<command>` `` syntax runs shell commands before the skill content is sent to
  Claude" (e.g. inject `clj-kondo` output or the nREPL port when the skill loads). `.claude/commands/*.md` is
  "the older format and still works".
- **Plugins** (`plugins-reference.md`): standard layout `.claude-plugin/plugin.json`, `skills/`, `commands/`,
  `agents/`, `hooks/hooks.json`, `.mcp.json`, `.lsp.json`, `monitors/monitors.json`, `output-styles/`,
  `workflows/`, `themes/`, and **`bin/`** ("Files here are on the Bash tool's `PATH` while the plugin is
  enabled, so Claude runs them as bare commands") — the natural place for Babashka CLIs such as a paren-repair
  or nREPL-eval command. Load for one session with `--plugin-dir <path>`.
- **Subagents** (`sub-agents.md`): Markdown files in `.claude/agents/` or `~/.claude/agents/` with frontmatter
  `name`, `description`, `tools`, `disallowedTools`, `model`, `permissionMode`, `maxTurns`, `skills` (preloaded
  in full), `mcpServers`, `hooks`, `memory`, `background`, `effort`, `isolation: worktree`, `initialPrompt`;
  or `--agents <json>` on the CLI.
- **MCP** (`mcp.md`): `.mcp.json` (`{"mcpServers": {"name": {"command": …, "args": […], "env": {…}}}}`),
  `claude mcp add …`, `--mcp-config <file-or-json>`, `--strict-mcp-config`. **Tool search is on by default**:
  "All MCP tools deferred and loaded on demand"; opt out with `ENABLE_TOOL_SEARCH=false` ("All MCP tools loaded
  upfront, no deferral") or per server `"alwaysLoad": true`. Behind `ANTHROPIC_BASE_URL` "Claude Code expects
  the gateway to forward `defer_loading` tool fields and `tool_reference` blocks" — a llama.cpp endpoint will
  not understand these, so disable tool search there.
- **Custom tools without MCP**: none in the CLI itself (tools are built-in, MCP, or — through the Agent SDK —
  in-process SDK tools). The lightweight alternative is a CLI on `PATH` (plugin `bin/`) plus a skill that
  documents it.
- **AGENTS.md** (`memory.md`): read natively since v2.1.277: with "An `AGENTS.md`, and no `CLAUDE.md` or
  `CLAUDE.local.md`" Claude reads `AGENTS.md`; if both exist, "Your `CLAUDE.md` files only" (unless CLAUDE.md
  imports it with `@AGENTS.md`).

### 7.5 Headless mode (`headless.md`, `cli-reference.md`, `permission-modes.md`)

- `claude -p "<prompt>"`; `--output-format text|json|stream-json` ("`json`: structured JSON with result,
  session ID, and metadata"; "`stream-json`: newline-delimited JSON for real-time streaming"; with `json`
  "the response payload includes `total_cost_usd` and a per-model cost breakdown"; metadata includes
  "session ID, usage, etc."); `--verbose`, `--include-partial-messages`, `--max-turns N` ("No limit by
  default"), `--max-budget-usd`, `--json-schema`, `--no-session-persistence`, `--model`, `--system-prompt[-file]`
  ("Replace the entire system prompt"), `--append-system-prompt[-file]`, `--tools "Bash,Edit,Read"` (restrict
  built-ins; `""` disables all), `--allowedTools`, `--disallowedTools`, `--settings <file-or-json>`,
  `--setting-sources`, `--mcp-config`, `--plugin-dir`, `--add-dir`. No `--cwd` flag is listed: run it from
  the working directory.
- `stream-json` starts with a `system/init` event ("reports session metadata including the model, tools, MCP
  servers, and loaded plugins") and ends with a result message (denials listed in `permission_denials`).
- **`--bare`**: "skip auto-discovery of your hooks and of skills, custom commands, subagents, MCP servers, auto
  memory, and CLAUDE.md"; "In bare mode Claude has access to the Bash, file read, and file edit tools";
  "**Hooks still don't run in bare mode** when you pass them with `--settings`, or in the `hooks/hooks.json` …
  of a plugin you load with a flag". Bare mode is the clean baseline arm; the toolkit arm must run without
  `--bare`. ("`--bare` … will become the default for `-p` in a future release".)
- **Permissions**: `--dangerously-skip-permissions` ≡ `--permission-mode bypassPermissions`, but "On Linux and
  macOS, Claude Code refuses to start in `bypassPermissions` mode when running as root or under `sudo`:
  `--dangerously-skip-permissions cannot be used with root/sudo privileges for security reasons`. The check is
  skipped automatically inside a recognized sandbox." For a root sandbox that is not recognised, use
  `--permission-mode dontAsk --allowedTools "Bash" "Read" "Edit" "Write"` (documented pattern: `claude -p "run
  the test suite" --permission-mode dontAsk --allowedTools "Bash(npm test)" "Read"`) or run as a non-root user.
- Install: `curl -fsSL https://claude.ai/install.sh | bash` (native binary; "4 GB+ RAM, x64 or ARM64"), or
  `npm install -g @anthropic-ai/claude-code@latest` ("requires Node.js 22 or later").

### 7.6 Running against a non-Anthropic endpoint

- Supported protocol (`llm-gateway-protocol.md`): "Anthropic Messages | `ANTHROPIC_BASE_URL` | `/v1/messages`,
  `/v1/messages/count_tokens` (optional)". "Inference requests post to `/v1/messages?beta=true`". "Token-counting
  endpoints are the only optional ones: when they're absent, Claude Code falls back to a character-based
  estimate". It also sends "a `HEAD /api/hello` connection-warming probe" that a gateway "can reject without
  breaking anything". Credential: `ANTHROPIC_AUTH_TOKEN` (Bearer) or `ANTHROPIC_API_KEY` (`x-api-key`).
- Official stance (`llm-gateway.md`): "Anthropic doesn't endorse, maintain, or audit third-party gateway
  products, and **doesn't support routing Claude Code to non-Claude models through any gateway**." So this is a
  works-if-it-works configuration.
- Server side: llama.cpp's server documents "Anthropic-compatible API Endpoints": `POST /v1/messages` ("While
  no strong claims of compatibility with the Anthropic API spec are made, in our experience it suffices to
  support many apps." "Tool use requires `--jinja` flag.") and `POST /v1/messages/count_tokens`
  (`tools/server/README.md`, master, fetched 2026-12-11). Whether the project's own endpoint/proxy exposes
  these paths must be probed locally (Appendix B).
- Knobs for an unrecognised model id: context window "assumes a 1M token context window by default since
  v2.1.323" → set `CLAUDE_CODE_MAX_CONTEXT_TOKENS` ("For an unrecognized ID that doesn't start with `claude-`
  and has no `[1m]` suffix, the variable takes effect on its own"); `CLAUDE_CODE_MAX_OUTPUT_TOKENS` ("the
  default is 32000" for unresolvable ids); `CLAUDE_CODE_DISABLE_EXPERIMENTAL_BETAS=1` ("strip pre-release
  `anthropic-beta` request headers, the body fields that pair with them, and beta tool-schema fields such as
  `defer_loading`"); `ENABLE_TOOL_SEARCH=false`; `MAX_THINKING_TOKENS=0` ("On third-party providers, `0` omits
  the `thinking` parameter"); `ANTHROPIC_MODEL` / `--model`; `ANTHROPIC_DEFAULT_HAIKU_MODEL` for background
  calls (with `ANTHROPIC_AUTH_TOKEN` the background model is "the main model" anyway);
  `CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1`; `DISABLE_PROMPT_CACHING=1`; `CLAUDE_CODE_ATTRIBUTION_HEADER=0`.
  On the Anthropic Messages format Claude Code sends, for an unrecognised id, "Everything current Claude models
  accept on the Claude API, including adaptive reasoning, effort, and context management" — fields a llama.cpp
  server may ignore or reject (unverified; this is the main risk).

Minimal headless recipe (untested; placeholders):

```bash
cd "$WORKDIR"
ANTHROPIC_BASE_URL="$BASE_URL_WITHOUT_V1" ANTHROPIC_AUTH_TOKEN="$API_KEY" \
CLAUDE_CODE_MAX_CONTEXT_TOKENS=102400 CLAUDE_CODE_MAX_OUTPUT_TOKENS=16384 \
CLAUDE_CODE_DISABLE_EXPERIMENTAL_BETAS=1 ENABLE_TOOL_SEARCH=false MAX_THINKING_TOKENS=0 \
CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1 \
claude -p "$TASK" --model "$MODEL" --output-format stream-json --verbose --max-turns 40 \
  --permission-mode dontAsk --allowedTools "Bash" "Read" "Edit" "Write" > events.jsonl
```

### 7.7 Assessment

- Best-documented hook surface of all harnesses (argument rewrite, result replacement, context injection, stop
  gates, per-skill/per-subagent hooks) and the format three other harnesses mirror; a toolkit should treat the
  Claude Code hook JSON as its primary portable contract.
- As a host for a **local Qwen** it is the weakest fit: non-Claude models are explicitly unsupported, the
  system prompt and tool schemas are large and not user-measurable from source (replace with `--system-prompt`
  and trim with `--tools` if used at all), the client assumes Claude-specific request fields, and the root
  restriction on bypass mode complicates sandbox runs. Include it in a benchmark only as an optional arm after
  the `/v1/messages` probe succeeds.

---

## 8. Codex CLI (`openai/codex`)

Source: `/workspace/vendor/codex` at `a68d0012` (2026-12-11), Rust workspace `codex-rs/`; npm `@openai/codex`
0.177.1 (`engines.node >=16`; the package wraps a native binary). The repo's `docs/*.md` are mostly stubs that
point to `developers.openai.com/codex`, so the facts below come from source files (paths relative to
`codex-rs/`).

### 8.1 `apply_patch`: exact grammar

`core/assets/tools/apply_patch.lark` (verbatim, complete):

```lark
start: begin_patch hunk+ end_patch
begin_patch: "*** Begin Patch" LF
end_patch: "*** End Patch" LF?

hunk: add_hunk | delete_hunk | update_hunk
add_hunk: "*** Add File: " filename LF add_line+
delete_hunk: "*** Delete File: " filename LF
update_hunk: "*** Update File: " filename LF change_move? change?

filename: /(.+)/
add_line: "+" /(.*)/ LF -> line

change_move: "*** Move to: " filename LF
change: (change_context | change_line)+ eof_line?
change_context: ("@@" | "@@ " /(.+)/) LF
change_line: ("+" | "-" | " ") /(.*)/ LF
eof_line: "*** End of File" LF

%import common.LF
```

The parser's doc comment (`apply-patch/src/parser.rs`) repeats this grammar, adds an optional
`*** Environment ID: ` line, and notes: "The parser below is a little more lenient than the explicit spec and
allows for leading/trailing whitespace around patch markers" (`PARSE_IN_STRICT_MODE: bool = false`; "the only
OpenAI model that knowingly requires lenient parsing is gpt-4.1 … we resign ourselves allowing lenient parsing
for all models").

Prose description given to models (`core/gpt_5_2_prompt.md`, section `## apply_patch`):

> Use the `apply_patch` tool to edit files. Your patch language is a stripped‑down, file‑oriented diff format
> designed to be easy to parse and safe to apply. … `*** Add File: <path>` - create a new file. Every following
> line is a + line (the initial contents). `*** Delete File: <path>` - remove an existing file. Nothing follows.
> `*** Update File: <path>` - patch an existing file in place (optionally with a rename).

```
*** Begin Patch
*** Add File: hello.txt
+Hello world
*** Update File: src/app.py
*** Move to: src/main.py
@@ def greet():
-print("Hi")
+print("Hello, world!")
*** Delete File: obsolete.txt
*** End Patch
```

Key properties: no line numbers; hunks are located by **context lines** (` ` prefix) and removed lines (`-`),
optionally scoped by an `@@ <header>` line (e.g. a class or function line); several files and several hunks
per patch (multi-edit and multi-file by construction); add/delete/rename in the same envelope.

**Matching** (`apply-patch/src/seek_sequence.rs`): "Matches are attempted with decreasing strictness: exact
match, then ignoring trailing whitespace, then ignoring leading and trailing whitespace", then a final pass
that normalises typographic Unicode punctuation (dashes, quotes, spaces) to ASCII; with the `*** End of File`
marker the search starts at the end of the file. There is no edit-distance fuzzing.

**Failure messages** (returned to the model): "The first line of the patch must be '*** Begin Patch'", "The
last line of the patch must be '*** End Patch'", `Failed to find context '{ctx_line}' in {path}`, `Failed to
find expected lines in {path}:\n{old lines}`; wrapped as `apply_patch verification failed: {error}`
(`apply-patch/src/parser.rs`, `file_update.rs`, `core/src/tools/handlers/apply_patch.rs`).
No read-before-edit enforcement exists (context matching is the safety mechanism).

**How the tool is exposed** (`core/src/tools/handlers/apply_patch_spec.rs`): only as a *freeform* (OpenAI
"custom") tool constrained by the Lark grammar — description "The `apply_patch` tool can be used to edit files.
This is a FREEFORM tool, so do not wrap the patch in JSON." (`ApplyPatchToolType` has the single variant
`Freeform`; the older JSON-function variant is gone). It is registered only `if
context.model_info.apply_patch_tool_type.is_some()` (`core/src/tools/spec_plan.rs`).

**Consequence for a local model**: for an unknown model slug Codex logs "Unknown model {slug} is used. This
will use fallback model metadata." and the fallback has `apply_patch_tool_type: None`, `shell_type:
UnifiedExec`, `context_window: Some(272_000)`, `truncation_policy: bytes(10_000)`
(`models-manager/src/model_info.rs`). The model then edits by calling `apply_patch` **as a shell command**
through `exec_command`, which the harness intercepts (`intercept_apply_patch` in
`core/src/tools/handlers/unified_exec/exec_command.rs` → `codex_apply_patch::maybe_parse_apply_patch`). The
fallback base instructions (`protocol/src/prompts/base_instructions/default.md`, 20,903 bytes ≈ 5.2k tokens
est.) say: "Use the `apply_patch` tool to edit files (NEVER try `applypatch` or `apply-patch`, only
`apply_patch`): {"command":["apply_patch","*** Begin Patch\\n*** Update File: path/to/file.py\\n@@ def
example():\\n- pass\\n+ return 123\\n*** End Patch"]}". Override metadata with `model_context_window`,
`model_instructions_file` or `model_catalog_json` in `config.toml` (`config/src/config_toml.rs`).

### 8.2 Tools for an unknown model

`exec_command` and `write_stdin` (unified exec), `update_plan`, `view_image`, MCP resource tools
(`list_mcp_resources`, `list_mcp_resource_templates`, `read_mcp_resource`), multi-agent tools (`spawn_agent`,
`send_input`, `wait_agent`, `close_agent`, … feature-dependent), `tool_search`, plus MCP tools
(`core/src/tools/handlers/*_spec.rs`). There are **no dedicated read/grep/edit tools**: reading and searching go
through the shell, editing through `apply_patch`. That keeps the schema small but makes everything depend on
shell-quoting competence — a known weak point for small models, and doubly so for Clojure code inside a
heredoc inside a JSON string.

### 8.3 Custom provider — Responses API only

`model-provider-info/src/lib.rs`: the `WireApi` enum has the single variant `Responses` ("The Responses API
exposed by OpenAI at `/v1/responses`"). Old configs fail with: "`wire_api = \"chat\"` is no longer
supported.\nHow to fix: set `wire_api = \"responses\"` in your provider config.\nMore info:
https://github.com/openai/codex/discussions/7782"; the `ollama-chat` provider id was removed likewise.
Built-in OSS providers: `ollama` (port 11434) and `lmstudio` (port 1234), selected with `--oss` /
`--local-provider`.

`~/.codex/config.toml` (field names from `ModelProviderInfo`: `name`, `base_url`, `env_key`,
`env_key_instructions`, `experimental_bearer_token`, `wire_api`, `query_params`, `http_headers`,
`env_http_headers`, …):

```toml
model = "$MODEL"
model_provider = "local"
model_context_window = 102400

[model_providers.local]
name = "Local llama.cpp"
base_url = "$BASE_URL"          # ends with /v1; Codex appends /responses
env_key = "LOCAL_API_KEY"
wire_api = "responses"
```

So Codex needs the server's **`POST /v1/responses`**. llama.cpp's server documents "`POST /v1/responses`:
OpenAI-compatible Responses API" (`tools/server/README.md`, master); whether a given proxy forwards that path
must be probed (Appendix B). Fidelity of llama.cpp's Responses emulation with Codex's tool-calling (function
tools, reasoning items, streaming events) is **unverified** here; the only outside data point found is
llama.cpp issue #19513 (§10.2), whose reporter ran Codex against llama.cpp's Responses API with a Qwen coder
model and got "about 10-20 successful tool calls" before a premature stop (February 2026, since fixed).

### 8.4 Hooks, MCP, skills, AGENTS.md

- **Hooks** (`hooks/src/lib.rs`, `hooks/src/schema.rs`, `hooks/src/engine/discovery.rs`): events
  `PreModelRequest`, `PostModelRequest`, `PreToolUse`, `PermissionRequest`, `PostToolUse`, `PreCompact`,
  `PostCompact`, `SessionStart`, `SessionEnd`, `UserPromptSubmit`, `SubagentStart`, `SubagentStop`, `Stop`,
  `Interrupt`. Declared in a config layer's `hooks.json` (e.g. `~/.codex/hooks.json`, project `.codex/`), in
  `[hooks]` of `config.toml`, or a plugin's `hooks/hooks.json`; same nesting as Claude Code (`"SessionStart":
  [{"hooks": [{"type": "command", "command": "echo hello"}]}]`). Wire format is Claude-compatible:
  `PreToolUse` → `hookSpecificOutput.{hookEventName, permissionDecision, permissionDecisionReason,
  updatedInput, additionalContext}`; `PostToolUse` → `{hookEventName, additionalContext,
  updatedMCPToolOutput}` (no `updatedToolOutput` for built-in tools in the schema). Tool names in hook input:
  shell tools are `Bash`; file edits are `apply_patch` and "`Write` and `Edit` are accepted as matcher aliases
  for compatibility with hook configurations that describe edits using Claude Code-style names"
  (`core/src/tools/hook_names.rs`). For `apply_patch` the hook sees `tool_input: {"command": "<patch text>"}`
  and may return `updatedInput` to rewrite the patch (`core/src/tools/handlers/apply_patch.rs`). Hooks require
  persisted trust unless `--dangerously-bypass-hook-trust` is passed.
- **MCP** (`config/src/mcp_types.rs`): `[mcp_servers.<name>]` with `command`, `args`, `env`, `env_vars`, `cwd`
  (stdio) or `url`, `bearer_token_env_var`, `http_headers` (streamable HTTP); `enabled`, `required` ("`codex
  exec` exits with an error if this MCP server fails to initialize"), `startup_timeout_sec`,
  `tool_timeout_sec`, `enabled_tools`, `disabled_tools`, `supports_parallel_tool_calls`,
  `tool_input_schema_max_bytes` ("Defaults to 5,000 bytes"), `omit_tools_from`.
- **Skills / plugins**: `SKILL.md` skills (`codex-rs/skills`, `$CODEX_HOME/skills`, bundled system skills under
  `skills/.system`); a migration crate imports other agents' assets into `.agents/skills`
  (`external-agent-migration/src/service.rs`). Plugins can bundle skills, hooks and MCP servers
  (`core-plugins`).
- **AGENTS.md** (`core/src/agents_md.rs`, module doc verbatim): "1. Determine the project root by walking
  upwards from the current working directory until a configured `project_root_markers` entry is found. When
  `project_root_markers` is unset, the default marker list is used (`.git`). If no marker is found, only the
  current working directory is considered. … 2. Collect every `AGENTS.md` found from the project root down to
  the current working directory (inclusive) and concatenate their contents in that order. 3. We do **not** walk
  past the project root." `AGENTS.override.md` is the "Preferred local override"; extra names via
  `project_doc_fallback_filenames`; budget `project_doc_max_bytes` default `32 * 1024`.

### 8.5 Headless: `codex exec`

Flags from `exec/src/cli.rs` and `utils/cli/src/shared_options.rs`: `codex exec [OPTIONS] [PROMPT]` (prompt
from argument or stdin; `-` forces stdin); `--json` ("Print events to stdout as JSONL");
`-o/--output-last-message <FILE>`; `--output-schema <FILE>`; `--skip-git-repo-check`; `--ephemeral`;
`--ignore-user-config`; `-m/--model`; `-p/--profile`; `-c key=value`; `-C/--cd <DIR>`; `--add-dir`;
`-s/--sandbox read-only|workspace-write|danger-full-access`; `--dangerously-bypass-approvals-and-sandbox`
(alias `--yolo`: "Skip all confirmation prompts and execute commands without sandboxing. EXTREMELY DANGEROUS.
Intended solely for running in environments that are externally sandboxed.").

JSONL event types (`exec/src/exec_events.rs`): `thread.started`, `turn.started`, `turn.completed`,
`turn.failed`, `item.started`, `item.updated`, `item.completed`, `error`. Item kinds include agent message,
reasoning, command execution, file change, MCP tool call, web search. `turn.completed` carries
`usage: {input_tokens, cached_input_tokens, cache_write_input_tokens, output_tokens, reasoning_output_tokens}`.

```bash
npm install -g @openai/codex            # or: brew install --cask codex (README.md)
export LOCAL_API_KEY="$API_KEY"
codex exec --json -C "$WORKDIR" -m "$MODEL" -c model_provider=local \
  --skip-git-repo-check --dangerously-bypass-approvals-and-sandbox "$TASK" > events.jsonl
```

### 8.6 Assessment

- The `apply_patch` envelope is the best-specified diff format among the harnesses (a published grammar,
  lenient parser, three whitespace tiers), and its lessons transfer: context-anchored hunks, no line numbers,
  multi-file patches, an explicit `*** End of File` anchor.
- As a host for a local Qwen it is constrained: Responses API only, no grammar-constrained freeform tool for
  unknown models (patch text travels inside a shell command), a 5k-token prompt written for GPT-5-class
  models, and everything through the shell. Use it in a benchmark only if `/v1/responses` works end-to-end.
- Hook compatibility with Claude Code (same JSON, `Edit`/`Write` aliases) means a Claude-style hook script is
  reusable, but it must understand the patch envelope rather than `old_string`/`new_string`.

---

## 9. Other harnesses — design ideas worth borrowing

Sources: blobless shallow clones under `/workspace/vendor/` (commits in Appendix A), read with `git show`.

**mini-swe-agent** (`SWE-agent/mini-swe-agent`, v2.4.6, Python ≥3.10). README: "**Does not have any tools
other than bash** — it doesn't even need to use the tool-calling interface of the LMs", "**Has a completely
linear history**", "**Executes actions with `subprocess.run`** — every action is completely independent (as
opposed to keeping a stateful shell session running)"; it "Scores >74% on the SWE-bench verified benchmark"
with frontier models. Editing is taught by example in the prompt (`config/mini.yaml`): `cat <<'EOF' >
newfile.py`, `sed -i 's/old_string/new_string/g' filename.py`, viewing with `nl -ba filename.py | sed -n
'10,20p'`. Observations are JSON with head/tail truncation ("output_head" 5,000 chars, "output_tail" 5,000
chars, "elided_chars"). Two model interfaces exist: a single `bash` tool call, or a text-based variant
(`mini_textbased.yaml`, `litellm_textbased_model.py`) that needs no tool-calling support at all. Headless:
`mini -m <model> -t "<task>" -y --exit-immediately -o run.traj.json -c <config.yaml>`; local endpoints through
LiteLLM `model_kwargs: {custom_llm_provider: "openai", api_base: …}` (`docs/models/local_models.md`); the
trajectory JSON's summary block records `model_stats.api_calls` and `instance_cost` (no token totals). Ideas: (1) the cheapest possible
baseline arm for a benchmark — if a Clojure toolkit cannot beat bash + `sed` + a paren-repair CLI on `PATH`,
the tooling is not paying for itself; (2) stateless command execution removes a whole class of shell-session
bugs; (3) text-protocol actions sidestep server-side tool-call parsing problems entirely (§10.2).

**SWE-agent** (`SWE-agent/SWE-agent`, v1.1.0; README: mini-swe-agent "has superseded SWE-agent … Our general
recommendation is to use mini-SWE-agent instead of SWE-agent going forward"). Its lasting contribution is the
Agent-Computer Interface with **lint-gated editing**. `tools/windowed_edit_linting/bin/edit` runs the linter
before and after an edit, keeps only *new* errors in the edited window, and on failure **reverts the file**
and prints (verbatim template): "Your proposed edit has introduced new syntax error(s). Please read this error
message carefully and then retry editing the file. ERRORS: {errors} This is how your edit would have looked if
applied … {window_applied} … This is the original code before your edit … {window_original} … Your changes
have NOT been applied. Please fix your edit command and try again. DO NOT re-run the same failed edit command.
Running it again will lead to the same error." The lint command is deliberately narrow — `flake8 --isolated
--select=F821,F822,F831,E111,E112,E113,E999,E902` (undefined names, indentation, syntax errors;
`tools/windowed/lib/flake8_utils.py`) and overridable through a `LINT_COMMAND` registry key. The paper
(arXiv:2405.15793) reports the lint gate as worth 3 points on SWE-bench Lite with GPT-4 Turbo (18.0% vs 15.0%
without linting; figures as summarised in `04-research-literature.md`). Other ACI elements: a windowed file
viewer (`open`, `goto`, `scroll_up/down`; `WINDOW: 100` lines in `config/sweagent_0_7/07.yaml`), summarised
search (`find_file`, `search_dir`, `search_file`), and — the bundle the current `config/default.yaml` actually
loads — the Anthropic-style `str_replace_editor` (`view`, `create`, `str_replace`,
`insert`, `undo_edit`; "The `old_str` parameter should match EXACTLY one or more consecutive lines … If the
`old_str` parameter is not unique in the file, the replacement will not be performed"). The transferable
recipe for Clojure: gate on **syntax-level** errors only (unbalanced delimiters, unreadable forms, unresolved
symbols), compare against the pre-edit baseline so pre-existing warnings do not block, reject **and revert**,
show both versions, and tell the model not to resend the same edit.

**smolagents** (`huggingface/smolagents`, 1.27.0.dev0). `CodeAgent` "writes its actions in code (as opposed to
'agents being used to write code')"; README: "Writing actions as code snippets is demonstrated to work better
than the current industry practice of letting the LLM output a dictionary of the tools it wants to call: uses
30% fewer steps (thus 30% fewer LLM calls) and reaches higher performance on difficult benchmarks" (citing
arXiv:2402.01030 and 2411.01747); a JSON `ToolCallingAgent` is also provided. It is a library, not a coding
harness. The idea matters here in a specific form: Pi, OpenCode V2 and Qwen Code now ship a "code mode" where
tools are called from model-written JavaScript, and a Clojure-native equivalent already exists — the nREPL. An
`eval` tool whose action language is Clojure is code-as-action for free, and avoids the "code inside JSON
string" degradation Aider measured (§5.3).

**goose** (`aaif-goose/goose`, formerly `block/goose`; v1.63.0, Rust). The built-in `developer` extension
exposes five tools: `write`, `edit`, `shell`, `tree`, `read_image` (reading goes through the shell). `edit`
takes `path`, `before`, `after`; exact, unique match
(`crates/goose/src/agents/platform_extensions/developer/edit.rs`). Its failure messages are the most helpful of
the plain exact-match tools: "No match found for the specified text." + "Did you mean:" (a block located by
first-line similarity) + "File preview:"; and for ambiguity "Found {n} matches. Please provide more context to
identify a unique match:" followed by the first two matches with line numbers. Extensions are MCP servers
(`--with-extension "<cmd>"`, `--with-builtin developer`). For local models goose documents an experimental
**tool shim** (`GOOSE_TOOLSHIM=true`): "Some language models don't natively support tool/function calling, or
intermittently output tool calls as plaintext … The tool shim detects these text-based tool call formats and
converts them into proper tool calls"; "Most locally-hosted models and some cloud models that weren't
fine-tuned for structured tool calling will need the shim" — it uses a second "interpreter model". Headless:
`goose run -t "<task>" --no-session --output-format json|stream-json --max-turns N` with `GOOSE_PROVIDER=openai`,
`GOOSE_MODEL`, `OPENAI_HOST` (root URL) + `OPENAI_BASE_PATH` (default `v1/chat/completions`), `GOOSE_MODE=auto`.

**crush** (`charmbracelet/crush`, npm `@charmland/crush` 1.0.0, Go). `edit` = `file_path`, `old_string`, `new_string`, `replace_all`; `multiedit` = `file_path`,
`edits[]` applied sequentially. Three design points: (1) **read-before-edit is enforced** with a file tracker
— "you must read the file before editing it. Use the View tool first" and "file %s has been modified since it
was last read (mod time: …, last read: …)"; (2) a whitespace-tolerant fallback that operates on whole lines and
**re-indents `new_string` to the file's style**, announced to the model ("Note: old_string did not match
exactly. The edit was applied to whitespace-equivalent text in the file and new_string was re-indented to
match the file's style. Verify …"); (3) **LSP diagnostics are appended to every edit result**
(`notifyLSPs` → `getDiagnostics` in `internal/agent/tools/edit.go`), and there are LSP action tools
(`lsp_definition`, `lsp_rename`, `lsp_replace_symbol`, `lsp_symbols`, `lsp_call_hierarchy`). Hooks use
Claude-style event names (`PreToolUse` "can allow, deny, halt, rewrite the input, or add context";
`PostToolUse` "can replace the output, add context, or halt"; `internal/hooks/events.go`). Providers:
`"type": "openai-compat"`, `base_url`, `api_key`, `models[]`, `extra_body` in `crush.json`. Headless: `crush
run "<prompt>" -c <cwd> -y` (`-yy` also allows commands flagged dangerous). No Clojure-specific LSP default
was found under `internal/`.

**Cline / Roo Code / Kilo Code.** *Cline* (`cline/cline`; CLI `npm i -g cline`, `@cline/cli` 3.0.76, Node ≥22)
has been rebuilt around an SDK with a headless CLI (`cline --json "…"` streams NDJSON; `--yolo` "is the
default for one-shot and piped runs"). The historic `replace_in_file` SEARCH/REPLACE tool is no longer among the SDK tool definitions (the name
only appears in the VS Code app's legacy/translation code and the changelog); the SDK tools are `read_files`, `search_codebase`, `run_commands`,
`fetch_web_content`, `editor` (`path`, `old_text`, `new_text`, `insert_line`; exact single-occurrence
replacement with "No replacement performed: text not found in {path}." / "… multiple occurrences of text
found in {path}."), `apply_patch` (Codex grammar), `skills`, `ask_question`, `submit_and_exit`. Tool choice is
**routed by model id**: rules `openai-native-use-apply-patch` and `codex-and-gpt-use-apply-patch`
(`modelIdIncludes: ["codex", "gpt"]`) enable `apply_patch` and disable `editor`
(`sdk/packages/core/src/extensions/tools/model-tool-routing.ts`) — the same per-model edit-format idea as
Aider's model settings, OpenCode's `usePatch` and Codex's `apply_patch_tool_type`. *Roo Code*
(`RooCodeInc/Roo-Code`, version 3.53.0 at HEAD, last commit 2026-05-15): the README states "The Roo Code Extension was shut down on May
15th" [2026] and points to the community fork ZooCode and to Cline. Its `apply_diff`
(`src/core/diff/strategies/multi-search-replace.ts`) remains the reference for *hinted fuzzy* matching:
SEARCH/REPLACE blocks with a required `:start_line:` hint, a "middle-out" Levenshtein search around that line
(`BUFFER_LINES = 40`), a similarity threshold that defaults to exact (`fuzzyThreshold ?? 1.0`), and an error
that reports "No sufficiently similar match found … (N% similar, needs M%)" with "Best Match Found:". *Kilo
Code* (`Kilo-Org/kilocode`): "Kilo CLI is a fork of OpenCode" (`.opencode-version` = v1.18.26), so its edit
tool, plugin hooks and LSP behaviour are those of OpenCode V1 (§3).

---

## 10. Evidence on small/local-model tool calling, and prompt overhead

### 10.1 What the harnesses' own source says

Maintainers have added repair code for failure modes they evidently see often:

| Harness | Evidence in source/docs |
|---|---|
| Pi | `prepareEditArguments`: "Some models (Opus 4.6, GLM-5.1) send edits as a JSON string instead of an array. Others send a single edit object instead of a one-element edits array."; generic coercion of numeric/boolean strings and single values (§1.3) |
| OpenCode V2 | built-in plugin `opencode.tool.input.repair` (stringified JSON, numeric/boolean strings, `null` placeholders, `bash`→`shell` alias) (§3.3); V1 docs: "If tool calls aren't working, try increasing `num_ctx` in Ollama. Start around 16k - 32k." and "pick a loaded model with strong tool-calling support (for example, a Qwen-Coder or DeepSeek-Coder variant)" (`providers.mdx`) |
| Qwen Code | XML tool-call fallback parser and per-family few-shot examples via `QWEN_CODE_TOOL_CALL_STYLE` (§4.4) |
| Codex | lenient patch parsing for all models because one model needed it (§8.1) |
| goose | tool shim: "Most locally-hosted models … will need the shim" (§9) |
| Psi | textual tool-call recovery (§2.4) |
| ECA | llama.cpp-specific fixes in the changelog (§6.4) |
| llama.cpp | `docs/function-calling.md`: native handlers exist for "Hermes 2/3, Qwen 2.5", "Qwen 2.5 Coder" etc.; otherwise "Generic tool call is supported when the template isn't recognized by native format handlers (you'll see `Chat format: Generic` in the logs)" and "Generic support may consume more tokens and be less efficient than a model's native format"; "Multiple/parallel tool calling is supported on some models but disabled by default" |

### 10.2 Issue-tracker evidence (Qwen-family models on llama.cpp, 2026)

Titles and quotes from the GitHub API (`api.github.com/repos/ggml-org/llama.cpp/issues/<n>`, fetched
2026-12-11). All are closed, i.e. fixed in later builds — the point is the *kind* of failure and how
build-dependent it is.

| Issue | Harness | Failure (quoted) |
|---|---|---|
| #19382 (2026-02) "Qwen3-Coder-Next produces invalid JSON tool calls" | OpenCode 1.1.51 | "Any opencode prompt that leads to writing a file will cause the JSON output to be broken at the same place, it always writes a duplicate \"filePath\" field and messes up the syntax" → `Invalid input for tool write: JSON parsing failed` |
| #20164 (2026-03) "Tool calling may repeatedly fail under long context when a tool has multiple optional parameters (Qwen3.5-35B, Qwen3-Coder-Next)" | OpenCode `read`; a commenter saw the same in Qwen Code | "it repeatedly calls the same tool - the call is almost correct, but one optional parameter is missing"; "starts to become noticeable at around 30k tokens of context"; "when I changed the `offset` parameter from optional to required, the problem disappeared entirely" (closed as completed via #20171, 2026-03-06) |
| #20837 (2026-03 → 2026-11, 60 comments) "Qwen3.5 9B often prints tool calls in XML and stops when thinking is enabled - tool calls inside thinking block" | Zed agent | tool call emitted inside the reasoning block and never parsed |
| #20809 (2026-03) "llama.cpp b8429: Qwen3-Instruct-2507 tool calling broken by false thinking detection" | — | build regression |
| #19513 (2026-02) "Qwen3-Coder-Next generates prematurely EOS instead of tool call" | **Codex via the Responses API** | "after about 10-20 successful tool calls … the agent turn ends prematurely (because it encountered the EOS token and no tool call was generated)" |
| #19872 (2026-02) "Qwen 3.5 'Template supports tool calls but does not natively describe tools.'" | — | chat-template/handler mismatch |

Implications for this project:

- **The inference build is an experimental variable.** Record the llama.cpp commit, chat template, quantisation
  and sampler settings with every benchmark run, and re-run a tool-calling smoke test after each server
  upgrade.
- **Thinking mode interacts with tool-call parsing.** Decide per harness whether `enable_thinking` is on
  (`thinkingFormat: "qwen-chat-template"` in Pi, `capabilities.reasoning.profile: "qwen-chat-template"` in
  Qwen Code, `chat_template_kwargs` elsewhere) and keep it identical across arms.
- **Tool schemas should be small, with few optional parameters.** #20164 is direct evidence that optional
  parameters degrade a 35B Qwen at long context; a Clojure toolkit should prefer 2–4 required parameters per
  tool and a handful of tools.
- #19513 shows Codex + llama.cpp `/v1/responses` did work for tens of tool calls in early 2026, so the Codex
  arm is feasible in principle (§8.3).

### 10.3 Published measurements

- **Aider leaderboards** (primary, large-N): for Qwen-class models the *whole-file* format is far more
  reliably well-formed than diff formats, and function-call (JSON) edit formats were worse than plain text
  (§5.3).
- **little-coder** (`github.com/itayinbarr/little-coder`, README fetched 2026-12-11; self-reported): a scaffold
  for small local models that is "**pi + 30-odd extensions + 30 skill markdown files + a Python benchmark
  harness**"; "the paper established that scaffold–model fit moves a 9.7 B model from 19 % to 45 % on Aider
  Polyglot" (Qwen3.5-9B via Ollama: "45.56 % mean of two runs; matched-model vanilla Aider baseline 19.11 %").
  Later rows, all on a 35B-A3B Qwen via llama.cpp: Aider Polyglot 78.67% (pre-pi Python version),
  Terminal-Bench-Core v0.1.1 40.0%, Terminal-Bench 2.0 "24.6 % ± 3.2", GAIA validation 40.00%. Mechanisms,
  each a Pi extension hooking `before_agent_start`, `context`, `before_provider_request`, `tool_call`,
  `tool_result`, `turn_end`, `session_compact`: `write-guard` ("Write refuses on existing files"),
  `read-guard-edit` ("Edit refuses until the file has been Read this session"), `read-guard` (trims a Read that
  would overflow the context), `skill-inject` ("per-turn tool-skill selection (error > recency > intent)"),
  `output-parser` ("repair malformed ```tool, <tool_call>, bare JSON"), `quality-monitor` ("empty /
  hallucinated / loop detection + correction follow-up"), `thinking-budget` ("cap thinking tokens per turn,
  retry with thinking off"), `tool-gating`, `turn-cap`. Its benchmark driver spawns `pi --mode rpc` from
  Python. This is the closest existing analogue of the planned work (minus Clojure) and shows the Pi extension
  API is sufficient for all of these interventions. Two operational notes from its troubleshooting section:
  per-turn injected blocks must not go into the system prompt because that invalidates llama.cpp's prompt
  cache ("your server re-read the full history"), and long autonomous runs can overflow context before Pi's
  compaction check runs.
- **Blog-level reports** (single runs, treat as anecdotes): a seven-model test of a Rust agent through Ollama
  found "Parameter count didn't predict success — qwen3:8b (8B) passed while qwen2.5-coder:14b (14B) failed",
  with failure modes *asking instead of editing*, *printing tool-call JSON as text*, *wrong `old_text`*, and
  *retry loops* ("repeated the exact same call 5+ times")
  (dev.to/kuroko1t/what-happens-when-local-llms-fail-at-tool-calling-testing-7-models-with-a-rust-coding-agent-cep);
  a stress test of a local 35B model via llama.cpp reports 25/25 on easy tasks and 0/54 on hard ones, where
  "The model didn't fail by doing the wrong thing; it failed by never converging" (top error `LOOP CAP`)
  (dev.to/quantamind/100-to-0-what-happened-when-i-stress-tested-a-local-35b-models-tool-calling-20a4).
- **SWE-agent**: lint-gated editing +3 points (§9). **CodeAct/smolagents**: code actions "30% fewer steps"
  (§9).

Recurring failure classes across these sources: (a) malformed or textual tool calls (server/template level);
(b) wrong or missing arguments, worse with optional parameters and long context; (c) edit `old_string`
mismatches; (d) loops — repeating the same failed call; (e) stopping early or asking instead of acting. A
toolkit can address (c) with better failure messages and structural addressing, (d) with loop detection and
"do not resend" messages, and (b) with small schemas; (a) belongs to the server and harness.

### 10.4 Prompt and tool-schema overhead (before the first user message)

Estimates are source-file sizes divided by 4 (chars/token) unless marked; none were measured on the wire.

| Harness | System prompt | Tool definitions | Notes |
|---|---|---|---|
| Pi 1.9.1 | ≈ 0.59k tokens | ≈ 0.74k (4 default tools) | total ≈ 1.3k (§1.4); little-coder reports ≈ 7k cold start with its extension set |
| Psi | not measured | not measured | prompt assembled at runtime; default `:lambda` mode compresses tool descriptions (§2.2) |
| OpenCode V2 2.5.1 | ≈ 0.27k | ≈ 1.6k | smallest among the full-featured harnesses (§3.8) |
| OpenCode V1 1.19.6 | ≈ 2.1k (`default.txt`) | up to ≈ 3.9k | ≈ 5–6k total (§3.8); Kilo CLI inherits this |
| Qwen Code 0.29.9 | ≈ 3–4k | + 0.5–0.7k examples, + schemas | §4.7 |
| Aider 0.86 | ≈ 1.2k (editblock) | none (no tools) | + repo map 1k tokens by default (off for unknown models) (§5.6) |
| ECA 0.178 | ≈ 0.9k (`code_agent.md`) | up to ≈ 4.7k | ≈ 4–6k with all tools (§6.7) |
| Codex 0.177 (unknown model) | ≈ 5.2k (`default.md`) | small (shell-centric) | §8.1 |
| Claude Code 2.1 | not measurable (closed) | not measurable | replaceable with `--system-prompt`; `--tools` trims schemas (§7.5) |
| mini-swe-agent 2.4.6 | ≈ 0.85k (`mini.yaml` system + instance templates, 3.4k chars) | one `bash` tool or none | §9 |

At the project's 102,400-token context window all of these fit, but prompt size still costs prefill time on
every uncached request and, per #20164 and Aider's "Above about 25k tokens of context, most models start to
become distracted" observation (§5.3), reliability degrades well before the window is full.

---

## 11. Recommendations

### 11.1 Where a portable Clojure toolkit should plug in

Build one core and several thin adapters; every adapter shells out to (or links) the same core so behaviour is
identical across harnesses and benchmark arms.

| Layer | What it is | Reaches | Effort |
|---|---|---|---|
| Core CLI | Babashka commands: check/repair delimiters of a file or stdin, lint with a pre-edit baseline (report only *new* findings), nREPL eval, structural form edit | everything, including Aider (`--lint-cmd`, `--test-cmd`) and mini-swe-agent (commands named in the prompt) | base |
| Pi extension | one TypeScript file: `tool_call` / `tool_result` handlers and optional replacement `edit`/`write` tools that call the core (§1.5 example) | Pi; and anything built on Pi (little-coder style launchers) | small |
| Claude-style hook script | one executable reading hook JSON on stdin (`tool_name`, `tool_input`) and printing `hookSpecificOutput` | Claude Code, Qwen Code, Codex; ECA and crush with field-name variants | small, plus a name map (below) |
| ECA module | Clojure (SCI) file in `.eca/modules/` with `:tool/before-call` / `:tool/after-call` handlers or `:replaces` tools | ECA (Emacs, VS Code, Vim, IntelliJ, eca-cli) | small; SCI limits dependencies, so shell out to `bb` for anything heavy |
| OpenCode plugin | TS file using `tool.execute.before/after` (V1) or `ctx.tool.hook` (V2) | OpenCode V1/V2, Kilo CLI (V1 fork) | small, but two API generations |
| MCP server | the added tools only (eval, structural edit, lint) — MCP cannot intercept built-in tools | all agentic harnesses except Psi/Aider | medium; configure direct exposure (C.2) |
| `SKILL.md` + `AGENTS.md` block | instructions for when to use the tools | all but Aider | trivial, but small models often fail to load skills on their own (§1.6) — keep the essentials in `AGENTS.md` |

Hook-script name map (the same script can serve three harnesses if it normalises these):

| Harness | Edit tool name → input fields | Write tool name → fields | Pre-hook rewrite | Post-hook feedback |
|---|---|---|---|---|
| Claude Code | `Edit` → `file_path`, `old_string`, `new_string`, `replace_all` | `Write` → `file_path`, `content` | `hookSpecificOutput.updatedInput` (whole object) | `additionalContext`, `updatedToolOutput`, or exit 2 + stderr |
| Qwen Code | `edit` → `file_path`, `old_string`, `new_string`, `replace_all` | `write_file` → `file_path`, `content` | `hookSpecificOutput.updatedInput` (whole object) | `additionalContext`; `decision: "block"` |
| Codex | `apply_patch` (matcher aliases `Edit`, `Write`) → `command` (the patch text) | same | `hookSpecificOutput.updatedInput` | `additionalContext` |

Because Codex delivers a patch envelope rather than old/new strings, the most portable hook is the **post**
hook: after any successful edit, check the files that changed on disk, repair or report, and return
`additionalContext`. That variant needs no knowledge of the edit tool's argument shape and also covers edits
made through the shell if it is additionally bound to the shell tool.

### 11.2 Benchmark arms (headless)

1. **Smoke test first** (Appendix B): confirm tool calling, streaming usage and the thinking switch on the
   actual endpoint, and note which of `/v1/chat/completions`, `/v1/responses`, `/v1/messages` are reachable.
2. **Primary pair**: Pi vanilla vs Pi + toolkit extension, with ablations (repair only, lint feedback only,
   eval tool, structural edit tool, read-before-edit guard, better edit-failure messages). Pi's JSON stream
   gives per-call tool errors and token usage, so edit-failure rate and tokens-to-solution can be measured
   directly.
3. **Second harnesses** to test portability of the effect: OpenCode (V2 for the small prompt and conservative
   edit tool, or V1 for its LSP feedback with clojure-lsp on `PATH`), Qwen Code (the vendor's own harness for
   this model family, with enforced read-before-edit), ECA (Clojure modules; closest to the Clojure
   community's editor workflows).
4. **Controls**: Aider `whole` and `diff` with `--lint-cmd "clojure: …"` (no tool calling at all) and
   mini-swe-agent (bash only). If the toolkit arms do not beat these, the tool layer is not earning its
   context cost.
5. **Optional**: Codex (`/v1/responses`) and Claude Code (`/v1/messages`) only if the probes succeed; treat
   failures there as protocol incompatibilities, not as model results.

Hold constant across arms: model file and quantisation, server build, sampler settings, thinking on/off,
declared context window, turn and wall-clock limits, and the task prompt. Disable harness features that phone
home or add nondeterminism (`PI_OFFLINE=1`, `--no-check-update`, `CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1`).

### 11.3 Policy decisions the toolkit must make (referenced from §1.5)

- **Validate the post-edit file, not the fragment.** An `edit`'s `newText`/`new_string` is a fragment and
  need not be balanced on its own, so repairing fragments (as in the §1.5 sketch) is unsound in general. Apply
  the edit in memory (or let it happen and inspect the file), parse the resulting file, and act on that.
- **Repair or reject?** Three options to benchmark: (i) *reject-revert-explain* (SWE-agent: the edit is not
  applied, both versions are shown, "DO NOT re-run the same failed edit command"); (ii) *repair-and-report*
  (clojure-mcp-light's hook: fix delimiters, tell the model); (iii) repair only when the fix is unambiguous,
  otherwise reject. Always tell the model what happened — silent rewrites make its picture of the file drift,
  which then breaks the next exact-match edit.
- **Report only new diagnostics**, syntax-level first (unreadable forms, unbalanced delimiters, unresolved
  symbols), following SWE-agent's baseline-diff design; cap the size of the appended text.
- **Keep schemas small**: a handful of tools, 2–4 required parameters each, no optional parameters unless
  necessary (#20164). Prefer extending the result of built-in `edit`/`write` over adding parallel edit tools
  the model must choose between; if a structural edit tool is added, consider *replacing* the built-in for
  Clojure files rather than offering both.
- **Do not fuzzy-match Lisp.** If a relaxed matcher is wanted, use whitespace-insensitive matching that still
  requires every delimiter token (ECA's tier 4) or form equality (Psi `edit-clj`); never similarity scores.
- **Make failures instructive**: nearest lines with line numbers (OpenCode V2, goose), occurrence locations for
  ambiguity (goose, `edit-clj`), and an explicit "do not resend the same call".
- **Injected context goes at the end, not into the system prompt**, to keep llama.cpp's prompt cache valid
  (little-coder's fix, §10.3).
- **Loop and stall guards** belong in the harness adapter (little-coder's `quality-monitor`, `turn-cap`):
  repeated identical tool calls and early "shall I proceed?" stops are among the most common small-model
  failures (§10.3).

### 11.4 Unverified items to settle by running

- All command lines and config snippets (nothing was executed).
- Whether the local endpoint exposes `/v1/responses` and `/v1/messages`, and how faithfully.
- Claude Code's behaviour with a non-Claude model id (request fields, read-before-edit rule, root restriction
  inside this sandbox).
- Psi's RPC parameter names and completion signal; Psi prompt size.
- Real token overheads (tokenizer counts from the server's `usage`, per harness, for an empty task).
- crush custom-tool support and JSON output; goose hook/skill surfaces (not investigated).

---

## Appendix A — Sources inspected

Full shallow clones (made by this investigation) under `/workspace/vendor/`:

| Directory | Repository | Commit (date) | Version |
|---|---|---|---|
| `pi` | github.com/earendil-works/pi | `df52288c` (2026-12-11) | 1.9.1 |
| `psi` | github.com/hugoduncan/psi | `b86d135b` (2026-11-30) | — |
| `opencode` | github.com/anomalyco/opencode (`dev`) | `34610ce6` (2026-12-11) | 2.5.1 |
| `opencode-v1` | same repo, tag `v1.19.6` | `f4e363c8` (2026-11-17) | 1.19.6 |
| `qwen-code` | github.com/QwenLM/qwen-code | `02af715b` (2026-12-11) | 0.29.9 |
| `aider` | github.com/Aider-AI/aider | `5dc9490b` (2026-05-22) | 0.86.3.dev (PyPI 0.86.2) |
| `eca` | github.com/editor-code-assistant/eca | `c815a32a` (2026-12-10) | 0.178.0 |
| `codex` | github.com/openai/codex | `a68d0012` (2026-12-11) | npm 0.177.1 |

Blobless, no-checkout clones (`git clone --depth 1 --filter=blob:none --no-checkout`; files read with
`git show HEAD:<path>`):

| Directory | Repository | Commit (date) | Version |
|---|---|---|---|
| `mini-swe-agent` | github.com/SWE-agent/mini-swe-agent | `04d809ce` (2026-09-03) | 2.4.6 |
| `SWE-agent` | github.com/SWE-agent/SWE-agent | `3ea751c0` (2026-07-16) | 1.1.0 |
| `smolagents` | github.com/huggingface/smolagents | `d4b50abb` (2026-12-09) | 1.27.0.dev0 |
| `goose` | github.com/aaif-goose/goose | `90c4ba60` (2026-12-11) | 1.63.0 |
| `crush` | github.com/charmbracelet/crush | `e833ada3` (2026-12-10) | npm 1.0.0 |
| `cline` | github.com/cline/cline | `271201e0` (2026-12-09) | CLI 3.0.76 |
| `Roo-Code` | github.com/RooCodeInc/Roo-Code | `b867ec91` (2026-05-15) | 3.53.0 (shut down) |
| `kilocode` | github.com/Kilo-Org/kilocode | `b6b344e9` (2026-12-10) | OpenCode fork (v1.18.26) |

Read but not cloned by this investigation: `/workspace/vendor/clojure-mcp-light/README.md` (already present).

Fetched documents (2026-12-11): Claude Code docs as markdown from `https://code.claude.com/docs/en/` — `hooks`,
`headless`, `llm-gateway`, `llm-gateway-connect`, `llm-gateway-protocol`, `settings`, `skills`, `plugins`,
`plugins-reference`, `plugins/code-intelligence`, `sub-agents`, `mcp`, `cli-reference`, `model-config`,
`tools-reference`, `permission-modes`, `memory`, `setup`, `permissions`, `env-vars`; llama.cpp
`tools/server/README.md` and `docs/function-calling.md` (raw.githubusercontent.com, `master`); `eca-cli`
README; `itayinbarr/little-coder` README; GitHub API issue records for ggml-org/llama.cpp #12279, #15012,
#19382, #19513, #19872, #20164, #20809, #20837; npm and PyPI registry metadata; two dev.to posts cited in
§10.3 (read through a summarising fetch tool, so their quotes are second-hand).

Redirects observed: `sst/opencode` → `anomalyco/opencode`; `badlogic/pi-mono` → `earendil-works/pi`;
`paul-gauthier/aider` → `Aider-AI/aider`; `block/goose` → `aaif-goose/goose`.

## Appendix B — Endpoint probes to run locally (placeholders; not run here)

```bash
# 1. model list and the id the server reports
curl -s "$BASE_URL/models" -H "Authorization: Bearer $API_KEY" | jq '.data[].id'

# 2. chat completions with one tool: expect choices[0].message.tool_calls, not XML/JSON in .content
curl -s "$BASE_URL/chat/completions" -H "Authorization: Bearer $API_KEY" -H "Content-Type: application/json" -d '{
  "model": "'"$MODEL"'", "max_tokens": 256,
  "chat_template_kwargs": {"enable_thinking": false},
  "messages": [{"role": "user", "content": "Read the file deps.edn using the tool."}],
  "tools": [{"type": "function", "function": {"name": "read", "description": "Read a file",
    "parameters": {"type": "object", "properties": {"path": {"type": "string"}}, "required": ["path"]}}}]
}' | jq '.choices[0].message, .usage'

# 3. streaming usage (needed for token accounting in Pi/OpenCode/Qwen Code)
#    add:  "stream": true, "stream_options": {"include_usage": true}   and check the final chunk for "usage"

# 4. Responses API (needed by Codex CLI)
curl -s -o /dev/null -w '%{http_code}\n' "$BASE_URL/responses" -H "Authorization: Bearer $API_KEY" \
  -H "Content-Type: application/json" -d '{"model": "'"$MODEL"'", "input": "ping", "max_output_tokens": 16}'

# 5. Anthropic Messages API (needed by Claude Code); note: no /v1 in ANTHROPIC_BASE_URL
curl -s -o /dev/null -w '%{http_code}\n' "${BASE_URL%/v1}/v1/messages" -H "x-api-key: $API_KEY" \
  -H "anthropic-version: 2023-06-01" -H "Content-Type: application/json" \
  -d '{"model": "'"$MODEL"'", "max_tokens": 16, "messages": [{"role": "user", "content": "ping"}]}'
```

Repeat probe 2 with `"enable_thinking": true` and with two tools plus an optional parameter; the llama.cpp
issues in §10.2 suggest those are the configurations that break first.
