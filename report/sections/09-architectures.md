## 9. Alternative architectures

Four architectures were considered. Three were built and run with the model at least in part; the fourth could only be assessed. They differ in *who has to act* for Clojure-specific help to arrive, which turned out to be the property that matters most for a small model.

| | A. Tools the model calls | B. Feedback on the harness's own tools | C. Clojure-native harness | D. B + specialized model |
|---|---|---|---|---|
| Idea | an MCP server (or skill + CLI) offers REPL evaluation, structural edit tools, repair and lint on request | a thin adapter appends deterministic findings — repair report, lint delta, test delta, stall diagnosis — to the results of the tools the harness already has; two optional tools | an agent loop of its own: form-addressed editing instead of text edits, REPL-first workflow, a structural context engine, possibly constrained decoding | B, plus a LoRA adapter trained on verified trajectories from B |
| Exists as | clojure-mcp, neorepl, Backseat Driver, …; here: `cmcp-repl`, `cmcp-full`, and formwork's own MCP server | here: formwork (`check`, `auto`, `auto-repl`; Pi extension; hook command) | kmet-agent, samizdat, dirge, vis, Psi; here only its ingredients: `full` (form tools), the edit-interface benchmark, `+map` | nowhere for Clojure; pipeline in `training/`, not trained |
| Who must act | the model: choose the tool, build the call | nobody: it rides on results the model reads anyway | the model, but with no alternative | nobody (B) + training |

### 9.1 Evaluation

*Measured effectiveness and efficiency are filled from Section 7; all other rows are engineering judgment [J] unless a measurement is cited.*

| criterion | A. tools the model calls | B. feedback layer | C. Clojure-native harness | D. B + adapter |
|---|---|---|---|---|
| **Measured effectiveness** (pass rate) | clojure-mcp's REPL profile on the storefront: 15 of 18 against 18 of 18 for the baseline (p = 0.17); ⟨E11: standalone tasks⟩ | no detectable difference from the baseline: standalone tasks 88.3% of 120 runs against 87.5% of 48 (7.1); storefront 68 of 72 against 18 of 18 (p = 0.56); ⟨E18: held-out⟩ | form tools next to text edit: 20 of 24, as the baseline (7.1). Edit interfaces in isolation, at high effort: whole file 100%, exact-text and line-range edits 90%, form by name 80%, patch 28%, expression replacement 23% (7.4). Project map: 18 of 18 against 16 of 18 without it (p = 0.50) | not measured |
| **Efficiency** (turns, output tokens per solved task) | storefront: turns as the baseline (+1%), output tokens −18% (p = 0.079), compute time −38% (p = 0.025), 11 of 18 runs at the turn limit; ⟨E11⟩; tool definitions cost context on every request: 5.7k characters (REPL profile) to 30.5k (full tool set) against 1.9k for the baseline [M] | standalone tasks: turns −13% (p = 0.051), output tokens −6% (p = 0.49); storefront: turns −19% (p = 0.004), output tokens −24% (p = 0.002); ⟨E18⟩; no tool definitions for the checks; the notes add 330 characters per run (`check`: 23% of the edits carry one) to 1,400–1,600 (with automatic test reports), of about 12,000 characters of tool results per run | per single edit at high effort (7.4): exact-text edit 226 output tokens, none failing to apply; form by name 377, 4 of 40 failing to apply; expression replacement 225, 30 of 40; patch 311, 25 of 40; whole file 1,862, none | published: fewer turns in the training harness; not measured here |
| **Technical feasibility** | available today | built and run here; needs a harness that lets an extension or hook add to tool results — Pi, Claude Code, Qwen Code, Codex, OpenCode, ECA do (Section 6.5) | feasible (several exist); the work is the harness, not the Clojure part | training route unverified for this model family; needs GPU and hundreds of tasks |
| **Implementation complexity** | none for users of an existing server; a server of one's own is small once the functions exist (160 lines here) | ≈3,000 lines for the core, 100–250 per adapter | a whole agent: loop, context management, provider quirks, UI, permissions, sessions | B + data generation + training + adapter distribution per model and quantization |
| **Maintenance burden** | tracks MCP revisions and each client's tool-exposure defaults (deferred tools, code mode) | tracks each harness's extension API — one small file each; clj-kondo's finding types | tracks every model provider and every expectation users have of a harness | retrain for every base model, every harness change, every quantization |
| **Portability** | any MCP client | any harness with result post-processing; degrades to A (MCP) or to a plain CLI elsewhere | none: it *is* the harness | tied to one model file |
| **Compatibility with existing harnesses** | high in principle; in practice MCP tools sit behind an indirection by default in Pi, OpenCode V2, Qwen Code and Claude Code (Section 6.5) | high where hooks exist; built-in tools keep their names and schemas, so the harness's own prompts stay valid | replaces them | as B |
| **Compatibility with different models** | depends on the model's tool selection: evidence here and in prior work that offered tools go unused (Section 7.1; clj-surgeon 0 of 4) | independent of tool selection; notes are plain text | needs a model that follows an unfamiliar tool surface — the published Common Lisp runs on this model class are discouraging (Section 6.4) | one model |
| **Reuse of existing components** | complete (use clojure-mcp) | Babashka, edamame, rewrite-clj, clj-kondo, the project's own test runner; own repair engine | could reuse B's core | B + Unsloth |
| **Licensing** | clojure-mcp EPL-2.0 | own code (MIT proposed); dependencies EPL-1.0 / MIT, none copyleft beyond file level | mixed: samizdat and dirge GPL-3.0, kmet-agent EPL-2.0, vis Apache-2.0, Psi without a licence file | base model Apache-2.0; training data needs per-repository licences |
| **Adoption barriers** | install a server, a running nREPL, per-client configuration | one binary and one adapter file; nothing to learn — the agent's tools look the same | switch harness | download and serve a second artifact; trust in an adapter's side effects |
| **Security** | a server with code execution in the project JVM; network transport options | no network, no model calls; executes only the project's tests and what the agent evaluates; state in the user's cache | as any harness | adapter provenance |
| **Extensibility** | add tools (each one more choice for the model) | add checks (each one more deterministic note); the two tool layers remain optional | unconstrained | — |
| **Community value** | exists | new: measured, harness-neutral; plus the benchmark, which lets anyone re-measure with their own model | fragmenting: another harness | low until the tooling is stable |

### 9.2 Where each responsibility belongs

The brief names nine places where a responsibility can live (§19). The allocation this study supports [J, from the measurements cited]:

| Place | Belongs there | Does not belong there | Evidence |
|---|---|---|---|
| The model | deciding what to change and writing it as text; choosing what to try | counting delimiters; remembering to verify; building well-formed structural arguments | 7.1, 7.4 |
| The inference server | the reasoning-effort setting; a prefix cache that survives a few interleaved conversations | syntax by grammar (it collides with thinking here) | 2, 7.3 |
| The general-purpose harness | the loop, the four tools, permissions, context management, and a way for others to post-process tool results | Clojure knowledge | 6.5 |
| A harness extension | calling one command after a tool result and appending what it prints; registering two tools | logic of its own (the adapters here are 100–260 lines) | 7.6 |
| An MCP server | the optional tools, for clients without hooks | the core benefit: a server cannot see the harness's own edits, and its tools must be chosen | 6.5, 7.6 |
| A reusable Clojure library | repair, check, test-run delta, condensed reports, form addressing | anything that needs a model | 5 |
| A persistent workspace service | only the project REPL, started on demand and ending by itself, and a state directory outside the project for deltas | a daemon the user has to manage | 5.2 |
| Deterministic development tools | reading (edamame), rewriting (rewrite-clj), static analysis (clj-kondo), the project's test runner | — | 5.6 |
| An external retrieval component | nothing at this project size | an embedding index and a second model | 7.9, 7.7 |

### 9.3 Conclusion

**B, the feedback layer on the harness's own tools, is the architecture the measurements support.** [M for the numbers cited, J for the choice]

- *It is where the measured effect is.* Every configuration that shows the saving contains the part that needs no decision from the model, and that part alone (the arm `check`) shows most of it: on the larger project 73% fewer turns on unreadable files (p = 0.021), 24% fewer output tokens (p = 0.019) and 14% fewer turns (p = 0.088), against 87%, 24% and 19% for the four arms with checks together. Nothing that was added to it could be separated from it at the sample sizes used here (7.1, 7.7). ⟨E18: whether the held-out tasks confirm it.⟩
- *A, tools on offer, delivers what the model reaches for and no more.* The model used an evaluation tool readily under both servers (16 of 18 runs) and a repair tool rarely (3 runs, with 7 runs in need of it), so clojure-mcp's REPL profile made runs cheaper in compute time and left their length at the baseline's (7.7). ⟨E11: the standalone tasks and the full tool set.⟩ What A adds to B is real and optional: evaluation in the running process is the one tool this model adopts by itself, and it removes the hanging shell experiments that cost the baseline most of its tool time (7.1). It belongs in the product as an optional tool, not as the mechanism.
- *C, a harness of its own, is not supported by anything measured.* Its two distinctive ingredients were tested in isolation. Form-addressed editing is less reliable for this model than the exact-text edit it already knows (80% against 90% of single edits at default effort; expression replacement 23%; 7.4), and was used in 10 of 24 runs when offered (7.1). A structural context engine, in its cheapest form of a generated map, shortened the search by 1.7 turns and did not change a run measurably (7.7). Against that stands the cost of maintaining an agent loop, providers, sessions and a user interface. What is kept of C is small: the outline that generates the map, and form-level tools behind a switch for models that can use them.
- *D, a specialized model on top of B, could not be tried and is not justified yet* (Section 10): B removes the syntactic costs that training would target, and the failures that remain are few, semantic and spread over tasks.

[J] The order of the four is therefore not a ranking of ideas but of who has to act. Help that rides on results the model reads anyway is used every time; help that must be chosen is used when the model thinks of it; help that replaces a habit the model was trained on has to beat that habit first. For a model of this size the first kind is the one to build, and it is also the cheapest of the four to build and to keep working: about 3,000 lines and one small adapter per harness.

[H] The boundary can move. A model that selects tools more reliably shifts value from B to A; a model trained on form-addressed edits would change the verdict on C's editing interface. The benchmark is published with the layer so that both can be re-measured rather than argued.
