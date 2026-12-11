## References

The sources below were retrieved on 2026-12-11 by the desk research for this report (reports 01–04 in `research/prior-art/`). Those reports record for each source what was read (source code at a stated commit, documentation, or a paper) and what could not be verified. The list contains only works that this report names and relies on; works it names only in passing are marked. URLs, repository names, versions, commit ids and licences are copied in the form in which the research reports give them, so some repositories appear without `https://` and some works only as a package coordinate or an `owner/repo` name; "licence not recorded" means that those reports state none. Notes in square brackets carry over caveats from the research reports. Grades are report 04's evidence grades (A: peer-reviewed, venue confirmed; B: preprint, workshop paper, vendor post, model card or leaderboard; C: anecdote or a sample too small to carry weight); report 04 read 115 of the 138 arXiv papers it cites from the abstract page only.

### Model and server

- **llama.cpp** — inference backend of the model server — https://github.com/ggml-org/llama.cpp/releases/tag/b13042 — read: upstream source and docs at tag `b13042` (commit `90a6562cd4bdf1b920af4e129f37ca3ef0347684`); the server runs Unsloth's prebuilt bundle `b13042-mix-4eb7550`, https://github.com/unslothai/llama.cpp/releases/tag/b13042-mix-4eb7550 — licence not recorded. [exact merged build source is not public]
- **Qwen4-35B-A3B** — base model of the experimental subject, published by Alibaba's Qwen team — https://huggingface.co/Qwen/Qwen4-35B-A3B — read: model card (updated 2026-12-07) and repository metadata — licence tag `apache-2.0`. [official scores are vendor-reported]
- **Qwen4-35B-A3B-GGUF** (`unsloth/Qwen4-35B-A3B-GGUF`) — the served quantized files of that model, quantization `UD-Q3_K_XL` — https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF — read: GGUF headers and repository metadata on 2026-12-11 (repository last modified 2026-12-09) — licence not recorded. [labelled Q3_K_M; averages about 4.31 bits per weight]
- **Unsloth and Unsloth Studio** — fine-tuning library and the Studio server that serves the model — https://github.com/unslothai/unsloth — read: Studio source on branch `main` on 2026-12-11 (the server reports version 2026.12.4, two releases older); guides https://unsloth.ai/docs/models/qwen4 (last updated 2026-12-08), https://unsloth.ai/docs/models/qwen4/train and https://unsloth.ai/docs/get-started/fine-tuning-for-beginners/unsloth-requirements — core package Apache 2.0, Studio UI AGPL-3.0. [Studio details need an empirical check]

### Clojure tooling for AI agents

- **ai-tools** (`nextdoc/ai-tools`) — Babashka tasks that run tests through nREPL with filtered stack traces — https://github.com/nextdoc/ai-tools — read: HEAD `9b9c869493a248629a318e79942df3370673ef02` (2026-07-13) — README says EPL-1.0 (no LICENSE file).
- **ast-grep** — syntax-tree search tool; Clojure is not among its built-in languages — https://ast-grep.github.io/reference/languages.html (fetched 2026-12-11) — read: MCP wrapper https://github.com/ast-grep/ast-grep-mcp at HEAD `51d5a23f` (2026-11-05), which is MIT — licence of ast-grep itself not recorded. [named in a quotation only; Clojure use unverified]
- **brepl** (`licht1stein/brepl`) — Babashka eval CLI with Claude Code and ECA hooks (balance, reload) — https://github.com/licht1stein/brepl — read: HEAD `c9e57a027a4ed4fbf10fe6209be3b47caf34e7a5` (2026-11-17), version 2.8.0 — MPL-2.0.
- **Calva Backseat Driver** (`BetterThanTomorrow/calva-backseat-driver`) — VS Code extension offering Clojure edit, eval and lint-delta tools to agents — https://github.com/BetterThanTomorrow/calva-backseat-driver — read: HEAD `6eb4ec46f0171a37f152658f1af8ec8e5ab49331` (2026-11-29), `package.json` version 0.0.51, latest tag v0.0.50; issue https://github.com/BetterThanTomorrow/calva-backseat-driver/issues/41 — MIT.
- **cclsp** (`@dazld/cclsp`) — generic LSP-to-MCP bridge; this fork adds `execute_command` — https://github.com/dazld/cclsp — read: HEAD `66d1767aad85ad301d9b85f17401e31b7c71bdb4` (2026-03-10), package version 0.8.2 — MIT.
- **cl-mcp** (`cl-ai-project/cl-mcp`) — Common Lisp MCP server with form-level edit tools — https://github.com/cl-ai-project/cl-mcp — read: HEAD `2bab96b8993a61b2525c6233648679dbd4dc47cb` (2026-12-10), version `4.0.0` — MIT.
- **Claude Code LSP plugins for clojure-lsp** — plugin manifests that register clojure-lsp in Claude Code — https://github.com/Bigsy/claude-clojure-lsp (v1.0.1), https://github.com/boostvolt/claude-code-lsps, https://github.com/hugoduncan/claude-marketplace — read: `3d26315` (2026-01-28), `351b4e0` (2026-03-10), `026a133` (2025-12-23) — MIT (boostvolt); none stated in the other two.
- **clj-native-agent** (`humorless/clj-native-agent`) — skill pack with one structural-replace script, `clj-replace.bb` — https://github.com/humorless/clj-native-agent — read: `b9e3e15` (2026-12-02), v2.1.0 — MIT.
- **clj-surgeon** (`realgenekim/clj-surgeon`) — Babashka CLI and experimental MCP server for structural Clojure edits — https://github.com/realgenekim/clj-surgeon — read: HEAD `9b9ad16` (2026-11-28) — MIT. [measurements self-reported; hosted frontier models only]
- **clojure-agent-starter** (`JoinIn-AI/clojure-agent-starter`) — `CLAUDE.md` with the "write first, then eval" rule, and hooks — https://github.com/JoinIn-AI/clojure-agent-starter — read: `0c72b48` (2026-10-07) — MIT.
- **clojure-ai-pack** (`berzileux/clojure-ai-pack`) — VS Code extension pack and project template with agent hooks — https://github.com/berzileux/clojure-ai-pack — read: `ea9a165` (2026-12-01) — MIT.
- **clojure-mcp** (`bhauman/clojure-mcp`) — JVM MCP server attached to the project's nREPL — `github.com/bhauman/clojure-mcp` — read: release `0.7.0` (2026-12-03), HEAD `b74ffa7100aa2562cfff38b34a1fed5ad563a11b` — EPL-2.0.
- **clojure-mcp-light** (`bhauman/clojure-mcp-light`) — three Babashka CLIs: paren-repair hook, paren repair, nREPL eval — https://github.com/bhauman/clojure-mcp-light — read: HEAD `aa29071c5932f5e79210d391d7397249f1435e82` (2026-12-03, "Release v0.2.3") — EPL-2.0. [hook statistics are the author's own log]
- **clojure-skills** (`iwillig/clojure-skills`) — skill library with a SQLite search CLI — https://github.com/iwillig/clojure-skills — read: `c363e80` (2025-12-02) — README says MIT; no LICENSE file exists in the repo.
- **clojure-skills** (`just-sultanov/clojure-skills`) — eight skills, a whole-form edit CLI and a benchmark harness — https://github.com/just-sultanov/clojure-skills — read: `0aaf9bc` (2026-12-10), v0.13.3 — Apache-2.0 plus per-skill upstream licenses. [benchmark as published, not reproduced]
- **clojure-system-prompt** (`iwillig/clojure-system-prompt`) — one always-loaded system prompt; successor to the iwillig skill library — https://github.com/iwillig/clojure-system-prompt — read: `1e5ef23` (2026-05-13), prompt version `v1.9.1` — MIT.
- **flow-storm-mcp-plugin** — two-commit prototype of an MCP server over FlowStorm recordings — `github.com/flow-storm/flow-storm-mcp-plugin` — read: HEAD `f62dd0e` (2025-05-30), version `0.0.1` — no LICENSE file (pom data says Unlicense). [untouched for 18 months: "treat as dead"]
- **gerbil-mcp** (`ober/gerbil-mcp`) — Gerbil Scheme MCP server with balance-gated text edits — https://git.cons.io/ober/gerbil-mcp — read: HEAD `4f77330230bcee42c434cfe2fca361f5829b1aaa` (2026-12-09), `VERSION` 1.1.0 — README says MIT; no LICENSE file.
- **JetBrains IDE built-in MCP server** — MCP server integrated in IntelliJ IDEA — https://www.jetbrains.com/help/idea/mcp-server.html — read: documentation page (fetched 2026-12-11) — licence not recorded. [named in a quotation only; Clojure support unverified]
- **jolt-lsp** (`jlt-commons/jolt-lsp`) — agent-first language server for the Jolt dialect — `github.com/jlt-commons/jolt-lsp` — read: HEAD `449f474f8ed0ee8ef8968ed9350a35ec429eba28` (2026-12-10, "Release 0.6.2") — EPL-2.0 with NOTICE. [results on JVM Clojure projects unverified]
- **neorepl** (`nrepl/neorepl`) — nREPL client delivered as CLI, MCP server and skill — https://github.com/nrepl/neorepl — read: HEAD `cc037ab5779c74e30aaa340f446c94123f515fb3` (2026-12-09), release 0.6.0 (2026-11-28) — EPL-1.0.
- **pi-clojure** — Pi extension for nREPL evaluation, port discovery and paren repair — npm package `pi-clojure` 1.1.0 (no repository URL in the npm metadata) — read: unpacked tarball; v1.1.0 published 2026-05-18 — EPL-2.0.
- **pi-clojure-mcp** — Pi package that registers clojure-mcp as an MCP server — https://github.com/harismh/pi-clojure-mcp — read: unpacked npm tarball; v0.1.0 published 2026-10-23 — MIT.
- **repl-mcp** (`dpsutton/repl-mcp`) — Babashka MCP server over a plain socket REPL — `github.com/dpsutton/repl-mcp` — read: HEAD `ffb9646` (2026-12-07), server version 0.2.0 — no LICENSE file.
- **Serena** (`oraios/serena`) — MCP server with symbol-level tools on top of language servers — https://github.com/oraios/serena — read: HEAD `09b14b9b` (2026-12-10), `pyproject.toml` version `2.1.1.dev0` — SolidLSP MIT; Serena application GPL-3.0-or-later.
- **vis-lang-clojure** (`Blockether/vis-lang-clojure`) — Clojure extension of the vis agent: delimiter repair, lint, REPL — `github.com/Blockether/vis-lang-clojure` — read: HEAD 6e20912 (2026-12-10), version 2.1.2 — Apache-2.0.

### Clojure tooling used or built upon

- **Babashka** — Clojure scripting runtime; host of the prototype and of several tools — `babashka/babashka` (owner/repo name only); changelog https://raw.githubusercontent.com/babashka/babashka/master/CHANGELOG.md (fetched 2026-12-11) — read and run: 1.13.231, the latest release (2026-12-07) — licence not recorded.
- **Calva** — VS Code Clojure extension on which Backseat Driver depends — `BetterThanTomorrow/calva` (owner/repo name only) — read: only `.github/copilot-instructions.md` at HEAD `ecba0682ec` — licence not recorded.
- **clj-kondo** — linter and static analyser, native binary — `github.com/clj-kondo/clj-kondo` — read: HEAD `182f366` (2026-12-10); run: installed binary v2026.12.07 — EPL-1.0.
- **clj-parinferish** (`Blockether/clj-parinferish`) — Parinfer engines in Java with Clojure facades; repair library behind vis — `github.com/Blockether/clj-parinferish` — read: HEAD 81a355e (2026-09-27, v0.2.4), Maven `com.blockether/parinferish` — MIT. [speed claims are its author's]
- **clj-reload** — library for reloading changed namespaces — `tonsky/clj-reload` (owner/repo name only) — no version or commit recorded — licence not recorded. [usage mentions only; not assessed]
- **cljfmt** — code formatter — `github.com/weavejester/cljfmt` — read: HEAD `f9d4cfd` (2026-12-08); last release 0.16.6 (2026-09-24) — EPL-1.0.
- **Clojure** — the language implementation and its CLI, run in the project JVM — `clojure/clojure` (owner/repo name only) — sandbox: Clojure 1.12.8, Clojure CLI 1.12.8.1686 — licence not recorded.
- **clojure-lsp** — language server with CLI, JVM API and Babashka pod; no agent interface — https://github.com/clojure-lsp/clojure-lsp — read: HEAD `efc953ab04d0546a3d936df0436829a1b71f02ed`; latest release tag `2026.10.15-11.42.38` — MIT. [never executed; performance figures are maintainers']
- **ClojureDocs export** — community examples for Clojure vars as one JSON file — https://clojuredocs.org/clojuredocs-export.json — checked 2026-12-11 (`last-modified: Wed, 09 Dec 2026 06:50:03 GMT`) — examples CC0. [licence of user notes not stated]
- **ClojureScript** — Clojure implementation for JavaScript hosts; test support is a roadmap item — `clojure/clojurescript` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **Datalevin** — library named in the commissioning brief, not covered beyond a mention — `juji-io/datalevin` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **DataScript** — library named in the commissioning brief, not covered beyond a mention — `tonsky/datascript` (owner/repo name only) — read: only its `CLAUDE.md` at `34915cf673` — licence not recorded. [passing mention only; not assessed]
- **FlowStorm** (`flow-storm-debugger`) — debugger whose maintained agent path is a prompt file, `llm-prompt.txt` — `github.com/flow-storm/flow-storm-debugger` — read: HEAD `6e8217e` (2026-08-21), latest release 4.8.1 — Unlicense.
- **Jolt** — Clojure compiler on Chez Scheme; dialect of samizdat and jolt-lsp — `github.com/jolt-lang/jolt` (site https://jolt-lang.net) — read: `38b3ea2` (2026-12-11) — licence not recorded.
- **Leiningen** — build tool; support for its test command is a roadmap item — `technomancy/leiningen` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **Malli** — schema library; named as not used by the design — `metosin/malli` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **nREPL** (`nrepl/nrepl`) — network REPL server and protocol behind the surveyed eval tools — `github.com/nrepl/nrepl` — read: HEAD `612f63fd1d6659477d9d177160be55c2a0b947f8` (2026-11-19); latest release 1.8.0 (2026-10-02) — licence not recorded.
- **Orchard** — library named in the commissioning brief; reads the frozen ClojureDocs mirror — `github.com/clojure-emacs/orchard` — read: HEAD `0032cf0` (2026-12-09) — licence not recorded. [passing mention only; not assessed]
- **Parinfer** (parinfer.js) — indentation-driven delimiter inference; its Indent Mode drives most repair tools — npm package `parinfer` (3.13.1 in pi-clojure, `^3.13.1` in Backseat Driver); no URL in the research reports — licence not recorded.
- **Parinfer, Java port** — Parinfer for the JVM, used by clojure-mcp — `org.clojars.oakes/parinfer 0.4.0` (class `com.oakmac.parinfer.Parinfer`); no URL in the research reports — licence not recorded.
- **parinfer-rust** — Parinfer binary, used by clojure-mcp-light when on the PATH — `eraserhd/parinfer-rust` (owner/repo name only) — no version or commit recorded — licence not recorded.
- **parmezan** (`borkdude/parmezan`) — 47-line reader-guided delimiter fixer built on edamame — `github.com/borkdude/parmezan` — read: HEAD `772feae8ae7fe08cda829033788c677d21599c43` (2026-01-01) — README says MIT (no LICENSE file).
- **Portal** — data viewer for humans; no agent interface — `github.com/djblue/portal` — read: HEAD `1c51ceb` (2026-11-15), release 0.69.2 — MIT.
- **Reveal** — runtime-introspection tool; nothing agent-related found — `github.com/vlaaad/reveal` — read: HEAD `66c2d5e` (2026-03-03), latest tag `v1.3.327` — licence not recorded.
- **rewrite-clj** — layout-preserving Clojure parser with zippers — https://github.com/clj-commons/rewrite-clj — bundled in Babashka 1.13.231; version 1.1.47 in clojure-mcp — licence not recorded.
- **shadow-cljs** — ClojureScript build tool; support for its test command is a roadmap item — `thheller/shadow-cljs` (owner/repo name only) — no version or commit recorded — licence not recorded. [passing mention only; not assessed]
- **Splint** (`NoahTheDuke/splint`) — idiom linter with machine-readable suggested replacements (`alt`) — `github.com/NoahTheDuke/splint` — read: HEAD `f67b078` (2026-11-24), release 1.26.0 — MPL-2.0.
- **zprint** — code formatter, native binary — `github.com/kkinnear/zprint` — read: HEAD `118d10b` (2025-05-07); the sandbox binary reports `zprint-1.3.0` — MIT.

### Agent harnesses

- **Aider** (`Aider-AI/aider`) — coding agent with built-in edit formats and a lint and test loop — https://github.com/Aider-AI/aider — read: `5dc9490b` (2026-05-22), version 0.86.3.dev (PyPI 0.86.2) — licence not recorded.
- **brainyard-jolt** (`grumatic/brainyard-jolt`) — behaviour-tree agent on Jolt — `github.com/grumatic/brainyard-jolt` — read: HEAD `d935a92` (2026-12-11) — MIT. [delimiter observation is a code comment]
- **cl-harness** (`masatoi/cl-harness`) — Common Lisp agent harness with benchmark logs on local models — https://github.com/masatoi/cl-harness — read: HEAD `3932ff6` (2026-12-10), version 0.7.0 — MIT (no LICENSE file). [results as published; nothing re-run]
- **Claude Code** — closed-source coding agent whose hook format other harnesses share — `https://code.claude.com/docs/en/` (documentation, fetched 2026-12-11) — npm `@anthropic-ai/claude-code` 2.1.341 — licence not recorded. [documentation only; no source inspection possible]
- **Codex CLI** (`openai/codex`) — coding agent CLI with Claude Code-style hooks — https://github.com/openai/codex — read: `a68d0012` (2026-12-11); npm `@openai/codex` 0.177.1 — licence not recorded.
- **crush** (`charmbracelet/crush`) — coding agent that appends LSP diagnostics to edit results — `github.com/charmbracelet/crush` — read: `e833ada3` (2026-12-10); npm 1.0.0 — licence not recorded.
- **dirge** (`yogthos/dirge`) — Rust coding agent with a parse gate on every write — https://github.com/yogthos/dirge (the `Cargo.toml` repository field names dirge-code/dirge, https://github.com/dirge-code/dirge) — read: HEAD 969ab37 (2026-11-23), crate `dirge-agent` 0.27.1 — GPL-3.0-only.
- **ECA** (`editor-code-assistant/eca`, with `eca-cli`) — editor-neutral agent server written in Clojure, with a headless CLI — https://github.com/editor-code-assistant/eca — read: HEAD `c815a32ad04dffe878961c7b1a7fe90c8c6fba7d` (2026-12-10; 4 commits after tag `0.178.0`); `github.com/editor-code-assistant/eca-cli` at `17227d3` (2026-12-09), tag `0.1.110` — Apache-2.0.
- **efrit** (`steveyegge/efrit`) — Emacs-native agent centred on an `eval_sexp` tool — https://github.com/steveyegge/efrit — read: HEAD `a4d9001` (2026-07-04), version 0.4.1 — Apache-2.0.
- **kmet-agent** (`kmetia/kmet-agent`) — pi-like agent on Babashka carrying a port of clojure-mcp's editors (`clj_edit.clj`) — https://github.com/kmetia/kmet-agent — read: HEAD `85c800e` (2026-12-10) — EPL-2.0. [no published evaluation]
- **Model Context Protocol (MCP)** — protocol through which servers offer tools to agent hosts — https://modelcontextprotocol.io/specification/2026-07-28/changelog — read: changelog of the current revision, `2026-07-28`.
- **OpenCode** (`anomalyco/opencode`) — coding agent in two lines, V1 and V2, with different extension APIs — https://github.com/anomalyco/opencode — read: V2 on branch `dev` at `34610ce6` (2026-12-11), 2.5.1; V1 at tag `v1.19.6`, `f4e363c8` (2026-11-17), 1.19.6 — licence not recorded.
- **Pi** (`earendil-works/pi`) — coding agent with in-process TypeScript extensions; host of the prototype's extension — https://github.com/earendil-works/pi — read: `df52288c` (2026-12-11); npm `@earendil-works/pi-coding-agent` 1.9.1 — licence not recorded.
- **Psi** (`hugoduncan/psi`) — coding-agent harness in Clojure with a structural `edit-clj` extension — https://github.com/hugoduncan/psi — read: HEAD `b86d135b` (2026-11-30); Clojars `org.hugoduncan/psi` latest `0.1.2166` — no LICENSE file; EPL-2.0 per POM. [pre-1.0; report 03 calls it unlicensed]
- **Qwen Code** (`QwenLM/qwen-code`) — coding agent with Claude Code-style hooks — `github.com/QwenLM/qwen-code` — read: `02af715b` (2026-12-11), 0.29.9 — licence not recorded.
- **samizdat** (`yogthos/samizdat`) — agent harness written in Jolt with a single syntax gate — `github.com/yogthos/samizdat` — read: HEAD 6242a8f (2026-12-10) — GPL-3.0 (SPDX GPL-3.0-or-later headers). [now served as samizdat-code/samizdat]
- **vis** (`Blockether/vis`) — Rust agent gateway; its Clojure repair logic lives in an extension — `github.com/Blockether/vis` — read: HEAD cc72133 (2026-12-11, "v1.3.0") — Apache-2.0.

### Research literature

- Cassano et al. (2024). "MultiPL-T". OOPSLA 2024, arXiv:2308.09895 — https://arxiv.org/abs/2308.09895 — translate-and-test fine-tuning recipe for low-resource languages, including Racket.
- Cheng et al. (2026). "To Diff or Not to Diff?". ACL Findings 2026, arXiv:2604.27296 — https://arxiv.org/abs/2604.27296 — edit formats compared on a fine-tuned 7B model.
- Dai et al. (2025). "FeedbackEval". arXiv:2504.06939 — https://arxiv.org/abs/2504.06939 — repair success by type of feedback. [no venue given; report 04 grade B]
- Glukhov et al. (2025). "Diff-XYZ" (JetBrains). arXiv:2510.12487 — https://arxiv.org/abs/2510.12487 — diff formats for applying and generating edits. [regraded A to B: no venue stated]
- Kagitha et al. (2025). "Unifying Inference-Time Planning Language Generation" (PDDL). arXiv:2505.14763 — https://arxiv.org/abs/2505.14763 — constrained decoding and solver feedback for PDDL. [no venue given; report 04 grade B]
- Kim et al. (2026). "CODESTRUCT". ACL 2026, arXiv:2604.05407 — https://arxiv.org/abs/2604.05407 — structure-aware edit interface evaluated on SWE-bench Verified.
- Kjellberg et al. (2026). "The Impact of Providing an LLM with a Compiler". arXiv:2601.12146 — https://arxiv.org/abs/2601.12146 — compiler feedback across 16 models. [no venue given; report 04 grade B]
- Luo et al. (2025). "DeepSWE". Blog post — https://www.together.ai/blog/deepswe — reinforcement learning of a coding agent on verifiable rewards. [report 04 grade B]
- Ray (2026). "The Constraint Tax". arXiv:2605.26128 — https://arxiv.org/abs/2605.26128 — accuracy cost of hard schema decoding on small models. [grade B; body-level numbers rest on a mirror]
- Shen et al. (2026). "SERA" (Allen Institute for AI). arXiv:2601.20789 — https://arxiv.org/abs/2601.20789 — cheaper synthetic trajectories for fine-tuning coding agents. [ICML 2026 reported, not confirmed; grade B]
- Skywork-SWE. arXiv:2506.19290 — https://arxiv.org/abs/2506.19290 — fine-tuning on about 8,000 agent trajectories. [authors and year not given in report 04]
- Walsh, Jason (2026). "Building a Clojure Agent Environment". Web article, 2026-09-24 — https://wal.sh/research/clojure-agent-environment/ — survey of Clojure agent tooling with an audit of 93 projects. [one survey; quotes confirmed 2026-12-11]
- Yang et al. (2024). "SWE-agent". NeurIPS 2024, arXiv:2405.15793 — https://arxiv.org/abs/2405.15793 — coding agent with a linting edit tool; source also read: `github.com/SWE-agent/SWE-agent` at `3ea751c0` (2026-07-16), 1.1.0.
- Yang et al. (2025). "SWE-smith". NeurIPS 2025, arXiv:2504.21798 — https://arxiv.org/abs/2504.21798 — task instances and expert trajectories for fine-tuning a coding model.

### Benchmarks and datasets

- **Advent of Code 2025 LLM benchmark, Clojure post** (Thomas) — web benchmark: 10 models, days 1–5, in the `pi` harness — https://benjamin-thomas.github.io/posts/aoc-2025-llm-benchmark-clojure/ — posted 2026-02-27. [single run per cell; report 04 grade C]
- **Aider polyglot leaderboard** — 225 Exercism exercises in six languages; edit-format results per model — https://aider.chat/docs/leaderboards/ — dated Nov 2025 in report 04. [separate submissions; not about Clojure]
- **clojure-llm** (`nibzard/clojure-llm`, "clj-bench") — 558 MultiPL-E Clojure tasks in chat mode, with evaluator and results — https://github.com/nibzard/clojure-llm — read: `8ed80ac5` (2026-04-23) — Apache-2.0. [single author; self-reported single runs]
- **Exercism Clojure track** — 101 practice exercises with stubs, tests and example solutions — https://github.com/exercism/clojure — read: `a762b49` (2026-11-27) — MIT. [no LLM evaluation using it found]
- **Longtail-SWE** — issue-resolution benchmark in 13 long-tail languages, with published trajectories — Dobrovolskii, Badertdinov, Golubev (Nebius), November 2026, arXiv 2611.10304, https://arxiv.org/abs/2611.10304; code https://github.com/SWE-rebench/Longtail-SWE at `87afdd6` (2026-11-16); data https://huggingface.co/datasets/nebius/Longtail-SWE and https://huggingface.co/datasets/nebius/Longtail-SWE-trajectories — code MIT, data CC BY 4.0. [trace counts are report 02's own analysis]
- **MultiPL-E** — function-level benchmark translated into many languages; Clojure split `humaneval-clj` — Cassano et al. (2022-24), "MultiPL-E", IEEE TSE 2023 (per the project's `CITATION.cff`), arXiv:2208.08227, https://arxiv.org/abs/2208.08227; repository `github.com/nuprl/MultiPL-E` at `c9c7ed0` (2026-12-08); dataset https://huggingface.co/datasets/nuprl/MultiPL-E at sha `28441b6024e71d4a1c1c0f6bf171c935cd5a43f2`; Clojure added in https://github.com/nuprl/MultiPL-E/pull/136; prompt fix https://github.com/nuprl/MultiPL-E/pull/182 closed unmerged — dataset licence MIT. [71 of 161 Hub prompts broken, own count]
- **SWE-bench** — benchmark behind the SWE-bench Lite and SWE-bench Verified results cited — Jimenez et al. (2024), "SWE-bench", ICLR 2024, arXiv:2310.06770, https://arxiv.org/abs/2310.06770. [no separate source given for Lite or Verified]

### Named in the report without a locatable source

The research reports give no URL, package coordinate or repository name for these; nothing was added from memory.

- **babashka.process** — `PROPOSAL.md` §4 (component table: dependency of `formwork.project`). Report 02 uses only the namespace name.
- **bbin** — `PROPOSAL.md` §6 ("bbin install …") and §12 (roadmap item 1). Report 02 names it only as the install command of other tools.
- **Cheshire** — `sections/05-design.md` §5.2 ("Babashka (which bundles edamame, rewrite-clj and cheshire)"); `PROPOSAL.md` §10 ("Cheshire (MIT)"). Report 02 gives only the name, as a library bundled in Babashka; no licence.
- **clj-refactor** — `sections/06-prior-art.md` §6.7, last paragraph (tools named in the commissioning brief, "not covered by the source reports beyond passing mentions").
- **clojure.spec** — `sections/05-design.md` §5.6 ("Schemas and specs are data (malli, spec)", not used); `sections/06-prior-art.md` §6.7, last paragraph.
- **Cognitect test-runner** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **Compliment** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **DeepSWE v1.1** (benchmark) — `sections/06-prior-art.md` §6.4 (vendor-reported score 61.8). Report 01 §4.1 takes the score from the Unsloth guide listed above and gives no source for the benchmark; its name "could not be cross-checked" (04 App. A.5). The reports do not say whether it is related to Luo et al., "DeepSWE".
- **edamame** — `sections/05-design.md` §5.2 and §5.6; `sections/06-prior-art.md` §6.3 and §6.7; `sections/09-architectures.md` §9.1; `PROPOSAL.md` §4 and §10. Report 02 gives the name, the version 1.5.35 used by clojure-mcp and the fact that Babashka 1.13.231 bundles it; no licence.
- **Kaocha** — `sections/06-prior-art.md` §6.7, last paragraph; `PROPOSAL.md` §12 (roadmap item 7).
- **Meander** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **parinferish** — `sections/06-prior-art.md` §6.3 and §6.7 ("parinferish 0.8.0"); `PROPOSAL.md` §10. Report 02 gives the name and the version 0.8.0 (a dependency of clojure-mcp-light and kmet-agent); no licence.
- **refactor-nrepl** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **Specter** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **Terminal-Bench 4.1** — `sections/06-prior-art.md` §6.4 (vendor-reported score 21.2). Report 01 §4.1 takes the score from the Unsloth guide listed above and notes that it equals the measurement published by Artificial Analysis (https://artificialanalysis.ai/models/qwen4-35b-a3b); neither is a source for the benchmark itself. Report 02 cites a repository only for Terminal-Bench 2.0, a different version.
- **test.check** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **tools.analyzer** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **tools.namespace** — `sections/06-prior-art.md` §6.2 (neorepl `reload`) and §6.7 (reuse candidates, "not assessed: usage mentions only").
- **tools.reader** — `sections/06-prior-art.md` §6.7, last paragraph (same list).
- **tree-sitter** — `sections/06-prior-art.md` §6.3 (dirge write gate) and §6.5 (Aider's lint after edits). The research reports name only the `tree-sitter-clojure` crate.
