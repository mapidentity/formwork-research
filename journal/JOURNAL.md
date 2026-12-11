# Research journal

Chronological log of experiments. Each entry: hypothesis → configuration → raw measurements → interpretation → limitations → next decision.
Raw data lives under `results/`; this file records what was run, why, and what was concluded.

Conventions:
- **[M]** = measured in this environment. **[J]** = engineering judgment. **[H]** = hypothesis not yet tested. **[S]** = speculative.
- Qwen results and supervisor (Claude) output are never mixed: reference solutions live in `bench/tasks/*/solution/` and are never placed in the agent's workspace or context.

---

## E00 — Environment and model discovery (2026-12-11)

**Goal.** Establish the exact model, serving stack, and what access we really have (RESEARCH.md §3, §30.1).

### Sandbox
- Debian 13 (trixie) devcontainer, root. i9-12900KS (24 threads), 123 GiB RAM, no GPU in this container.
- Temurin JDK 25.0.5, Clojure CLI 1.12.8.1686, Babashka 1.13.231, clj-kondo 2026.12.07, zprint 1.3.0, git 2.56.1, python 3.13, bubblewrap. No node (installed later if needed).
- Internet reachable (GitHub, Clojars, Maven Central, npm, PyPI, Hugging Face).

### Model server (all [M], via `http://unsloth:8000`)
| Item | Finding |
|---|---|
| Service | "Unsloth UI Backend" (Unsloth Studio), API version 2026.12.4, AGPL-3.0; FastAPI proxy in front of llama.cpp (`system_fingerprint` `b13042-68f578885`) |
| Model id | `unsloth/Qwen4-35B-A3B-GGUF`, quant `UD-Q3_K_XL` (`model_ftype` "Q3_K - Medium") |
| Context | loaded `n_ctx` 109 824 tokens; `native_context_length` 1 048 576 |
| Slots | `total_slots` 1 (requests are serialised; 4 concurrent requests completed at 0.49/0.93/1.38/2.21 s) |
| Modalities | text, vision, video |
| API surface that works with our key | `/v1/chat/completions`, `/v1/completions` (raw prompt), `/v1/responses`, `/v1/messages` (Anthropic), `/v1/chat/count_tokens`, `/v1/models`, `/props` |
| Not available | `/v1/embeddings` (hangs → timeout), `logprobs` on chat ("not supported") |
| **Access level** | Key is **inference-only**: every management/training endpoint (`/api/train/*`, `/v1/fine_tuning/jobs`, `/api/models/loras`, `/slots`, `/metrics`, hardware) returns 403 "This API key is inference only". ⇒ no GPU/VRAM facts, no LoRA training or adapter loading through this server. |
| Default sampling (`/props`) | temperature 1.0, top_k 20, top_p 0.95, min_p 0.05, repeat_penalty 1.0, presence_penalty 0 |
| Speculative decoding | active (`timings.draft_n`/`draft_n_accepted`, ~70–75 % acceptance) |
| Throughput | generation ≈ 205–230 tok/s; prompt ingestion ≈ 2 000 tok/s (short) to ≈ 5 900 tok/s (64 k prompt in 10.9 s) |
| TTFT | ≈ 120 ms on a short prompt; first *content* token after thinking ≈ 1.4 s (effort high) |
| KV/prefix cache | works: identical 16.5 k prompt 2 680 ms → 77 ms (16 525 cached); append-only multi-turn reuses prefix (12 315/12 343 cached). **Interleaved conversations A,B,A,B,A keep both caches** (≈190 ms each) ⇒ several agent runs can share the single slot without re-ingesting prompts. |
| Determinism | temperature 0 → identical outputs (3/3) at every effort level; `seed` honoured at temperature 1 |
| Limits | `max_tokens` not capped at 16 384 (40 000 generated); over-long prompt → clean `context_length_exceeded` error; proxy does **not** truncate tool results (43.5 k-token tool message passed intact) |

### Chat template / reasoning ([M], from `/props` and behaviour)
- "Qwen4 Jinja chat template", ChatML. First system block is always `Reasoning effort is set to {off|low|high|xhigh}.` followed by the tool list; a user-supplied system prompt becomes a *second* system message.
- Thinking in `<think>…</think>`; returned separately as `reasoning_content`. `preserve_thinking` defaults to true (earlier reasoning stays in context ⇒ it is paid for again as input unless cached).
- Proxy accepts OpenAI enum `reasoning_effort` ∈ none|minimal|low|medium|high|xhigh|max. Observed mapping at T=0 (identical outputs within a group): **none ≡ `enable_thinking:false` → off; minimal ≡ low ≡ medium → low; high ≡ default; xhigh ≡ max**. `chat_template_kwargs.reasoning_effort` is ignored; `"off"` is rejected by the proxy.
- One prompt, T=0, reasoning tokens: none 0, low 311, high 599, xhigh 0 (!) — effort is a hint, not a budget. Anecdotally `none` produced a convoluted wrong `dedupe-by`, `low` produced `(map first (partition-by f coll))`. To be measured properly (E01).

### Tool calling ([M])
- Native format emitted by the model (seen through `/v1/completions` with a hand-rendered prompt):
  ```
  <tool_call>
  <function=edit_file>
  <parameter=path>
  src/app/core.clj
  </parameter>
  <parameter=new_text>
  (defn parse-line [s] ...raw, unescaped Clojure...)
  </parameter>
  <parameter=options>
  {"dry_run": true}
  </parameter>
  </function>
  </tool_call>
  ```
  String parameters are **raw text, not JSON-escaped**; non-string parameters are JSON. The server parses this into OpenAI `tool_calls` with JSON `arguments`.
  ⇒ [J] The classic "model must JSON-escape a whole file" failure class does not apply to this model family; cost of code-carrying parameters is the code itself.
- Tool definitions cost ≈ 100 tokens of fixed preamble + the JSON schema of each tool (1 small tool: +141 tokens).

### Constrained generation ([M])
- `response_format: json_schema` works; llama.cpp `json_schema` and `grammar` (GBNF) request fields pass through the proxy on both chat and raw completions.
- **Grammar + thinking collide**: with thinking enabled the grammar is applied from the first generated token, i.e. inside `<think>`; the constrained text lands in `reasoning_content` and `content` is empty. Grammar-constrained output therefore needs thinking off (or a raw prompt with a prefilled think block).

### Interpretation
- This is a fast (≈200 tok/s), cache-friendly, single-slot llama.cpp deployment of a 3-bit dynamic quant. Latency is dominated by output tokens (≈5 ms each) — input tokens are ≈30× cheaper when uncached and nearly free when cached. **[J] For this deployment, "minimal output tokens and inference cycles" matter far more for latency than "minimal input tokens"; input tokens matter for context capacity and quality rather than time.**
- Fine-tuning through this server is not possible with the provided key (§18 limitation). Any LoRA work would need separate weights + GPU, neither of which this sandbox has (no GPU).

### Next decision
Build the benchmark harness (Babashka) and measure single-shot Clojure competence by reasoning effort (E01) before any tool work.

---

## E00b — Server behaviour that constrains the experimental method (2026-12-11)

**Measured**
- [M] **`seed` disables the prompt cache.** Same 8.2k-token prompt twice: with `seed` → `cache_n` 0 both times; without → 8,243 of 8,247 tokens cached. (The research report on the server, `research/prior-art/01-model-and-server.md`, traces this to a missing fix for seed-stable speculative decoding in this build.)
  ⇒ Decision: experiments do **not** send a seed. Stochasticity is handled by repetitions and paired statistics, not by seeding.
- [M] **One slot.** Four concurrent requests complete strictly one after another (0.49 / 0.93 / 1.38 / 2.21 s). Aggregate throughput is fixed at ≈200 output tok/s ≈ 720k output tokens/hour no matter how many workers run. Parallel workers only help by overlapping *tool* time (JVM startup, tests) with other agents' generation time.
  ⇒ Consequence: experiment cost is counted in output tokens. One agentic run ≈ 3–15k output tokens ≈ 15–75 s of slot time.
- [M] Prefix cache survives interleaving of different conversations (A,B,A,B,A: ≈190 ms per turn for a 16k prompt), so 3–4 agent workers do not thrash the cache.
- [M] `/v1/embeddings` hangs (30 s timeout); `logprobs` unsupported on chat; `reasoning_effort:"off"` rejected (use `"none"` or `enable_thinking:false`).

**Sandbox design** (RESEARCH.md §5)
- bubblewrap / user namespaces are unavailable in this container (no CAP_SYS_ADMIN). Isolation is by dedicated unprivileged users (`agent1..N`, via `setpriv`), one workspace per user under `/home/agentN/`, `bench/tasks` readable by root only (hidden tests and reference solutions cannot be read by the agent), file tools confined to the workspace, all agent processes killed between runs.
- Limitation: network is not isolated. Dependencies are pre-fetched into a shared read-only cache (`/opt/clj-cache`); traces can be audited for network use.

## E01 — Single-shot Clojure competence by reasoning effort (2026-12-11)

**Question.** How good is the model at writing a correct Clojure function in one shot, with no tools and no feedback, and what does thinking buy? This is the "raw competence" baseline that every tool has to beat.

**Setup.** MultiPL-E HumanEval translated to Clojure (`nuprl/MultiPL-E`, `humaneval-clj`, 161 problems). One chat request per problem: instruction + the prompt (docstring with examples + signature); reply must contain one fenced code block. Candidate + hidden tests run in a fresh JVM (Clojure 1.12.3, 30 s limit) with staged classification (read → compile → load → tests). Server-default sampling (T=1.0, top_k 20, top_p 0.95, min_p 0.05), `max_tokens` 16,384, one sample per problem. Code: `bench/src/bench/oneshot.clj`, data: `results/e01/`.

**Dataset defect found and fixed.** 71 of 161 `humaneval-clj` prompts (and 1 of 397 `mbpp-clj`) are *not valid Clojure*: the docstring contains unescaped double quotes (`"Return "Hello""`), so the `defn` cannot be read and a model that copies the prompt verbatim fails for reasons that have nothing to do with it. A first smoke run scored 6/12 largely because of this. `bench/scripts/prepare_multipl_e.clj` escapes the quotes; all results below use the repaired `humaneval-clj-fixed`. [J] Published Clojure numbers on unrepaired MultiPL-E understate model ability.

**Results** [M]

| effort | pass | 95% CI (Wilson) | output tok/problem | of which reasoning | read err | compile err | runtime exc | wrong value | timeout |
|---|---|---|---|---|---|---|---|---|---|
| none (thinking off) | 100/161 = 62.1% | 54.4–69.2 | 250 | 0 | 11 | 4 | 15 | 28 | 3 |
| low  | 129/161 = 80.1% | 73.3–85.6 | 584 | 347 | 1 | 3 | 7 | 20 | 1 |
| high (default) | 133/161 = 82.6% | 76.0–87.7 | 942 | 695 | 2 | 3 | 6 | 15 | 1 (+1 empty) |

Paired (exact McNemar): none→low 39 gained / 10 lost, p < 0.0001; low→high 21 gained / 17 lost, p = 0.63.

**Offline follow-ups on the stored generations (no model calls)**
1. *Deterministic delimiter repair* (`bench/scripts/repair_offline.clj`; parinfer indent mode via parinferish): of the 11 unreadable `none` generations, 9 are delimiter errors, 8 become readable after repair, and **3 then pass** the hidden tests (the others have further defects). Applied blindly to already-readable code parinfer would have changed 4 of 150 programs, so repair must be conditional on a read failure.
2. *Static diagnostics as a failure detector* (`bench/scripts/lint_offline.clj`; clj-kondo, "broken" tier): flags 6 of 32 failing `low` solutions (all 3 compile errors, the read error, 2 others) and 5 of 28 failing `high` solutions. **≈80% of single-shot failures are logic errors that static analysis cannot see.**
3. *Latent defect*: 15 of 129 **passing** `low` solutions (11 of 133 at `high`) call `clojure.string/…` without requiring the namespace. They pass only because the test JVM happens to have loaded `clojure.string` already. clj-kondo flags every one ("Unresolved namespace clojure.string. Are you missing a require?").
4. *Runtime failure classes* (re-executing failed candidates with a reporter that records exception classes, `bench/scripts/reexec.clj`), `low`: 20 wrong value, 7 runtime exceptions (3 ClassCast, 2 IndexOutOfBounds, 1 IllegalArgument, 1 Arity), 3 compile (2× "cond requires an even number of forms", 1 unresolved symbol), 1 timeout (infinite loop from `rest`-vs-`next` nil punning in an earlier smoke run).

**Interpretation**
- [M] Thinking is worth +18 points; `high` over `low` costs 61% more output tokens for a difference that is not statistically distinguishable at n=161. At T=1 about a quarter of problems flip between two runs of *comparable* settings (38 discordant pairs low vs high), so single runs at this n only resolve differences of roughly ≥10 points.
- [M] With thinking on, unreadable code is rare (0.6–1.2%); with thinking off it is 6.8%. Delimiter errors are a real but *secondary* failure class for this model in single-function generation; they grow when the model is not allowed to think.
- [J] The dominant failure class is semantic (wrong result, wrong type at runtime). The cheapest way to expose those is to *run* the code against examples: REPL feedback and test execution should matter more than syntax tooling for whole-function generation. Syntax tooling may still matter for *editing* nested code, which this experiment does not exercise.
- [H] "Thinking off + deterministic feedback" may recover much of the gap to "thinking on" at a fraction of the tokens. To be tested (feedback ablation).

**Limitations.** One sample per problem; HumanEval problems are small, algorithmic and likely in the training data; no ns form, so the missing-require rate is inflated by the task format.

**Next decision.** Run the agentic baseline (E02) and a comprehension probe (E03); build the automatic check layer (delimiter repair + diagnostics) as the first intervention.

## E02 — Agentic baseline with conventional tools (2026-12-11)

**Question.** Where do turns, tokens and failures go when the model develops Clojure with the tools every general coding harness has?

**Setup.** Configuration `conv` (A): Pi-style system prompt and four tools — `read`, `write`, `edit` (exact text replacement), `bash` — nothing Clojure-specific. Default reasoning effort (`high`), server-default sampling, no seed, ≤40 turns per run. 8 standalone tasks (`bench/tasks/agentic/st-*`, 100–400 LOC projects with visible tests; categories: lazy I/O, concurrency/state, macro, lazy sequences, debugging, namespace rename, simplification, feature in nested code) × 3 repetitions = 24 runs, 3 sandboxed workers. Pass = hidden tests green in a fresh copy and fresh JVM. Code: `bench/src/bench/{agent,run,configs}.clj`; data `results/e02-baseline/`; analysis `bench.report`, `bench.analyze` (phase attribution), `bench.trace` (readable trajectories).

**Results** [M]

| task | pass | turns | output tok | compute s (model + tools) | turns in reader-error repair |
|---|---|---|---|---|---|
| st-01 lazy-import | 3/3 | 9.0 | 3,324 | 19 | 0 |
| st-02 cache-once (concurrency) | 2/3 | 22.3 | 12,581 | 254 | 4.7 |
| st-03 macro-retry | 3/3 | 13.0 | 5,983 | 35 | — |
| st-04 lazy-streams | 2/3 | 40.0 | 22,792 | 395 | 7.0 |
| st-05 debug-sales | 3/3 | 12.3 | 3,834 | 27 | 0 |
| st-06 rename-ns | 3/3 | 9.0 | 1,856 | 11 | 0 |
| st-07 simplify-logstats | 3/3 | 9.3 | 2,536 | 17 | — |
| st-08 rules-operators | 3/3 | 28.0 | 11,967 | 69 | 5.7 |
| **all (task mean)** | **22/24 = 91.7%** | **17.9** | **8,109** | **103** | **2.6** |

Where the turns went (429 turns, 194,617 output tokens; a turn is attributed to the state the agent was in when it produced it):

| phase | turns | share | output tokens | share | runs affected |
|---|---|---|---|---|---|
| build (reading, writing, verifying) | 243 | 56.6% | 114,980 | 59.1% | 24/24 |
| repairing a **reader error** (unbalanced delimiters) | 62 | 14.5% | 29,632 | 15.2% | 9/24 |
| repairing a compile error | 27 | 6.3% | 13,652 | 7.0% | 5/24 |
| repairing a runtime exception | 50 | 11.7% | 21,545 | 11.1% | 13/24 |
| repairing a failing test | 47 | 11.0% | 14,808 | 7.6% | 16/24 |

Tool-result events per run: JVM start 6.8, failing test run 1.8, file edited through bash (heredoc/sed/python) 1.8, runtime exception 1.1, reader error 0.9, compile error 0.6, `edit` whose old text did not match 0.33.

**Trace study** [M] (all 24 runs classified automatically; 6 read in full)
- **Both failed runs are delimiter failures.** `st-04 r2`: an 18-turn reader-error spiral, the run ends at the turn limit with `core.clj` unreadable ("Unmatched delimiter"). `st-02 r3`: 11 turns of reader-error repair and 10 of compile-error repair, then the turn limit. A third run (`st-08 r2`) lost 13 consecutive turns to the same spiral and recovered. In the spiral the model counts parentheses by hand, with `awk`, or by re-reading the file, and each "fix" moves the imbalance somewhere else.
- **Infinite sequences hang the feedback loop.** In `st-04` a buggy function returns an infinite lazy sequence; the failing `clojure.test` assertion prints the *actual* value, so `clojure -M:test` runs for ~115 s until the heap is exhausted and then prints an `OutOfMemoryError` stack trace. This happened 4 times in one run (458 s of tool time, and the useful part of the output was cut off by the model's own `| tail -20`).
- **Output shaping is done by guessing.** The model pipes test output through `tail -N`/`head -N` to save context and regularly cuts off the informative part, then re-runs the same command (one extra turn and one extra JVM start each time).
- **Exact-match edits miss on details.** 8 `edit` calls in 5 runs failed because the old text was reproduced with a small error (e.g. a docstring's closing quote); each costs a re-read and a retry (2 turns).
- **Scratch experiments go through the shell.** `clojure -M -e '…'` with shell quoting, heredocs into `/tmp/*.clj`; at least one turn per run in several runs is lost to quoting artifacts, and every experiment pays a JVM start (0.8–1.5 s; irrelevant next to model time).
- **Over-verification after success.** In `st-04 r3` the visible tests pass at turn 32; the remaining 8 turns are spent writing a laziness-checking script whose own bugs the model then debugs, until the turn limit. The hidden tests passed anyway.
- Model time is small: 1,006 s of server-side prompt+generation time for all 24 runs (42 s per run); tool time was 1,473 s, dominated by the hanging test runs above.

**Interpretation**
- [M] On these small projects the model at `high` effort usually succeeds (92%); the differences worth optimizing are cost and the tail of spiralling runs. Pass rate alone cannot discriminate configurations here; turns, tokens and compute time can.
- [M] **21% of all turns and 22% of output tokens go to repairing reader and compile errors**, and reader errors alone account for both failures. This is the largest single removable cost and exactly the class a deterministic tool can prevent (E01 suggested delimiters were secondary; that holds for writing one function, not for editing nested code over many turns).
- [J] The second removable cost is *feedback plumbing*: hanging prints, truncated test output, shell quoting, mismatching edits. None of these needs intelligence; each is fixable by a deterministic tool.
- [J] Runtime-exception and failing-test repair (23% of turns) is where reasoning is actually needed; tools can only make each iteration cheaper and its feedback more precise.

**Method change.** Runs were limited by wall-clock time (20 min). Because all experiments queue for a single model slot, wall time depends on what else is running (68% of E02's wall time was queueing). From now on the budget is *compute time* (server-side prompt+generation time plus tool time, 15 min) with a 60-minute wall-clock safety net; no E02 run would have ended differently under the new rule (max 587 s). Costs are reported as compute seconds for the same reason.

**Limitations.** 8 tasks × 3 repetitions; tasks are small and self-contained (the storefront tasks on a 1.5 kLOC, 15-namespace codebase follow); the phase attribution is regex-based on tool output and attributes a turn to one state only.

**Next decision.** Evaluate configuration B (`check`: same tools, same schemas, same prompt; delimiter repair + diagnostics appended to tool results) — E04.

## E03 — Semantics probe: can the model predict what Clojure code evaluates to? (2026-12-11)

**Question.** How much Clojure *semantics* does the model carry in its head — i.e. how much does it need an evaluator?

**Setup.** 130 small expressions over 17 categories (laziness, nil-punning, destructuring, transducers, state, numbers, reader, …; `bench/datasets/src/clj-semantics.txt`). Ground truth is not hand-written: `bench/scripts/build_semantics.clj` evaluates every item on Clojure 1.12.3 and keeps only items whose printed value round-trips through EDN. One request per item: "what does the REPL print?"; graded by EDN equality (lenient extraction of the answer). `max_tokens` 8,192; server-default sampling; one sample per item. Data: `results/e03-semantics/`.

**Results** [M]

| effort | correct | 95% CI | output tok/item | no answer (reasoning ran into the token limit) |
|---|---|---|---|---|
| none | 57/130 = 43.8% | 35.6–52.4 | 125 | 0 |
| low | 92/130 = 70.8% | 62.4–77.9 | 825 | 9 |
| high | 101/130 = 77.7% | 69.8–84.0 | 1,279 | 15 |

McNemar: none→low 44 gained / 9 lost (p < 0.0001); low→high 18 / 9 (p = 0.12). Weakest categories without thinking: reader 0/3, threading 1/6, laziness 2/10, nil-punning 2/8, strings 2/8. Still wrong at `high`: e.g. `(assoc [1 2 3] 3 4)`-style boundary cases, `partition`/`group-by` results, metadata propagation, `swap-vals!`/`compare-and-set!` return values, numeric overflow, `str` of keywords.

**Runaway reasoning** [M]. In 9 (low) and 15 (high) of 130 items the model never answered: it reasoned until the token limit. These items are not hard — one is `[(conj nil 1) (assoc nil :a 1) (get nil :a) (count nil) (first nil)]`. Re-asked three times at `high`, the same item was answered correctly twice in ≈150 tokens and once produced 26,868 characters of self-doubt ("I recall clearly that … Hmm, but actually here's a thought …") about a fact a REPL settles in 10 ms. The runaway cases dominate cost: 15 × 8,192 = 123k of the 166k output tokens at `high` (74%), 74k of 107k at `low` (69%). In the agentic baseline the phenomenon is rare (2 of 429 turns reasoned ≥4,000 tokens, none ≥8,000; median 17, p90 725, p99 2,839 reasoning tokens per turn).

**Interpretation**
- [M] Without thinking the model mispredicts more than half of small Clojure expressions; with thinking it still misses or stalls on 22–29%. Evaluation is exact, takes milliseconds and costs no reasoning tokens.
- [J] "Do not simulate Clojure in your head — evaluate it" is therefore the highest-leverage instruction/tool for semantic questions, and the benefit should be largest at low effort (where simulation is worst). To be tested with the `clj_eval` configuration and effort variants.
- [J] Runaway reasoning is stochastic (same prompt: 1 of 3 samples), so *bounded reasoning with re-sampling* (cap the thinking budget; on overrun, retry or answer by tool) would remove most of its cost. The agentic setting already provides the escape hatch: with tools available the model verifies instead of ruminating.

**Limitations.** One sample per item; items written by the experimenter (not the model's own questions); "what does it print" punishes formatting slips although the grader is lenient.

## Method note — sandbox audit (2026-12-11, during E04–E06)

While preparing to run third-party tools inside the sandbox I checked what the experimental agent's Linux users can read. Agent homes were private (mode 700) and the task directory (hidden tests, reference solutions) was private, but `/workspace/results` (other runs' traces, diffs and hidden-test output), `/workspace/bench`, the journal and `/workspace/models.json` (API key) were world-readable. [M] A search of all traces produced so far (E01–E04) finds no tool call that mentions `/workspace`: no run read any of it. The directories and the key file are now unreadable for agent users (`chmod o-rwx`, `640`). Residual shared surface: `/tmp` (no mount namespaces available in this container). One collision occurred in ≈80 runs (an agent could not write `/tmp/dbg.clj` because another worker owned a file of that name); leftovers in `/tmp` are now removed at the start and end of every run.

## E04–E07 — Automatic checks after every change: two development versions, both stopped early (2026-12-11)

**Hypothesis.** The largest removable cost in E02 (reader and compile errors: 21% of turns, both failures) can be removed without new tools and without prompt changes, by appending deterministic feedback to the results of the conventional tools: (1) repair unbalanced closing delimiters from indentation when that is safe, (2) report the clj-kondo findings the change introduced, (3) do the same for files changed through `bash`.

**Configurations** (`bench/src/bench/configs.clj`): `check` = same four tools, same schemas, same system prompt as `conv`; only tool *results* differ. `repl` = `check` + `clj_eval` (persistent JVM, safe reload) + `clj_test` (fresh JVM, condensed report). `full` = `repl` + `clj_outline`, `clj_replace_form`, `clj_insert_form`.

**v1 (E04, stopped after 13 of 24 runs)** [M]. Against E02 on the 7 tasks both had finished: turns −25%, output tokens −27%, reader-repair turns −58%, compile-repair turns −87%; all confidence intervals include 0 (partial data). Events: 5 repaired edits/writes, 3 files left unreadable by shell edits, 1 unreadable edit not repaired, 10 lint notes, 2 nesting notes. Two observations from traces ended this version:
- The repair note said only *that* closers had been re-inferred "in lines 1–20". In `st-07 r1` the model distrusted three correct repairs in a row, re-read the file each time and blamed the tool for its own later mistakes. [J] A repair the model cannot verify at a glance costs more than it saves.
- 39% of all edit calls in E02 come in turns with several edits to the same file. Checking after each of them judges states the model never intended (and one lint note in a v1 run was stale by the time the model read it).

**v2 (E05 `repl`, E06 `full`, E07 `check`; stopped at 20, 20 and 16 of 24 runs)** — changes: the note names every changed line and shows it as it is now on disk; one check per file per turn, after the last edit; shell-edited files are repaired too; refusal rules (foreign character literals such as `'['`, more than two changed lines per top-level form); compute-time budget.

Results on the 7 tasks all four experiments completed (task means; paired difference vs. `conv` with 95% bootstrap CI over tasks; `*` = CI excludes 0) [M]:

| metric | conv (E02) | check (E07) | repl (E05) | full (E06) |
|---|---|---|---|---|
| runs / passed (all tasks) | 24 / 22 | 16 / 13 | 20 / 18 | 20 / 18 |
| turns | 18.6 | 13.4 (−28% *) | 17.0 (−9%) | 15.0 (−19%) |
| output tokens | 8,413 | 8,373 (0%) | 7,495 (−11%) | 7,452 (−11%) |
| reader-repair turns | 2.81 | 0.07 (−97% *) | 0.24 (−92% *) | 0.00 (−100% *) |
| compile-repair turns | 1.24 | 0.93 | 0.86 † | 1.38 † |
| failed tool calls | 1.10 | 0.74 | 2.62 | 2.38 |

† *Correction (same day, found while preparing the E08 analysis).* The phase attribution did not recognise the condensed pass message of `clj_test` ("… assertions: all passed.") nor a successful `clj_eval` as a clean verification, so for `repl` and `full` a repair phase lasted until the next shell command; the first version of this table showed 2.48 and 1.76. With the attribution fixed (`bench/src/bench/analyze.clj`: the pass messages of `clj_test` and of the automatic verification count as passing tests; `clj_eval`, `clj_test` and clojure-mcp's `clojure_eval` count as JVM runs like `clojure …` in the shell; stalls and timeouts count as runtime failures) the values are 0.86 and 1.38. Rows for `conv` and `check` and all reader-repair numbers are unchanged (checked by diffing the phase reports before and after).

- [M] **The delimiter problem disappears** (reader-repair turns −92…−100%, the only effect whose interval excludes 0 in all three). No run failed for syntactic reasons; in E02 both failures were delimiter spirals.
- [M] **Pass rate did not improve** (49/56 = 88% pooled vs. 22/24 = 92%; pooled Wilson intervals overlap widely). Paired by task on the 7 shared tasks the difference is −12 points for `check` (bootstrap interval −26…−2, excludes 0 on 16 unbalanced runs), −2 for `repl` and −12 for `full` (intervals include 0): a lower pass rate with the checks cannot be excluded from these partial data; E08 repeats the comparison balanced and interleaved. Every one of the seven failures was read in full: five are *specification* errors — the code is clean and passes the visible tests but implements an edge case differently from what the task states (`st-01` duplicate ids within one file ×2, `st-04` `dedupe-by` semantics ×2, `st-07` tie-breaking in a "behaviour-preserving" rewrite); one is a compute timeout caused by a test the model wrote that deadlocks (three `clojure -M:test | tail` calls of 260–300 s without any output); one followed a wrong automatic repair (below).
- [J] On these tasks correctness is limited by *what the model chooses to verify*, not by syntax. With tools that remove syntax work the next bottleneck is visible: hidden edge cases, hanging tests, unverified "equivalent" rewrites.

**Three defects found in v2, all from reading traces** [M]:
1. *A wrong repair* (`e06 st-08 r3`, turn 6). The model wrapped a function body in a new arity clause; one `)` was missing at the end of the body. The repair added it — and also rewrote `(let [[path lo hi] args` / `actual (lookup path)]` into `(let [[path lo hi args` / `actual (lookup path)]]`, moving a closing bracket out of the *middle* of a line. Cause: parinferish's indent mode re-parents on any deeper-indented line (here the model's continuation line was one column deeper than convention); parinfer proper only ever rewrites the closers at the end of a line. The model noticed at once (the note showed the lines), but needed four turns to undo it. The same parinferish behaviour produced false "check the nesting" notes on three later edits.
2. *Version mixing.* E05/E06 were started three minutes before the two-line refusal rule was added to `formwork.repair`, E07 seven minutes after. The wrong repair above (three changed lines) would have been refused in E07. Runs now record a hash of all harness and formwork sources plus the git commit (`:code` in `metrics.edn`), and compared configurations run in *one* experiment with shuffled jobs.
3. *Nesting notes identified by line range.* The note for a pre-existing disagreement reappeared whenever the lines shifted, and it named a 100-line range without saying what was wrong.

**Decision.** Stop v2, fix the repair engine and the notes (next entry), add hang diagnostics, re-run all four configurations in one interleaved experiment (E08).

**Limitations.** Unbalanced, partial samples; E02 ran earlier under lower server load (prompt evaluation is 7% of compute time alone and 10–16% when nine runs interleave on the single slot, so compute seconds are biased against the later experiments by up to ≈10%; turns and output tokens are not affected).

## Repair accuracy — synthetic benchmark and real errors (2026-12-11)

**Question.** How often is an indentation-based repair exactly right, how often silently wrong, and what does each safeguard buy?

**Synthetic benchmark** (`bench/scripts/repair_bench.clj`; no model). 400 source files (30–600 lines) sampled from 20 vendored Clojure projects; eight kinds of delimiter damage injected into a random form of each (3,152 damaged files, 3,047 of which no longer read); the repaired text is compared with the original token by token. Policies: `trail` = formwork v3 (own inference, only closers at line ends, ≤2 changed lines per top-level form); `legacy` = formwork v2 (parinferish per unreadable form); `whole` = parinferish over the whole file; `trailing` = append/remove closers at the end of the file only (the policy several recent tools retreated to). Log: `results/logs/repair-bench-v3.log`.

| injected error | n unreadable | trail: exact / wrong / refused | legacy | whole file | trailing only |
|---|---|---|---|---|---|
| last closer dropped | 400 | 400 / 0 / 0 | 400 / 0 / 0 | 394 / 6 / 0 | 66 / 0 / 334 |
| two last closers dropped | 390 | 390 / 0 / 0 | 389 / 0 / 1 | 384 / 6 / 0 | 68 / 0 / 322 |
| inner closer dropped | 387 | 386 / 0 / 1 | 386 / 0 / 1 | 381 / 6 / 0 | 0 / 17 / 370 |
| extra closer at the end | 400 | 400 / 0 / 0 | 399 / 0 / 1 | 394 / 6 / 0 | 76 / 0 / 324 |
| extra inner closer | 386 | 386 / 0 / 0 | 356 / 0 / 30 | 380 / 6 / 0 | 0 / 21 / 365 |
| wrong closer type | 400 | 400 / 0 / 0 | 400 / 0 / 0 | 394 / 6 / 0 | 0 / 0 / 400 |
| closer moved to another line | 286 | 286 / 0 / 0 | 285 / 0 / 1 | 283 / 3 / 0 | 0 / 0 / 286 |
| **opener dropped** | 398 | 0 / 359 / 39 | 0 / 338 / 60 | 0 / 372 / 26 | 0 / 26 / 372 |
| all | 3,047 | 86.9% / 11.8% / 1.3% | 85.8% / 11.1% / 3.1% | 85.7% / 13.5% / 0.9% | 6.9% / 2.1% / 91.0% |

- [M] For every kind of *closer* error the v3 engine is exact in 2,648 of 2,649 cases and never wrong. The 105 "moved closer" cases that still read (balanced but mis-nested) are all found by the indentation check.
- [M] A dropped *opening* delimiter cannot be restored by a policy that only touches closers: 90% of those cases come back readable but different. They are indistinguishable from "extra closer" by structure alone. [J] This is the residual risk of any closers-only repair, and the reason a repair must be shown to the model rather than applied silently. How often a model drops an opener is an empirical question about the model (below: none among the 10 real cases that could be classified so far).
- [M] Whole-file inference is wrong on every damaged copy of the files whose healthy text it would also change (6 of 400 files under parinferish, 3 of 400 under formwork's inference); scoping the repair to forms that do not read removes that failure class.
- [M] Without the two-line limit the v3 engine gives 86.9 / 11.9 / 1.1: exact repairs change 1 line (2,362) or 2 lines (286), never more; the limit costs no exact repair and stops 5 wrong ones. It exists for real-world input, where stale indentation elsewhere in the form would otherwise be "repaired" too.
- Cost: median 5.3 ms, p95 17.6 ms per file.

**Real errors** [M].
- E01, effort `none`: 8 generations that did not read were repaired — 3 then pass their tests, 4 are structurally right but fail for unrelated reasons (wrong `cond` clauses, wrong return type, index error), and 1 was *balanced but wrong*: the model had written `'['` for a character, so the reader error was far from the cause and the 4-line "repair" hid it. → foreign-literal detection (repair refused, hint "characters are written `\[`") and the line limit.
- E02 traces replayed: 5 break events whose file state could be reconstructed; a repair was offered for all 5; where the model's own next fix is comparable (2), 1 is identical and 1 differs because the model rewrote the content.
- v2 runs: every repair note was read in the traces of failing runs; the one wrong repair is defect 1 above.
- [J] Evidence that indentation is the better witness of intent than the delimiter count for this model: in the one case where they were *deliberately* different (the wrapped body in `e06 st-08 r3`) the model had shifted the new lines by exactly one column so that the untouched body stayed correctly nested — it tracks indentation while miscounting closers.

**Limitations.** The synthetic distribution is uniform over injected kinds, the real one is not; real-error counts are small (13, of which 3 could not be classified). Every automatic repair, refusal and nesting note is now logged with the text the model produced (`:check-detail` in the trace), so that the real distribution accumulates with every run and can be replayed against other policies.

## Design iteration v3 — what changed and why (2026-12-11)

1. **Own inference engine** (`formwork/src/formwork/infer.clj`, 250 lines, no dependencies): the rule "a line starting at column x ends every form opened at or right of x" applied to line *trails* only (closers at the end of a line, including dangling closer-only lines). A closer in the middle of a line is never moved; if one does not match, or the top-level form ends mid-line with code after it, or an indented line is outside every form, or the form contains tabs or an unterminated string, the repair is refused and the reader's message is passed on. Trail rewrites are minimal (longest common subsequence), so the note reads "line 206: added `)`" instead of "removed `]`, added `)]`".
2. **Nesting notes say what and where**: "line 6 `:else 2)` is indented as part of `(cond` (line 4), but the delimiters end that form on line 5"; identity is the text of the line, not its number.
3. **Hang diagnostics** (`resources/formwork/hang.clj`). A deadlocked test costs a whole tool timeout and returns nothing; the model then retries with longer timeouts (E07 `st-02 r3`: 860 s of a 900 s budget). Now: (a) `clj_eval` runs on a watched thread — timeout or *stall* (no CPU use in the JVM while the thread waits, without timeout, on a promise/future/lock/latch/queue) interrupts it, reports what every thread inside project code is waiting for and where, and keeps the REPL and its state alive unless the code ignores the interrupt; (b) a watchdog in the test JVM does the same for a running test ("TEST STALLED in kv.cache-test/x … thread main — deref of a promise that nobody has delivered — kv.cache/fetch! (cache.clj:27)") after 20 s instead of 180–300 s.
4. **JVM guard on the user-level classpath** (`resources/formwork/guard/user.clj`, one `:local/root` entry in `~/.clojure/deps.edn`): the watchdog and the abbreviated failure reports apply to test runs started in *any* way, including `clojure -M:test` through the shell tool — "help the model must choose to call is not called". It arms itself only when `clojure.test` is loaded and only ever stops a running test.
5. `check` therefore now means: everything that needs no new tool (repair, lint delta, nesting notes, guard). `repl` and `full` add tools.

Scripted verification without model calls: `formwork` test suite (17 tests, 159 assertions), harness scenarios for batched edits, shell edits, stalled/spinning/sleeping evaluations and tests (`scratchpad/test_*.clj`).

## Method note — three hygiene defects found and closed (2026-12-11)

All three were found by reading code or by the sub-agents' reports, none by a symptom; for each, every trace produced so far was searched and no run was affected.
- **Inherited environment.** The REPL JVM of `clj_eval` was started with `:env nil` (a map was called as a function), i.e. with the harness's own environment, as the sandbox user. Model-written code could have read it. Search of all traces for `getenv`, `printenv`, `/proc/*/environ`: no occurrence. Fixed (`sandbox/env-for`); the affected runs (E05/E06) were stopped.
- **Hidden tests left behind.** The evaluation copy of a workspace (with hidden tests) stayed in `~/eval` of the worker and was readable by the next run on that worker. Search for `/home/agentN/eval` and hidden test file names in all traces: no occurrence (the model does *speculate* about hidden tests in its reasoning, in 4 runs, but never looked for them). Now deleted after scoring; worker homes are emptied before every run.
- **World-readable scratch directories** of two task-authoring sub-agents in `/tmp` held storefront hidden tests for about an hour. No storefront task had been run yet; no trace mentions the directories. Now mode 700.

## Comparison arms prepared — clojure-mcp and Pi (2026-12-11; no model results yet)

Both arms were built by sub-agents and checked without model calls (clojure-mcp: `bench/scripts/smoke_mcp.clj`, 38 scripted checks; Pi: two smoke runs through the model, `results/e10-pi-smoke`). Facts below are from those checks [M]; they describe the tools, not agent performance.

**clojure-mcp v0.7.0** (tag commit `bbb0a9f`; `bench/src/bench/tools/mcp.clj`; tool definitions recorded in `bench/resources/clojure_mcp/*.json` and compared with the live server at every start).
- `cmcp-repl` = the harness's four conventional tools + the server's `:repl` profile (`list_nrepl_ports`, `clojure_eval`, `paren_repair`). `cmcp-full` = only the server's default tools (16: `read_file`, `grep`, `glob_files`, `clojure_inspect_project`, `list_nrepl_ports`, `deps_grep/read/list`, `clojure_eval`, `bash`, `clojure_edit`, `clojure_edit_replace_sexp`, `file_edit`, `file_write`, `paren_repair`, `scratch_pad`) without its four LLM sub-agent tools (they need a model key of their own). The harness starts an nREPL 1.3.1 server with the project's `:test` alias for it.
- Size of the tool definitions sent with every request: `conv` 1.6k characters, `cmcp-repl` 5.7k, `cmcp-full` 30.5k (`clojure_edit` 3.2k, `scratch_pad` 3.8k, `read_file` 2.9k, `clojure_edit_replace_sexp` 2.8k, `clojure_eval` 2.0k of description each).
- Delimiter handling, observed: `clojure_edit` with closers missing at the end → completed silently (the result is only a diff; empty if nothing else changed). `clojure_edit` with one closer too many *inside* the form → accepted without notice, and the code means something else (`(str/join "." (map #(…) path))` became `(str/join "." (map #(…)) path)`). `file_edit` whose new text is three closers short → silently repaired; `file_edit` whose new text loses a string quote → reported as success, file left unreadable. `clojure_edit_replace_sexp` does not repair (error with position). `paren_repair` on request: reports "Fixed" with a diff, "No changes needed" or "Could not repair".
- Other observed behaviour: an edit before `read_file` is refused ("File has been modified since last read"); namespaces are not reloaded automatically; eval errors show message and class (no `ex-data`); a timed-out eval returns no partial output, and a second eval sent in the same turn right after a timeout is lost; `bash` rejects paths outside the workspace (including `/dev/null`, `/tmp`), keeps the first ≈8,000 characters of output and does not flag non-zero exit codes; `file_write` reformats with cljfmt.
- Timings: server start 4.5–5.9 s (outside the measured agent time), `clojure_eval` 45–59 ms warm.
- Fairness notes for interpretation: start-up cost is not charged to clojure-mcp (the harness's own REPL start is charged to the first `clj_eval`); dead processes are restarted by the harness; silent repairs leave no trace in results, so they cannot be counted; with a `port` argument `clojure_eval` reaches any nREPL on localhost (traces must be checked for foreign ports).

**Pi 1.9.1** (`bench/src/bench/pi.clj`, `bench/scripts/model_proxy.sh`): Pi runs headless (`--mode json --no-session --approve --offline`) as the sandbox user; a local nginx on 127.0.0.1:8089 adds the API key, so no credential enters the sandbox (while it runs, any local user can reach the model through it). Pi's event stream is stored verbatim and converted to the harness's trace format. Differences from the main harness that limit comparability: no turn limit, no compute budget, own retry and compaction logic, parallel execution of the tool calls of one response, no default bash timeout, server timings are not available (cost comparisons must use tokens and turns). Pi's default system prompt is 2,707 characters (of which 1,284 describe Pi's own documentation) and its four tool definitions 2,841; the first request has ≈1,583 prompt tokens against 919 for `conv`. Smoke: st-06 and st-07 both passed (11 and 8 turns).

## Design iteration v4 — automatic verification (2026-12-11; design and scripted checks, model results in E08b)

**Observation that motivated it** [M, E02/E04–E07 traces]. After almost every change the model's next call is a test run, and the turn after that reads its result. The test run is predictable, costs ≈1–2 s of CPU (fresh JVM, the 76 tests of the storefront: 2.15 s; of which JVM + clojure.core 0.3 s, test-runner 0.8 s, malli 0.8 s) and no model capacity; the turn that asks for it costs a queue slot, re-reading of the conversation and usually some reasoning.

**Hypothesis** [H]. Running the project's tests automatically after the last change of every turn, and appending a delta-style result to the tool result the model reads anyway, removes one inference cycle per edit-test iteration without any new tool or prompt text.

**Design** (`formwork/src/formwork/verify.clj`, pure; harness side `bench/src/bench/tools/verify.clj`; product side `formwork verify` and the Pi extension).
- Trigger: the *last* tool call of a turn, and only if Clojure files or `deps.edn` differ from the state for which the model last saw a result of the whole suite. Not triggered when a changed file does not read (the delimiter check has already said so), when the model itself ran the whole suite in this turn (its own output is the result; recognised from the command and the summary line), or when the project has no `:test` alias. Disabled for the rest of the run if one run takes longer than 45 s.
- Fresh JVM, the project's own test command, the JVM guard active (20 s stall watchdog), deadline 60 s.
- What is appended (examples from a scripted scenario on st-05):
  - `Tests were run automatically after your changes: all 6 pass (10 assertions).`
  - `…: 2 failures, 3 errors in 4 of 6 tests (now passing: empty-report-test).` + the details of at most three failing assertions *that the model has not been shown yet* (identity: the condensed report block without line numbers, gensym numbers and object hashes).
  - `…: no change - still 2 failures, 3 errors in 4 of 6 tests (report-test, …).`
  - `…, but the code does not load:` + the compiler's message (two lines instead of a stack trace).
  - the watchdog's report when a test stalls.
- "Newly failing" is only claimed against a complete earlier report; after a run the model saw only partly (`| tail`), the names are forgotten instead of guessed.

**Defects found by scripted scenarios before any model run** (11-step scenario, `scratchpad/test_verify.clj`): a second run after the model's own run when the command contained `sed -i` (the subset-flag pattern matched `-i`); "newly failing: all tests" after a load error; identical failure details repeated after every edit (object hashes differed). All fixed; the scenario and the unit tests (`formwork/test/formwork/verify_test.clj`) pin the behaviour.

**Product port** (after the experiments were started, so E08b measures the harness implementation and E13 the Pi extension *without* verification): `formwork verify` keeps its state in the project's state directory (`verify.edn`: file stamps, failing test names, failure identities shown); `formwork test all` and `formwork verify --seen` (the harness reports a run the agent made itself) update it; the next version of the Pi extension counts the tool calls of an assistant message and runs the verification after the last result, after the checks of sibling results have finished (`adapters/pi/formwork-next.ts`, tested against a scripted stub server: repair note, lint delta, verification delta, no duplicate run).

**Also built in this iteration** (no model results): `formwork mcp` (stdio MCP server; since an MCP server cannot see the harness's own edits, pending checks run before every tool call and their note is put in front of the result; six tools, 3.5k characters of definitions); `formwork guard on|off|status` (installs the JVM guard into the user-level `deps.edn` with rewrite-clj, comments and formatting preserved); `bench/scripts/idiom.clj` (post-hoc idiom and shape metrics against the reference solution).

## Method note — what the single model slot means for time measurements (2026-12-11, during E08–E13)

[M] Three simultaneous requests completed after 1.6, 3.2 and 4.9 s: the server has one slot and serves strictly in sequence. While 17 workers of five experiments were active, a turn took 41 s of wall-clock time on average, of which 0.7 s was prompt evaluation and 2.3 s generation (224 turns of 22 runs in progress); the rest is the queue. Under this load only about half of the prompt tokens of the experiments started last were served from the prefix cache (E08b 57%, E11 50%; E08, which ran alone for its first half hour, 82% so far) against 95% in E02 with three workers — the cache does not hold 17 interleaved conversations. Prompt evaluation per turn: 0.17 s in E02, 0.33–1.11 s now.

Consequences: (1) wall-clock time per run is meaningless in these experiments and is not reported; "compute seconds" (server-side prompt + generation time + tool time) is. (2) Under heavy interleaving, prompt-evaluation time is inflated by cache misses that a single user would not have; comparisons of compute seconds are only made between arms that ran interleaved in the same experiment, and turn and token counts are the primary cost metrics. (3) The capacity of the whole programme is bounded by the slot: ≈80 standalone-task runs per hour.

## Method note — too many interleaved conversations defeat the prefix cache; comparison arms paused (2026-12-11, 12:36)

[M] Between 12:26 and 12:36, with 17 agent workers of five experiments plus two workers of the edit benchmark active, the three experiments run by the main harness completed 93 turns. Their slot time was 375 s: 219 s generation and 156 s prompt evaluation; only 25% of prompt tokens came from the prefix cache (937,585 evaluated against 317,070 cached), and a turn waited 77 s on average. For comparison: 95% cached in E02 (3 workers), and prompt evaluation was 7–16% of compute time with up to 9 workers (E05–E07). The cache evidently holds on the order of ten conversations of this size, not twenty; beyond that every turn re-reads its whole conversation, and about 40% of the single slot's time is lost.

Decision: the clojure-mcp arm (E11, 3 of 48 runs finished) and the Pi arms (E13, 9 of 32 finished) were stopped at 12:36 and will be resumed (both runners skip finished runs) when E08, E08b and E09 have finished. The seven runs in flight were discarded without a record.

Consequences for interpretation:
- Compute seconds of runs made between about 11:55 and 12:36 contain inflated prompt-evaluation time. Turn counts, token counts and outcomes are unaffected. Compute seconds are therefore reported per experiment with the cached share next to them, and compared only between arms that ran interleaved.
- The Pi runner's per-run wall-clock limit (45 min) could be reached under this load by long runs; finished Pi runs are checked for that outcome before use.
- [J] For any deployment of this server with several agents, concurrency above the cache's capacity is counter-productive: it lowers total throughput. Capacity planning for local inference has to count *conversations kept warm*, not requests per second.

## Method note — the slot is saturated; budget and stopping plan for the remaining experiments (2026-12-11, 12:50)

[M] After pausing E11 and E13 (11 agent workers + 2 edit-benchmark workers left): 79% of prompt tokens cached and 32 s per turn at 12:40 (200 s window); 75% cached and 35 s per turn over the ten minutes to 12:45. In that window the agentic runs completed 16.1 turns per minute with a mean slot time of 2.73 s per turn and 29.9 s of waiting per request; tool execution took 2.2 s per turn. Together with the edit benchmark's requests the slot is busy about 90% of the time. For comparison, E02's own traces: 2.34 s slot time and 3.4 s tool time per turn.

[J] So the programme is bounded by generation time, not by the number of workers: about 20 requests per minute whatever the concurrency, and more workers only lengthen the queue (and, above about ten conversations, destroy the cache). The remaining experiments are therefore budgeted in slot time.

**Plan (decided before seeing any result of E08–E13)** — in order of information per slot minute:

| # | experiment | size | est. slot time | question it answers |
|---|---|---|---|---|
| 1 | E08, E08b (running) | 96 + 48 runs | ≈60 min left | the comparison of E04–E07 again, balanced and interleaved, with the v3 tools, on the same eight standalone tasks; does automatic verification add to it |
| 2 | E09 (running) | 480 trials | ≈20 min left | edit interfaces in isolation |
| 3 | E16 effort × tooling | conv and best arm at effort `none` and `low`, 8 st tasks × 2 reps = 64 runs | ≈25 min | can tooling substitute for reasoning (the central question) |
| 4 | E14 idiom interventions | 161 problems × 5 variants, single shot | ≈60 min | which idiom intervention changes the code, and at what cost |
| 5 | E13 Pi (resume) | 23 runs left | ≈30 min | does the effect carry over to an existing harness |
| 6 | E11 clojure-mcp (resume) | 45 runs left; at least two repetitions (29 more runs) | 20–30 min | does clojure-mcp already solve the problem (the only agentic data on it: 3 runs so far) |
| 7 | E17 storefront, development split | 9 tasks × 2 reps × 3 arms (conv, best, best+map) | ≈70 min | the second task family (larger project, never run so far); choose the final configuration; does a project map help |
| 8 | E18 final evaluation, held-out val + test | 8 tasks × 3 reps × 2 arms (conv, final configuration) | ≈65 min | confirmatory comparison on tasks never used for design |

*Correction 12:56, same day.* The first version of this table called E08 "a second task family" and allowed E11 to be cut to one repetition. Both were errors of mine about my own programme: E02–E08 all use the same eight standalone tasks, and E11 is the only agentic data on clojure-mcp. Rows 1, 6 and 7 were corrected. When I made the correction I had seen partial pass counts of E08 and E08b (44 and 12 runs), no result of E11, E13 or E15.

**Stopping criteria.** No experiment beyond this list. No further design iteration after E17: whatever configuration E17 selects is evaluated once in E18, and E18 is not repeated or extended whatever it shows. If the slot budget runs out, items are dropped from the bottom of 3–6 (not 7–8). An arm is stopped early only for a harness defect, never for its results.

## E01c — How idiomatic are the single-shot solutions? Offline baseline (2026-12-11; no model calls)

**Question.** Before testing idiom interventions (E14): how much is there to improve, by measures that do not need a judge?

**Method.** `bench/scripts/idiom_oneshot.clj` over the stored E01 generations (161 problems, three effort levels), passing solutions only: splint 1.26.0 findings (style and idiom rules; `naming/lisp-case` ignored because the dataset dictates snake_case names, `lint/prefer-method-values` ignored because it is a matter of taste on Clojure 1.12); clj-kondo warnings; explicit loop forms (`loop`, `recur`, `dotimes`, `while`); state forms (`atom`, `swap!`, `volatile!`, transients, …); code lines; maximum nesting depth; number of definitions.

**Results** [M] — means over passing solutions

| effort | passing | splint findings / solution | solutions with ≥1 finding | solutions with a loop form | with a state form | code lines | max depth | definitions |
|---|---|---|---|---|---|---|---|---|
| none | 100 | 0.33 | 28.0% | 16.0% | 1.0% | 15.5 | 6.0 | 1.05 |
| low | 129 | 0.38 | 25.6% | 24.0% | 1.6% | 18.6 | 6.5 | 1.23 |
| high | 133 | 0.38 | 27.8% | 24.8% | 0.0% | 20.0 | 6.6 | 1.35 |

Most frequent splint rules: `style/apply-str` (`(apply str …)` where `clojure.string/join` is meant), `style/prefer-clj-math` (`Math/abs` instead of `clojure.math`), `style/apply-str-reverse`. clj-kondo warnings: 0.02–0.05 per solution.

**Interpretation.**
- [M] Mutable state is practically absent (0–2 of 100–133 solutions). The "imperative translation with atoms" failure that the brief anticipates does not occur for this model on small functions.
- [M] About a quarter of the solutions use an explicit loop; not all of those are un-idiomatic (early exit, several accumulators). More thinking produces *more* loops and longer code, not fewer.
- [M] The findings a style linter raises are mostly small library-choice nits; three rules account for most of them.
- [J] On single functions there is little headroom for idiom interventions as far as mechanical measures can see. Whether prompts, examples, lint feedback or a review pass change even that, and what they cost in correctness and tokens, is E14.

**Limitations.** Mechanical proxies only; "simple" and "well named" are not measured. HumanEval functions are small and algorithmic — design-level idiom (data orientation, pure core, namespaces) does not arise here; it is examined on the project tasks with `bench/scripts/idiom.clj`.

## Model specialization — data pipeline built, no training run (2026-12-11)

**Constraint.** [M] Every training and model-management route of the server answers 403 to the provided key; the sandbox has no GPU and no weights. The user offered a full-access key; none was provided during the session. No training was attempted.

**Built and verified** (`training/`, details and commands in `training/README.md`):
- `build_dataset.clj trajectories`: selection of passed, self-terminated, lint-clean, spiral-free runs of development tasks; chat-format JSONL with tool definitions. [M] E05 `repl`: 20 runs → 12 eligible → 11 trajectories over 6 tasks; conversation length median 7,367 tokens, maximum 24,091; 6 of 11 fit in 8,192 tokens, 8 in 16,384.
- `build_dataset.clj episodes`: [M] E02/E05–E07 (80 runs): 170 repair episodes — 77 runtime exceptions, 46 failing tests, 30 compile errors, 17 reader errors; 114 resolved within two turns, 15 longer than five turns, 28 open at the end.
- `mutants.clj`: seeded single-token faults verified by a project's own tests. [M] On the storefront base: 245 candidate faults; 40 tried in 92 s → 33 tasks, 6 not detected by the tests, 1 no longer loads; 10 of 10 generated tasks passed the benchmark validator. The output was deleted because that project carries the evaluation tasks.
- `train_unsloth.py`: **not executed** (syntax-checked only). Follows Unsloth's published Qwen4 recipe; deviations are marked in the file.

**Interpretation.** [J] The project's own runs are a format test, not a training set: 11 usable trajectories on 6 tasks against the ≥1,000 trajectories over hundreds of tasks that published gains used. The bottleneck for specialization here is verified tasks, then slot time to generate trajectories (≈80 runs per hour), then a training route. [H] If done, the target should be efficiency inside the frozen harness (fewer turns per solved task), since the remaining failures after tooling are requirement misses, not Clojure knowledge — to be revisited with the final results.

## Integration work without model results — hook adapter, own lexer (2026-12-11)

- `formwork hook [--verify batch|each|off]`: one command for harnesses with Claude-Code-style command hooks (event JSON on stdin; `additionalContext` / `decision: block` on stdout). SessionStart → snapshot; PostToolUse → the after-edit or after-command check; PostToolBatch → automatic verification; Stop → blocks once when the tests fail. [M] Verified with synthetic events only (`scratchpad/hooktest.sh`: nine scenarios incl. repair note, verify delta, no duplicate after the agent's own full test run, `stop_hook_active`, malformed input). Not run inside Claude Code. A test inside Qwen Code (same hook protocol family) was delegated; see the entry on it.
- `formwork-next.ts` (Pi): verification after the last tool result of an assistant message; [M] exercised against a scripted stub model (eight scenarios), not yet with the real model.
- `formwork.forms` now tokenizes with `formwork.infer/lex`; the parinferish dependency is gone from the product (it remains in `bench/` for the repair comparison). [M] 20 tests, 187 assertions pass.
- [M] Limit found while testing the JVM guard: a project that has its own `user.clj` on the classpath shadows the guard's `user.clj`; the guard is then not loaded (hanging test → the outer 60 s timeout). Documented in the README; a fix would have to load the guard another way (e.g. a `-e` in the alias or a Java agent).

## E15 — Storefront pilot (2026-12-11, 12:41–12:56; stopped on purpose, not analysed for conclusions)

Purpose: check that the storefront tasks run through the harness in the baseline and in the automatic-verification configuration before the storefront experiment proper. 3 development tasks × `conv`, `auto-repl` × 1 repetition, 2 workers. [M] One run finished (`auto-repl`, sf-08: passed, 19 turns, 9,838 output tokens, largest prompt 26,986 tokens; the automatic verification ran the 76 visible tests in 2.2–2.8 s per change); the `conv` run in progress showed normal operation over 9 turns. With the two additional conversations the cached share of prompt tokens fell from 75% to 63% and prompt evaluation rose to a quarter of slot time, so the pilot was stopped at 12:56 after it had answered its question; the two runs in flight were discarded. [J] Storefront conversations are about twice as large as standalone ones (27k against 13k tokens at their largest), so the storefront experiment has to run with fewer simultaneous conversations (≤6) and on its own.

## Method note — experiments now run one after another instead of side by side (2026-12-11, 12:57)

[M] With 13 conversations the cached share was 63% and prompt evaluation a quarter of slot time (10 minutes to 12:55: 154 turns, slot 456 s = 113 s prompt + 343 s generation). Since throughput is bounded by the slot (previous note), running experiments side by side gains nothing and loses the cache. E08 (50 of 96 runs recorded) was therefore stopped at 12:57 and will be resumed when E08b has finished; the six runs in flight were discarded without a record and will be run again from the start. Which experiment waits was decided by which result is needed first (E08b determines the configuration of the following experiments), not by any outcome.

Consequence for interpretation: the arms of E08 and E08b are no longer interleaved in time. Outcomes, turns and tokens do not depend on load; compute seconds do (through cache misses) and are compared only within an experiment.

## E19 — Sampling settings (2026-12-11; started 13:02, single shot, results to follow)

**Why.** [M] A seeded probe (same prompt, `seed` 4242, thinking off, 120 tokens) shows which sampling the server applies when thinking is off: the default request and an explicit `temperature 1.0, top_p 0.95, top_k 20, min_p 0, presence_penalty 0` produce the same first five of eight lines and then diverge in one token; `min_p 0.05` differs from the second line on; the model card's non-thinking recommendation (`temperature 0.7, top_p 0.8, presence_penalty 1.5`) differs from the first token. So the server keeps the thinking-mode sampling when thinking is switched off; the vendor's non-thinking settings are *not* applied. E01's `none` arm therefore measured thinking off with thinking-mode sampling.

**Design.** HumanEval-Clojure (repaired, 161 problems), one sample per problem, variants: `none` (replicate of E01's arm: run-to-run noise), `none+t07` (T 0.7, top_p 0.8), `none+nt` (the same plus presence_penalty 1.5, the vendor's recommendation for non-thinking mode), `low+t06` (thinking at low effort, T 0.6). Paired with E01's arms by problem (exact McNemar).

**Budget.** ≈650 requests, ≈20 minutes of slot time; runs in the gaps of the agentic experiment with two workers. The idiom experiment (E14) follows in the same queue.

## Qwen Code — the hook adapter inside a real harness (2026-12-11; delegated test, verified by spot checks)

**Question.** Does `formwork hook` work in a harness with Claude-Code-style command hooks when it is actually run there, not only against synthetic events?

**Method.** A sub-agent of the supervisor installed Qwen Code 0.29.9 (npm, `/opt/node`), ran it headless as an unprivileged user (`agent50`) against a scripted stub model server for the scenarios, and once against the real model through the key-injecting proxy (task: the standalone debugging task `st-05`'s project, development split). Its files: `formwork/adapters/qwen-code/` (settings, README). I checked its claims against its captured request logs: the three verification notes are present in `tool` messages of the real run's last request, the run exited 0, and the traced `connect` calls show no TCP connection other than to 127.0.0.1.

**Results** [M] (stub runs unless stated)
- All four hooks fire in headless mode; a note is appended to the tool's own result text inside the `tool` message of that call and reaches the model in the next request. Repair after `edit`, repair after `sed -i` through the shell, lint delta after `write_file`, test delta after the last call of a batch, and a `Stop` block (a new `user` message with the note) all arrived as designed. 50–120 ms per hook call; 1.1–2.3 s per test run on that project.
- Real-model run: 9 requests, 196 s, six edits; the three test notes (two failing states with deltas, then "all 6 pass") were in the model's context; no repair or lint note occurred because the edits were clean; final state green.
- **Defects found in `formwork hook`** — both fixed the same day (`cli.clj`), verified with synthetic events (`formwork/test/hook_scenarios_2.sh`), re-test inside Qwen Code delegated:
  1. A shell command that exits non-zero raises `PostToolUseFailure`, which the adapter ignored: files changed by such a command were neither repaired nor checked, and since the verification step assumed an unreadable file had been reported already, a session could end with a broken file and no note. Fix: the failure event is handled like `PostToolUse`; `Stop` now blocks once when a changed file does not read.
  2. Qwen Code waits 15 s for a `PostToolBatch` hook and drops later output; formwork had recorded an 18 s test run as shown, so the report was lost. Fix: `--batch-budget SEC` — a run that exceeds the budget is abandoned unrecorded, later batch hooks skip, the `Stop` hook still runs the suite.
- **Harness behaviours to live with** [M]: Qwen Code HTML-escapes `<` and `>` in hook text added to tool results (`->>` arrives as `-&gt;&gt;`); `Stop` blocks only once per prompt; after an automatic repair the harness's own "file changed since you read it" guard refuses the next `write_file` to that file until it is read again; project-level hooks load only from a trusted folder in headless mode.

**Interpretation.** [M] The push design carries over to a second harness through one generic command and a settings file. [J] Two of the three defects that mattered were found only by running inside the harness: synthetic events written from documentation did not include the failure event or the harness's time limit. Adapters for further harnesses must be tested in the harness, and the Claude Code adapter stays marked untested.

**Limitations.** One real-model run; headless mode only; one version.

## Repair benchmark re-run with the final code (2026-12-11, 13:04)

[M] `bench/scripts/repair_bench.clj 400` with the current sources (`results/logs/repair-bench-v4.log`): identical to the v3 table except for the dropped-opener row (trail 0 / 357 / 41 instead of 0 / 359 / 39; three more damaged files are classified "not a delimiter error" since the benchmark's tokenizer is now formwork's own lexer instead of parinferish). All closer-error rows are unchanged: 2,648 of 2,649 exact, none wrong, one refused. The report uses the v4 numbers.

*13:08.* With E08b, the edit benchmark and the single-shot queue alone the slot was busy only about three quarters of the time (E08b: 160 s of slot time in 300 s), so E08 was resumed with four workers (46 runs to go; seven agentic conversations in total, 87% of prompt tokens cached in the five minutes before).

**Provenance note for E08 (13:12).** [M] E08 now mixes two code versions: runs 1–50 were made by the process started at 11:31 (commit `d560a53`), the remaining 46 by the process started at 13:07:50, which loaded commit `7b04b84`. Between the two, for the four arms of E08 (`conv`, `check`, `repl`, `full`): prompts, tool schemas and tool descriptions are identical (diff of `configs.clj` and the tool namespaces read); two things the model can see differ — (1) the condensed report of a test run that dies while loading no longer contains the runner's `Running tests in …` / `Testing ns` lines (`formwork.testout`, affects `repl` and `full`), (2) `replace_sexp` tokenizes with formwork's own lexer instead of parinferish (affects `full`; same matching rules). `conv` and `check` are unaffected. Task/config/rep order was shuffled, so the split is not aligned with an arm, but the second half of every arm is on the newer code; the analysis reports the result per code version as a check. Also: the runner's code stamp was computed lazily, at the first finished run, not at start-up as its docstring said — for the resumed E08 process the recorded `src-hash`/`dirty?` therefore describe the tree a few minutes later (with two edits that process did not load: `editbench.clj` argument capture, `configs.clj` effort modifiers). Fixed for all later experiments (`force` at start).

**Plan amendment (13:14, before any result of E08–E13 has been analysed beyond pass counts).** E17 gets a fourth arm, `cmcp-repl` (conventional tools + clojure-mcp's REPL profile), so that the comparison with clojure-mcp also exists on the larger project, where a REPL should matter most. Cost ≈18 runs, ≈30 minutes of slot time. E16's `@none` arms use the sampling variant chosen from E19 by pass rate on HumanEval (rule fixed now: the non-thinking variant with the highest pass count among `none`, `none+t07`, `none+nt`; ties go to the server default).

## Repair audit on real runs — interim reading (13:18; the 80 runs of E08 and E08b recorded by then)

Tool: `bench/scripts/repair_audit.py` (new): every logged repair with the model's text before it, the repaired lines, what the agent did to the file next, whether the repaired line is still in the final state, and the outcome of the run. All 33 repairs logged so far were read against the text the model wrote (not only those in failing runs). Decided before reading: the audit can only change the report, not the tool — the tool is not modified on the basis of single cases while the experiments that evaluate it are running.

[M] 33 repairs in 20 of the 64 runs with checks (all arms except `conv`): 16 × one `)` added, 14 × one `)` removed, 2 two-line repairs (a wrong closer type plus a missing closer; an added and a removed closer), 1 in code sent for evaluation (missing `]` in a `require`).

- **32 of 33 restore the structure the model evidently meant**: in each, the line that follows the change fixes the nesting unambiguously (the next top-level form, the next sibling at the same indentation, the body of the `let` after its binding vector). Typical: eight or nine closing parentheses at the end of a `letfn`/`lazy-seq`/`let`/`if` chain, miscounted by one. The same miscount recurs: in two runs the model sent the same wrong closer count for the same line twice.
- **1 of 33 is the dropped-opener case** predicted by the synthetic benchmark (`e08b auto-repl st-04 r2`, turn 6): the model wrote `(letfn [step [buf s] (lazy-seq …)))))))] …)` — the function spec lacks its opening parenthesis, the closers are counted as if it were there. The repair removed one `)`; the file then read, with the wrong structure. What followed: clj-kondo ("Function arguments should be wrapped in vector", unresolved `s`, `step`) and the automatic test run ("Syntax error macroexpanding letfn") named the real defect in the same tool result; the model's next edit quoted its own, unrepaired text and missed (1 turn), it read the file (1 turn), tried a second wrong `letfn` syntax (its own misconception, 1 turn), and had it right at turn 10. Cost attributable to the repair: two turns. The run passed.
- [M] What the agent does to the file next: reads it again 13 ×, an exact-text edit that applies 12 ×, a form replacement 4 ×, a whole-file rewrite 1 ×, an exact-text edit that misses because its copy of the text is stale 1 × (the case above), nothing 2 ×. Whether "reads it again" is more frequent after a repair than after an ordinary edit is to be checked against the base rate (final analysis).
- Cosmetic defect seen in the same case: clj-kondo returned a finding without position and with an empty name ("  : warning: unused binding "), which the note printed as is.

To do at the end: re-run the audit over all experiments and read the new cases only (cases read so far: all of the above).

**Selection rules, fixed before the results of E08/E08b are analysed (13:21).** (1) The tooling arm of E16 and the "best" arm of E17 is `auto-repl` — the most complete configuration, chosen a priori — unless another arm of E08/E08b has both a higher pass count and fewer output tokens per run (failed runs included); then that arm. (2) The final configuration evaluated in E18 is the arm of E17 (best, best+map) with the higher pass count on the storefront development tasks; within one pass of each other, the one with fewer output tokens per run; if that is also within 5%, the one without the map. `cmcp-repl` is a comparison arm in E17 and not a candidate. (3) E18 compares `conv` with that configuration, both at the server's default reasoning effort, three repetitions per held-out task.

**Qwen Code re-test of the hook fixes (13:23; delegated, stub model only).** [M] With the rebuilt jar and settings, inside Qwen Code 0.29.9: (a) a shell command that breaks a file and exits 1 → file repaired, the repair note is in the `tool` message of the failed call; (b) the agent's own failing `clojure -M:test` → exactly one test report in context, batch and Stop hooks return in 54–70 ms; (c) an 18 s suite with `--batch-budget 11` → the first batch hook returns after 11.06–11.11 s with the one-line note, later batch hooks in 64–77 ms, the Stop hook runs the suite (18.0 s), blocks, and the report arrives as a `user` message, no test JVM is left behind; (d) a file left unreadable → warning in the tool result, Stop blocks once with "… does not read as Clojure … The tests were not run."; (e) the earlier scenarios are unchanged message for message. One further defect found: the "too slow" flag was dropped when the agent ran the suite itself (state rewritten with `:disabled` only), so the 11 s wait and the note came back once after each such run — fixed (`cli.clj`, two places), checked with synthetic events (`formwork/test/hook_scenarios_3.sh`), not re-run inside Qwen Code. Not verified: a real model with the final files, a hanging suite, suites slower than the Stop timeout, the interactive UI.

**Rule amendment for the sampling choice (13:26, before any E19 pass count has been looked at).** The model card's non-thinking setting includes `presence_penalty 1.5`. An exact-text edit requires the model to repeat existing text verbatim, which a presence penalty discourages, so the single-shot pass count alone is the wrong criterion for agentic runs. Added test (E09c, ≈160 one-request trials, thinking off): the 40 edit items with the `edit` and `write` interfaces under `none+t07` and `none+nt`, compared with E09's `none` arm. Rule for E16's `@none` arms: among `none`, `none+t07`, `none+nt`, the variant with the highest HumanEval pass count *whose exact-text edit success is not more than 10 points below default sampling*; ties go to the server default.

**Plan amendment (13:27).** What I have seen of E08/E08b when writing this: partial pass counts per arm, tool-usage and check-event counts, every repair event, and the outcome lines of the failed runs (read for harness defects; none found) — no cost comparison between arms. E17 gets a fifth arm, `auto` (automatic checks and verification, *no* tool beyond the conventional four). Reason: whether tools the model must call are needed at all is the main architectural question (Section 9), and the simplest candidate should be selectable for the final evaluation. Selection rule for E18, replacing rule (2) above: among `auto`, `auto-repl`, `auto-repl+map`, the highest pass count on the storefront development tasks; candidates within one pass of the best are compared by output tokens per run (failed runs included); if those are within 5%, the simpler one wins (`auto` before `auto-repl` before `auto-repl+map`). E18 stays two arms (`conv`, the selected configuration). Cost: +18 runs in E17 (≈25 minutes of slot time).

**E13 (Pi) — arm changed before resuming (13:30; no E13 result looked at beyond the count of finished runs).** The arm `pi+formwork` (5 of 16 runs done) uses the first Pi extension and a tool build without automatic verification. Since the configuration that goes into the final evaluation includes verification, the remaining slot time for Pi goes to `pi+formwork-next` (the extension with verification, current tool build) instead: E13 will consist of `pi` (16 runs) and `pi+formwork-next` (16 runs); the five runs of the old arm stay in the data as an incomplete, superseded arm and are reported as such. Deployment: `/opt/formwork/formwork.jar` replaced by the build of 13:23 (the previous jar is kept next to it as `formwork.jar.until-1330`). [M] Check before use: the nine-step scripted stub scenario run through Pi 1.9.1 with `formwork-next.ts` and the new jar (`results/e10-pi-stub3`, no model): repair note and first test report after an edit; lint delta and "does not load"; repair after a shell edit with "no change" report; one report for three parallel tool calls of a turn; none after the agent's own test run.

*Correction (13:31) to "Comparison arms prepared".* Tool definitions measured one way for all configurations (compact JSON of the `tools` array as sent): `conv`, `check`, `auto` 1.9k characters (not 1.6k); `repl`, `auto-repl` 3.5k; `full` 5.5k; `cmcp-repl` 5.7k (the four conventional tools plus the server's three: 3.8k); `cmcp-full` 30.5k.

**E09 — protocol limit noticed while the last trials were running (13:33), and two follow-ups defined.** [M] In E09 the model gets one request per item and all tool calls of its single response are applied. With the exact-text `edit` interface none of the 72 trials recorded so far failed to apply; the 15 failures are applied edits whose result is wrong. 14 of the 15 consist of a single call, and 9 of the 15 are on items of the kinds "several sites" and "new form" (in 12 of the 15 the project's tests still pass and only the item's own check fails). [H] Many of these are *incomplete* changes — in an agent loop the model would go on in the next turn — so E09 may understate `edit` (and every interface that needs several calls) relative to whole-file `write` on such items; the calls were not recorded in E09, so this is not verified. The prompt did not say that there is only one response. Follow-ups, each one request per trial with the raw tool calls now recorded: **E09b** — `edit`, `sexp`, `lines`, `form` × none/high with one sentence added to the system prompt ("You have this one response: make every tool call the change needs now …"), 320 trials; **E09c** — `edit` and `write` under the two non-thinking sampling variants (see the rule amendment above), 160 trials, without that sentence so that they pair with E09's `none` arm.

### 13:40 — E09 result: six edit interfaces, one change request, one response (480 trials) [M]

Design as registered: 40 edit items (ten kinds of change × 4; one storefront file each, 25–287 lines, median 118), six interfaces, thinking off (`none`) and default effort (`high`), one request per trial, every tool call of the single response applied in order, then the item's executable check and the project's tests. "raw" = the file as the model's calls left it; "+repair" = after formwork's delimiter repair on the result. `bb -m bench.editbench summary --exp e09-edit`.

| interface | effort | pass raw | pass +repair | 95% CI (+repair) | output tokens | did not apply | wrong |
|---|---|---|---|---|---|---|---|
| `write` (whole file) | high | 40/40 | 40/40 | 91–100% | 1,862 | 0 | 0 |
| | none | 36/40 | 38/40 | 84–99% | 1,756 | 0 | 2 |
| `edit` (exact text) | high | 35/40 | 36/40 | 77–96% | 226 | 0 | 4 |
| | none | 28/40 | 28/40 | 55–82% | 150 | 0 | 12 |
| `lines` (numbered lines, replace a range) | high | 30/40 | 36/40 | 77–96% | 258 | 0 | 4 |
| | none | 26/40 | 32/40 | 65–90% | 148 | 0 | 8 |
| `form` (replace a top-level form by name) | high | 32/40 | 32/40 | 65–90% | 377 | 4 | 4 |
| | none | 29/40 | 29/40 | 57–84% | 270 | 1 | 10 |
| `patch` (unified diff) | high | 11/40 | 11/40 | 16–43% | 311 | 25 | 4 |
| | none | 22/40 | 24/40 | 45–74% | 216 | 10 | 5 (+1 unreadable) |
| `sexp` (replace an expression, matched structurally) | high | 7/40 | 9/40 | 12–38% | 225 | 30 | 1 |
| | none | 16/40 | 17/40 | 29–58% | 176 | 19 | 4 |

What the recorded details say about the failures:

- **`sexp`: all 49 application failures are an `old` argument that is not a complete expression** (`old-unreadable`): prefixes of a form ("EOF while reading", 14 at high / 9 at none) and pieces that begin inside one form and end in another ("Unmatched delimiter", 16 / 10). The model selects *lines of text*, not expressions, also when the tool is described as structural. More thinking makes it worse (30 vs 19 failures).
- **`patch`: 35 application failures**, malformed hunks (`patch` reports "malformed patch" 9 / 8 or "Only garbage was found in the patch input" 16 / 2). Thinking makes it worse here too.
- **`form`: 5 application failures**, all a name that matches no top-level form.
- **`edit`: no application failure in 80 trials** — on files of this size, with the file in the prompt, exact text matching is not the problem. Its 16 failures are applied edits with a wrong result. With thinking off the model made exactly one call in all 40 trials (with thinking: two or more calls in 10 of 40), and all 12 failures at `none` are single calls, 10 of them on the kinds "several sites", "new form" and "arguments" (which need a second site changed); in 12 of the 16 the project's tests still pass and only the item's own check fails. [H] So most `edit` failures here are *incomplete* changes that an agent loop would continue in the next turn, and this protocol understates every interface that needs several calls. E09b (running) tests that by telling the model that it has one response.
- **Repair** changes the outcome for `lines` (+6 at each effort: a replaced range that leaves the closing delimiters of the surrounding form wrong), for `write` at none (+2), `sexp` (+2, +1), `patch` at none (+2), `edit` at high (+1). Repair changed the file in 28 of the 480 trials: 20 of them pass only because of it, 8 fail with and without it, and in no trial did a result that passed without repair fail with it.
- **Cost**: whole-file `write` costs 5–12 times the output tokens of the other interfaces on these files (1,756–1,862 against 148–377; against `edit` 8 times with thinking, 12 times without), at about the same request latency under load (26–35 s per trial, dominated by the queue).

Reading [J]: on this model, (1) the two interfaces that ask for structure in the *arguments* (`sexp`, `patch`) fail on the arguments; (2) the interfaces that work are the ones whose arguments are plain text copied from the file (`edit`), plain numbers (`lines`) or a name plus a whole form (`form`); (3) whole-file rewriting is the most reliable and the most expensive, and the only one for which thinking off costs little. The comparison between `edit`/`lines`/`form` and `write` is confounded by the one-response protocol and is left open until E09b.

### 13:43 — Reading a failure: `e08b auto st-02 r3` (compute limit after 39 turns) — a weakness of the "suite too slow" rule [M] + [J]

Read because it is the only run so far (1 of 35 in E08b) in which automatic verification switched itself off. Timeline: turn 9 — automatic run reports `TEST STALLED … thread "main" - deref of a promise that nobody has delivered` after 20 s, the model fixes the test; turn 11 — the model's implementation makes every losing thread wait on *its own* promise, and its own test joins 32 threads with `(.join t 10000)`; the automatic run reports `TEST TIMED OUT … (running for 59 s)` **with the correct thread report** (`thread "Thread-0" (and 31 more with the same stack) - deref of a promise that nobody has delivered — kv.cache/fetch! (cache.clj:34)`) and, by its rule for slow suites, adds "The test suite takes too long to be run automatically; from now on run it yourself when needed." Turn 12 — a fix that does not fix it. From then on the model runs the tests itself through the shell, piped through `tail`: 180 s without output (turn 13), 120 s (18), 30 s (19), 90 s (34) — 420 s of the 900 s compute budget — and spends turns 19–39 writing a test runner of its own to find out which test hangs.

Reproduced outside the run (workspace rebuilt from the trace at turn 13, `scratchpad/hang-repro`, as sandbox user): `clojure -M:test` gives no output for 100 s; thread dump at 45 s: `main` in `Thread.join` (TIMED_WAITING), 31 threads parked in the promise `deref`, watchdog thread alive. The stall watchdog did what it is specified to do: a wait *with a timeout* is not a stall, since it ends by itself (here after 32 × 10 s); runs started by hand have no deadline by default.

So no component misbehaved, and the run counts as it is. But the rule is wrong for this case [J]: a deadline reached while the JVM is *idle* (waiting, not computing) is a hang with timed waits, not a slow suite — the diagnosis was right and the tool then removed itself, leaving the model with shell runs that say nothing. A better rule would keep verification on after an idle deadline hit (bounded cost: one more 60-s run) and switch off only when a run that *finishes* is slow, or after two deadline hits in a row. Not changed now (rule of 13:18: no tool change from single cases while the evaluation experiments run); recorded for the roadmap. To be counted at the end: runs with self-disabled verification in all experiments, and their outcomes.

**13:45 — E09c/E09b started; item selection corrected.** E09 ran on the 40 benchmark items (`--items 'ed-0*,…,ed-4*'`); the first start of E09c had no item filter and therefore included the two smoke items used while building the benchmark (`ed-s01`, `ed-s02`). Stopped after 8 trials (one of them on a smoke item, which stays in the file and is excluded by pairing on the 40 items), restarted with the same filter as E09: E09c 160 trials, then E09b 320 trials, 2 workers.

**Provenance note for E08b (13:46).** [M] E08b (`auto`, `auto-repl`) was run throughout by one process started at 11:50 from commit `1011474` (clean tree). Against the commit of E08's first half (`d560a53`) the shared components differ in one model-visible point (`git diff d560a53 1011474 -- bench/src formwork/src formwork/resources` read): the condensed report of a test run that dies while loading already lacks the runner's `Running tests in …` / `Testing ns` lines — the same change (1) that separates the two halves of E08. Everything else in the diff is the verification tool itself, the `:last-in-turn?` flag it needs in the agent loop, and two functions made public. E02 (the first `conv` baseline, 24 runs) predates the code stamp; its system prompt and first user message are byte-identical to E08's `conv` runs (hashes compared on st-05), its tool schemas were not recorded.

### 13:55 — Plan amendment: E20, a context-dilution probe on the edit items (one request per trial) [design, before any run]

Why: the brief asks for the *effective* context capacity (§17) and for "full-file context" against less (§15); the programme so far only varies context through the project map (E17). Cost: 160 one-request trials in the edit-benchmark queue after E09b (2 workers), no agent runs.

Design: the 40 edit items with the exact-text `edit` interface, as in E09, but with other files of the storefront added to the prompt as reference material (never the file to change): `src` = the other sources and resources (prompt ≈ 60k characters for the largest file), `all` = these and all tests (≈ 112k characters, the whole project, about a third of the loaded context window). Position `before` puts the added files first and the file to change directly above the task; `after` puts the file to change first and the added files between it and the task. Conditions: default effort × {`src` before, `all` before, `all` after}, thinking off × {`all` before}. The no-context arm is E09's `edit` arm (same items, same system prompt; the task line additionally names the file when context is added). Paired by item, exact McNemar; outcome classes as in E09 (did not apply / applied but wrong / pass).

Reading fixed in advance: with n = 40 only large effects are detectable (a difference of about 8 items); "no detectable effect up to ≈33k tokens of added project context" is the wording if every condition is within 4 items of its no-context arm; application failures (old text not found) are reported separately, since they are what distance from the file would cause.

Also added to the analysis (no model calls): an offline retrieval evaluation on the development tasks — which deterministic retrieval methods (exact symbol match, keyword ranking over top-level forms, one-hop call graph from clj-kondo's analysis, tests that use the candidates) surface the forms the reference solution changes, given only the task text. Held-out tasks are not used for it before E18 is finished.

### 14:08 — Independent check of the analysis scripts before any result is analysed: 14 findings, fixes, effect on the numbers [M]

Why: every table of the report comes out of eight scripts that only I had read. A sub-agent that had not seen my conclusions was given the scripts and a snapshot of the results (taken 13:28) and asked to recompute the main numbers independently and to look for counters that cannot be right. It had no access to the model, to `models.json` or to the running experiments.

What agreed with its independent recomputation: the cost figures of `combined.py` (within 0.1%), the task means and paired differences of `bench.compare`, the rebuild of final states in `final_code.py`, the count of repairs (42 at that time), the tool/test/check/verify counters of `events.py` except two, and 33 of 40 hand-labelled turns of `taxonomy.py`.

What was wrong, and what was done (all fixed before any final table was produced; the partial counts quoted at 13:49 are affected where noted):

| # | Finding | Fix |
|---|---|---|
| 1 | `events.py`: "last `clj_test` green, hidden tests failed" was always 0 — its pattern did not match the tool's own wording ("Ran N tests containing M assertions: all passed."). `repair_audit.py` had the same gap ("no summary" after a passing run) | one function for all scripts (`scripts/tracelib.py`, `test_outcome`): pass / fail / no report, covering the raw runner, `clj_test` and the automatic run; partial data now shows 3 such runs for `full`, 2 for `repl` |
| 2 | `behaviour.py`: "shell command that writes" matched redirections into `/tmp`, `2>/dev/null`, Python that only reads, and `>` inside Clojure code: 52 of 239 shell calls in E02, of which 18 change a project file. Consequence: all four "finished without a passing test run after the last change" were false | `tracelib.shell_writes`: redirections are searched outside quoted strings and heredoc bodies, scratch paths (`/tmp`, `/dev/null`, `.cpcache`) do not count, scripts count only when they write. 19 hand-made cases pass; on E02 it flags 20 calls (all read: 20 are real changes to project files). The figure is now 0 of 39 finished baseline runs |
| 3 | `taxonomy.py`, `analyze.clj`: any JVM command without an error pattern cleared a pending error — also `java -version`, and outputs cut by `tail` to "Full report at: …" | an error is cleared by a passing test run, or (for anything but failing tests) by a command that *executes code* and exits with status 0; "Full report at:" is itself an error class ("message cut off") |
| 4 | `taxonomy.py`: "0 failures, N errors" was not a failing test | pattern fixed |
| 5 | `analyze.clj`: "Command timed out after N seconds" was tagged as a hang but left the phase unchanged | counts as an execution error |
| 6 | compute seconds depended on what else was running: a conversation that loses the model slot loses its cached prefix and the whole prompt is evaluated again (cached share 95% in E02, 69% in E08); and the means are carried by a few long tool calls | `compute-s` = generation time + tool time + the prompt time the run would need alone on the server (tokens added since its previous request × 0.1635 ms, the median speed of evaluations over 2,000 tokens); measured prompt time is shown separately; medians over runs added |
| 7 | repairs made by the form tools and through the shell were missing from two counters | counted (`clj_replace_form:new code repaired`, shell check statuses) |
| 8 | the debug task (st-05) starts with failing tests; they were counted as errors the agent ran into | failing tests seen before the first change, and until the tests first pass, are a class of their own ("tests failing at the start"); 59 of 778 baseline turns |
| 9 | a failed edit replaced the pending error and cleared it with the next applied edit | a failed edit sits on top of the pending error, which counts again afterwards |
| 10 | "regressions per run" was ill-defined (new tests that fail counted; green → unreadable missed) | removed |
| 11 | "0 comment lines lost" was vacuous: the agentic task repositories contain one comment line | `final_code.py` prints the denominator; new `scripts/collateral.py` measures what full-file rewrites do to untouched text on the edit benchmark, where the written content is stored (below) |
| 12 | the five "invalid calls" in E08 are well-formed writes to `/tmp`, refused by the path policy | reported by reason ("path outside the project" / "malformed or unknown call") |
| 13 | percentile bootstrap over 8 tasks is too narrow (its example: [−6.85, +5.00] against a t-interval of [−8.5, +7.1]) | `bench.compare` now prints paired t-intervals over tasks, and a permutation test that shuffles the configuration labels within each task (5,000 draws; uses every run; a statement about these tasks) |
| 14 | duplicate run records, missing traces counted as zero cost, verification status "stopped" unhandled | latest record wins; runs without a trace are left out and reported; "stopped" handled |

`patterns.py` (written after the snapshot) now uses the same call classification; with the stricter write detection the baseline's turn shares shift (edit 41% → 34%, verification trips 3.07 → 2.98 per run, 17% of turns).

Effect on the pooled baseline (E02 + E08 `conv` so far, 44 runs, 778 turns) [M]: half of all turns (389) are produced with no unresolved error; delimiters 79 turns (10.2%, 11 of 44 runs), failing tests 73 (9.4%), the debug task's own failing tests 59 (7.6%), `recur` 35 (4.5%), other runtime exceptions 29, other reader errors 23, type/shape 20, failed edits 13 (1.7%), hang/timeout 11, cut-off messages 7. The earlier version reported 53.6% without unresolved error on E02 alone; the corrected rule gives 49.0% there.

Effect on the comparison (partial data, still not a result) [M] + [J]: with t-intervals over 8 tasks **no difference between `conv` and any tooling arm has an interval that excludes zero** — the asterisks in the 13:49 note came from the bootstrap and are withdrawn. The within-task permutation test gives p = 0.001 (`repl`) and 0.009 (`full`) for compute seconds and p = 0.076 for the pass rate of `check`. The two views differ because the cost difference sits in few tasks and few runs: mean tool time per run is 68.8 s for `conv` against 7–19 s for the others, while the *median* run costs about the same everywhere (compute 23.6 / 21.3 / 27.6 / 18.3 s for conv / check / repl / full). So what the tooling removes is the tail — test runs that hang until the shell's timeout — not the cost of the typical run. The report will state costs as medians plus tails, not as means alone.

Full-file rewrites and untouched text (`collateral.py`, E09c `write` trials stored so far, thinking off) [M]: 43 rewrites of files of about 150 lines; 4,896 non-blank lines lie outside the top-level forms the reference change touches, among them 39 comment lines and 925 docstring lines; **none was changed or dropped**, not even in whitespace. The script was checked with synthetic damage (a changed docstring line, a dropped code line and a re-indented line were all found). So "lost comments" is not a failure of whole-file writing on files of this size; whether it stays that way for larger files is not measured.

Not done: the reviewer was not asked for a second pass; the fixes were checked by me on the cases it named (the three always-zero or always-false counters now give the values it computed by hand).

### 14:15 — Offline retrieval evaluation (no model calls): the phrasing of the task matters more than the method [M] + [J]

Question (brief §15): which retrieval methods bring the code that has to change into view, given only the text of the task, and at what context cost? Tool: `bench/scripts/retrieval_eval.py` (announced 13:55). Units are top-level definitions of the storefront in `src/` and `test/` (clj-kondo's analysis: 251 definitions, 27,300 tokens at 3.4 characters per token; 13,100 of them in `src/`). Gold = the existing definitions the reference solution modifies or removes (evaluator-side use of the references; nothing of it reaches the agent). Two query sets: the prompts of the 9 storefront *development* tasks, which describe symptoms (8 of them change at least one existing definition, 24 gold definitions in all; held-out tasks were not read), and the 40 edit-benchmark instructions, which usually name the function (36 usable, 45 gold definitions). Each method returns a ranked list; recall is read off at a context budget.

| Method | dev tasks: MRR | recall ≤1k | ≤2k | ≤4k | ≤8k tokens | all gold ≤4k | edit items: MRR | recall ≤1k |
|---|---|---|---|---|---|---|---|---|
| names from the task text that are project vars/namespaces | 0.35 | 29% | 53% | 55% | 57% | 3/8 | 0.88 | 99% |
| BM25 over definitions | 0.47 | 33% | 56% | 67% | 86% | 4/8 | 0.91 | 100% |
| BM25 over files (definitions returned per file) | 0.14 | 43% | 66% | 82% | 84% | 6/8 | 0.26 | 62% |
| embeddings over definitions (bge-small-en-v1.5, CPU) | 0.63 | 59% | 63% | 72% | 77% | 4/8 | 0.88 | 97% |
| rank fusion: names + BM25 + embeddings | 0.70 | 48% | 60% | 79% | 86% | 5/8 | 0.99 | 100% |
| rank fusion: names + BM25 | 0.48 | 26% | 61% | 78% | 86% | 5/8 | 0.94 | 100% |
| BM25 + one hop in the call graph (callees, callers) | 0.45 | 30% | 38% | 68% | 79% | 4/8 | 0.90 | 95% |
| names, BM25 + the tests that use each hit | 0.32 | 29% | 44% | 61% | 71% | 4/8 | 0.86 | 99% |
| *reference:* project map, names only, 1,490 tokens | names 19 of 24 gold definitions | | | | | | names 33 of 45 | |
| *reference:* everything, 27,300 tokens | 100% | | | | | | 100% | |

Reading [J]:
- **Instruction-style tasks ("In `match-path`, add …") need no retrieval machinery**: exact names or keywords put the definition first or second and everything needed inside 1,000 tokens.
- **Symptom-style tasks are a different problem**: no method gets every definition the reference changes into 4,000 tokens for more than 5–6 of 8 tasks, and the methods disagree by task (names find nothing for two tasks whose prompts name no function; BM25 puts the only gold definition of sf-08 at rank 25). Embeddings give the best first hit (MRR 0.63 against 0.47 for BM25), fusion of all three the best overall (0.70), but nothing is reliable at a small budget.
- **Graph expansion and attached tests cost more context than they return** at equal budget (recall at 2,000 tokens falls from 56% to 38% with one call-graph hop). They are navigation aids for an agent that already stands at the right place, not a way to fill the context in advance.
- **For a project of this size the simple options dominate**: the map costs 1,490 tokens and names 79% of the definitions to change (the others are private or new); the whole project costs 27,300 tokens. Whether the map helps the agent is what E17 measures (`auto-repl+map`); whether having the whole project in context hurts is what E20 measures. A retrieval index (embeddings, a second model, an index to keep fresh) is not justified by this data for projects up to this size.

Limits: 8 symptom-style tasks from one small project; the reference solution is one of several possible sets of changes; recall of definitions says nothing about whether the model would use them (the brief asks for downstream success — that part is E17 and E20, not this table). Token counts are estimates (characters / 3.4).

Side effect to remember when reading run times [M]: the embedding run occupied most of the 24 cores from about 14:11 to 14:14 (load average 16) while E08, E08b, E09c and E19 were running; tool times of agent runs in that window may be inflated. Another reason to read cost through medians and through generation time, which does not depend on the sandbox CPU.

**14:22 — Plan amendment before E08 is complete: the arm E08 selects goes into E17.** The storefront experiment (E17) was planned with five arms (`conv`, `auto`, `auto-repl`, `auto-repl+map`, `cmcp-repl`) on the assumption that one of the automatic-verification arms would come out of E08/E08b as the best. The partial counts no longer make that certain (`check` 21 of 22 so far, with fewer output tokens per run than `auto-repl`). Rule, fixed now: if the selection rule of 12:50 ("`auto-repl` unless another arm has both a higher pass count and fewer output tokens per run"; among several such arms the one with the highest pass count, then the fewest output tokens) picks an arm that is not in E17, that arm is added to E17 as a sixth arm (+18 runs) and becomes a candidate for the held-out evaluation under the rule already fixed for it (highest pass count on the storefront development tasks; within one pass the fewer output tokens per run; within 5% the simpler). E16's tooling arm is the selected arm, as registered. Mechanical check done: `check` initialises and works on a storefront development task (`test/scenarios/test_storefront_configs.clj sf-01-money-allocation check`).

### 14:24 — E19 (thinking-off sampling, final) and E09c (sampling × exact-text edits, final); the E16 sampling rule applied [M]

**E19**, 161 HumanEval-Clojure problems, one sample each, thinking off (the `low+t06` variant is still running):

| Variant | Pass | 95% CI | unreadable | compile error | runtime error | wrong value | timeout |
|---|---|---|---|---|---|---|---|
| server default (E01's run) | 100 = 62.1% | 54.4–69.2 | 11 | 4 | 15 | 28 | 3 |
| server default (repeated) | 107 = 66.5% | 58.9–73.3 | 4 | 8 | 10 | 32 | 0 |
| temperature 0.7, top-p 0.8, top-k 20 | 114 = 70.8% | 63.4–77.3 | 4 | 3 | 11 | 27 | 2 |
| the same + presence penalty 1.5 | 112 = 69.6% | 62.1–76.1 | 8 | 4 | 6 | 31 | 0 |

Exact McNemar: the two default runs against each other 26 / 19 (p = 0.37) — 45 of 161 problems change sides between two runs with identical settings; default (repeated) vs T 0.7: 19 / 26 (p = 0.37); vs T 0.7 + penalty: 19 / 24 (p = 0.54); T 0.7 vs T 0.7 + penalty: 16 / 14 (p = 0.86); E01's default run vs T 0.7: 14 / 28 (p = 0.044), which shrinks to nothing against the repeated default run. Pooled: default 207 / 322 = 64.3%, lower temperature 226 / 322 = 70.2%. Every thinking-off variant is below `low` with default sampling (129; p between < 0.0001 and 0.024).

Reading [J]: the vendor's non-thinking sampling may be worth about 6 points on this benchmark, which one sample per problem cannot establish (the noise between identical runs is 7 problems); it costs nothing, and it is a third of what turning thinking on at `low` brings.

**E09c**, the 40 edit items, thinking off, one request per trial, against E09's thinking-off arms with default sampling (pass with repair):

| Interface | default sampling (E09) | T 0.7 | T 0.7 + presence penalty | apply failures |
|---|---|---|---|---|
| `edit` (exact text) | 28 | 28 (1 / 1 discordant, p = 1.0) | 26 (4 / 2, p = 0.69) | 0 / 0 / 1 |
| `write` (whole file) | 38 | 38 (0 / 0) | 37 (1 / 0, p = 1.0) | 0 |

Output tokens are unchanged (`edit` 150 / 155 / 146; `write` 1,756 / 1,802 / 1,760). The presence penalty was the suspect — an exact-text edit has to repeat text — and it produced the only old-text mismatch in 120 thinking-off `edit` trials; nothing more. In all 120 trials the model made exactly one call; ten items fail under all three settings, nine of them of the kinds that need more than one place changed (4 several-sites, 3 new-form, 2 arguments, 1 binding). That is the one-call pattern E09b is testing.

**Whole-file rewrites keep untouched text intact** (`collateral.py`, final): 80 rewrites of files of 159 lines on average; of 9,824 non-blank lines outside the top-level forms the reference change touches (86 comment lines, 1,964 docstring lines) **none** was changed or dropped, and none was re-indented.

**Rule of 12:50 applied**: among the thinking-off variants the highest HumanEval count is T 0.7 without penalty (114); its exact-text edit success (28 / 40) is not below the default's (28 / 40). **E16 runs its thinking-off arms as `@none_t07`.**

### 14:26 — Selection rule applied to E08/E08b: the arm that goes on is `check`; E17 starts now with six arms; order of the remaining experiments changed [M] + [J]

State when the rule could be decided [M]: `check` 23 of 24 passed (all runs finished; mean 7,749 output tokens per run), `auto-repl` 21 of 24 (all finished; 7,909). `repl` stands at 20 of 22 with two runs open, `auto` 20 of 23, `full` 16 of 20, `conv` 18 of 22; none of the open runs can lift another arm above 23.

Rule of 12:50: "`auto-repl` unless another arm has both a higher pass count and fewer output tokens per run". `check` has both (23 > 21; 7,749 < 7,909), and no arm can pass it. **Selected arm: `check`** — the conventional tools with automatic checks on their results, no added tool, no test run. [J] The margins are inside the noise (two runs; 2% of the tokens); the rule was written to prefer `auto-repl` only if nothing simpler does at least as well, and that is what happened. It says nothing yet about which arm is better on a larger project; that is E17's question.

Consequences, as fixed at 14:22:
- **E17** runs six arms: `conv`, `check`, `auto`, `auto-repl`, `auto-repl+map`, `cmcp-repl` × 9 storefront development tasks × 2 = 108 runs. Candidates for the held-out evaluation: `check`, `auto`, `auto-repl`, `auto-repl+map` under the rule of 12:50 (highest pass count; within one pass the fewer output tokens per run; within 5% the simpler, i.e. the earlier in that list).
- **E16** will compare `conv` with `check` at `@none_t07` and `@low`.

Order changed, no rule depends on it: E17 starts now instead of after E16, E13 and E11, and E18 follows it, because the two storefront experiments carry the recommendation and should not be the ones cut short if time runs out; E16, E13 and E11 follow. The large-context probe E20 is held back until the storefront experiments are done (its 33k-token prompts would push the agents' conversations out of the server's prompt cache); the one-response edit follow-up E09b and the single-shot queue (E19's last variant, E14) continue, their prompts are small. E17 uses four workers: two to three conversations already saturate the single slot, more only add queueing and cache losses. It overlaps for a few minutes with the last seven runs of E08/E08b; costs are compared through generation and tool time, which do not depend on that.

Command: `bb -m bench.run run --exp e17-sf-dev --configs conv,check,auto,auto-repl,auto-repl+map,cmcp-repl --tasks 'sf-*' --split dev --reps 2 --workers 4 --worker-offset 20`.

## E19 final — the last variant (2026-12-11 14:33)

[M] `low+t06` (thinking at low effort, temperature 0.6; the predecessor model's card recommends 0.6 for "precise coding tasks" with thinking on, this model's card gives only 1.0): **135 / 161 = 83.9%** (95% interval 77–89; 1 unreadable, 1 compile error, 1 empty answer), against E01's `low` at the server's default sampling 129 / 161 = 80.1%. Paired: 18 problems only pass at 0.6, 12 only at the default, exact McNemar p = 0.36. 98,252 output tokens against 93,947.

Reading [J]: inside the run-to-run noise measured above (two identical thinking-off runs differ by 7 problems with 45 changing sides). No sampling variant tested moves this benchmark by an amount one sample per problem can confirm; the thinking setting does (off → low at default sampling: 100 → 129 in E01's pair, p < 0.0001; the repeated thinking-off run against E01's `low`: 107 → 129, p = 0.0016). No further sampling experiments.

### 14:40 — E08b finished; order of the queue changed (no rule depends on it) [M] + [J]

[M] **E08b is complete: `auto` 21 / 24, `auto-repl` 21 / 24.** The selection made at 14:26 stands (`check` 23 / 24; it was already decided then, because no arm could exceed 23). E08 has three runs left (conv st-08 r2, full st-02 r2, repl st-02 r1).

[M] What the programme has cost so far (`scripts/totals.py`): 6,041 model requests, 39.6 M prompt tokens (evaluated or cached), 2.97 M output tokens of which 1.43 M thinking, 4.4 hours of server time (the server's own timings for agent runs; token counts × measured rates for single requests; median generation speed 218 tokens/s over 3,324 traced responses). Wall-clock time since the first experiment is about five hours: the single slot has been busy for most of it, so the remaining programme (about 6 hours of slot time as estimated at 12:50) ends when the slot has done that work, whatever the order.

[J] Because the order does not change when everything is done but does change what exists if the work is interrupted, the slot now goes to the experiments the conclusions depend on most: E17 (running, then E18) and E16 (tooling × reasoning effort, started now with two workers next to E17). The idiom experiment E14 was paused at 56 of 805 items and resumes when E17 has finished; E09b (two workers) continues. Nothing about any design, budget or rule changes.

## E08 and E08b — final: the ablation on the standalone tasks (2026-12-11, 14:55)

**Question.** With the final tools: what does each layer add over the conventional baseline — checks on every change (`check`), a persistent REPL with a test tool (`repl`), form-addressed editing (`full`), an automatic test run after the changes of a turn (`auto`, `auto-repl`)?

**Design as run.** 8 standalone tasks × 3 runs × 6 arms = 144 runs, default reasoning effort. E08 (`conv`, `check`, `repl`, `full`; interleaved) started 11:30 with six workers, was paused at 12:55 with 50 runs done and resumed shortly after 13:00; E08b (`auto`, `auto-repl`) started 11:45 and ran alongside. Code versions [M]: E08's first 50 runs commit `d560a53`, its other 46 commit `7b04b84` plus uncommitted changes (own delimiter lexer instead of the parinferish library; verification moved into the library); E08b commit `1011474`. Tables: `results/tables/e08-*` and `e08b-*` (regenerated by `bench/scripts/analyze_all.sh`).

**Results** [M]

| arm | passed | turns | output tokens: mean (median) | compute s: mean (median) | of which tools | ended by a limit |
|---|---|---|---|---|---|---|
| `conv` | 20 / 24 | 17.7 | 7,230 (4,097) | 101 (27) | 65% | 1 |
| `check` | 23 / 24 | 16.6 | 7,749 (4,325) | 101 (25) | 61% | 1 |
| `repl` | 21 / 24 | 15.2 | 6,177 (4,395) | 37 (26) | 19% | 0 |
| `full` | 20 / 24 | 13.8 | 6,092 (3,530) | 39 (20) | 25% | 1 |
| `auto` | 21 / 24 | 16.4 | 8,001 (3,268) | 154 (22) | 75% | 4 |
| `auto-repl` | 21 / 24 | 15.1 | 7,909 (4,778) | 50 (31) | 23% | 2 |

Against `conv`, paired by task (permutation test within task, 5,000 draws; all t-intervals over the eight tasks include zero):

| | `check` | `repl` | `full` | `auto` | `auto-repl` |
|---|---|---|---|---|---|
| pass | p = 0.34 | 1.0 | 1.0 | 1.0 | 1.0 |
| turns | −6%, p = 0.62 | −14%, 0.24 | −22%, 0.063 | −7%, 0.59 | −14%, 0.22 |
| output tokens | +7%, 0.66 | −15%, 0.28 | −16%, 0.30 | +11%, 0.49 | +9%, 0.59 |
| compute seconds | 0%, 0.99 | −64%, **0.003** | −61%, **0.002** | +52%, 0.26 | −50%, **0.039** |
| tool seconds | −6%, 0.92 | −89%, **0.006** | −85%, **0.001** | +74%, 0.29 | −82%, **0.047** |
| turns repairing an unreadable file | −51%, 0.31 | −78%, 0.055 | −90%, **0.031** | −78%, 0.059 | −98%, **0.009** |

Pooled, post hoc (not a registered comparison): the 48 baseline runs (E02 + E08 `conv`) against the 120 runs of the five arms with checks — pass 87.5% against 88.3% (p = 1.0); turns 17.8 → 15.4 (−13%, p = 0.051); output tokens 7,669 → 7,185 (−6%, p = 0.49); **turns repairing an unreadable file 2.31 → 0.43 per run (−81%, p < 0.001; 111 turns in 16 of 48 runs against 52 turns in 15 of 120)**; compute seconds −25% (p = 0.26).

Where the remaining unreadable code was (`scripts/reader_where.py`): baseline 30 events, 27 of them project files found unreadable when loaded. Arms with checks, 31 events in 15 of 120 runs: 16 edits that left a file unreadable in a way the repair does not touch (reported in the same tool result; 7 runs), 7 scratch files outside the project (2 runs), 4 pieces of code typed into a shell command, 2 project files found when loaded (one loaded by the model although it had just been reported; one written and run in a single shell command, where a check after the command comes too late), 2 without location. `auto-repl`: none.

Cost by task: the arms without a REPL spend their time on the two tasks whose code can hang — concurrency (st-02) and lazy sequences (st-04): `conv` 242 and 377 s per run, `check` 250 and 406, `auto` 746 and 323, against `repl` 54 and 90. On the other six tasks every arm needs 9–81 s. The medians over all runs are the same in every arm (20–31 s).

Tools the model has to choose [M]: in `repl` it started tests through `clj_test` 1.8 times per run and through the shell 1.0 times; `clj_eval` was used in 14 of 24 runs. In `full`, `clj_replace_form` was used in 8 of 24 runs (1.2 calls per run against 4.9 exact-text edits), `clj_insert_form` in 7, `clj_outline` in 3. Changes through the shell fall from 18–20% (`conv`, `check`, `auto`) to 7–9% in the arms with a REPL.

Checks [M] (120 runs): 67 automatic repairs; 144 lint notes; 11 changes reported as unreadable and not repaired. Final code with clj-kondo errors: 2 of 48 baseline runs, 0 of 120. What the model did in the turn after a note (`scripts/notes_effect.py`): after a lint note with an error it changed code in 60% of the cases and ran something in 8% (after a change without a note: 39% and 49%); after a repair note it looked at the file again in 46% (8% after an ordinary change); after an automatic test report with failures it changed code in 76%.

Automatic verification [M]: 5.0 automatic test runs per run in `auto` (73 pass, 22 fail, 19 "does not load", 5 stopped), 1,300–1,400 characters of notes per run; the model's own test runs drop from 3.3 (`check`) to 1.4 per run, verification round trips (a turn that only edits, then a turn that only verifies) from 2.7 to 1.3 per run. No gain in turns, tokens or passes on these tasks; the `auto` arm has the worst tail (4 runs ended by a limit, 2 of them passed).

**Failures, all read** [M] — 18 of 144: `conv` 4, `check` 1, `repl` 3, `full` 4, `auto` 3, `auto-repl` 3.

- One delimiter spiral: `conv` st-08 r3 (21 of 40 turns, file unreadable at the end). None in the arms with checks.
- Concurrency (st-02), 7: `conv` r1 (blocks under contention), r3 (loader runs twice); `repl` r1 (null future under contention), r3; `auto` r3 (compute limit; the automatic test run had switched itself off after a stalled run, journal 13:43); `auto-repl` r1 (turn limit), r3. All hand-written single-flight schemes with promises and compare-and-set loops; the reference is a `delay` in the atom.
- Lazy sequences and edge cases (st-04), 5: `check` r2 (turn limit: `(when s …)` on `(rest s)`, which is never nil — an endless tail of nils; 13 turns of experiments in the shell, each a 15-second timeout); `full` r1, r3 (`dedupe-by` with nil keys); `repl` r1 (an invented `:pre` condition); `auto` r1 (turn limit, realizes too much).
- Requirements missed, 5: `conv` st-01 r3 (rewrote the bundled fixture file); `full` st-01 r1 and `auto-repl` st-01 r1 (duplicates within one file: `doall` before the `map` that saves); `full` st-08 r3 (trace of `:any` empty, wrong path in a validation message); `auto` st-07 r1 (`<` on strings).
- Ten of the 14 failures of the arms with checks ended on their own with the visible tests green. Of the runs whose last REPL test run was green and whose hidden tests failed (8), all load in a fresh JVM: **no stale-state failure**.

**Interpretation**

- [M] On these eight tasks no layer changes the pass rate measurably, and none changes output tokens. With 24 runs per arm an effect would have to be about 30 points to be seen; within one arm, the two halves of E08 differ as much as the arms do (`repl` 14 / 14 then 7 / 10; `full` 7 / 10 then 13 / 14).
- [M] What the checks remove is what they were built to remove: four fifths of the turns spent on unreadable files, the baseline's largest removable cost, and with it the delimiter spirals. Total turns fall by about the same amount (2.4 per run, p = 0.051).
- [M] What the REPL arms remove is the hang: 85–89% of tool time, all of it on the two tasks where code can block. This is the watchdog and the bounded evaluation, not the REPL as such.
- [M] The failures that remain are semantic — concurrency, laziness, requirements — and most of them are invisible to the visible tests. No tool in these arms addresses them.
- [J] Automatic test runs do what they were designed to do mechanically (fewer verification round trips) without a measurable benefit here, and `auto` without a REPL has the worst tail. On tasks this small the model's own verification is already reliable (it never finished without a green run), so there is little for automation to add; whether that changes on the larger project is E17's question.
- [J] The form tools were used in a third of the runs and show no advantage over exact-text edits with repair; with E09 (edit interfaces in isolation) this is the second measurement that does not support a structural editor for this model.

**Selection.** Unchanged from 14:26: `check` (23 passes, the highest count; rule of 13:21 with the amendment of 14:22).

**Limitations.** Eight tasks written by the supervisor; three runs per cell; two code versions inside E08 and a third in E08b (the differences are in the repair implementation and where verification lives, not in what the model sees); E08b was not interleaved with E08's arms, though it ran at the same time; the pooled comparison is post hoc.

*14:53.* E09b (one-response edit follow-up) paused at 146 of 320 trials for the same reason as E14 at 14:40: E17 had finished 7 of 108 runs in 26 minutes while sharing the slot with five other queues. The slot now serves E17 (four workers) and E16 (two workers) only; E09b and E14 resume when E16 has finished.

### 15:05 — the storefront experiment gets the slot to itself; the rest of the programme is cut to fit (decided before any further result) [M] + [J]

[M] E17 has finished 12 of 108 runs in 38 minutes. Slot accounting from the traces (five-minute windows, the server's own prompt and generation times): until 14:40, while the single-shot queues ran next to it, E17 received 15–40% of the slot; since E14 and E09b were paused, 70–75% (E16's two workers 10–18%), the slot is 85–89% busy, 88–91% of prompt tokens come from the cache, and a request waits 10–15 s for its turn. A storefront run needs about 90 s of slot time (25 turns × about 3 s, most of it generation). The remaining 96 runs are therefore about 2.4 hours of slot time, E18 (48 runs) another 1.2 — the two experiments the recommendation rests on cannot end before about 19:15 even with the slot to themselves.

[J] Decisions, taken now; what I have seen of the experiments they concern: E16 6 runs (5 passed), E13 9 runs (all passed), E11 3 runs (all passed), E14 nothing (56 answers stored, not scored), E09b the partial table of 12:50, E20 nothing.

1. **E16 paused at 15:04** (6 of 64 runs; the two runs in flight are discarded and will be run again). E17 and then E18 run alone with four workers. Order afterwards: E16 → E11 → E13 → E14 → E20, with at most four workers together.
2. **E13 is reduced** to one repetition per task and arm (`pi` and `pi` with the current extension): it can show that the extension works inside Pi with the model and give a rough comparison; sixteen runs per arm would not have had the power for more either.
3. **E14 is reduced** to the first 81 problems of the dataset (its order; the 56 problems answered so far are the first 56) × the five variants.
4. **E20 is reduced** to the largest context: the whole project before the task, default effort (40 trials), then thinking off if time remains. The reading rule of 14:22 is unchanged.
5. **E09b is not resumed.** What it recorded (146 of 320 trials) is reported as an incomplete experiment.
6. **E11 unchanged** (two repetitions; 29 runs to go): it is the only run of clojure-mcp's full tool set, and the brief asks the question directly.
7. **Hard stop:** no run is started after 21:00, whatever is unfinished then is reported as such.

No rule about E17 or E18 changes: six arms, the selection rule of 14:22, E18 once.

[M] One observation while checking the first failed storefront runs for harness defects (none found): `check` sf-04 r2 ended at the compute limit after two shell commands of 300 and 240 seconds. The model had written a script under `/tmp` to reproduce a race; the script waits on a promise that is never delivered because `(.count latch)` throws inside the futures. The stall watchdog only watches test runs (it starts when `clojure.test` is loaded), so a plain script that hangs is not stopped in the arms without `clj_eval`. This is the gap the 14:55 entry already names for `check` on the standalone tasks ("bounded, explained execution"); it is not changed during the evaluation.

*15:12.* The selection rule for E18 is now a script (`bench/scripts/select_e18.py`), so that it is applied mechanically when E17 is complete. With four candidates the phrase "within 5%" needed one reading, fixed here with 17 of 108 runs finished: among the candidates within one pass of the highest pass count, those whose output tokens per run are within 5% of the fewest count as equal, and the simplest of them (`check` < `auto` < `auto-repl` < `auto-repl+map`) is selected.

*15:12.* Before E18: `bb -m bench.run validate` on the eight held-out tasks with the current harness — 8 of 8 valid (hidden tests fail on the starting state, pass with the reference solution; only task numbers, verdicts and test counts were printed and looked at). The validator's workspace (reference solution and hidden tests, in the home of an unused worker, mode 700) was deleted afterwards. The selection `--tasks 'sf-03*,sf-05*,sf-09*,sf-14*,sf-07*,sf-11*,sf-15*,sf-17*'` resolves to exactly those eight (4 validation, 4 test).

*15:25 — procedure for the hand-over from E17 to E18, written down before E17 is complete (28 of 108 runs).*
1. When the last run of E17 is recorded: `python3 bench/scripts/select_e18.py` → the selected arm S; journal the four candidates' pass counts and output tokens per run and S.
2. In the idle moment before E18: `bb scripts/format_tokens.clj` (fifteen calls of the server's token counter, which refuses to count while a generation runs).
3. Start at once: `bb -m bench.run run --exp e18-sf-heldout --configs conv,S --tasks 'sf-03*,sf-05*,sf-09*,sf-14*,sf-07*,sf-11*,sf-15*,sf-17*' --reps 3 --workers 4 --worker-offset 20`. Nothing else uses the slot while it runs.
4. During E18: full analysis of E17 (`sh scripts/analyze_all.sh /workspace/results/tables`), every failed run read (`scripts/failures.py`, then the traces), section 7.7.
5. When E18 is complete: analysis, every failed run read, section 7.8 — the held-out task texts are read only then. Then the remaining queue (15:05): E16 → E11 → E13 → E14 → E20, at most four workers together, nothing started after 21:00.

## Repair audit on real runs — final reading for the standalone tasks (15:31)

Delegated at 14:53 to a sub-agent (no model calls, read-only on `/workspace`, scratch under `/tmp/repair-audit-agent/`): read every repair that `repair_audit.py` lists for E08 and E08b against the model's text and reasoning, verdict per repair. Its report is data, not a finding of mine until checked: I re-read seven cases in the traces — the four it judged wrong and three it judged right (#52, #60, #66) — and found every verdict correct. Table with one line of evidence per repair: `results/repair-audit/standalone-67-repairs.md`; raw listing `results/repair-audit/audit.txt`.

[M] 67 repairs in 37 of the 120 runs with repair (E08 `check` 13 in 9 runs, `repl` 15 in 8, `full` 16 in 5; E08b `auto` 10 in 6, `auto-repl` 13 in 9). By tool: `edit` 43, `write` 9, `clj_replace_form` 7, shell 6, `clj_eval` 2.

- **63 right, 4 wrong, none unclear.** In all 67 the repaired text is what the indentation implies.
- The four wrong ones: (a) `e08b auto-repl st-04 r2` turn 6 — `letfn` spec without its opening parenthesis (the dropped-opener case of the interim reading at 13:18); (b) `e08b auto-repl st-04 r1` turn 3 — a surplus `[` three times in one file, balanced with `]]` instead of removed; (c) `e08 repl st-02 r3` turn 6 — the edit's old text was the line `(deftest invalidate-and-inspect`, the new text did not end with it, so the old body was joined to the new test before it; valid code, no diagnostic; (d) `e08 check st-05 r3` turn 6 — a map closed twice with entries in between; the repair kept the first closer. Three of these four runs were recorded after the interim reading, which is why that reading had one.
- None of the four is a miscounted closer. All 32 single added closers are right; 3 of the 26 single removed closers are wrong.
- Consequences: the linter or the automatic test run named the real defect in the same tool result in (a), (b), (d); in (c) only the repair note pointed at the line. The model noticed all four in its next turn; turns until the intended structure: (a) 4, (b) 2, (c) 3, (d) 3. None of the wrong structures is in a final diff [checked in the four diffs]. Runs: (a), (b), (d) passed ((b) at the turn limit, for other reasons: 37 further turns), (c) failed the hidden concurrency test `loader-runs-once-under-contention`.
- [M] Base rate for re-reading (`bench/scripts/reread_after_repair.py`, the same 120 runs): after an `edit`/`write` that carried a repair note the next action on the same file is a read in 28 of 52 cases (54%; 24 in the very next turn), after one without a note in 59 of 699 (8%). So a repair costs about half a turn; at 67 repairs in 120 runs that is about a quarter of a turn per run, against 1.9 turns per run fewer on unreadable files (2.31 → 0.43).
- Defects of `repair_audit.py` found by the sub-agent, none affecting a number used in the report: repairs of evaluated code print without their change; "kept" is a substring test and is wrong for a bare `)`; "next tests" prefers a later explicit run over the automatic run of the same turn; shell reads of a file are not counted as reads. The report therefore uses the per-repair reading and `reread_after_repair.py`, not the script's summary blocks.
- Not done: the same reading for the repairs of E16, E17 and E18. `repair_audit.py` lists them; they are counted, and read only where a run failed.

[J] What this says about the design: the rule "indentation decides, and the change is always shown" held. The four cases are not closer errors, and the note is what kept them cheap. A candidate change for later — when a closer is *removed*, say that a missing opener would look the same — is not made now (no tool change while evaluation experiments run).

## E09b — closed incomplete (15:33)

Question: is E09 biased against interfaces that need several calls, because a trial is one response and the model was not told? Design: the E09 trials for `edit`, `lines`, `form`, `sexp` × thinking off / default, with one added sentence saying that this single response is all it gets. 146 of 320 trials were recorded before the queue was stopped at 14:40; it is not resumed (decision of 15:05). The recorded trials are the first in queue order, not a random half.

[M] Paired with the same items and settings of E09 (`results/tables/e09b-edit-oneresponse-summary.txt`, ad-hoc pairing):

| interface | thinking | items | E09 passed | E09b passed |
|---|---|---|---|---|
| `edit` | off | 21 | 13 | 16 |
| `edit` | default | 21 | 20 | 21 |
| `lines` | off | 19 | 15 | 16 |
| `lines` | default | 16 | 14 | 16 |
| `form` | off | 18 | 14 | 15 |
| `form` | default | 16 | 13 | 15 |
| `sexp` | off | 18 | 8 | 4 |
| `sexp` | default | 17 | 4 | 3 |

- `edit`, `lines`, `form` together: 89 → 99 of 111; 12 items gained, 2 lost; exact McNemar p = 0.013. This comparison was chosen after looking at the table, on an incomplete design; each trial is a single sample at temperature 1.0. Reported as an indication, not a result.
- The number of calls did not change: `edit` without thinking made one call in all 21 trials of both experiments. The three items it gained (two changed-argument items, one `let` binding) were solved with a single, more complete call.
- `sexp` is not rescued: 12 → 7 of 35; 28 of its 35 trials still fail to apply, 27 of them because `old` is not a complete expression.

[J] Reading for the report: the ranking of E09 stands; E09's protocol understates the text-based interfaces by a few points; the expression interface fails for a reason the instruction cannot touch.

*15:37 — analysis plan for E17, written at 39 of 108 runs.* What I have already seen of E17 at this point: the pass/fail lines of the log as they arrive; every failed run (three, read to exclude harness defects); the dry run of the selection script (pass counts and output tokens per run of the four candidate arms at 26 and 35 runs); and, in a dry run of the analysis pipeline at 15:28 on 31 runs to check that the scripts work, the behaviour summary of four arms (turns per run, exploration turns, largest prompt). No paired comparison has been looked at.
- Primary comparisons, as in E08 and as implied by the design: each arm against `conv`, paired by task (t-interval over the nine tasks, permutation test within tasks), for passes, turns, output tokens, compute seconds, tool seconds and turns spent on unreadable files. `auto-repl` against `auto-repl+map` for the map. `cmcp-repl` against `conv` and against `auto-repl`.
- Secondary, declared now and therefore not blind: the four tooling arms pooled against `conv` (72 runs against 18). It will be labelled as such.
- The selection for E18 is mechanical (script of 15:12) and not affected by any of this.

*15:42 — independent check of the report's numbers, delegated.* Three sub-agents, read-only, no model calls, each with one group of sections and the instruction to compare every number with the tables under `results/tables/` (regenerated at 15:40) or with the raw runs, and to report only discrepancies and unverifiable claims: (1) 4 and 7.1; (2) the probe numbers of 2 and 4.1, 7.3, 7.4; (3) 7.5, 8 and the real-run part of 7.2. They were given the files, not my conclusions. Experiments in progress and the task directories with held-out material are off limits to them. Their reports are data to be checked before anything is changed.

## 15:52 — the rest of the programme runs unattended (decision and reason)

At 15:48 the three sub-agents of the number check (15:42) were terminated by a usage limit of the supervisor's own model account, each after a few minutes of work; nothing they produced is used. The same limit can end this supervising session at any moment. Two consequences, both decided now:

1. **The hand-over from E17 to E18 no longer depends on me being there.** `bench/scripts/programme.sh` (started 15:52, detached, log `results/logs/programme.log`) waits for E17, applies the selection rule with the script of 15:12, takes the token counts of the tool-result formats in the idle moment, starts E18 with the selected arm, and then runs the reduced follow-up experiments in the order and with the commands journaled at 15:05: E16 and E11 side by side (2 + 2 workers), E13 (both arms, 2 + 2), E14, E20. It contains no decision: if the selection is not final (an arm without 18 runs) it re-runs E17's command once to fill the gaps, and if that does not help it starts nothing. Nothing is started after 21:00, and at 21:00 whatever still runs is stopped; finished runs are kept.
2. **The report is kept in a state that can be handed over at any time**: an executive summary is written now from what is measured, with the experiments still running named as such, and updated as results arrive; every section is committed as it changes.

The number check will not be repeated with sub-agents. What replaces it: spot checks by me of the sections' main tables against `results/tables/` as time allows, recorded here.

*15:54 — safeguards and spot checks.* (a) `bench/scripts/after_programme.sh` (started, detached) regenerates every analysis table when E17, E18 and the programme end; no decisions, no model calls. (b) Raw results committed (`d65031e`) after checking that the API key occurs in no file of the repository. (c) In place of the delegated number check, compared by me against the regenerated tables: the results table and the paired differences of 7.1 (`e08-combined-md`, `e08-compare`: every cell identical), the pooled comparison of 7.1 (recomputed with `bench.compare`: 87.5% / 88.3%, 17.77 / 15.42 turns, p = 0.051; 2.31 / 0.43 turns on unreadable files, p < 0.001; 7,669 / 7,185 output tokens, p = 0.49), the two baseline tables of 4.2 (`baseline-by-task`, `baseline-phases`: identical), and the results table of 7.4 (`e09-edit-summary`: identical). Not re-checked: the numbers in prose of Sections 4.3, 7.5 and 8.

*16:00 — the report takes the tables of the last experiments from the generated files.* `report/build.sh` now replaces a line `{{table NAME}}` or `{{pre NAME}}` by `results/tables/NAME`; Sections 7.7 and 7.8 are restructured so that every number of E17 and E18 enters that way (results per arm, paired differences, by task, failed runs, selection), each preceded by a generated sentence that says whether the data was complete when the tables were made. New scripts, no model calls: `compare_md.py` (renders a `bench.compare` output as a Markdown table; checked against the hand-made table of 7.1 — identical in every cell), `task_matrix.py`, `failures_md.py`, `exp_status.py`. A third detached companion (`after_tables.sh`) rebuilds `REPORT.md` after each table generation. The effect: if the supervising session ends before E17 or E18 does, the report on disk still receives their numbers, marked as lacking a reading. While testing this I saw partial tables of E17 again (60 of 108 runs); the analysis plan and the selection rule were fixed before (15:37, 13:27/14:22) and nothing was changed in response.

Also fixed: `analyze_all.sh` called `idiom_oneshot.clj` with a flag the script never implemented (`--only-common-pass`), which made that step fail on a partial E14; the flag is removed (the script always compares on the problems both variants solved).

*16:04 — number check, second attempt.* One sub-agent on a different model (Opus; the limit that stopped the first attempt is specific to the supervisor's model) checks every number of Sections 8, 7.5, the agent-run part of 7.2 and 4.3 against the tables and raw data, read-only, without model calls, reporting discrepancies only. Those sections are not edited until it reports. The repairs of E17 will be read the same way once E17 is complete (brief of 15:25).

*16:07 — the same for the follow-up experiments.* The paragraphs for E16 (7.3), E20 (7.3), E11 and E13 (7.6) now state their (reduced) designs and take their tables from generated files, each with a generated sentence on completeness; Appendix C gets a generated table of runs recorded against the design (`status_table.py`), Appendix A.6 the generated totals. Seconds are left out for the Pi arms: Pi's event stream has no generation time per request, so the harness's "compute seconds" would be tool time only. What remains to be written by hand in every case is the reading, and each such place is marked.

## 16:13 — a leak between runs through the shared /tmp: found, measured, closed

**How it was found.** Checking a number the independent reader could not source (below), I searched the baseline traces for namespace errors and found `Could not locate kv/cache…` in a run of the lazy-streams task — a namespace of a *different* task. The run had tried to write `/tmp/dbg.clj`, got "Permission denied" because another worker's file of that name existed, and its next command ran the other run's script.

**The defect.** Workers are separate Unix users with private home directories, but `/tmp` is shared (no mount namespaces in this container). The harness removes a worker's files from `/tmp` between runs (`sandbox/kill-all!`), which I had added for name collisions; it does nothing while runs are side by side, and nothing for workers of an experiment that was stopped by a signal — their files stayed (46 entries from E11, E13, E16 and the edit benchmark were lying there, among them a `check.clj` from 12:33).

**Measured** [M] (all agent experiments, 330 runs scanned for "Permission denied" on a `/tmp` path, and for commands that touch a `/tmp` path the run had not created): **10 runs hit a collision** — E06 1, E08 5 of 96 (`conv` 3, `check` 2), E08b 2 of 48, E17 2 of the first 71. In every case the run's own scratch script could not be written and the next command ran, or tried to run, the other file: eight times it failed on a namespace of another task, twice on an unknown symbol, and nothing of the other file's content was shown except that error. One run (E17 `auto`, sf-02, run 1) copied a stale file of a standalone task into its project and spent three turns on it. Cost: one to three turns per collision. **No run is known to have seen another run's work on the same task**; the scan for reads of foreign files found only the runs' own files (written through Python, or removed with `rm -f /tmp/x*.clj`, which the sticky bit confines to the owner's files).

**What it means for the results.** The collisions add a turn or three to 10 of 330 runs, spread over arms (baseline 3, with checks 6, clojure-mcp 1); they cannot explain any difference reported. The channel could in principle have carried a scratch script from one arm's run to another arm's run of the same task; that did not happen in the data, but it was possible, and the held-out evaluation should not depend on luck.

**Closed, without touching harness, tools or arms:** (1) the stale entries of users without processes were removed (16:11; the four active workers were left alone); (2) `bench/scripts/tmp_private.sh` (started 16:12, ends 21:50) removes other users' access from whatever a sandbox user puts into `/tmp`, `/var/tmp` or `/dev/shm`, within about a second; tested with two unused sandbox users (owner reads, the other gets "Permission denied" for file and directory). From now on a name collision still costs the turn — "Permission denied" on the write — but the other run's file can no longer be run, read or copied. This applies to the last third of E17 and all of E18, equally to every arm. A per-run private temporary directory is the proper fix and goes to the benchmark's open items.

Also seen in a trace (E17 `cmcp-repl`, sf-06): `ps aux` shows a sandbox user the harness's command line, with the experiment's name and the names of its arms. Nothing about tasks, tests or solutions is in any command line, and the key is not (it is read from a root-only file); process listings of other users should still be hidden in a proper sandbox (`hidepid`). Recorded as a limitation.

## 16:15 — result of the independent number check (Sections 8, 7.5, agent-run part of 7.2, 4.3)

A sub-agent on another model checked about 340 numeric claims against tables, raw runs and traces: 7.5 (105 claims) and 7.2 (42) without a discrepancy; Section 8: 6 mismatches and 2 claims without a source; 4.3: 2 mismatches and 1 without a source. I re-derived each one before changing the text; all eleven were right or partly right:

| Where | The report said | The data say | Change |
|---|---|---|---|
| 8.3 | 13 turns of shell experiments "that each ran into a 15-second timeout" | 13 experiments under `timeout 15`; five hit it, eight returned in under 2 s | reworded |
| 8.3 | 37 `recur` findings in 13 runs | 37 in 12 runs (all on the lazy-sequence task) | 12 |
| 8.4 | largest prompt 12,800 on average "across all arms" | 12,071 over all 168 runs; 12,849 is the baseline | both given |
| 8.8 | 35% of baseline edit calls share a turn with another edit to the same file | 116 of 305 = 38%; by arm 27–42% (7.4 said 22–40%) | corrected in both places |
| 8.9 | "the notes that did not cause corrections are the warnings about unused bindings … 16 of 120 runs still carry a warning (9 of 48)" | wrong reading: after a warning-only note the next turn changes the same file in 63% of cases (35 turns); 17 of 120 runs end with a warning (10 of 48), 15 of them with the one the starting code of one task has; only 1 of 120 ends with more warnings than it started with (3 of 48) | rewritten to say the opposite of what it said |
| 8.10 | thinking tokens of the two REPL arms −19% and −22% "(p ≈ 0.3)" next to the pooled baseline of 4,025 | −19%/−22% are against the 24 baseline runs of the same experiment (3,702); no permutation test exists for thinking tokens (the p was that of output tokens) | reworded, p removed |
| 8.12 | 76 arity findings "corrected in the next turn in 60% of cases" | 60% is for lint notes with an error of any kind | reworded |
| 4.3 row 9 | 3 namespace events, one "namespace not found" | 2; the third was a foreign script run from the shared /tmp (previous entry) | 2 |
| 4.3 row 10, Summary | 111 turns (13.0%) "on unbalanced delimiters" | 88 turns (10.3%) after delimiter errors plus 23 after other reader errors (unclosed string, invalid token) = 111 on files that do not read | both given; the summary now says "making a file readable again — unbalanced delimiters in four cases of five" |
| 4.3 row 13 | whole-file rewrites "of 150-line files" | 159 lines on average | corrected |

The error in 8.9 is the one that mattered: an inference of mine ("warnings are ignored") that the table of what the model does after each note contradicts. Nothing in Sections 7.1, 11 or the proposal relied on it. Not yet checked by an independent reader: Sections 2, 4.1, 7.3, 7.4 (apart from their main tables, which I compared myself at 15:54), 7.9 and 9.

*16:18 — how E18 will be read, written down before it starts.* The design has been fixed since 13:27; this adds the wording of the conclusion, so that it cannot be chosen after the fact. Four measures, each for the selected arm against `conv`, paired by task: turns spent repairing an unreadable file, turns per run, output tokens per run, pass rate. For each: **confirmed** if the direction is the one seen on the development tasks (E17) and the permutation p is below 0.05; **same direction, not established** if the direction agrees and p is 0.05 or more; **not confirmed** if the direction is the opposite. For the pass rate no improvement is claimed in advance; its interval is reported. Compute seconds are reported but not used for the verdict (they depend on single hanging commands). Runs that end at the 40-turn limit count with 40 turns, which understates the turn count of whichever arm hits the limit more often (so far in E17: `conv` 5 of 9 runs, `cmcp-repl` 7 of 12, the arms with checks 6 of 51); this is said where the turn counts are reported.

*16:20 — the verdict on E18 is generated too.* `bench/scripts/verdict_e18.py` applies the rule of 16:18 to the two comparison tables (development and held-out) and prints the table that Section 7.8 includes; tested on stand-in data from E08 (it reports "same direction (lower/higher with X), not established" where p ≥ 0.05, names the direction, and makes no claim for the pass rate). A second independent number check (Sections 2, 4.1–4.2, 7.1, 7.3, 7.4 and the synthetic part of 7.2) was started at 16:16 on the same terms as the first.

## 16:25 — result of the second independent number check (Sections 2, 4.1–4.2, 7.1, 7.3, 7.4, synthetic part of 7.2)

About 465 numeric claims checked by the second sub-agent: 7.3 (70), 4.1–4.2 (60) and the synthetic part of 7.2 (60) without a discrepancy; six mismatches and four groups without a source elsewhere. Each re-derived by me before changing the text:

| Where | The report said | The data say | Change |
|---|---|---|---|
| 7.4, table of the brief's list | tool definitions 2.0k / 3.6k / 5.7k / 5.9k characters | those were JSON with blanks; as sent (compact JSON, the measure of the correction of 13:31 used everywhere else): 1.9k / 3.5k / 5.5k / 5.7k / 30.5k (1,941; 3,484; 5,477; 5,742) | corrected |
| 7.4, 7.1, 5, 11, Summary | form tools used "in a third of the runs" / "8 of 24" | `clj_replace_form` in 8 of 24 runs, `clj_insert_form` in 7, either in 10, any of the three with `clj_outline` in 11 | "10 of 24" where form editing as a whole is meant; 8 kept where the replace tool is named |
| 7.1, failure list | 13 turns of shell experiments "that each ran into a timeout" | as in 8.3: five of the thirteen hit the 15-second limit | reworded |
| 7.1, compute time | 13 long shell commands in `conv`, "six ended in a timeout or with the heap exhausted" | nine ended in a timeout, three were cut off after one endless line of output (exit 141), two returned something usable; no heap exhaustion among them; 1,301 s, not 1,302 | rewritten |
| 2 | "≈205–265 output tokens/s" | probe 205–230; median 218 over all traced responses; the fastest single response 262 | corrected |
| 2 | default over low effort "55–60%" more output | 61% (E01) and 55% (E03) | 55–61% |
| 7.1, what the REPL was used for | 43% / 32% / 18% / 15%; lookups 7 | the numbers came from an ad-hoc classification that was not kept. Rewritten as `scripts/eval_usage.py` (textual rules, in the analysis script now): 43% / 32% / 19% / 14%; lookups 8; macro expansion 4, reload 5, tests 3; median code length 554 | numbers replaced by the script's |
| 5 | "a third of the test runs still went through the shell" | 35% (`repl`), 22% (`full`), 36% (`auto-repl`) | "between a fifth and a third" (found while checking the row above) |
| 7.1, tool time | "2.3 s on the larger project" | from E17 while incomplete, and a mean per automatic test run, not a median per edit | replaced by a marked place to fill from the final E17 table |

Without a source for the checker but fine: the character counts of result formats in 7.4 (the output of `format_tokens.clj --dry`, which it was not allowed to run; the file arrives in `results/tables/` when the token counts are taken).

Both checks together: about 800 numeric claims, 17 corrected, one of them a wrong conclusion (8.9). Not checked by an independent reader: Sections 5, 6, 7.6, 7.9, 9–12 and the appendices (few measured numbers, most of them repeated from the checked sections), and everything that depends on the experiments still running.

*16:26 — Section 7.9 re-derived by me.* `python3 scripts/retrieval_eval.py --set both` re-run (deterministic, no model): every row of the section's table without embeddings is identical to the output (the two embedding rows were not re-run); map 19 of 24 and 33 of 45 names, 1,486 and 27,293 tokens. One wording made exact: of the 40 edit instructions 39 concern Clojure sources (one edits an EDN file) and 36 of those change an existing definition.

## 17:05 — E17 complete; the selection rule picks `check`; E18 started

E17 ended at 17:05:12 with all 108 runs recorded, 7 failed (all read, none a harness defect; no run with a harness error). The unattended script applied the rule of 13:27/14:22 (`scripts/select_e18.py`, output kept in `results/logs/e17-selection.txt`):

| Candidate | Runs | Passed | Output tokens per run |
|---|---|---|---|
| `check` | 18 | 17 | 12,659 |
| `auto` | 18 | 17 | 13,054 |
| `auto-repl` | 18 | 16 | 12,593 |
| `auto-repl+map` | 18 | 18 | 12,398 |

Highest pass count 18; within one pass of it: `check`, `auto`, `auto-repl+map`. Fewest output tokens among those: 12,398; within 5%: `check` (+2.1%) and `auto-repl+map` (`auto` is 5.3% above and drops out). The simpler of the two is selected: **`check`**. The rule was written to prefer the simplest configuration that is not measurably worse, and that is what it did: the arm with the most passes and the fewest tokens (`auto-repl+map`) is not selected, because one pass and 2% of tokens are inside the noise the rule allows for. This is the same arm the rule picked on the standalone tasks.

E18 started at 17:05:12: `conv` against `check`, 8 held-out tasks × 3 = 48 runs, four workers, nothing else on the slot. It is run once.

**Token counts of result formats** (taken in the idle moment, `results/logs/format-tokens.txt`; the server's counter, no generation) [M]:

| Payload | Compact text | JSON, compact | JSON, pretty | EDN, one line | EDN, pretty |
|---|---|---|---|---|---|
| Outline of a 33-form source file | 968 tokens | 1,170 (+21%) | 2,063 (+113%) | 1,301 (+34%) | 1,588 (+64%) |
| Six linter findings | 97 | 176 (+81%) | 343 (+254%) | 205 (+111%) | 259 (+167%) |

A failing test run of the baseline traces: 3,021 tokens as the runner prints it, 1,064 as the condensed report (35%).

Compact text costs a fifth to a half fewer tokens than the cheapest structured form of the same content; pretty-printing doubles to triples the cost. Per character, EDN and pretty-printed forms tokenize worse than JSON on this model's tokenizer (2.2–2.7 characters per token against 3.0–3.6 for compact JSON).

## 17:12 — E17 result (storefront development tasks, 108 runs)

Complete: 6 arms × 9 tasks × 2 runs, no harness error, 3,131 turns. Tables: `results/tables/e17-*.txt` (generated 17:07 by the unattended script); written up in report Section 7.7 and 8.11. Analysis as planned at 15:37.

| Arm | Passed | Turns | Output tokens | Compute s (median) | Turns on unreadable files | Ended by a limit |
|---|---|---|---|---|---|---|
| `conv` | 18/18 | 33.1 | 16,740 | 131 (116) | 4.61 | 8 |
| `check` | 17/18 | 28.3 | 12,659 | 145 (80) | 1.22 | 5 |
| `auto` | 17/18 | 26.6 | 13,054 | 100 (92) | 0.78 | 4 |
| `auto-repl` | 16/18 | 27.5 | 12,593 | 85 (87) | 0.33 | 3 |
| `auto-repl+map` | 18/18 | 25.1 | 12,398 | 98 (80) | 0.11 | 1 |
| `cmcp-repl` | 15/18 | 33.4 | 13,718 | 81 (81) | 2.44 | 11 |

**Primary comparisons (each arm against `conv`, paired by task, permutation p)** [M]:
- pass rate: no arm differs (p from 0.17 to 1.0); the baseline passed everything;
- output tokens: `check` −24% (p = 0.019), `auto` −22% (0.071), `auto-repl` −25% (0.014), `auto-repl+map` −26% (0.026), `cmcp-repl` −18% (0.079);
- turns: −14% (0.088), −19% (0.040), −17% (0.082), −24% (0.008), `cmcp-repl` +1% (0.92);
- turns repairing an unreadable file: −73% (0.021), −83% (0.014), −93% (0.001), −98% (0.001), `cmcp-repl` −47% (0.26);
- compute seconds: only `cmcp-repl` (−38%, p = 0.025) clears 0.05; the means are dominated by four runs of the concurrency task with hanging shell commands (822 s and 391 s of tool time in `check`, 569 s in `conv`, 232 s in `auto-repl+map`).

**`auto-repl` against `auto-repl+map`**: nothing in passes, turns, tokens (p = 0.50, 0.40, 0.87). Turns before the first change 6.1 → 4.4 (p = 0.006; `scripts/explore_compare.py`, written after the run with the definition of `behaviour.py` — a descriptive measure, not one of the planned ones).

**`cmcp-repl` against `auto-repl`**: +21% turns (p = 0.022), +2.1 turns on unreadable files (p = 0.023), +37% prompt tokens; passes and output tokens do not differ. `clojure_eval` 7.3 calls per run in 16 of 18 runs; `paren_repair` 3 calls in 3 runs, while 7 runs had a project file that did not load.

**Secondary, declared not blind (four tooling arms pooled against `conv`)**: turns −19% (p = 0.004), output tokens −24% (p = 0.002), turns on unreadable files −87% (p < 0.001), pass 94.4% against 100% (p = 0.56).

**Observations** [M]:
- The turn limit cuts off 8 of 18 baseline runs (all passed at that point) and 12 of 72 runs with checks: the difference in turns is understated.
- Repairs: 80 in 46 of the 72 runs with checks; 49 in test files, 16 in source files, 15 in code sent to the REPL. Independent reading under way (Opus sub-agent, same brief as for E08).
- Automatic verification: 433 test runs, 2.3 s on average, never switched off for slowness.
- Seven failed runs, all read (table in 7.7): 2 × a stray delimiter in an `ns` form that nothing reported (`cmcp-repl`), 2 × a stated requirement misread and confirmed by the model's own tests, 1 × a semantic change with a self-made check that could not fail, 1 × budget lost to hanging shell commands (`check`), 1 × exploration until turn 35 (`cmcp-repl`).
- Share of exact-text edits without a match by prompt size: 11.8% under 8k (6 of 51), 5.7%, 4.9%, 3.4%, 3.1% up to 48k: no loss of precision with prompt size in the range reached.

**Reading** [J]: the cost effect of the standalone tasks carries over and is larger (and now includes what the model writes); no pass-rate effect, with the point estimate slightly against the arms with checks; nothing added on top of the checks is separable at 18 runs per arm, although every measure orders the arms the same way. The selection rule therefore picks the simplest arm, and E18 tests that arm.

**What I would not claim**: that `auto-repl+map` is better than `check` (not tested; the ordering is suggestive only); that the checks cost passes (4 of 72 against 0 of 18, p = 0.56; none of the four failures is a consequence of a check or a repair, as far as the traces show — to be confirmed by the repair reading).

*17:14 — `/tmp` collisions, final scan of E17* (`scripts/tmp_collisions.py`, which reproduces the ten cases found by hand at 16:13: 8 on the standalone experiments, 2 in E17 before the fix). After the privacy loop started (16:12) four further E17 runs found their scratch name taken — `auto` sf-01 r2 (turn 4), `conv` sf-08 r2 (turn 4), `conv` sf-08 r1 (turn 5), `check` sf-02 r2 (turn 37): writing and reading were both refused, nothing of the other run was shown, each chose another place in its next turn. One more event is not a collision: `conv` sf-01 r2 (15:15) tidied up with `rm -f /tmp/repro*.clj /tmp/clojure-*.edn` and was refused for 33 files of other users; it saw their names (random numbers) only. The sf-08 task invites the name `/tmp/repro.clj`; a sandbox with a private `/tmp` per run would remove the lost turn too.

*17:19 — Two independent readings started on the E17 material* (Opus sub-agents; no model calls to the experimental subject, read-only, own scratch directories, the held-out results and all task definitions excluded): (1) every one of the 80 delimiter repairs of E17 against the model's text, with the brief used for the standalone tasks (15:25); (2) a third number check, of the text written from E17 today: Sections 7.7, 8.4, 8.11, the prompt-size table of 7.3, 9.1/9.3, two paragraphs of 12.1, question 3 of Section 11, summary items 5 and 7, two rows of 5.8, the proposal's table of switches, and the two journal entries on E17. As before, nothing they report is taken over without being re-derived.

Text written from E17 since 17:07 (all committed): the readings of 7.7 (results, map, clojure-mcp, failures by cause, selection, reading); 8.11 "the larger project: what changes"; the storefront paragraph of 8.4; a table of exact-text edits without a match by prompt size in 7.3; the architecture conclusion 9.3 and the measured cells of 9.1; a limitation paragraph on the turn limit (12.1); the defaults in the proposal (§6) and in Section 11 (questions 1, 3, 4, 10; hypotheses 15 and 16); the idiom-intervention block of 7.5 rebuilt on generated tables. New scripts: `explore_compare.py`, `tmp_collisions.py`.

## 17:25 — The 80 repairs of E17, read one by one

The independent reader (Opus sub-agent, 81 tool calls; its report is kept as `results/repair-audit/storefront-80-repairs.md`, the script listing as `storefront-audit.txt`) judged **72 RIGHT, 8 WRONG, 0 UNCLEAR**. I re-read all eight WRONG cases in the traces (edit arguments, result, the next two or three turns) and ten RIGHT ones (three from the listing with a count of the closers due; seven in the traces: `auto` sf-06 r2 turn 5 and the six repairs of `auto-repl` sf-06 r2). No verdict changed.

| # | Run | Turn | What the model's text was | What the repair did | Signal in the same result | Turns to recover |
|---|---|---|---|---|---|---|
| 13 | `auto-repl` sf-02 r2 | 31 | new `(testing "…"` header, body not indented under it | closed it empty | none (all 77 pass) | 2 |
| 14 | `auto-repl+map` sf-13 r2 | 26 | edit replaced the header `(testing "max-price is inclusive"` and did not write it back | removed `))`, joining the orphaned assertion to the block before | 2 failing tests (about values) | 3 |
| 16 | `auto` sf-02 r1 | 31 | scratch test file assembled with `echo`/`tail`/`sed`: a `defn` inside the `ns` requires | four changes; file loads nowhere | lint error + load error | 1 (file rewritten) |
| 33 | `auto-repl+map` sf-08 r1 | 27 | edit deleted the line `(is (= {:sku "TEA-100"` | removed `}` and `))`: map entries became bare forms | none: "all 76 pass (373 assertions)", before 374 | 2 |
| 37 | `auto-repl+map` sf-04 r1 | 34 | `(range 24)` indented two columns too deep | kept it inside the `fn` | test error (ISeq from a transducer) | 2 |
| 50 | `auto` sf-10 r1 | 12 | edit deleted the header `(defn- keywordize-discount-type` | removed the `)` of the `def` before it | 4 lint errors + load error | 2 |
| 63 | `auto-repl+map` sf-16 r1 | 28 | `[= a b)]` sent to the REPL (missing `(`) | removed the `)` | the value printed (`[#function a b]`) | not needed: answer read off the values |
| 66 | `auto` sf-08 r2 | 24 | edit deleted the line `(let [app …]` | removed the `let`'s closer | lint error + load error | 1 |

All eight runs passed; none of the eight structures is in a final diff. Thirteen turns of recovery together. By kind: one closer added 25 right / 2 wrong; one removed 36 / 3; other 11 / 3. By arm: `check` 14 / 0, `auto` 12 / 3, `auto-repl` 25 / 1, `auto-repl+map` 21 / 4.

With the 67 of the standalone tasks: **147 repairs, 135 right (92%), 12 wrong**, none in final code; five of the twelve follow an edit that deleted a line that opens a form.

**Two things the standalone reading had not shown** [M]:
1. *A wrong repair that nothing but the note reports* (#33): valid code, green tests, one assertion gone. The model caught it from the two lines the note printed. This is the residual risk of the design, seen once in 147.
2. *A right repair that the model disputes*: `auto-repl` sf-06 r2 — the `ns` docstring slip of 7.7. The repair removed the stray `)` at turn 5; the model, believing the docstring needed it, put it back at turns 7, 25 (whole-file write), 26 and 30 (`sed`), inspected the file with `sed -n`, `grep` and `cat -A` in turns 27–33 ("The file is genuinely missing `)`. But the tests pass??"), and at turn 34 compared with `system.clj`: "The auto-fix was actually correct, and the version I manually added was the broken one." About ten of 35 turns; the run passed.

**What the reader found wrong with `repair_audit.py`** (a listing tool, not used for any number in the report except the counts by tool and file, which are right): repairs of evaluated code print without their change (the note has another wording), so "repairs by change" shows 15 "?"; "kept" is a substring test and calls two wrong repairs kept; "rewritten" does not mean wrong; "next tests" ignores the automatic test report in the same result. The report's statements about repairs rest on the reading, not on these labels. Not fixed today: the script's verdict columns are superseded by the two reading files.

[H], not acted on while the evaluation runs: (a) when the edit that left a file unreadable deleted a line that opens a form, report that instead of repairing — the 147 read repairs are a regression set for such a rule; (b) a note that names the form a removed closer would have ended.

Report: 7.2 (new part "On the larger project", totals, conclusion), 7.7 (repairs sentence; "One slip, four runs"), 12.3 (risk row), summary item 3, 11 (question 3, hypothesis 8), proposal (small items).

*17:26 — Would refusing the repair after a deleted opening line help? Offline replay* (`bench/scripts/repair_rule_replay.py`; no model, no change to the tool). Of the 147 read repairs, 100 were made after an exact-text `edit`, where old and new text are known: 91 right, 9 wrong. Three forms of the rule, each "refuse if any edit of that turn on that file …": V1 the edit took away more opening than closing delimiters — would refuse 7 of 9 wrong and 46 of 91 right; V2 … and a line of the old text that opens a form has no identical line in the new text — 6 of 9 and 17 of 91; V3 … and no line of the new text starts like it — 4 of 9 and 9 of 91. The two wrong repairs no form catches are the ones with misleading indentation (#13, #37 of E17). So the rule I proposed at 17:25 does not pay as a refusal (a refusal costs at least a turn, a wrong repair about two: 25 turns for 12): the model also removes a wrapping form on purpose and leaves its closer. Changed in the report to: use the signature to add a sentence to the note, not to refuse [H]. A hypothesis of mine tested and mostly rejected within three minutes, on data that already existed.

## 17:31 — Result of the third number check (text written from E17)

The checker (Opus sub-agent, 103 tool calls; it recomputed compute seconds, the phase attribution, paired differences, t-intervals and permutation p-values with code of its own) found **every value of the E17 tables and every p-value, interval and percentage in the text matching**, the prompt-size table of 7.3 and the two paragraphs of 12.1 exact, and twelve statements to correct. One brief error of mine first: I had told it that compute seconds are generation plus tool milliseconds; the tables use generation time + tool time + prompt time at the measured rate for the tokens added since the previous request (`compare.clj`), which I sent after it had started. Each item below was re-derived by me before the text was changed.

| # | Where | Was | Is (source) |
|---|---|---|---|
| 1 | 7.7, the `ns` slip | "three runs" | four: `auto` r2, `auto-repl` r2, `cmcp-repl` r1 and r2 (traces; also found by the repair reading) |
| 2 | 7.7, same paragraph | "in four further runs … 'Unresolved namespace inventory…'" | the first version of the file has no `:require` in 11 of the 12 runs of the task; in the arms with checks the note "Unresolved namespace shop.inventory. Are you missing a require?" came with the creating write in 6 of 8 runs (my scan of the first write of `src/shop/audit.clj` per run) |
| 3 | 7.7, failure table, `cmcp-repl` sf-06 r1 | "twenty-seven turns of experiments under /tmp" | 26 turns were left after turn 14; REPL work and scripts under `/tmp` |
| 4 | 11 (question 4, hypothesis 15) and **journal 17:12** | "every measure orders the four arms the same way" | only two do: turns on unreadable files (1.22, 0.78, 0.33, 0.11) and runs ended by a limit (5, 4, 3, 1). Turns (28.3, 26.6, 27.5, 25.1), output tokens (12,659, 13,054, 12,593, 12,398), passes (17, 17, 16, 18) and compute seconds (145, 100, 85, 98) do not. **The sentence in the 17:12 entry is wrong as written** |
| 5 | **journal 17:05** | "EDN and pretty-printed forms tokenize worse than JSON (2.2–2.7 characters per token against 3.0–3.6)" | pretty-printed forms 2.2–2.6; one-line EDN 2.7 and 3.0; compact JSON 3.0 and 3.6; compact text 2.9 (`format-tokens.txt`). The report (7.4) does not contain the wrong sentence |
| 6 | 9.3 | "a fifth of the turns and a quarter of the output" credited to the arm `check` | `check` alone: −14% turns (p = 0.088), −24% output tokens (p = 0.019), −73% turns on unreadable files; the fifth is the four arms pooled |
| 7 | 7.7 | "ended at 40 turns … 4, 4, 3 and 1" | "stopped by the limit" (one `auto-repl+map` run finished by itself at turn 40) |
| 8 | 8.4 | "with `clj_test` the test output falls to 17–21%" | `repl` 21% of 9,267 characters, `full` 17% of 8,558; `auto-repl` 8% of 11,471 |
| 9 | 7.7, summary item 5 | "7 runs had a project file that did not read" | 7 runs with unbalanced delimiters in a project file (the pattern of `reader_where.py`); an eighth had an invalid token |
| 10 | 7.7 | "the last message to the model was that all tests pass" | the last test report it saw, automatic or its own |
| 11 | results tables | column "per passed run" | it is all output tokens divided by passes; header renamed in `combined.py` (label only; tables regenerate at the next automatic run) |
| 12 | proposal §6, 5.8, 11.3 | "1–2.3 s per run" | per automatic test run: 1.1 s median on the small projects, 2.3 s mean on the larger one (76–82 tests) |

Also made consistent: the context window is 109,824 tokens wherever it is named (8.4 had "109,000"). Not changed: "about 3,000 lines" (my count: `src` 2,349 + `resources` 640 = 2,989, adapters separate); the 30.5k characters of clojure-mcp's tool definitions (recomputed in the second check).

Three checks so far: about 1,180 claims, 29 corrections (11 + 6 + 12), none of which changes a conclusion; the two that touched a reading are the 8.9 conclusion of the first check and item 4 here (an ordering I had overstated).

## 17:51 — E18 complete: the held-out evaluation does not confirm the saving in turns and tokens

**[M]** The chain ended E18 at 17:41:35 (48 of 48 runs, no harness error; baseline 21 runs finished by themselves and 3 stopped at the turn limit, `check` 20 and 4), regenerated the tables at 17:43 and went on with E16 and E11. Only then did I read the texts of the eight held-out tasks (for the task table and to understand the failures).

| | `conv` | `check` | paired difference over the 8 tasks | p (permutation) |
|---|---|---|---|---|
| passed | 22 of 24 | 22 of 24 | 0.0 points [−14.9, +14.9] | 1.0 |
| turns per run | 21.2 | 22.5 | +1.33 (+6%) [−1.69, +4.35] | 0.49 |
| output tokens per run | 7,728 | 8,079 | +351 (+5%) [−1,189, +1,891] | 0.58 |
| compute seconds per run | 51.1 | 55.2 | +4.2 (+8%) [−5.6, +13.9] | 0.41 |
| turns repairing an unreadable file | 2.33 | 0.79 | −1.54 (−66%) [−3.08, +0.00] | 0.12 |
| turns on compile errors | 0.88 | 0.17 | −0.71 (−81%) [−1.62, +0.20] | — |
| largest prompt, tokens | 16,713 | 18,198 | +9% | — |

**The verdict by the rule written down at 16:18** (`scripts/verdict_e18.py`, generated, not edited):

- turns repairing an unreadable file: *same direction, not established* (development tasks −73%, here −66%, p = 0.12);
- turns per run: ***not confirmed*** (development −14%, here +6%);
- output tokens per run: ***not confirmed*** (development −24%, here +5%);
- pass rate: no claim was made; the interval is the result (−14.9 to +14.9 points).

So the one effect that every experiment shows — fewer turns spent on files that do not read — appears again with the same size and is not established at this sample by itself; the saving in total turns and output that the development tasks showed does **not** reappear. The held-out intervals exclude a saving as large as on the development tasks (−4.8 turns, −4,082 tokens) and include what the removal of the reader-repair turns alone would give (−1.5 turns; the baseline spent 571 output tokens per run in those turns, `check` 331).

**[M] The four failed runs, each read:**

| Run | What happened |
|---|---|
| `conv` sf-07 (coupon codes) r3, stopped at 40 turns | The edit at turn 13 that rewrote `quote-cart` (3,091 characters) ended one `)` short. The model ran nothing for 17 turns while it wrote the rest of the feature and its tests; the first test run (turn 30) stopped at a compile error in a test file, the second (turn 33) at "EOF while reading, starting at line 110". The seven turns left went into reading the file and counting parentheses with awk and Python scripts. Both scripts reported one unclosed form at the end of the file, which was the truth; the model distrusted them because their line numbers were off, and the run ended with the source file unreadable. This is the failure the checks exist for |
| `check` sf-15 (shipping zones) r1, stopped at 40 turns | At turn 37 everything was done: lint clean, 78 tests pass. Turn 38 was a cosmetic simplification ("`(number? ...)` twice is a bit redundant") whose edit used a local `threshold` without binding it. The lint note came with the edit's result ("Unresolved symbol: threshold"); the correcting edit at turn 39 did not match the file, turn 40 read it, and the limit ended the run with a file that does not compile |
| `conv` sf-09 (extract `tally-by`) r2 and `check` sf-09 r1, both finished by themselves | The same slip in both arms: `daily-revenue` used to reduce into `(sorted-map)` and now calls the three-argument `tally-by`, which starts from `{}`. The task says the kind of map must stay. The project's own tests pass (their few days happen to come out in order); the hidden test asks `(sorted? revenue)`. In the `check` run the model's own docstring says "without an explicit `init` … the result is a plain map" |

Two failures at the turn limit, one per arm, and one semantic slip per arm that no check can see: nothing here separates the arms. The baseline's failure at the limit is the delimiter failure itself; the `check` arm's is a late cosmetic edit, of the kind the development tasks also showed (7.7).

**[M] Where the turns went** (`scripts/phase_compare.py`, new, exploratory — these comparisons were not planned):

| turns per run | `conv` | `check` | difference over tasks | p |
|---|---|---|---|---|
| unreadable file + compile error | 3.21 | 0.96 | −2.25 | 0.027 |
| runtime error + failing test | 3.29 | 6.08 | +2.79 | 0.035 |
| building (no error pending) | 14.7 | 15.5 | +0.79 | 0.63 |

On the development tasks the same split was −4.11 (p = 0.044) and −0.44 (p = 0.79). So on the held-out tasks the `check` runs lost in the later kinds of repair what they gained in the early ones. Nine such comparisons were looked at, so one p near 0.03 is not evidence by itself, and the attribution rule plays a part: a turn belongs to the most recent failure, and a reader error takes precedence, so a baseline run that meets both kinds counts the turn as reader repair. By task the surplus sits in sf-05, sf-07, sf-09, sf-14 and sf-17. What I have read of it are runtime errors of the model's own experiments in the shell (in `check` sf-09 r1 six turns of ad hoc checks that failed on their own inputs: "I keep swapping key-fn/val-fn in my ad-hoc tests") and longer episodes of fixing tests. Whether any of it follows from a repair is part of the reading of the 26 repairs, which is still out. **[H]** Run-to-run variation in how the model verifies is the simplest explanation; the data cannot exclude that the model, relieved of the reader errors, spends the turns elsewhere when a task is near the limit (sf-07: all three `check` runs ran to 40 turns and passed).

**[M] All 17 storefront tasks together** (development and held-out, 42 runs per arm; descriptive, since the development tasks were used to select the arm): turns on unreadable files −2.52 per run (−71%, interval −4.18 to −0.86, p = 0.004); output tokens −16% (p = 0.033; −24% and +5% in the two halves); turns −7% (p = 0.28); passes 39 against 40 of 42.

**[M] What reader errors remain with the checks** (`e18-reader-where`): 8 events in 4 of 24 runs, against 20 in 9 of 24: five in scratch files under `/tmp` written through the shell, which lie outside the project and are not checked (four of them in one run, which tried three times to fix `'[clojure.java.io :as io))` with `sed`), and three where an edit left a test file with a map literal of an odd number of forms — not a delimiter problem, reported in the edit's result, not repairable. No project file was found unreadable when it was loaded; in the baseline 15 such events in 8 runs.

**[M] `/tmp`:** one collision in 48 runs (`check` sf-17 r2, turn 5: writing `/tmp/repro.clj` refused, nothing of the other run shown, one turn lost, run passed). Largest prompt of any run 47,489 tokens; the longest tool time in one run was 78 s.

**Reading.** The held-out evaluation did its job. The claim that survives it: the checks remove most of the turns spent on unreadable files (two thirds to three quarters in each of three experiments; p = 0.004 over all 17 storefront tasks) and they cost nothing that could be measured in pass rate or time. The claims that do not survive it as general statements: that this makes the whole run shorter (−14% turns) or cheaper (−24% output). Those hold for the nine development tasks, where the baseline spent twice as many turns on unreadable files (4.6 against 2.3 per run) and hit the turn limit in 8 of 18 runs; on eight new tasks they are absent. And no configuration has raised the pass rate anywhere. The report's summary, Section 9 and Section 11 have to say this in these words.

Still owed for E18: the reading of the 26 repairs of the `check` arm (an independent reader has them; I verify afterwards).

## 17:57 — E18: the 26 repairs read one by one; a replay of "the repair undid the edit"

**[M]** An independent reader (Opus sub-agent; brief: the traces and a definition of right and wrong, not the report; 55 tool calls) judged all 26 repairs of the `check` arm of E18: **24 right, 2 wrong, none unclear**; its report is `results/repair-audit/heldout-26-repairs.md`. I re-read both wrong ones, the three right ones that the model disputed and one more in the traces; no verdict changed.

- Where: 26 repairs in 11 of the 24 runs (all 11 passed); 25 after `edit`, 1 after a shell heredoc; 22 in test files, 4 in source files; 18 closers missing, 7 surplus, 1 wrong kind (`)` for `}`).
- Wrong #12 (sf-07 r3, turn 27): the edit used the line `(deftest place-order-failures-test` as old text and did not write it back; the repair kept the new `deftest` open and the old body became part of it. The model saw it in the next turn ("I replaced the opening … line, which left that body floating"), two turns. This is the sixth wrong repair of fourteen that follows an edit which deleted an opening line.
- Wrong #19 (sf-14 r1, turn 25): the model had written a comparison whose second operand was indented into the vector before it and closed inside it, so `=` had one operand and the assertion was always true (clj-kondo said so at turn 22). At turn 25 it added the missing `]` in the right place and left the stray one; the file was then unbalanced, and the repair, following the indentation, **removed the `]` the model had just added**. The lint warning was not new and so not repeated; the assertion count did not change. The model: "The fixer's heuristic is unreliable", then found the vacuous assertion by itself and rewrote the test with a `let`. Two turns.
- Neither wrong structure is in a final diff. Recovery: 4 turns.
- Right and disputed: three (sf-14 r1 turn 17, "the auto-fix is adding `]` in a wrong way"; sf-14 r2 turn 15; sf-14 r3 turn 24, "the auto-fix mangled it"), 6–7 turns of re-reading, counting and test runs; none was undone. After 20 of the 26 repairs the model looked at the file again in its next turn (11 times with the read tool, 9 times through the shell with `sed -n` or `tail`, three of those in one command with a test or lint run); after 6 it went on. Over all 149 repairs of files in E08, E08b, E17 and E18 it is 85 (57%: 50 with the read tool, 35 through the shell).
- What the model gets wrong, by the reader's grouping: an old text that stops in the middle of a run of closers so that one trails the new text; an expression wrapped in `cond->` without a closer for it (three runs of the same task); the last form of a `deftest` rewritten without the `deftest`'s closer; a literal extended and left open.

**All repairs read so far:** 173 in 216 runs with checks (67 standalone, 80 storefront development, 26 held-out): **159 right (92%), 14 wrong**; the wrong ones cost 29 turns and none reached final code. The held-out share (24 of 26) is the same as on the development tasks.

**[M] Replay: does it happen that a repair exactly undoes the model's edit?** (`scripts/repair_undo_replay.py`, new; no model calls.) Case #19 suggests a rule: when the repair would put back exactly what the edit changed, the model and the indentation disagree, and the tool should not silently win. Of the 125 repairs that followed an exact-text edit, 4 are exact undos: the `]` above (wrong), and three that the readings had judged right — twice the model deleted closers by miscount and the repair restored them (standalone tasks), once it re-added a `)` on purpose that the repair had removed (storefront sf-06 r2, the run that disputed a right repair for ten turns). So refusing in this situation would have been right once and wrong three times. **[J]** What the four have in common is not that the repair is wrong but that the model does not expect it: the note for this situation should say that the edit changed only delimiters and was reverted, and where the indentation contradicts it (in #19: "line 87 is indented inside the vector that your `]` closes; a second `]` is on line 89"). Recorded as a refinement of hypothesis 8; not implemented (no tool change during the evaluation runs, and none after them without a new measurement).

**Reading for E18.** The repairs behave on the held-out tasks as they did before: nine in ten right, the wrong ones found within two turns, nothing left in the code. What the held-out runs add is a cost that the earlier readings showed only once: a right repair that the model does not believe costs turns too (three runs, six or seven turns), and after three repairs in four the model looks at the file again. The 20 turns of looking plus six further turns in the two recoveries and three disputes are 26 turns in 24 runs (1.1 per run), against the 37 turns on unreadable files that the arm saved compared with the baseline (56 − 19; 1.5 per run). (The phase table has 0.8 more turns per run with no error pending for `check`; I first read that as these same turns, which is not established: a look after a repair is counted in whatever state the run is in, and I did not attribute the 26 turns to phases.) **[J]** The check removes the reader-repair work but does not make it free: most of it comes back as one turn of looking at the repair. That is one reason, and a measured one, why the saving in whole runs is small; the surplus of 2.8 turns per run after runtime errors and failing tests is not explained by it.

## 18:04 — The checks alone against the baseline: everything there is

**[M]** `check` and `conv` ran interleaved in three experiments. Put side by side, and pooled (`bb -m bench.compare conv=e08-st:conv,e17-sf-dev:conv,e18-sf-heldout:conv check=…`; 25 tasks, 66 runs per arm; descriptive, two of the three task sets were development sets):

| | standalone (E08) | storefront dev (E17) | held-out (E18) | all |
|---|---|---|---|---|
| passed, `conv` / `check` | 20 / 23 | 18 / 17 | 22 / 22 | 60 / 62 (p = 0.74) |
| turns on unreadable files | −51% (0.31) | −73% (0.021) | −66% (0.12) | −67% (0.001) |
| turns | −6% (0.62) | −14% (0.088) | +6% (0.49) | −7% (0.22) |
| output tokens | +7% (0.66) | −24% (0.019) | +5% (0.58) | −11% (0.10) |
| compute seconds | 0% (0.99) | +10% (0.76) | +8% (0.41) | +6% (0.75) |

By phase over all 25 tasks (`phase_compare.py` with the three experiments pooled): unreadable file + compile error −2.85 turns per run (p = 0.001); runtime error + failing test +0.91 (p = 0.22); no error pending +0.39 (p = 0.69). On the standalone tasks alone the second figure is +0.54 (p = 0.60), on the development tasks −0.44: the surplus of 2.8 turns in E18 has no counterpart in the other two experiments, which supports reading it as variation.

**Reading.** I should have made this table before E18: it shows that the saving in whole runs on the development tasks was the exception among the experiments already in hand (the same arm on the standalone tasks: −6% turns, +7% tokens), and that the pooled figures I led with in Section 7.7 (four arms with checks together, −19% and −24%) rested on one task set. The held-out evaluation is what made me look. A fourth independent number check (Opus sub-agent) of everything written from E18 is running.

## 18:23 — Fourth independent number check (the held-out text): what it found, what I re-derived

**[M]** A fourth reader without the conclusions (Opus sub-agent, 80 tool calls; scratch `/tmp/verify-opus-4/`) recomputed about 190 statements of Section 7.8, the additions to 7.2, 8.11, 9, 11, 12, the summary, the proposal and the journal entries of 17:51 and 17:57 from `runs.jsonl` and the traces. About 165 matched, among them every table of 7.8, the phase table, the pooled figures and the repair counts. It reported 4 statements as wrong and 14 as imprecise. I re-derived each one before changing the text; one of its own claims did not survive that.

| Statement | Finding | Re-derived | Change |
|---|---|---|---|
| failed baseline run sf-07 r3 "executed nothing for the next 17 turns" (7.8, journal 17:51) | 16 turns (14–29) | yes | 16 |
| pooled 25 tasks, output tokens "p = 0.10" | 0.117–0.120 with more draws | 0.114 with 40,000 draws; the tool's 5,000 draws (seed 7) give 0.103 | 0.11; Section 3.6 now states the Monte Carlo error of the p-values (0.003 at 0.05, 0.004 at 0.1) |
| "after a change without a note it looks in one case in twelve (Section 7.1)" | wrong section, and a different measure than the 57% beside it | yes | new script `look_after_change.py`, one rule for both groups (below) |
| "two thirds to four fifths fewer turns on unreadable files in every experiment" (summary, 9.3, proposal; journal 17:51 "two thirds to three quarters in each of three experiments") | the checks alone gave −51% on the standalone tasks; the pooled development arms −87% | yes | "half to three quarters with the checks alone (−51%, −73%, −66%), two thirds over all their runs (−67%, p = 0.001)" |
| "fall by two thirds, as on the development tasks" | relative size equal, absolute saving half (−1.54 against −3.39 turns) | yes | both are now stated |
| baseline: "project file found unreadable 15 times in 8 runs" | 3 of the 15 are the model's own scratch files in the project; one project-file event has no location and was filed under "other" | listed all 20 events: 13 on project files in 7 runs, 7 on scratch files in 2 runs | 13 in 7 runs, and 7 more on scratch files |
| "about 26 turns" of looks, disputes and recoveries | upper bound; 3 of the 9 shell looks shared a command with a test run | 4 of 9, not 3 (sf-07 r2 t36, sf-07 r3 t21, sf-14 r1 t26, sf-14 r2 t20) | "22 to 26" |
| roadmap item 3: looking again "gives back most of the turns a repair saves" | 20 of 37, or fewer | yes | "there gave back about half" |
| sf-07 r3: "rewrote the central pricing function … distrusted the scripts because their line numbers were off … unable to find one missing parenthesis" | the missing `)` is in the new function `coupon-discount`; awk was distrusted for multi-line docstrings; the model wrote "Found it" at turn 40 | **the first part is wrong**: I rebuilt the file edit by edit; after the edit of turn 13 everything before line 110 is balanced and the unclosed form is `(defn quote-cart` — the result map was wrapped in `cond->` with the old three closers. The model's "Found it: lines 81–82" at turn 40 was a wrong lead, in the function the reader took for the place. The second part is right (the reasoning of turns 36 and 40 blames multi-line docstrings) | description rewritten from the rebuilt file; "could not locate" instead of "unable to find" |
| summary: "none reached final code, because every repair is reported" | causal claim; most wrong repairs also had a second signal | yes (7.2 says so itself) | reworded |
| 11.1 Q3 lists "total turns −13% pooled (p = 0.051)" under demonstrated | not established; −6% for the checks alone | yes | moved to "suggestive only" |
| "the 19% and 24% of the development tasks did not reappear (+6%, +5% for the checks alone)" | four arms pooled compared with one arm | yes | like for like: −14% / −24% for the checks alone on the development tasks |
| "costs turns in a third to a half of the baseline's runs" | 29%, 61%, 38% | yes | "three to six of every ten" |
| 12.1 "the reduction … was found again" | no qualifier | yes | "in direction and relative size (p = 0.12, not established by that experiment alone)" |
| 9.3 "nothing that was added to the checks could be separated from them" | the REPL arms cut compute time 50–64% against the baseline, the checks alone 0% | new table `e08-compare-vs-check.txt` (the REPL arms against `check` directly): compute time −64% (p = 0.060), −61% (p = 0.067), −50% (p = 0.23); turns p = 0.16–0.48; passes p = 0.30–0.60 | 9.3 and 11.1 Q1 now say: established against the baseline (p ≤ 0.003), just short against the checks alone |
| proposal: share of tasks solved "the same … in every experiment" | 20/23, 18/17, 22/22 | yes | "did not differ measurably (62 against 60 of 66)" |
| proposal: refusing "was replayed" on all 173 repairs | the replay covered the standalone and development tables only (100 repairs after an edit) | extended `repair_rule_replay.py` to the held-out table: 125 repairs after an edit (114 right, 11 wrong); plain rule refuses 7 of 11 wrong and 19 of 114 right, strict rule 4 and 10 | 7.2 and proposal updated; conclusion unchanged (refusing does not pay) |
| 7.2 conclusion "six or seven in three others" | reads as per run | yes | "six or seven turns together in the three others" |
| "occurred once in these 48 runs" (a run that ends unreadable) | the table says 4 files in 2 runs | listed them: sf-07 r3 (source and two test files, failed) and sf-07 r1 (its own `config_test.clj` with `{"WELCOME10" "BOOKWORM" "SPRING5"}`, passed: the evaluation overlays its own test files) | both are now described |
| sf-09: "the project's tests pass because their few days happen to come out in order" | reason not verified | wrong reason: the visible test compares with a map by `=`, and equality does not see the kind of map | corrected |

**[M] Looking at the file after a change, one rule for both groups** (`scripts/look_after_change.py`; a look = in the next turn, the read tool on the file or a shell command that prints from it). My count of 17:57 (85 of 149 after a repair) used an ad hoc rule; the script gives 83.

| | changes with a repair | looked at in the next turn | changes without a repair | looked at |
|---|---|---|---|---|
| standalone (E08) | 36 | 17 (47%) | 413 | 19 (5%) |
| standalone, automatic tests (E08b) | 22 | 9 (41%) | 286 | 33 (12%) |
| storefront development (E17) | 65 | 37 (57%) | 583 | 50 (9%) |
| storefront held-out (E18) | 26 | 20 (77%) | 176 | 14 (8%) |
| all | 149 | 83 (56%) | 1,458 | 116 (8%) |

Of the 33 shell looks after a repair, 10 were made in one command with a test, code or lint run and cost no turn of their own.

**[M] Runs that ended with a file that does not read** (found while re-deriving "occurred once"; `final_code.py` now lists them; `results/tables/*-final-code.txt`): baseline 5 of 90 runs (E02 st-04 r2, E08 st-08 r3, E18 sf-07 r3: a source file, all three failed; E17 sf-10 r1, E18 sf-07 r1: a test file of the run's own, both passed); arms with formwork's checks 0 of 216; clojure-mcp's REPL profile on the storefront 6 of 18 (sf-06 r1 and r2: the source file, both failed; four runs with a test file, passed). All eleven runs were stopped by the turn limit. This is the plainest form of the one robust effect and it was not in the report; added to 7.7, 7.8 and the proposal.

**Corrections to earlier entries.** 17:51: "17 turns" is 16; "two thirds to three quarters in each of three experiments" holds for the storefront experiments, not for the checks alone on the standalone tasks (−51%). 17:57: "85 of 149 (50 read tool, 35 shell)" is 83 (50 and 33) by the rule now in the script; "3 of the 9 shell looks" combined with a test run is 4.

**Not independently checked** (stated in the report): Sections 5, 6, 7.6, 10, the appendices and the two embedding rows of 7.9.

## 18:29 — E11 complete: clojure-mcp on the standalone tasks

**[M]** `e11-cmcp-st`: 32 runs (two arms × 8 tasks × 2 runs), no harness error; ended 18:17. Tables `results/tables/e11-*.txt`. The baseline and the REPL arms are the runs of E08/E08b (not interleaved; three runs per task there).

| | `conv` (E08) | `cmcp-repl` | `cmcp-full` |
|---|---|---|---|
| passed | 20 of 24 | 15 of 16 | 15 of 16 |
| turns per run | 17.7 | 18.0 (+2%, p = 0.92) | 19.4 (+10%, p = 0.50) |
| output tokens per run | 7,230 | 7,371 (+2%, p = 0.91) | 13,723 (+90%, p = 0.004) |
| compute seconds per run | 101 | 58 (−43%, p = 0.22) | 127 (+26%, p = 0.57) |
| turns on unreadable files | 2.04 | 1.94 (−5%, p = 0.97) | 0.25 (−88%, p = 0.078) |
| prompt tokens per run | 169k | 193k | 457k |
| largest prompt, mean | 12,555 | 12,294 | 29,440 (min 13,180, max 74,865) |
| ended by a limit | 1 | 1 (turns) | 3 (turns, compute time, context) |

- Tool use (`tool_usage.py`): `cmcp-repl`: `clojure_eval` 1.6 calls per run in 6 of 16 runs (42% returning an error), `paren_repair` 5 calls in 5 runs, tests through the shell 3.6 per run. `cmcp-full`: `clojure_edit` 3.6 per run in 13 of 16 runs, `file_edit` 2.6 in 10 (24% failing), `clojure_eval` 3.1 in 7 (47% returning an error), `read_file` 5.0.
- Reader errors (`reader_where.py`): `cmcp-repl` 11 events in 5 runs, every one found by a test run; `cmcp-full` 1 event (an edit reported as unreadable).
- The five `paren_repair` calls, each read: st-03 r2 t13 (surplus `)` at the end of the file removed: right), st-04 r1 t12 (one closer added, one removed: right; four function bodies re-indented, and the model's next exact-text edit did not match), st-05 r2 t10 (closer added: right), st-08 r1 t21 (closer removed: right; two lines re-indented), st-08 r2 t13 (**wrong in part**: the unreadable form `describe` got its missing `)`, and a readable form was changed — `([facts rule]` lost its `]` because the clause body was indented two columns, and the closers of line 207 were rearranged; the model noticed at once and needed turns 14–21 to get back to green tests). A sixth call exists in `cmcp-repl/st-08-rules-operators/r3`, the trace of a run from the first start of E11 at 11:57 that was interrupted and has no record in `runs.jsonl`: it closed `(let [[op & args] rule])` in front of its body. Not counted.
- Later slips in runs that had already called the tool: st-05 r2 turns 14 and 36 (fixed by hand, two turns each); st-08 r2 turn 32 (test file; eight turns of depth-counting scripts to the turn limit; the file was unreadable at the end; the run passed because the evaluation uses its own test files).
- `cmcp-full`, where the output goes: runs with `clojure_eval` (7) average 22,325 output tokens, runs without (9) 7,033; st-04 alone 52,099 per run against 12,541 in the baseline. st-04 r1 ended on a context overflow: an evaluation at turn 28 returned 229,145 characters (a printed trace), and the next request was 207,798 tokens against a window of 109,824; hidden tests passed on the state reached. st-02 r1 ended on the compute budget after a hanging test run (300 s of clojure-mcp's bash timeout, then 336 s until the harness restarted the server); passed.
- Failures, both read: `cmcp-repl` st-01 r1 (finished at turn 8, visible tests green, duplicate ids within one file not handled; no clojure-mcp tool called); `cmcp-full` st-04 r2 (turn limit; visible tests green at turn 10; turns 11–33 REPL experiments on realization, which found and fixed a real stack overflow in `moving-average`; `dedupe-by` rewritten at turn 34 and failing the hidden `nil` test; test file written at turn 36; no test run after turn 10).
- End states (`final_code.py`): `cmcp-repl` one run with a file that does not read (st-08 r2, test file); `cmcp-full` none. `/tmp` collisions: none.

**Reading.** The REPL profile changes nothing measurable on these tasks, and the reason can be seen in the traces: the repair tool is called in every run that needs it, but only after a test run has reported the error, and not again for the next slip. The full tool set removes the reader errors because its editing tools check on every write — the mechanism of formwork's checks, arrived at independently — and it doubles the output: the model accepts the REPL as an invitation to experiment, and nothing bounds what an evaluation returns. This supports architecture B's separation (check in the write path, tools optional) from a second implementation; it is one experiment with 16 runs per arm, not interleaved with its baseline.

**[H]** The wrong `paren_repair` result is the offline finding of Section 7.2 in a live run: Indent Mode over the whole file changes forms that read when their indentation is unconventional (here a clause body indented two columns). A check that repairs only forms that do not read cannot make this error.

## 18:45 — E16 complete: reasoning effort with and without the checks

**[M]** `e16-effort`: 64 runs (`conv` and `check` × low effort and thinking off × 8 standalone tasks × 2), interleaved, no harness error; ended 18:38. The default-effort rows are the E08 runs of the morning (24 per arm, not interleaved with these). Tables `results/tables/e16-*.txt`.

| | `conv` high (E08) | `check` high (E08) | `conv` low | `check` low | `conv` off | `check` off |
|---|---|---|---|---|---|---|
| passed | 20 of 24 | 23 of 24 | 12 of 16 | 14 of 16 | 13 of 16 | 12 of 16 |
| turns per run | 17.7 | 16.6 | 17.5 | 13.9 | 18.2 | 16.4 |
| output tokens per run | 7,230 | 7,749 | 6,163 | 5,832 | 4,943 | 4,927 |
| compute seconds per run | 101 | 101 | 69 | 76 | 55 | 38 |
| turns on unreadable files | 2.04 | 1.00 | 3.31 | 0.75 | 1.81 | 0.19 |
| finished with a hidden failure | 3 | 0 | 3 | 2 | 3 | 4 |

- `check` against `conv`, interleaved: low effort — passes +12.5 points (p = 0.64), turns −21% (p = 0.15), output tokens −5% (p = 0.71), turns on unreadable files −77% (p = 0.24). Thinking off — passes −6 points (p = 1.0), turns −10% (p = 0.43), output tokens 0%, turns on unreadable files −90% (p = 0.076). Both settings pooled (32 runs per arm; a comparison I added after seeing the two tables, labelled so in the report): passes 26 and 25 of 32; turns −15% (p = 0.11); output tokens −3% (p = 0.83); **turns on unreadable files −82%, 2.56 → 0.47 (p = 0.028)**.
- Each arm against its default-effort runs (not interleaved): `conv` low: output tokens −15% (p = 0.31), passes −8 points (p = 0.66); off: −32% (p = 0.036), −2 points. `check` low: −25% (p = 0.060), −8 points (p = 0.57); off: −36% (p = 0.080), −21 points (t-interval −41.6 to −0.1; permutation p = 0.14).
- Passes over both arms: 43 of 48 (default), 26 of 32 (low), 25 of 32 (off); exact tests against default: p = 0.33 and 0.21.
- Failures, all 13 read (hidden-test output for each; the traces of the two that are not "finished with green visible tests"): twelve finished runs with a stated detail or edge case wrong — printed form of `:in` (3), `dedupe-by` on empty or `nil` input (3), duplicate ids in one file (2), cache invalidation, tie order after refactoring, window of one, text of a validation message (1 each); ten of the twelve after a green run of the visible tests. One delimiter spiral: `conv` low, st-02 r1 — a test appended by heredoc at turn 4 with `(repeatedly 8 #(future (cache/fetch! c :a loader))))]`, one `)` too many; turns 5–40 spent reading, counting (`grep -o ')' | wc -l` → 4, taken as right) and feeding fragments to the reader; the implementation of turn 3 never ran (hidden test: the loader ran 32 times).
- With checks, one run has eleven turns attributed to a reader error (`check` low, st-08 r1). Read: the edit of turn 4 wrote `{:keys [pass?] sub-trace}`; the check answered in the same result "WARNING: this file does not read as Clojure — syntax error: The map literal starting with :keys contains 3 form(s) … at 189:36"; the model's reasoning at turn 7: "The linter's warning might be a false positive"; it went on with a restructuring through Python substitutions, came back to the map at turn 12, tests green at turn 15. The repair does not cover this error (nothing is unbalanced), and the note was read as a linter opinion.
- End states: one run ended with a file that does not read (the spiral). Totals over all experiments are now 6 of 122 baseline runs, 0 of 248 runs with checks. `/tmp` collisions: none in 64 runs.

**Reading.** (1) Tooling does not stand in for thinking: at reduced effort the two arms pass equally often. (2) The checks' effect does not depend on the effort setting; pooled over the two reduced settings it is significant by itself, which makes four interleaved comparisons with the same direction and a similar size (−51%, −73%, −66%, −82%). (3) Less thinking saves 15–36% of the output tokens and no turns; the pass rate goes down by eight to eleven points in these runs, which this design can neither establish nor exclude; the failures it would add are finished runs with a detail wrong. (4) The default effort stays the recommendation where correctness counts.

**[H]** from the unbelieved warning: quote the offending text in the note for an unreadable file that is not repaired (`{:keys [pass?] sub-trace}` — three forms), so that it reads as a fact about the file and not as a linter finding. Not changed now (no tool change during the evaluation).

## 18:57 — Fifth independent number check (E11 and E16 text): findings and corrections

**[M]** A fifth reader without the conclusions (Opus sub-agent, 77 tool calls, scratch `/tmp/verify-opus-5/`; it reimplemented the run metrics, the phase rule, compute seconds and the permutation test in Python) checked the E11 reading of 7.6, the E16 reading of 7.3, the corrections of the fourth check in 7.2, 7.7 and 7.8, summary items 5 and 6, 9.1/9.3, 11.1 questions 5, 7, 8 and row 11, and the Monte Carlo sentence of 3.6. Every table value of E11 and E16 was reproduced. It reported 2 statements as wrong and 12 as imprecise; each was re-derived before the text changed.

| Statement | Finding | Re-derived | Change |
|---|---|---|---|
| E16 spiral (7.3, journal 18:45): "one surplus `)` in a test appended through the shell at turn 4" | the heredoc was one `)` *short* ("EOF while reading, starting at line 33"); the surplus on line 41 was written by the model at turn 16 | yes: the first appended `deftest` ends `(is (= 1 (cache/cached-value c :a)))))`, which leaves it open; the edit of turn 16 turns `loader)))]` into `loader))))]` | rewritten |
| 11.1 question 5: clojure-mcp's REPL profile "cost nothing here … changed nothing measurable (7.6, 7.7)" | contradicts 7.7: compute time −38% (p = 0.025) on the storefront, turns +21% against `auto-repl`, 6 of 18 runs ending unreadable | yes | question 5 and the row of 7.4 now separate the two task sets |
| `cmcp-full`: "one reader error in 16 runs and 0.25 turns per run on unreadable files" | no project file was ever unreadable: the one event is `clojure_edit_replace_sexp` rejecting its own malformed argument, and two of the four turns follow an "Invalid token" in REPL code | yes (listed the events) | "no project file was left unreadable; the turns the phase rule attributes to reader errors (−88%, p = 0.078) follow a rejected argument and a token error in REPL code"; same in 9.1, 9.3, 11.1, 7.4 and the summary |
| `paren_repair`: "the call comes a turn later" | two turns later in 2 of 5 | yes | "one or two turns later" |
| fifth `paren_repair` call: "eight turns until the tests ran again" | they ran at turn 16 and stopped at an error; green at 21 | yes | "eight turns (14 to 21) until the tests passed again" |
| hang in `cmcp-full` st-02 r1: "the bash tool's 300 seconds and then 336 more" | two test runs: 300 s was the timeout the model itself passed; the second, with 600 s asked, was cut by the harness at 336 s | yes | rewritten |
| `cmcp-full` st-04 r2: "a new test file at turn 36" | the existing test file was overwritten | yes | "rewritten" |
| "never below 13,200" | 13,180 | yes | 13,180 |
| "Neither solved more tasks than the baseline" | 15 of 16 against 20 of 24 is +10 points, not significant | yes | "measurably more" with the counts |
| 7.7: "five test files in runs that passed" | one of the five is in sf-06 r1, which failed | yes | two runs with a source file (failed), four with only a test file (passed) |
| summary: "3 of the 7 runs in which a file was left with unbalanced delimiters" | the 7 are runs with turns attributed to reader errors; one was an unclosed string | yes | "3 of the 7 runs that met a reader error" (also 7.6, 9.3) |
| summary: "did remove those turns (−88%, p = 0.078)", "doubled" | stated as established; +90% is not double | yes | reworded; "nearly doubled (+90%)" or "90% more" everywhere |
| 7.2: "all 149 repairs of files" | 149 are the changes by edit, write or shell command that carried a repair; 7 repairs of code passed to `clj_replace_form` and 17 of evaluated code are not in it | yes | label corrected |
| 7.3: "18 to 20 points" | 18.0 and 20.5 | yes | "18 to 21" |
| 3.6: recomputation "agreed … within that error" | 0.036 against 0.031 with 100,000 draws is about two standard errors | accepted | "within two standard errors", both largest differences named |
| summary, 11.1 question 8: "four sampling variants" | unclear which four | E19 has three non-default sampling variants, E09c two | "three variants on single functions, two on single edits" |

Not verified by the reader, and left as they are: what clojure-mcp's README recommends and which four tools were left out of `cmcp-full` (read by me from the vendored README earlier in the day); the right/wrong verdicts of the repair audits (re-judged in part by me, not by this reader).

**Correction to the entry of 18:45:** the delimiter spiral of `conv` low, st-02 r1, started from a missing `)`, not a surplus one; the surplus was the model's own later correction.

## 19:16 — E13 complete: Pi with and without the extension, eight standalone tasks, one run each

**[M]** Ended 19:08 (the last run, `pi` st-04, took 52 turns; Pi has no turn limit). 16 runs of the design; three second runs of `pi` and the five runs of the superseded arm `pi+formwork`, all from 11:57–12:29, stay in the data and are not used. For this the comparison and the table scripts learned a repetition limit (`EXP:CONFIG:r1`, `--reps 1`); tables of other experiments are reproduced unchanged.

| | `pi` | `pi+formwork-next` | difference | p |
|---|---|---|---|---|
| passed | 7 of 8 | 8 of 8 | | 1.0 |
| turns | 21.9 | 16.1 | −26% | 0.27 |
| output tokens | 26,205 (median 13,650) | 11,668 (median 6,175) | −55% | 0.11 |
| turns on unreadable files | 2.38 (19 turns in 4 runs) | 2.63 (21 turns in 1 run) | +11% | 1.0 |
| prompt tokens, summed | 553k | 244k | −56% | |

No time measure: Pi's event stream has no generation time, and the "compute seconds" the comparison prints for these arms contain tool time only (and not the time of the extension's own checks) — not reported.

**Notes delivered (8 runs with the extension, counted from the tool results):** 31 automatic test reports (21 all pass, in 8 runs; 6 with failures in 4; 4 "does not load" in 3), 8 lint notes in 6 runs, 8 repair notes in 5 runs, 4 unreadable-file warnings in 1 run; 51 in all; 3 after a shell command.

**The eight repairs, read one by one — all right:** st-01 t5 (test file, closer of a `deftest`), st-02 t6 (same), st-04 t5 (`dedupe-by`: 13 closers written, 15 needed), st-04 t7 (the model cut the repaired line to 12 closers; the repair restored 15), st-04 t9, st-07 t4 and t6 (the `defn` closer dropped twice), st-08 t9 (two lines). Next step a read of the file after 5 of 8.

**Registered tools:** `clj_eval` 28 calls in 4 runs (7 failing), `clj_test` 4 calls in 4 runs. Shell test runs 26 (8 runs) → 9 (3 runs); Clojure scripts through the shell 42 (4 runs) → 4 (1 run).

**The run with 21 reader-error turns (`pi+formwork-next` st-08):** t6 surplus `)` and t8 a destructuring map with three forms — reported, mended by t9. t13: `"]))))` for `"]"))))`, an unclosed string; the warning came at once with the reader's message "Invalid symbol: order: at 114:29" (six lines below, in the next docstring). t14–t24: the model looks at the region, counts parentheses with scripts that do not know strings, finds line 108 balanced, suspects the warning is stale, reloads (still failing). t25: finds the quote. t25–t29: four exact-text edits fail because the old text has `]))` where the file has `]))))`. t30: line replaced by a Python script; lint note and automatic test run follow the shell command; green. Formwork's tokenizer knows unterminated strings (it refuses to repair then), but the message shown is the reader's. **A gap: reported, not located.** Not fixed now (no design iteration after E17).

**The failure (`pi` st-04):** hidden tests passed. Visible tests green at t14; at t15 the model wrote `test/streams/laziness_check_test.clj` ("run it, then delete it") with exact realisation counts and one wrong expectation (`[5 5]` from `(moving-average 3 (repeat 2 5))`); t16–t52 on the four failing assertions (21 debug scripts, `javap` on `LazySeq.class`); response 52 hit the 16,384-token output limit inside its reasoning. The evaluation runs `clojure -M:test` over the whole copy, so the left-over file failed the run. Checked over the 58 failed runs of all agent experiments (by script, from the evaluation outputs): this is the only one whose failing assertions are all in a test file that is not one of the task's hidden files. The definition of "passes" in Section 3.1 said "the hidden tests are green"; it now says what the code does.

**Reading [J]:** no effect measurable with 8 runs per arm. The mechanism transfers to a third-party harness in 259 lines. Two things learned that the main harness had not shown: the unclosed-string gap, and that a left-over test file can fail a run.

## 19:31 — E14: a control replicate before reading it (rule fixed first)

**[M]** With four of five variants complete: `low` 70 of 81, `low+skill` 57 (McNemar against `low`: 18 lost, 5 gained, p = 0.011), `low+examples` 59 (16 / 5, p = 0.027), `low+lint` 61 (14 / 5, p = 0.064). Before reading this as "guidance costs passes", the identical plain request was compared across the runs that contain it:

| run of the plain request (low effort, no system prompt) | when | passed of 81 |
|---|---|---|
| E01 `low`, the same 81 problems | 09:20 | 71 |
| E14 `low` | 56 problems at about 14:35, 25 at 19:08 | 70 |
| first answers of `low+lint` (before any second request) | 19:16–19:19 | 62 |

62 against 70: 13 problems lost, 5 gained (p = 0.10); against 71: 15 / 6 (p = 0.08). So an identical request differs by 8 to 9 problems between runs — as much as most of the differences the variants show — and the two low values come from the same half hour as the guidance variants. The server reports the same settings as in the morning (`/props`: one slot, context 109,824, temperature 1.0, top-k 20, top-p 0.95; checked now). Either the 62 is chance, or something makes answers in this batch worse; the data in hand cannot tell.

**Control (not a new experiment: one more replicate of E14's comparison arm, 81 requests, about three minutes of server time, run beside E20 on other sandbox users):** the plain request once more, as `e14-idiom-control`.

**Reading rule, fixed before the run:**
- 68 or more of 81: the 62 was chance. E14's variants are then read against the spread of the plain runs (62 to 71), not against `low` alone.
- 64 or fewer: the late batch is lower than the earlier ones. The guidance variants are then compared only with plain answers from the same batch (first answers of `low+lint` and `low+review`, and this control), and E20, which is compared with E09 from the morning, gets the same caveat.
- 65 to 67: undecided; both comparisons are reported and no direction is claimed.

## 19:50 — E14 complete, with its control; E20 complete; the programme has ended (19:41)

**Correction to the entry of 19:31:** it dated E01 to "day 1". All work was done on one day; E01's `low` run ended at 09:20 (corrected in place). The same entry placed E09 "in the morning"; E09 ended at 13:40.

### E14 (idiom interventions, 81 problems × 5 variants, low effort) and the control

**[M]** Control replicate of the plain request: **64 of 81**. By the rule written before it ran (≤ 64): the batch of this evening is lower than the earlier runs; the variants are read against plain answers of their own batch.

| run of the plain request | when | passed of 81 | problems 0–58 (56) | problems 59–83 (25) |
|---|---|---|---|---|
| E01 `low` | 09:20 | 71 | 50 | 21 |
| E14 `low` | 56 at about 14:35, 25 at 19:08 | 70 | 46 | 24 |
| first answers of `low+lint` | 19:16–19:19 | 62 | 45 | 17 |
| first answers of `low+review` | 19:19–19:32 | 59 | 43 | 16 |
| control | 19:32–19:38 | 64 | 45 | 19 |

First two against last three: 70.5 against 61.7, within-problem permutation p = 0.003 (20,000 draws, seed 7; `plain_replicates.py`). What was checked: the request is the same (the same code path and parameters, the same prompt tokens per problem); grading runs every answer in a fresh JVM; the difference is diffuse (one problem passed 2 of 2 early and 0 of 3 late — three different wrong programs — and eight passed 2 of 2 and 1 of 3); `/props` reports one slot, context 109,824, temperature 1.0, top-k 20, top-p 0.95 as in the morning. What does not fit a simple "later is worse": the 25 answers of `low` produced at 19:08 solved 24. **Cause not found.** [J] It may be chance compounded by my having looked (the split was made after seeing 62), but the control was a prediction and came out low; I treat the difference as real for the purpose of reading E14 and E20, and as unexplained.

| variant | passed | against the control: lost / gained (p) | against `low`, as designed (p) | per passing solution, against the control on problems both solved |
|---|---|---|---|---|
| `low+skill` | 57 | 17 / 10 (0.25) | 18 / 5 (0.011) | loops −0.34*, lines −1.5*, nesting −0.7*, splint −0.23* |
| `low+examples` | 59 | 14 / 9 (0.40) | 16 / 5 (0.027) | lines −0.9*, nesting −0.9* |
| `low+lint` | 61 | 12 / 9 (0.66) | 14 / 5 (0.064) | splint −0.40* (30% → 2% of passing solutions with a finding); second request for 26 of 81, broke 2, mended 1 |
| `low+review` | 61 | 16 / 13 (0.71) | 16 / 7 (0.093) | loops −0.44*, lines −2.0*, splint −0.25*; changed 67 of 81 answers, broke 11, mended 13; 1,894 output tokens per problem against 456–516 |

`low` against the control (the same request twice): no difference in any style measure (splint +0.02, loops −0.07, lines +0.4, nesting +0.2, all intervals include zero).

**Reading [J]:** the interventions shift style as intended; none is shown to change the number of solved problems against the control (all four are 3–7 below it). The designed comparison (against `low`) would have reported a significant loss for two of them — an artefact of comparing runs from different batches. Consequence written into Section 12: single-request pass rates from different times of the day are not comparable to better than about ten points; the agent experiments ran their arms interleaved and are not affected.

### E20 (the whole project, 33k tokens, before a single exact-text edit; 40 items)

**[M]**

| | E09 (no added context, ended 13:40) | E20 (19:32–19:41) | paired |
|---|---|---|---|
| default effort: passed of 40 | 36 | 31 | 6 lost, 1 gained, p = 0.13 |
| thinking off: passed of 40 | 28 | 27 | 3 lost, 2 gained, p = 1.0 |
| old text did not match | 0 and 0 | 5 and 1 | |
| prompt tokens | 2,040 | 34,450 | |
| output tokens (default effort) | 226 | 216 | |

By the rule of 14:22 ("no detectable effect" if within four items): not met at default effort (five fewer), met with thinking off. The six mismatches: two differ from the file only in indentation, four give text that is not in the file; none copied from another file. Given the batch difference found in E14 an hour earlier, five items between runs made six hours apart are not evidence of an effect; the mismatches, absent from E09's 80 trials, are the one specific signal.

## 20:01 — Sixth independent number check (E13, E14, E20 text); end of the work

**[M]** A sixth reader without the conclusions (Opus sub-agent, 74 tool calls, scratch `/tmp/verify-opus-6/`) recomputed from the raw files what the Pi reading (7.6), the idiom reading (7.5), the context reading (7.3), the new limitation (12.1) and the new summary sentences state. It reported no factual error in the three readings, one undercount in the totals and ten imprecise wordings; each was re-derived before the text changed. Everything else was reproduced, including all McNemar tests, the within-problem permutation (by exact enumeration: p = 0.0034), the note counts of the Pi runs and the check that no other failed run of any experiment (58) failed on its own added tests alone.

| Statement | Finding | Re-derived | Change |
|---|---|---|---|
| Summary and A.6: 12,890 model requests | the second requests of E14's two-request variants (26 + 81) and of its smoke run (5) were counted as none | yes: `totals.py` counted one request per item | `totals.py` counts two for a revised item: 13,002; the script now also says what it does not count (Pi's two compaction requests, discarded runs) |
| "9.1 hours of model time" | measured only for traced agent runs, derived from token counts for the rest | yes (the script's own description) | "about nine hours (the server's timings for the traced agent runs, derived from token counts for the rest)" |
| "differ by up to ten points" (7.5, 7.3, 12.1, summary, README) | the five runs span 59 to 71 of 81, 15 points; 11 is the difference of the early and late means | yes | "eleven points between the early and the late runs, fifteen between the highest and the lowest single run" |
| 7.5: "All 405 requests were made (19:08 to 19:32 …)" | 405 are answers; 512 requests; 56 answers date from 14:31–14:40 | yes | reworded |
| 7.3: "E09 was run around 13:30" | 11:34 to 13:40, trials shuffled over the whole time | yes (file creation and last change) | "between 11:34 and 13:40" |
| 12.1: sampling variants "spread over an hour" | 13:01 to 14:31 | yes | "an hour and a half" |
| 12.1: "the single-edit experiments interleave interfaces and efforts within one run" | true of E09, E09b, E09c; E20's two efforts ran one after the other | yes | said so |
| Summary, 12.1, README: "the agent experiments ran their arms interleaved" | one run of E13's design (`pi`, st-06) dates from 12:01, its pair from 18:55 | yes | 7.6 now says it; the sentence everywhere reads "within each agent experiment the arms ran interleaved", and 12.1 names the comparisons across experiments (E08b and E11 against E08's baseline, E16 against default effort), which were already marked where they are made |
| 7.6, Pi st-08: the model "wrote `"]))))`" | at turn 13 it wrote `"])))))`, at turn 15 it removed one parenthesis | yes | reworded |
| 7.6, failed Pi run: narrative | leaves out a request that exceeded the context window at turn 24 (116,386 tokens after a script printed an endless sequence) and two compactions | yes (trace, `metrics.edn`) | added |
| Summary item 8: "each shift the code as intended (fewer loops, fewer lines, the findings gone)" | reads as if each did all three | yes | each named with what it changed |
| 7.6: "Clojure scripts run through the shell" | the class also contains `clojure -e` and `java -cp` calls | yes | "other Clojure code run through the shell" |
| 7.5: "failed by three different programs" | two of the three share the mistake | yes | said so |

Already corrected before the report arrived: the split of the unclosed-string episode (eleven turns to find the quote, six to mend it — the reader saw "twelve and five"), and "midday" for the first 56 answers of E14's `low` (14:31–14:40).

**Corrections to earlier entries:** 19:16 — the Pi run on st-08 wrote `"])))))` at turn 13, not `"]))))`; the failed Pi run on st-04 also had one request refused for length and two compactions. 19:50 — E09 ran 11:34–13:40 (the E20 table says "ended 13:40", the text "six hours apart": six to eight).

**Two more things checked for the batch difference of E14, both without a finding:** the prompt of every problem has the same number of tokens in all five runs of the plain request; the answers' reasoning is as long in the late runs as in the early ones (medians 55–79 tokens on the first 56 problems, 114–146 on the last 25, in every run), and the pass rate does not depend on it (81%, 82%, 79% for answers with under 60, 60–199, 200 or more reasoning tokens). The server's settings as it reports them at 20:00 are stored in `results/logs/server-props-check.json` (the reading of 19:30 was only printed).

**End state.** All experiments of the plan have ended (programme finished 19:41); the one addition was the control replicate of E14. `sh report/build.sh --strict` passes. `bb test` in `formwork/`: 20 tests, 187 assertions, no failure (19:51). The model proxy (8089), the Pi stub (8097) and the helper loops (`tmp_private.sh`, `after_tables.sh`) are stopped. Results are committed after a scan for the key (no file contains it). The report and the proposal were sent to the user at 19:58 and again after these corrections.

**Not independently checked:** Sections 5, 6 and 10, the appendices, the two embedding rows of 7.9, and the corrections of this last check themselves.

**What I would do next with more time [J]:** find the cause of the batch difference before any further single-request experiment (a plain replicate every hour for a day, with the server's timings and seed logged); the unclosed-string note; then roadmap items 1 and 2 of Section 11.2.

## 20:2x — Full-access key received; read-only discovery

[M] The user placed a full-access key in `/workspace/unsloth-full-access.key` (git-ignored). It was world-readable; made root-only (`chmod 600`) before use, since the sandbox users run model-written code. Only GET requests were made; nothing on the server was changed.

- Every route that answered 403 to the inference key answers 200: `/slots`, `/metrics`, `/v1/fine_tuning/jobs` (none), `/api/models/loras` (none), `/api/train/status` (idle, "Ready to train"), `/api/train/runs` (none), `/api/models/checkpoints` (none), `/openapi.json` (667 routes, Unsloth backend 2026.12.4).
- Hardware: one NVIDIA RTX 4090, 24 GB, of which 23.4 GB are in use by the loaded inference model (0.12 GB free); CUDA 12.8, torch 2.11, transformers 5.5.4; disk 371 GB free of 884.
- Consequence [J]: any training run needs the GPU the served model occupies, so it means unloading the model (stopping inference for everyone using the server). Not done; needs the user's decision.
