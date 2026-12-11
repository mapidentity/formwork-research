# 04 — Research literature and evidence survey: AI + PL research for a Clojure agent toolkit

Research date: 2026-12-11. Method: web search, then a read of each cited page on that date through an
automated fetch-and-extract tool (arXiv abstract and HTML pages, conference pages, vendor engineering
posts, model cards, project docs). A second pass then re-checked the quoted passages and the numbers in
this document against the fetched text; Appendix A records how, what that pass corrected and what is
still unverified. Nothing was installed and no experiment was run for this document. Two facts (Aider's
ranking algorithm and MultiPL-E's journal reference) were checked against vendored source instead of
the web and are marked as such.

## How to read this document

**Evidence grades** (column "Ev." in the tables):

| Grade | Meaning |
|---|---|
| **A** | Peer-reviewed at a main conference or journal, with the venue confirmed on the arXiv page, the venue's own page or the project's citation file |
| **B** | Preprint, workshop paper, vendor engineering post, model card or leaderboard that discloses method and numbers |
| **C** | Anecdote, opinion, marketing claim, or a sample too small to carry weight |
| **†** | This specific number came from a search-result summary or a secondary report, not from the primary page as read today. Unverified until checked; all such items are collected in Appendix A |

**Limits that apply to everything below.**

1. Almost none of this evidence is about Clojure or any Lisp. Edit-format, ACI and retrieval studies are
   overwhelmingly Python (SWE-bench), with some JS/TS/Java/Rust. Every Clojure implication is a transfer
   argument, not a measurement.
2. Agent studies mostly use frontier models or dense open models of 7B to 32B. The target class here
   (about 35B total and 3B active parameters, mixture-of-experts, 4-bit GGUF, llama.cpp) is barely
   covered.
3. Most papers were read at abstract level. Of the 138 arXiv papers cited, 115 were read from the
   abstract page only and 23 at body level, in every case through an automated page reader. Where an
   extraction looked internally inconsistent I say so. Text in quotation marks is a passage the reader
   returned as a direct quotation; I did not open PDFs to confirm quotations character by character.
4. Papers from the second half of 2026 are known to me only through what their pages say today.

Sections 1 to 8 follow the eight requested topics. Section 9 ranks the ten most actionable findings.
Section 10 lists what the literature does not answer. Appendix A records how the document was verified,
what was corrected, what is still unverified, and where sources conflict.

---

## 0. Orientation: what is published about this model class

The literature's "small model" results (2023 to 2025) understate what a 2026 35B-A3B model can do, and
vendor scores overstate what it will do in an arbitrary harness. Both matter for reading the rest.

| Source | Year | Key numbers | Ev. |
|---|---|---|---|
| Qwen3.6-35B-A3B model card, [huggingface.co/Qwen/Qwen3.6-35B-A3B](https://huggingface.co/Qwen/Qwen3.6-35B-A3B) | Apr 2026 | SWE-bench Verified 73.4, SWE-bench Pro 49.5, Terminal-Bench 2.0 51.5. SWE-bench runs used a vendor-internal scaffold with bash and file-edit tools at temp 1.0, top_p 0.95, 200K context; Terminal-Bench used the Terminus-2 harness with a 3-hour timeout and 256K context. Recommended sampling (temp / top_p / top_k): thinking 1.0 / 0.95 / 20; thinking for precise coding 0.6 / 0.95 / 20; non-thinking 0.7 / 0.80 / 20 with presence_penalty 1.5. `preserve_thinking` keeps earlier reasoning across turns | B (vendor) |
| Unsloth guide for Qwen4-35B-A3B, [unsloth.ai/docs/models/qwen4](https://unsloth.ai/docs/models/qwen4) | Dec 2026 | Release 4 Dec 2026. Vendor-reported DeepSWE v1.1 61.8, Terminal Bench 4.1 21.2. UD-Q4_K_XL scores 95.0% against 95.3% for BF16 on a 300-question reasoning mix. BFCL v3 AST: 0.870 (Q8), 0.885 (IQ4_NL), 0.818 (IQ1_S). The page says the smallest quants sometimes loop | B (vendor, secondary) |
| Terminal-Bench 2.0 paper, ICLR 2026, [arXiv:2601.11868](https://arxiv.org/abs/2601.11868) | Jan 2026 | 89 tasks. Best overall 62.9%. Best open-weight (Kimi K2 Thinking) 35.7%. GPT-OSS-20B 3.4% with mini-SWE-agent | A |
| "The Limits of Long-Context Reasoning in Automated Bug Fixing", [arXiv:2602.16069](https://arxiv.org/abs/2602.16069) | Feb 2026 | Qwen3-Coder-30B-A3B reaches "only a 7% resolve rate at 64k context" when given the context in one shot. Successful agentic runs generally stayed "under 20k-30k tokens" | B |
| Böckeler, "Experiences with local models for coding", [martinfowler.com](https://martinfowler.com/articles/exploring-gen-ai/local-models-for-coding-experiences.html) | 2026 | Qwen3.6 35B-A3B at Q4 on a 48 GB Mac: fine for small, well-defined changes, broke down once the logic became complex. One automated task failed 5 of 7 runs (1 failure when re-run on a 64 GB machine). A plain chat run spent most of about 6 minutes re-emitting about 450 lines of existing code | C |
| Qwen3.8-27B pi-adapted LoRA card, [huggingface.co/harness-hub/Qwen3.8-27B-pi-adapted](https://huggingface.co/harness-hub/Qwen3.8-27B-pi-adapted) | Nov 2026 | Base model in the Pi harness, thinking off, 100-step budget: 39.2% on SWE-bench Pro hard-51 and 39.5% on Terminal-Bench 2.1. The card notes that the base model often uses up its 100 model calls | B (self-reported) |

Reading: vendor numbers for this class come from vendor scaffolds with 200K to 256K contexts (73.4% on
SWE-bench Verified, 49.5% on SWE-bench Pro). The nearest third-party-harness data point is a related
dense model (Qwen3.8-27B) in Pi with thinking off: about 39% on a hard SWE-bench Pro subset, often
running out of turns. The two are not like-for-like (different model, task subset and settings), but
the distance between them is the space this project works in.

---

## 1. Edit formats and code-edit interfaces

### Synthesis

Seven regularities hold across independent sources.

1. **Format sensitivity is real for mid-tier models and fades at both ends.** On Aider's polyglot
   leaderboard Qwen2.5-Coder-32B emits well-formed edits 99.6% of the time in `whole` format and 71.6%
   in `diff` (two separate submissions, the second served by a third-party provider). SWE-Edit
   measures find-and-replace edit success at 93.4% for GPT-5, 75.6% to 82.0% for Kimi K2, MiniMax-M2.1
   and GLM-4.7, and 68.6% for Qwen3-8B used as an editing subagent. CODESTRUCT gains 20.8 points for
   GPT-5-nano and 1.2 for GPT-5. At the bottom, format does not rescue a model whose reasoning is the
   limit: Qwen3-8B moves from 13.2 to 13.0 under CODESTRUCT, and in Diff-XYZ the 0.5B and 1.5B models
   score near zero in every format.
2. **Formats that need counting are the worst.** Aider: "GPT is terrible at working with source code
   line numbers". A 2026 fine-tuning study gets 37.66 average pass@1 from unified diff with line
   numbers against 57.07 for full rewrite on Qwen2.5-Coder-7B. OpenAI's V4A patch format drops line
   numbers for the same reason.
3. **Formats are in or out of distribution per model family.** `apply_patch` failed 50.7% of the time
   for Grok 4 and 46.2% for GLM-4.7 in one benchmark, while being the format OpenAI models are trained on.
4. **Search/replace is the best general text format for capable models.** Diff-XYZ: diff-generation
   exact match of 0.95 (search/replace) against 0.81 (udiff) for GPT-4.1, and 0.68 against 0.23 for
   Qwen2.5-Coder-32B. Its failures are mostly not whitespace: in one replication, of 20 failed edits
   about 11 contained hallucinated old text, about 8 included line numbers in the search string, and 1
   was whitespace. A fuzzy-match fallback fired zero times in 134 edits.
5. **Whole-unit rewrite is the most robust format for weaker models when the unit is small.** Aider
   chose `whole` for GPT-3.5. Cursor reports full rewrites beating diffs for files under 400 lines.
   Function-granularity rewrite (FuncDiff) matches or beats full-file rewrite (57.32 against 57.07 on
   a 7B model, 64.89 against 63.89 on 14B) and costs 16% fewer tokens on longer inputs, or 26% fewer
   when the model may choose per edit between FuncDiff and full rewrite.
6. **Structure-aware interfaces now have one controlled, peer-reviewed study.** CODESTRUCT (ACL 2026)
   exposes named AST entities through a read tool and an edit tool: +1.2 to +5.0 points on SWE-bench
   Verified and 12% to 38% fewer tokens for most models. Its ablation says the read tool carries more
   of the gain than the edit tool. The small-model picture is mixed (table below). I found no
   benchmark of any kind for Serena, JetBrains MCP or ast-grep based editing.
7. **Separating the decision about what to change from the mechanics of expressing the edit helps.**
   Aider's architect/editor split adds 3 to 5 points; SWE-Edit's viewer and editor subagents add 2.1
   points and cut cost 17.9%.
   Fast-apply models (Cursor, Morph, Relace) are the commercial form; their accuracy claims are
   vendor-only.

The public edit benchmarks themselves are weak instruments: CanItEdit and EDIT-Bench are over 90%
Python, CanItEdit has models reproduce the whole edited code instead of emitting an edit, and 59% of
EDIT-Bench's low-coverage test suites would not notice changes outside the requested region.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Aider, "GPT code editing benchmarks", [aider.chat/docs/benchmarks.html](https://aider.chat/docs/benchmarks.html) | 2023 | 133 Exercism tasks. `whole` most reliable across GPT-3.5 and GPT-4. GPT-3.5: 46% (Feb model) and 39% (June) with `whole`; `diff` fell "from 30% down to about 19%". Function-call (JSON) variants "performed worse" for every model | B |
| 2 | Aider, "Unified diffs make GPT-4 Turbo 3X less lazy", [aider.chat/docs/unified-diffs.html](https://aider.chat/docs/unified-diffs.html) | 2023 | 89 refactoring tasks: 20% (SEARCH/REPLACE) to 61% (udiff without line numbers). Disabling flexible patch application gave a "9X increase in editing errors". Design rules: familiar, simple, high level, flexible | B |
| 3 | Aider, "LLMs are bad at returning code in JSON", [aider.chat/2024/08/14/code-in-json.html](https://aider.chat/2024/08/14/code-in-json.html) | 2024 | 4 models, 133 tasks, 5 runs each. Every model scored lower when code was wrapped in a JSON tool call, though for one of the four the drop (0.4 points) was within noise; strict mode did not help; more syntax errors appeared | B |
| 4 | Aider polyglot leaderboard, [aider.chat/docs/leaderboards](https://aider.chat/docs/leaderboards/) | Nov 2025 | 225 Exercism exercises in six languages. Well-formed edit rate (and % correct): Qwen2.5-Coder-32B `whole` 99.6% (16.4%) against `diff` 71.6% (8.0%), from separate submissions; Qwen3 32B `diff` 83.6% (40.0%); QwQ-32B 67.6% (20.9%); gpt-oss-120b 79.1% (41.8%); DeepSeek V3 99.6% (55.1%); gpt-5 high 91.6% (88.0%) | B |
| 5 | Glukhov et al., "Diff-XYZ" (JetBrains), [arXiv:2510.12487](https://arxiv.org/abs/2510.12487) | 2025 | 1,000 real edits; apply, anti-apply and diff-generation tasks. Search/replace best for strong models. Qwen2.5-Coder-7B diff-generation EM: 0.06 (udiff), 0.28 (search/replace). A format description in the prompt lifted GPT-4.1 diff-generation EM from 0.34 to 0.76 | B |
| 6 | Kim et al., "CODESTRUCT", ACL 2026, [arXiv:2604.05407](https://arxiv.org/abs/2604.05407) | 2026 | SWE-bench Verified Pass@1, baseline to CodeStruct: GPT-5 66.0 to 67.2; GPT-5-mini 60.4 to 62.0; GPT-5-nano 19.6 to 40.4 (empty patches 46.6% to 7.2%); Qwen3-Coder 61.2 to 66.2; Qwen3-32B 14.8 to 16.0; Qwen3-8B 13.2 to 13.0. Input tokens: -12.5% to -38.3% for five models, +40.8% for GPT-5-nano. Tool-level edit errors per instance: GPT-5 0.845 to 0.103; Qwen3-32B 13.0 to 10.2; Qwen3-8B 14.2 to 12.0; GPT-5-nano 0.911 to 1.093. Ablation on Qwen3-32B: without `editCode` 12.8, without `readCode` 8.2. Edits that fail to parse are rejected | A |
| 7 | Zhang et al., "SWE-Edit", [arXiv:2604.26102](https://arxiv.org/abs/2604.26102) | 2026 | Viewer plus editor subagents: +2.1 points resolved, 17.9% lower cost; viewer returns 39.7% of requested content. Edit success with them: Kimi K2 75.6% to 93.9%, GLM-4.7 79.6% to 95.9%. GRPO-trained Qwen3-8B editor: format success 76.8% to 90.4%, downstream edit success 68.6% to 81.1% | B |
| 8 | Cheng et al., "To Diff or Not to Diff?", ACL Findings 2026, [arXiv:2604.27296](https://arxiv.org/abs/2604.27296) | 2026 | Fully fine-tuned Qwen2.5-Coder-7B, average pass@1 over five benchmarks: FullCode 57.07; FuncDiff 57.32; BlockDiff 55.98; content-anchored diff 54.43; UniDiff 33.15; UniDiff with numbers 37.66; minimal UniDiff 14.07. On inputs over 300 tokens FuncDiff costs 547 tokens against 648 for FullCode (482 with adaptive format choice) at 40.75 against 39.75 pass@1. Number-indexed diffs apply cleanly but damage the code | A |
| 9 | Bölük, "The Harness Problem", [blog.can.ac](https://blog.can.ac/2026/02/12/the-harness-problem/) (redirects to [stencil.so](https://stencil.so/blog/the-harness-problem)) | Feb 2026 | 16 models, 180 mutation-repair tasks in React files, 3 runs. Line anchors carrying a short content hash ("hashline") beat `apply_patch` for 14 of 16 models and `str_replace` for 12 of 16. Grok Code Fast 1: 6.7% (patch) to 68.3%. Output tokens fell 17% to 61% for ten models and rose 20% to 26% for two. Per-model deltas as extracted are internally inconsistent; treat magnitudes as approximate | C |
| 10 | nwyin, "Hashline vs Replace", [dev.to](https://dev.to/nwyin/hashline-vs-replace-does-the-edit-format-matter-15n2) | Mar 2026 | Replication with 3 models, 20 tasks in each of 3 languages: "not a clear winner either way"; hashline hurt Python. Notes the original used an LSP feedback loop that "likely confounds". Small n | C |
| 11 | Kiro (AWS), "Surgical precision with AST-based code editing", [kiro.dev](https://kiro.dev/blog/surgical-precision-with-ast/) | Feb 2026 | Selector-based read and write (`ClassName.methodName`; insert, replace, delete, replace-within-node). PolyBench50: LLM calls per task 40.88 to 26.86, output tokens down 29.95%, input tokens down 20.47%. No pass-rate figure. Self-reported | B (vendor) |
| 12 | Cursor, "Instant apply", [cursor.com/blog/instant-apply](https://cursor.com/blog/instant-apply) | 2024 | Full-file rewrite by a fine-tuned 70B model at about 1,000 tokens/s. Reasons given against diffs: fewer tokens to think in, diffs are out of distribution, line numbers force an early commitment. Evaluated on files under 400 lines | B (vendor) |

Also consulted:
Anthropic's SWE-bench write-up ("highest reliability with string replacement", exactly-one-match rule,
absolute paths; [anthropic.com](https://www.anthropic.com/engineering/swe-bench-sonnet));
OpenAI's GPT-4.1 guide (V4A needs no line numbers and gives "both the exact code to be replaced, and the
exact code with which to replace it, with clear delimiters";
[developers.openai.com](https://developers.openai.com/cookbook/examples/gpt4-1_prompting_guide));
CanItEdit (105 problems; GPT-4 63.33 / 51.95 on descriptive / lazy instructions, best open model 49.78 /
38.94, fine-tuned EditCoder-33b 55.90 / 42.33; [arXiv:2312.12450](https://arxiv.org/abs/2312.12450));
EDIT-Bench (540 problems, 40 models, "only 1 model scores over 60%";
[arXiv:2511.04486](https://arxiv.org/abs/2511.04486));
the benchmark audit "Edit, But Verify" ([arXiv:2604.05100](https://arxiv.org/abs/2604.05100));
Aider's architect/editor post (o1-preview alone 79.7%, with a separate editor 85.0%;
[aider.chat](https://aider.chat/2024/09/26/architect.html));
Cline, vendor self-reports with no sample sizes: applying search/replace blocks that arrive out of
order raised diff-edit success "over 10% on average across all models"
([cline.bot](https://cline.bot/blog/improving-diff-edits-by-10)), and a later release saw "the failure
rate for complex diff edits drop from 10% down to just 6%" in production
([cline.bot](https://cline.bot/blog/cline-v3-18-gemini-cli-provider-optimized-claude-4));
Morph and Relace speed claims of about 10,000 tokens/s, with accuracy shown only in vendor charts
(Morph, in-house benchmark judged partly by an LLM) or not at all (Relace)
([morphllm.com](https://www.morphllm.com/blog/fast-apply-fast-agents.md),
[docs.relace.ai](https://docs.relace.ai/api-reference/instant-apply/apply.md));
a third-party audit of Serena: "No token-reduction benchmark harness exists in the repository"
([pantheon-org.github.io](https://pantheon-org.github.io/agentic-context/analysis/oraios-serena/));
Ronacher on newer Claude models inventing fields inside a nested `edits[]` array, about 20% of calls
in one session, cured by strict tool invocation
([lucumr.pocoo.org](https://lucumr.pocoo.org/2026/7/4/better-models-worse-tools/)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Make whole-form replacement the primary edit: the model names a top-level form and supplies its
  complete new text.** It is the Clojure equivalent of the three most reliable options in the
  literature (whole-unit rewrite, FuncDiff, CODESTRUCT's `editCode`). It needs no line numbers and no
  exact-match anchor, and Clojure top-level forms are usually short, so the output-token penalty of
  rewriting is small.
- **Never ask the model to compute a line number or hunk header.** If positional anchors are used at
  all, the model must copy them from tool output and the tool must verify them before writing.
- **Keep an exact-match replace as the fallback**, with the exactly-one-match rule and absolute paths.
  It is the format nearly every model has seen. On failure say which case occurred (no match, or N
  matches) and show the nearest candidate, because the common failure is hallucinated old text, which a
  fuzzy matcher does not fix.
- **Parse before writing and reject or repair unparseable edits.** SWE-agent's lint gate is worth 3
  points (section 2) and CODESTRUCT builds the same gate in.
- **Keep code out of nested JSON where the harness allows it**, and keep edit schemas flat: one edit per
  call or a simple list, no array of edit objects with optional fields.
- **Treat failed-edit rate and edits-per-success as primary metrics.** Open models in the 8B to 32B
  range average 10 to 14 tool-level edit errors per SWE-bench instance in CODESTRUCT.

Suggestive:

- **Pair the edit tool with a structure-aware read** (namespace outline first, then one form by name).
  CODESTRUCT's ablation attributes more of the gain to the read side.
- **Expect structure to buy tokens before it buys accuracy** for this model class. The two small open
  models in CODESTRUCT (Qwen3-32B and Qwen3-8B) gained +1.2 and -0.2 points on SWE-bench Verified but
  used 17.5% and 38.3% fewer input tokens. Even that is not uniform: on the paper's second benchmark
  Qwen3-32B used 28.9% more input tokens.
- **Sub-form edits are the uncertain case.** The closest evidence (BlockDiff, any AST node) is slightly
  worse than function-level rewrite (55.98 against 57.32). S-expression pattern replacement inside a
  large function has no evidence either way.
- **One composite call (locate, edit, validate, format) should save inference cycles.** Kiro's
  figures work out to 34% fewer LLM calls per task, self-reported and without accuracy data.

Weak or anecdotal, test before relying on it:

- Hash-anchored lines: one author's benchmark with an LSP confound, and a replication that found no
  clear effect.
- Fast-apply models: vendor claims only, and they need a second model on the GPU.

---

## 2. Agent-computer interface (ACI) design

### Synthesis

For a 2024-era model, interface design changed capability: SWE-agent's interface took GPT-4 Turbo from
11.0% with a plain shell to 18.0% on SWE-bench Lite, and its ablations isolate which parts mattered
(table). For current frontier models the interface mostly changes cost: a 100-line bash-only agent
reports over 74% on SWE-bench Verified, a study of 9,374 trajectories finds "the LLM is the primary
driver of both outcome and behavior", and one controlled comparison finds harness choice moving pass
rate by 0 to 8 points but tokens per solved task by up to 40 times. A weak local model is plausibly
closer to the first regime than the second, but nothing measures where a 35B-A3B model sits.

Tool sets: fewer and consolidated is the consistent advice, with some numbers behind it. 58 MCP tools
cost about 55K tokens of definitions; deferring them behind a search tool raised task accuracy from 49%
to 74% (Opus 4); retrieving a shortlist raised tool-selection accuracy from 13.62% to 43.13%; most
models degrade as tool sets grow. Descriptions matter in both directions: rewriting "smelly" MCP
descriptions raised success by a median 5.85 points but increased steps by 67.46% and regressed 16.67%
of cases.

Schema details matter more for small models than their size suggests. One audit found zero schema
violations in 1,572 argument-bearing calls from small models, and frequent violations on the two tools
that took no arguments; giving `finish` one required string cut its violation rate "from 93% to 0%" and
raised strict task success from 7/40 to 29/40. The same paper shows silent repair of malformed calls
changing measured success by 2.5 to 25 points.

Output formats: there is "no one-size-fits-all solution" (Anthropic). Token-optimised notations lose
accuracy in agent loops (TOON saves up to 18% of tokens and costs about 9 points). Weaker models are
more format-sensitive (GPT-3.5 varied by up to 40% across prompt formats).

Failure dynamics: a failed edit is expensive. In SWE-agent 51.7% of trajectories had at least one failed
edit, and the chance that an edit eventually succeeds fell from 90.5% to 57.2% after one failure. In
2026 trajectories, 60% to 69% of failures reach and edit the correct function and then spoil it.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Yang et al., "SWE-agent", NeurIPS 2024, [arXiv:2405.15793](https://arxiv.org/abs/2405.15793) | 2024 | Lite, GPT-4 Turbo: shell only 11.0%, SWE-agent 18.0%. Ablations from 18.0: edit without lint 15.0, no edit tool 10.3; iterative search 12.0, no search 15.7; file viewer 30 lines 14.3, full file 12.7; full history 15.0; no demonstration 16.3. 23.4% of failures are cascading failed edits | A |
| 2 | mini-swe-agent, [github.com/SWE-agent/mini-swe-agent](https://github.com/SWE-agent/mini-swe-agent) | 2025-26 | README: "Just some 100 lines of python for the agent class"; "Does not have any tools other than bash — it doesn't even need to use the tool-calling interface of the LMs"; each action is an independent `subprocess.run`; "Scores >74% on the SWE-bench verified benchmark" (model not named there) | B |
| 3 | Vats and Golev, "The Scaffold Effect in Coding Agents", [arXiv:2607.22585](https://arxiv.org/abs/2607.22585) | 2026 | Qwen 3.6 Plus and MiniMax M2.5, each run in Goose, OpenCode and OpenHands-SDK on 50 Terminal-Bench Pro tasks: "up to a 40x difference in tokens per solved task", pass-rate differences of 0 to 8 points with confidence intervals that include zero except for the largest gap | B |
| 4 | Anthropic, "Writing effective tools for agents — with agents", [anthropic.com](https://www.anthropic.com/engineering/writing-tools-for-agents) | 2025 | Concise tool response 72 tokens against 206 detailed. Claude Code caps tool responses at 25,000 tokens by default. Error responses should "clearly communicate specific and actionable improvements" in place of opaque codes or tracebacks | B |
| 5 | Anthropic, "Building effective agents", Appendix 2, [anthropic.com](https://www.anthropic.com/engineering/building-effective-agents) | 2024 | "Poka-yoke your tools. Change the arguments so that it is harder to make mistakes." Avoid formats that need "an accurate count of thousands of lines of code, or string-escaping any code it writes". Relative paths caused errors until the tool required absolute ones. The team "actually spent more time optimizing our tools than the overall prompt" | C |
| 6 | Anthropic, "Introducing advanced tool use on the Claude Developer Platform", [anthropic.com](https://www.anthropic.com/engineering/advanced-tool-use) | 2025 | 58 tools take about 55K tokens. Tool search: Opus 4 49% to 74%, Opus 4.5 79.5% to 88.1%. Usage examples: 72% to 90% on complex parameter handling | B (vendor) |
| 7 | Gan and Sun, "RAG-MCP", [arXiv:2505.03275](https://arxiv.org/abs/2505.03275) | 2025 | Tool-selection accuracy 43.13% against 13.62% with the full catalogue; prompt tokens cut by over 50% | B |
| 8 | Hasan et al., "Model Context Protocol (MCP) Tool Descriptions Are Smelly!", [arXiv:2602.14878](https://arxiv.org/abs/2602.14878) | 2026 | 856 tools across 103 MCP servers: 97.1% have at least one description smell, 56% do not state their purpose clearly. Augmented descriptions: +5.85 points median success, +67.46% steps, regressions in 16.67% of cases | B |
| 9 | Kompally and Sethuraman, "The Parser Is Part of the Agent", NeurIPS 2026 workshop, [neurips.cc](https://neurips.cc/virtual/2026/171301) | 2026 | Small models: permissive repair of malformed calls raised success by 2.5 to 25 points across seeds for Qwen2.5-1.5B. Empty-argument tools drew the violations; one required argument fixed it (93% to 0%; 7/40 to 29/40) | B |
| 10 | Wang et al., "CodeAct", ICML 2024, [arXiv:2402.01030](https://arxiv.org/abs/2402.01030) | 2024 | Code actions: up to 20% absolute higher success and up to 30% fewer actions. Better for 12 of 17 models. Mixed for small open models: Llama-2-7b and Mistral-7B scored 0.0 with code actions against 1.2 to 3.7 with JSON or text | A |
| 11 | Kutschka and Geiger, "Notation Matters", [arXiv:2605.29676](https://arxiv.org/abs/2605.29676) | 2026 | Five open-weight models, four agent benchmarks: TOON saves up to 18% of tokens at about 9 points of accuracy; TRON up to 27% within 14 points. TOON "cascades on multi-turn parsing failures" | B |
| 12 | Kim et al., "Coherence Collapse", [arXiv:2603.24631](https://arxiv.org/abs/2603.24631) | 2026 | 16,758 trajectories: 60% to 69% of failures "reach and edit the correct functions yet still produce incorrect patches". In 5 cases the agent produced the gold patch and later destroyed it; an edit-commit checkpoint recovers all 5 | B |

Also consulted:
Terminal-Bench 2.0 (command error rates from 9.2% to 26.7% by model; 24.1% of command failures are
missing executables; [arXiv:2601.11868](https://arxiv.org/abs/2601.11868));
"Beyond Resolution Rates" ([arXiv:2604.02547](https://arxiv.org/abs/2604.02547));
"Understanding Code Agent Behaviour" (failed trajectories are longer and more variable; 72% to 81% find
the right files even when they fail; [arXiv:2511.00197](https://arxiv.org/abs/2511.00197));
an ablation restricting agents to one `execute_code` tool (pass rates "statistically tied within each
cell"; cost lower or tied in three of four benchmark-agent pairings;
[arXiv:2607.10569](https://arxiv.org/abs/2607.10569));
Anthropic on code execution with MCP (one workflow from about 150,000 to 2,000 tokens;
[anthropic.com](https://www.anthropic.com/engineering/code-execution-with-mcp));
MCPVerse ("most models suffer performance degradation when confronted with larger tool sets";
[arXiv:2508.16260](https://arxiv.org/abs/2508.16260));
"Less is More" for edge function calling (fewer tools: execution time down up to 70%;
[arXiv:2411.15399](https://arxiv.org/abs/2411.15399));
"Does Prompt Formatting Have Any Impact" ([arXiv:2411.10541](https://arxiv.org/abs/2411.10541));
TOON against JSON for generation ("plain JSON generation shows the best one-shot and final accuracy";
[arXiv:2603.03306](https://arxiv.org/abs/2603.03306));
OpenAI's GPT-4.1 guide (API-parsed tool definitions +2%, explicit planning +4%, three agentic reminders
"close to 20%" on an internal SWE-bench run);
Vercel's d0 rewrite from 17 tools to 2 (4/5 to 5/5 queries, 274.8 s to 77.4 s, about 102k to 61k
tokens; n = 5; [vercel.com](https://vercel.com/blog/we-removed-80-percent-of-our-agents-tools));
"Harness Sensitivity Is Non-Monotone" (verbose harnesses cost Gemini 2.5 Flash 29 to 38 points while a
strict harness was best for a reasoning model; one model per tier;
[arXiv:2605.26731](https://arxiv.org/abs/2605.26731)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Expose a small, non-overlapping tool set and prefer a few consolidated operations.** Do not hand a
  small model the full tool list of an existing MCP server unfiltered.
- **Give every tool at least one required argument, flat parameters and unambiguous names**, and
  require absolute paths. This is the cheapest reliability fix in the whole survey.
- **Gate edits with a syntax check and return short, located, actionable errors.** After a second
  consecutive failed edit, change strategy (for example, offer whole-form replacement) rather than let
  the cascade run.
- **Keep tool results concise by default**: windowed views of about 100 lines rather than whole files,
  explicit truncation markers, an explicit message when a command prints nothing.
- **Fix and report the execution policy** (reject, retry or silently repair malformed calls) in every
  experiment, and log calls before repair. Otherwise harness tolerance is mistaken for model ability.
- **Report tokens, turns and failed calls per solved task next to pass rate.** Interface changes move
  those far more than they move pass rate.

Suggestive:

- Use the model's native tool-call format and the API `tools` field rather than a hand-written protocol.
- Add one or two concrete usage examples to any tool with non-trivial parameters.
- Checkpoint after each validated edit so a later bad edit can be rolled back.
- A single general code-evaluation tool is attractive for Clojure, but code-as-action was not
  reliably better for small open models in CodeAct (2024-era 7B models). Test it against dedicated
  tools.
- Do not adopt a compact custom notation for tool output on the strength of character counts. Measure
  EDN, JSON and plain text with the actual tokenizer and the actual model.

Weak or anecdotal:

- Removing most of an agent's tools as a general rule. The widely cited case (Vercel's d0) rests on
  five queries with Claude Opus 4.5, and its author says: "This only worked because our semantic layer
  was already good documentation."

---

## 3. Grammar- and syntax-constrained decoding

### Synthesis

The machinery is mature and cheap. llama.cpp ships GBNF grammars and JSON-schema conversion, and can be
built with llguidance (Lark-style context-free grammars; about 50 µs of CPU per token mask, p99 0.5 ms).
XGrammar reports up to 100x speedups over earlier engines. OpenAI reports 100% schema compliance with
constrained decoding against 93% for the same model without it.

Syntactic validity is not correctness, and four independent lines of work show the cost of confusing
them:

- **Small models pay a "constraint tax".** Across 15,000 generations from 0.5B to 1.7B models, hard
  schema decoding raised validity from 61.5% to 100.0% and lowered answer accuracy from 19.7% to 11.0%;
  wrong-but-valid outputs rose from 49.5% to 88.9%. Accuracy counted only when the object was also
  valid barely moved (12.0% to 11.0%), so the constraint bought validity without buying correctness.
  A 3B model showed the same pattern (answer accuracy down 15.3 points). On a calendar tool-call task
  where the model already produced valid JSON unaided, executable accuracy fell from 91.5% to 48.0%.
  In the same paper's four-model follow-up, constraining only after free generation scored 40.7%
  against 26.8% for a direct answer-only schema.
- **Reasoning before constraint helps.** CRANE gains up to 10 points by alternating free reasoning with
  constrained output; draft-conditioned constrained decoding takes a 1B model from 15.2% to 39.0% on
  GSM8K.
- **An incomplete constrainer is worse than none.** "When Constraints Backfire" reports up to 81%
  relative loss of functional correctness when the constrainer rejects valid programs, and up to 54%
  gain when it is complete.
- **The one s-expression language studied went badly.** For PDDL, grammar-constrained decoding produced
  no syntax errors and 98% of files with semantic errors (Qwen2.5-32B; the paper gives no unconstrained
  baseline for the same model); revision with solver and validator feedback roughly doubled accuracy
  on Qwen3-32B instead.

Where constraints clearly help: very small models producing short structured outputs under a permissive,
complete grammar. NVIDIA's bash study lifts mean pass rate from 62.5% to 75.2% across 13 small models,
with the gain shrinking from +42.5 points at 0.6B to between +1 and +10 points at 3B to 4B, and a
small regression on loops, heredocs and substitutions. For tool calls, TOOLDEC eliminates syntax errors
outright.

For code, constraint works when it carries semantics: type-constrained decoding more than halves compile
errors and raises functional correctness (implemented for TypeScript only); monitor-guided decoding lets
a 1.1B model beat a much larger one on compilation rate by consulting static analysis during generation
(Java). Both need deep access to the sampler. The earlier "Let Me Speak Freely" result is contested: a
rerun with matched prompts found structured output equal or better.

Balanced delimiters are a known mechanistic weak spot in models up to 7B (NeurIPS 2025), and no study of
constrained decoding for Clojure, Scheme, Racket or Common Lisp exists.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | llama.cpp grammar docs, [grammars/README.md](https://github.com/ggml-org/llama.cpp/blob/master/grammars/README.md), [docs/llguidance.md](https://github.com/ggml-org/llama.cpp/blob/master/docs/llguidance.md), [docs/function-calling.md](https://github.com/ggml-org/llama.cpp/blob/master/docs/function-calling.md) | 2026 | GBNF "performance gotchas" (use `x{0,N}`, not repeated `x?`). JSON-schema conversion: "unsupported features are skipped silently"; the schema constrains output but is not added to the prompt, except for tool calls. llguidance: about 50 µs per mask, and it rejects an unsupported schema with an error instead of applying part of it. Tool calling: native handlers per template, generic fallback "may consume more tokens"; KV-cache quantisation "can substantially degrade the model's tool calling performance" | B |
| 2 | Ray, "The Constraint Tax", [arXiv:2605.26128](https://arxiv.org/abs/2605.26128) | 2026 | Numbers in the synthesis above. Answer accuracy lost per model: Qwen2.5-0.5B 11.9 points, Qwen2.5-1.5B 20.0, Qwen2.5-3B 15.3; SmolLM2-1.7B none, because its unconstrained baseline was already weak. Recommends measuring prompt-only JSON first, tracking the wrong-valid rate and preferring delayed constraints | B |
| 3 | Banerjee et al., "CRANE", ICML 2025, [arXiv:2502.09061](https://arxiv.org/abs/2502.09061) | 2025 | "Up to 10% points accuracy improvement over baselines" by interleaving unconstrained reasoning with constrained output | A |
| 4 | Biagiola et al., "When Constraints Backfire", [arXiv:2606.21619](https://arxiv.org/abs/2606.21619) | 2026 | Seven models, two languages, three benchmarks: incomplete constrainer costs up to 81% relative; complete constrainer gains up to 54% | B |
| 5 | NVIDIA AI Red Team, grammar-constrained bash, [developer.nvidia.com](https://developer.nvidia.com/blog/improving-bash-generation-in-small-language-models-with-grammar-constrained-decoding/) | 2026 | 13 models, 299 tasks, llguidance in llama.cpp. Mean 62.5% to 75.2%. Qwen3-0.6B +42.5 points; SmolLM3-3B +9.7; Qwen3-4B +4.3; Qwen3.5-4B +2.0; Qwen2.5-3B +1.0. Shell-construct tier -0.4. The constrained arm generates under the grammar, checks the output with tree-sitter-bash, and on a parse error falls back to unconstrained generation with the error as context. Against unconstrained generation it fixed 676 failures and broke 181 passes out of 3,887 model-task pairs | B |
| 6 | Kagitha et al., "Unifying Inference-Time Planning Language Generation" (PDDL), [arXiv:2505.14763](https://arxiv.org/abs/2505.14763) | 2025 | Constrained decoding (Qwen2.5-32B, no same-model baseline): zero syntax errors, 98% of files semantically wrong. Solver and validator feedback on Qwen3-32B: up to 2x. Best pipeline: syntax errors down 97%, semantic errors down 47%. Qwen3-8B near zero regardless of technique | B |
| 7 | Mündler et al., "Type-Constrained Code Generation with Language Models", PLDI 2025, [arXiv:2504.09246](https://arxiv.org/abs/2504.09246); code at [github.com/eth-sri](https://github.com/eth-sri/type-constrained-code-generation) | 2025 | "Reduces compilation errors by more than half" and raises functional correctness in synthesis, translation and repair, for models up to more than 30B. "The implementation currently only handles TypeScript" | A |
| 8 | Agrawal et al., "Monitor-Guided Decoding", NeurIPS 2023, [arXiv:2306.10763](https://arxiv.org/abs/2306.10763) | 2023 | With a static-analysis monitor, "SantaCoder-1.1B achieves better compilation rate and next-identifier match than the much larger text-davinci-003" | A |
| 9 | Ugare et al., "SynCode", [arXiv:2403.01632](https://arxiv.org/abs/2403.01632) | 2024 | Removes all JSON syntax errors; "reduces 96.07% of syntax errors in generated Python and Go code" | B |
| 10 | Tam et al., "Let Me Speak Freely?", EMNLP Industry 2024, [arXiv:2408.02442](https://arxiv.org/abs/2408.02442); rebuttal by Kurt, [blog.dottxt.ai](https://blog.dottxt.ai/say-what-you-mean.html) | 2024 | Claim: "significant decline in LLMs reasoning abilities under format restrictions". Rerun on Llama-3-8B with matched prompts: structured 0.78 / 0.77 / 0.44 against unstructured 0.77 / 0.73 / 0.41 on GSM8K, Last Letter, Shuffled Objects | A / B |
| 11 | Zhang et al., "TOOLDEC", [arXiv:2310.07075](https://arxiv.org/abs/2310.07075) | 2023 | Constrained tool calls: "eliminates all syntax errors"; Mistral-Instruct tool accuracy 0% to 52% without fine-tuning | B |
| 12 | Rai et al., "Failure by Interference", NeurIPS 2025, [arXiv:2507.00322](https://arxiv.org/abs/2507.00322) | 2025 | Balanced-parenthesis errors in models from 124M to 7B arise when "faulty mechanisms overshadow the sound ones"; steering lifts some models from 0% to about 100% | A |

Also consulted:
Outlines ([arXiv:2307.09702](https://arxiv.org/abs/2307.09702));
XGrammar ([arXiv:2411.15100](https://arxiv.org/abs/2411.15100));
JSONSchemaBench (10K schemas, six engines including llama.cpp;
[arXiv:2501.10868](https://arxiv.org/abs/2501.10868));
PICARD ([arXiv:2109.05093](https://arxiv.org/abs/2109.05093));
grammar-constrained decoding without fine-tuning, EMNLP 2023
([arXiv:2305.13971](https://arxiv.org/abs/2305.13971));
grammar-aligned decoding on distribution distortion ([arXiv:2405.21047](https://arxiv.org/abs/2405.21047));
DOMINO on token misalignment ([arXiv:2403.06988](https://arxiv.org/abs/2403.06988));
draft-conditioned constrained decoding (15.2% to 39.0% on GSM8K with a 1B model;
[arXiv:2603.03305](https://arxiv.org/abs/2603.03305));
OpenAI structured outputs
([openai.com](https://openai.com/index/introducing-structured-outputs-in-the-api/));
OpenAI's GPT-5 grammar-constrained free-form tools, which warn that output can be "syntactically valid
but is semantically wrong"
([developers.openai.com](https://developers.openai.com/cookbook/examples/gpt-5/gpt-5_new_params_and_tools));
grammar prompting, which supplies a BNF in the prompt rather than in the decoder
([arXiv:2305.19234](https://arxiv.org/abs/2305.19234)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Constrain the envelope, not the thinking.** Let the model reason freely, then constrain only the
  tool-call structure. This is what llama.cpp's native tool-call handling already aims at; check that
  the model's template is matched by a native handler and not the generic fallback.
- **Do not constrain Clojure code bodies to a full grammar by default.** Validate outside the decoder
  (read, lint, load) and feed the error back. The PDDL result, the incompleteness result and the bash
  regression on complex constructs all point the same way.
- **Whenever any constraint is switched on, measure the wrong-but-valid rate**, not just validity.
- **Test JSON-schema features before relying on them**: llama.cpp's built-in schema converter skips
  unsupported features silently, while an llguidance build rejects the schema with an error.

Suggestive:

- A grammar that enforces only delimiter balance is context-free and easy to write, so it is a cheap
  experiment. It has two hazards. Clojure's lexical edge cases (strings, character literals such as
  `\(`, regex literals, comments, reader macros) make a complete grammar harder than it looks, and an
  incomplete one biases output. And when code travels inside a JSON string argument the grammar must
  also model JSON escaping.
- Pair any grammar with a parser check and an unconstrained fallback. The bash study generated under
  the grammar, parsed the result, and on a parse error regenerated without the grammar with the error
  in context; that pipeline fixed 676 unconstrained failures and broke 181 unconstrained passes. The
  reverse order (free first, grammar only on the retry) is untested.
- Semantic guidance during decoding (symbol exists, arity matches) is the idea with the strongest
  small-model result, but it needs sampler integration. Post-edit static analysis is the cheap version.

Weak:

- Expecting a net gain from grammars on a 35B-A3B model. The bash gains had shrunk to between +1 and
  +10 points at 3B to 4B dense models, and nobody has measured an MoE with 3B active parameters.

---

## 4. Repository-level context and retrieval

### Synthesis

**More context is not better.** In the original SWE-bench paper models did best with the shortest
context. SWE-agent scored 12.7 showing whole files against 18.0 with a 100-line window. Chroma found
performance declining with input length in every experiment across 18 models; in NoLiMa 11 of 13 models
fell below half their short-context score at 32K tokens. Successful agentic bug fixes stay under about
20k to 30k tokens, and Qwen3-Coder-30B-A3B solves 7% when handed 64k tokens at once.

**Finding the right file is mostly not what fails.** 72% to 81% of failed trajectories still identify
the right files, and 60% to 69% edit the right functions (both in section 2). ContextBench finds
"sophisticated agent scaffolding yields only marginal gains in context retrieval". But the tail is
real: logged agent trajectories "miss every gold file on 27-35 percent of samples".

**Lexical against dense retrieval is contested, and no retriever wins everywhere.** Cursor (vendor)
reports semantic search adding 12.5% accuracy on codebase questions offline, but only 0.3% code
retention online (2.6% in repositories over 1,000 files), and says grep and semantic search together
work best. "Embeddings vs. Grep" (Nov 2026) finds that adding likely identifiers to the query lets BM25
"match dense retrieval in every Python pool" and that nothing predicts which retriever wins per query.
Agent Retrieval Bench finds "no single retrieval family dominates": Qwen3 embedding models lead on
ranking quality (MRR and Recall@20), while a repo map gives the best yield under an 8K-token budget.
The much-repeated account from Boris Cherny of the Claude Code team, that agentic search "outperformed
everything else by a lot" compared with an early embedding-based version, rests in his own words on
"internal vibes. There are some internal benchmarks also, but mostly vibes."

**Structure helps a little and costs a little.** RepoGraph adds 2.0 to 2.7 points on SWE-bench Lite for
4% to 32% more tokens. Deterministic call and inheritance tags (ISSTA 2026) add 2.2 points of
function-level localisation, remove 1.6 interaction rounds, roughly halve run-to-run variance and add
3.4 points of Pass@1 on medium-scale repositories, for about 10% more input tokens.

**Language-server tools do not automatically pay.** In the one measurement study (three Claude models,
Python and TypeScript) the answer to whether a language server saves tokens was "conditional and
usually negative". On symbol-named localisation it cost 6% to 118% more tokens and models defaulted to
grep (0% to 6% semantic use). On find-references tasks models did reach for it "about half the time",
unprompted, and it bought precision, but it saved tokens only for the weakest model. On multi-file
renames scored by tests, grep solved all of them and a language server that returned locations only
failed three quarters.

**Compaction:** masking old tool outputs halves cost and matches LLM summarisation. For small models
with small windows, compaction raised a 27B model's resolve rate on long sessions from 41% to 53%, but
each summary took a median 161 s and the gain vanished under a 45-minute budget.

**Instruction files and skills:** results conflict. One study finds AGENTS.md files do not improve
success and add over 20% cost; another finds 28.64% lower median runtime at comparable completion.
Curated skills add 16.6 points on a mixed benchmark (SkillsBench, 87 tasks in 8 domains) and 11.6
points in its software-engineering domain (37.6% to 49.2%, the second-smallest gain of the eight),
while a software-specific benchmark finds 92 of 98 skills with no significant effect. SkillsBench also
shows what does not work: skills the model writes for itself scored 8.1 to 11.5 points below having no
skills, and comprehensive documentation added 0.7 points where compact skills added 19.0.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Aider repository map, [aider.chat/docs/repomap.html](https://aider.chat/docs/repomap.html) | 2023 | tree-sitter definitions and references, files as graph nodes, ranked, default budget 1k tokens. Ranking is personalised PageRank (`nx.pagerank`, checked in vendored source `vendor/aider/aider/repomap.py:525`) | B |
| 2 | Jimenez et al., "SWE-bench", ICLR 2024, [arXiv:2310.06770](https://arxiv.org/abs/2310.06770) | 2024 | Claude 2 resolves 1.96% with BM25 retrieval at a 13k-token context, 1.87% at 27k and 1.22% at 50k; 4.8% when given the files the reference patch edits ("oracle" retrieval). "From observation, models perform best on the shortest context window" | A |
| 3 | Hong et al., "Context Rot" (Chroma), [trychroma.com/research/context-rot](https://www.trychroma.com/research/context-rot) | 2025 | 18 models. Performance fell with input length in every experiment. "Even a single distractor reduces performance." Focused prompts of about 300 tokens beat full prompts of about 113k on every model | B |
| 4 | Modarressi et al., "NoLiMa", ICML 2025, [arXiv:2502.05167](https://arxiv.org/abs/2502.05167) | 2025 | At 32K tokens "11 models drop below 50% of their strong short-length baselines"; GPT-4o 99.3% to 69.7% | A |
| 5 | Xue et al., "Embeddings vs. Grep", [arXiv:2611.20455](https://arxiv.org/abs/2611.20455) | Nov 2026 | Six languages, 91 repositories, preregistered. Identifier-expanded BM25 matches dense retrieval "in every Python pool". "No method we tried predicts which retriever will win on a given query" | B |
| 6 | Qin and Xie, "Agent Retrieval Bench", [arXiv:2607.24882](https://arxiv.org/abs/2607.24882) | 2026 | 427 samples, 25 repositories. "No single retrieval family dominates." Qwen3-Embedding-4B has the best MRR and Qwen3-Embedding-8B the best Recall@20; RepoMap has the best "budgeted context yield at 8K tokens". Logged agent context misses every gold file in 27% to 35% of samples. In a pilot, seeding the agent with retrieved context gave higher file F1 with less exploration than a random seed | B |
| 7 | Lin et al., "How Much Static Structure Do Code Agents Need?", ISSTA 2026, [arXiv:2606.26979](https://arxiv.org/abs/2606.26979) | 2026 | Call and inheritance tags: +2.2 points Func@5, -1.6 rounds, link-following rate 0.15-0.18 to 0.21-0.24, run-to-run variance about halved, Pass@1 +3.4 points on medium-scale repositories, about 10% more input tokens | A |
| 8 | Xu, "Does a Language Server Save Tokens for Coding Agents?", [arXiv:2608.13568](https://arxiv.org/abs/2608.13568) | 2026 | "Conditional and usually negative." +6% to +118% tokens on symbol-named localisation, where models default to grep (0% to 6% semantic use); on reference tasks they use the LSP "about half the time", unprompted, and it "saves tokens only for the weakest model". "grep solves multi-file renames perfectly" while a location-only LSP misses a call site in three quarters of them; an LSP that returns each reference's source line inline "recovers most of the gap". Three Claude models, Python and TypeScript, labelled preliminary | B |
| 9 | Lindenbauer et al., "The Complexity Trap" (JetBrains), NeurIPS 2025 workshop (DL4C), [arXiv:2508.21433](https://arxiv.org/abs/2508.21433) | 2025 | Observation masking "halves cost relative to the raw agent" and matches LLM summarisation on solve rate; a hybrid saves a further 7% to 11%. Five model configurations, SWE-agent on SWE-bench Verified | B |
| 10 | VG and PS, "Bud ContextCompact 2.0", [arXiv:2610.25516](https://arxiv.org/abs/2610.25516) | Oct 2026 | 27B model, 49K window, long sessions: 41% to 53% resolved (95% CI +1.6 to +23.0); 13% fewer tokens per solved task. Gain disappears under a 45-minute budget. An 8B model finished in about ten turns at 5K to 8K tokens and never needed compaction | B |
| 11 | Gloaguen et al., "Evaluating AGENTS.md" (ETH), [arXiv:2602.11988](https://arxiv.org/abs/2602.11988); Lulla et al., [arXiv:2601.20404](https://arxiv.org/abs/2601.20404) | 2026 | ETH: context files do "not generally improve task success rates" and raise inference cost "by over 20% on average". Lulla: 10 repositories, 124 PRs, median runtime -28.64%, output tokens -16.58% | B / B |
| 12 | Li et al., "SkillsBench", [arXiv:2602.12670](https://arxiv.org/abs/2602.12670); Han et al., "SWE-Skills-Bench", [arXiv:2603.15401](https://arxiv.org/abs/2603.15401) | 2026 | SkillsBench (v4; 87 tasks, 8 domains, 18 model-harness configurations): curated skills 33.9% to 50.5%; software engineering 37.6% to 49.2%; "Focused Skills with at most three modules outperform larger or exhaustive bundles" (1 skill +18.0, 2-3 skills +19.0, 4 or more +10.1; compact +19.0, comprehensive documentation +0.7); self-generated skills -8.1, -11.3 and -11.5 points in the three configurations tested; 13 of 87 tasks got worse with skills. SWE-Skills-Bench: "92 of 98 skills have no statistically significant effect"; 76.6% to 76.9% average; individual skills range from +17.7 to -17.0 points | B / B |

Also consulted:
RepoCoder (over 10% better than in-file completion; [arXiv:2303.12570](https://arxiv.org/abs/2303.12570));
RepoGraph ([arXiv:2410.14684](https://arxiv.org/abs/2410.14684));
CodexGraph, which reports no headline number ([arXiv:2408.03910](https://arxiv.org/abs/2408.03910));
Agentless (32.00% on SWE-bench Lite at $0.70 with fixed localise, repair, validate phases;
[arXiv:2407.01489](https://arxiv.org/abs/2407.01489));
AutoCodeRover (AST-level search API, 19% at $0.43; [arXiv:2404.05427](https://arxiv.org/abs/2404.05427));
LocAgent (graph-guided localisation, 92.7% file-level accuracy with a fine-tuned Qwen2.5-Coder-32B at
about 86% lower cost; [arXiv:2503.09089](https://arxiv.org/abs/2503.09089));
ContextBench ([arXiv:2602.05892](https://arxiv.org/abs/2602.05892));
Cursor on semantic search ([cursor.com/blog/semsearch](https://cursor.com/blog/semsearch));
a secondary report of an interview with Boris Cherny on agentic search against an early version that
used embedding retrieval
([officechai.com](https://officechai.com/ai/claude-researcher-explains-how-agentic-search-performed-better-than-rag-for-code-generation/));
"Lost in the Middle" ([arXiv:2307.03172](https://arxiv.org/abs/2307.03172));
Anthropic on context engineering (just-in-time retrieval; subagents returning summaries of "often
1,000-2,000 tokens";
[anthropic.com](https://www.anthropic.com/engineering/effective-context-engineering-for-ai-agents));
SWEzze (about 6x compression of code context, 51.8% to 71.3% fewer tokens, issue resolution rates up
5.0% to 9.2%; [arXiv:2603.28119](https://arxiv.org/abs/2603.28119));
CliffCompaction (up to 50% lower cost under a bounded context;
[arXiv:2609.26779](https://arxiv.org/abs/2609.26779));
a scaffold taxonomy that counts seven distinct compaction strategies across 13 agents
([arXiv:2604.03515](https://arxiv.org/abs/2604.03515));
a minimal-pair study in which cleaner code left pass rate unchanged but cut tokens 7% to 8% and file
revisits 34% ([arXiv:2605.20049](https://arxiv.org/abs/2605.20049)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Budget context hard.** Default to an outline or signature view and fetch single forms by name. Do
  not return whole files unless asked. Plan for working contexts well under 30k tokens even though the
  window is larger.
- **Mask stale tool output before considering LLM summarisation.** It is free, deterministic and as
  good on solve rate in the one controlled comparison.
- **Build retrieval on exact search plus static analysis first** (ripgrep, and clj-kondo's analysis
  data for definitions, usages and the namespace graph). These are free, exact and need no index
  server. Treat embeddings as a later experiment, not a default: embedding models lead on ranking
  metrics in one benchmark, but identifier-aware lexical search matched them in another, a repo map
  won under a small token budget, and no Clojure data exists.
- **Do not let the model write its own instruction files or skills.** Self-generated skills scored
  below no skills at all, and in the ETH study context files, whether LLM-generated or
  developer-written, added over 20% cost without generally raising success. Keep any such file short
  and human-written, and measure its effect, since a second study found large runtime savings.

Suggestive:

- **Return structural hints inline with a read** (callers, callees, tests of the var just fetched)
  instead of relying on separate optional tools. In the LSP study models ignored semantic tools for
  localisation and used them only about half the time for references, and a language server that
  returned each reference's source line inline recovered most of the gap that a location-only one
  left.
- **Keep text search in the rename path.** Semantic references exclude comments and strings, which is
  why grep beat the language server on renames.
- **Start each task with a small namespace-and-var map** (1k to 2k tokens). A repo map gave the best
  yield under an 8K budget, a retrieved seed context improved file selection over a random seed in one
  pilot, and logged agents missed every relevant file in 27% to 35% of samples.
- **Add compaction only for long sessions and measure wall-clock time**, because summarisation latency
  cancelled the benefit under a time budget.
- **Write skills as one to three compact modules**, and expect a modest effect on coding tasks: between
  no significant effect (SWE-Skills-Bench) and about 12 points (SkillsBench's software-engineering
  domain), with some skills making results worse. SkillsBench ran hosted models; nothing is known for
  a local model of this size.

Weak or anecdotal:

- That agentic search beats embedding retrieval by a wide margin. The source describes it as an
  impression, not a measurement.
- Token savings claimed by symbol-level MCP servers. The one audited (Serena) publishes no benchmark.

---

## 5. Execution-, compiler- and test-guided generation and repair

### Synthesis

Feeding execution results back is the oldest and most replicated intervention: self-debugging (up to
+12% on TransCoder and MBPP), Reflexion (91% against 80% on HumanEval), LDB with runtime values (up to
+9.8%). Selecting among samples by execution works too: CodeT (+18.8 points on HumanEval), LEVER (+4.6%
to +10.9%), AlphaCodium (19% to 44% on CodeContests), and S*, which lets "a 3B model … outperform
GPT-4o-mini".

Three qualifications decide how to use it.

1. **Returns saturate fast.** FeedbackEval: "the marginal benefit diminishes after two or three
   iterations". A seven-model study finds most gain in the first two rounds; another finds "the first
   three to four repair iterations account for most achievable gains".
2. **What gets repaired depends on the error class and the feedback.** Syntax and name errors repair at
   high rates while assertion (logic) errors repair at about 45%. Giving 16 models from 135M to 70B a
   compiler raised compilation success by 5.3 to 79.4 points; on the tasks where the compiler-equipped
   agents beat their baselines, syntax errors fell 75% and undefined references 87%. Test feedback
   (57.9% repair success) beats compiler feedback (49.2%), and mixed feedback is best (63.6%).
   Self-repair without good feedback gives gains that are "often modest … and are sometimes not
   present at all"; the bottleneck is the model's ability to diagnose its own code.
3. **Precise external diagnostics can substitute for model size.** When a checker reported each rule
   violation "with their location and a repair goal", a medium model repaired 90% of runs against 45%
   for the largest model without it, at about a fifth of the cost. The same study shows the failure to
   guard against: agents often cleared a defect by deleting a newly added file, the largest model
   alone in 44 of 125 runs. One author, one commercial checker and unnamed models, so treat the sizes
   as indicative.

Evidence for a REPL in the loop is indirect. CodeAct supports executable actions in general. The one
Lisp-specific paper (a persistent Lisp metaprogramming loop) is a design paper without measurements. No
study compares a persistent-REPL agent with a file-and-test loop.

Property-based testing with models is promising and noisy. An agent writing Hypothesis tests for 100
Python packages produced bug reports of which 56% were valid, rising to 86% among its 21 top-scoring
reports. Property-oriented feedback beat other test-driven refinement methods by up to 13.4% pass@1.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Chen et al., "Teaching Large Language Models to Self-Debug", ICLR 2024, [arXiv:2304.05128](https://arxiv.org/abs/2304.05128) | 2023 | Up to +12% with unit tests (TransCoder, MBPP); +2% to +3% without tests; matches baselines that generate over 10x more candidates | A |
| 2 | Olausson et al., "Is Self-Repair a Silver Bullet for Code Generation?", ICLR 2024, [arXiv:2306.09896](https://arxiv.org/abs/2306.09896) | 2024 | Gains "often modest, vary a lot between subsets of the data, and are sometimes not present at all"; "bottlenecked by the model's ability to provide feedback on its own code" | A |
| 3 | Kjellberg et al., "The Impact of Providing an LLM with a Compiler", [arXiv:2601.12146](https://arxiv.org/abs/2601.12146) | 2026 | 16 models, 135M to 70B. Compilation success +5.3 to +79.4 points "without affecting the semantics of the generated program". On tasks where the agents beat the baselines, "syntax errors dropped by 75%" and undefined references by 87%. Smaller models with a compiler sometimes beat larger models that also had one | B |
| 4 | Dai et al., "FeedbackEval", [arXiv:2504.06939](https://arxiv.org/abs/2504.06939) | 2025 | Repair success by feedback type: mixed 63.6%, expert-style 62.9%, test 57.9%, minimal 53.1%, compiler 49.2%. Benefit "diminishes after two or three iterations" | B |
| 5 | Arimbur, "How Many Tries Does It Take?", [arXiv:2604.10508](https://arxiv.org/abs/2604.10508) | 2026 | Seven models: +4.9 to +17.1 points on HumanEval, +16.0 to +30.0 on MBPP, mostly in the first two rounds. Assertion errors repaired at about 45% | B |
| 6 | Wynter, "Fixed or Deleted?", [arXiv:2611.29162](https://arxiv.org/abs/2611.29162) | Nov 2026 | Three unnamed models (small, medium, large), 25 pull requests with 31 planted project-rule defects in ten projects, five runs per condition. Findings from a commercial checker raise repair from 39% to 84% overall (smallest model 26% to 69%). Medium model with checker 90% at $0.17 against largest alone 45% at $0.91. With the checker's deleted-file check off, removals rose from 9 to 65 of 375 runs. Nine free static-analysis tools together detected 8 of the 31 defects | B |
| 7 | Zhong et al., "LDB", [arXiv:2402.16906](https://arxiv.org/abs/2402.16906) | 2024 | Runtime variable values per basic block: "up to 9.8%" over baselines on HumanEval, MBPP, TransCoder | B |
| 8 | Li et al., "S*: Test Time Scaling for Code Generation", [arXiv:2502.14382](https://arxiv.org/abs/2502.14382) | 2025 | Execution-grounded selection across 12 models; "enabling a 3B model to outperform GPT-4o-mini" | B |
| 9 | Brown et al., "Large Language Monkeys", [arXiv:2407.21787](https://arxiv.org/abs/2407.21787) | 2024 | With an automatic verifier, SWE-bench Lite coverage for DeepSeek-Coder-V2 rises "from 15.9% with one sample to 56% with 250 samples" | B |
| 10 | Maaz et al., "Agentic Property-Based Testing", NeurIPS 2025 workshop, [arXiv:2510.09907](https://arxiv.org/abs/2510.09907) | 2025 | 100 Python packages. Of the bug reports, "56% were valid bugs" and 32% were ones the authors would report to maintainers; of the 21 top-scoring, 86% were valid and 81% reportable; 3 patches merged upstream | B |
| 11 | He et al., property-oriented refinement, [arXiv:2506.18315](https://arxiv.org/abs/2506.18315) | 2025 | "Up to 13.4% in pass@1 against other TDD-based methods"; over 64% fix rate on initially failed problems | B |
| 12 | de la Torre, "LLMs in a Persistent Lisp Metaprogramming Loop", [arXiv:2506.10021](https://arxiv.org/abs/2506.10021) | 2025 | Architecture proposal for a live Lisp REPL as the agent's environment. No measurements | C |

Also consulted:
Reflexion ([arXiv:2303.11366](https://arxiv.org/abs/2303.11366));
CodeT ([arXiv:2207.10397](https://arxiv.org/abs/2207.10397));
LEVER ([arXiv:2302.08468](https://arxiv.org/abs/2302.08468));
AlphaCodium ([arXiv:2401.08500](https://arxiv.org/abs/2401.08500));
ChatRepair (162 of 337 bugs at $0.42 each; [arXiv:2304.00385](https://arxiv.org/abs/2304.00385));
RepairAgent (164 Defects4J bugs at about 270,000 tokens each;
[arXiv:2403.17134](https://arxiv.org/abs/2403.17134));
RustAssistant (about 74% of real Rust compile errors fixed;
[arXiv:2308.05177](https://arxiv.org/abs/2308.05177));
"Is Three the Magic Number?" ([arXiv:2607.05197](https://arxiv.org/abs/2607.05197));
tests supplied with the task improve success ([arXiv:2402.13521](https://arxiv.org/abs/2402.13521));
RLEF, which trains models to use execution feedback and cuts samples needed "by an order of magnitude"
([arXiv:2410.02089](https://arxiv.org/abs/2410.02089));
debug-gym, an environment whose abstract reports no result
([arXiv:2503.21557](https://arxiv.org/abs/2503.21557)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Run deterministic checks automatically after every edit, cheapest first** (read, lint, load the
  namespace, then the relevant tests), and return only the diagnostics that matter. This is the single
  most replicated lever, and it works on small models.
- **Cap automatic repair at two or three rounds.** After that, restart from a clean state or change
  approach; later rounds add little.
- **Return test-level feedback, not only compiler-level.** For Clojure that means the failing
  assertion with expected and actual values next to clj-kondo findings.
- **Make diagnostics specific: location plus what a fix must achieve.** In the one study that tested
  it, that is what let a medium model beat the largest one.
- **Detect repair by deletion.** Compare the set of definitions and tests before and after a repair.

Suggestive:

- **Offer runtime values as feedback.** Evaluating a sub-expression at the REPL is the Clojure-native
  form of what LDB showed to help, but the REPL-in-the-loop claim itself is unmeasured.
- **Spend spare local compute on sample-and-verify for hard functions**: generate a few candidates and
  keep the one that passes tests. It trades wall-clock time, not money, on a local model.
- **Treat model-written properties as hypotheses.** In the best available study 44% of the bug reports
  they produced were not valid bugs; rank them and check them against known-good code before using
  them as an oracle.

Weak:

- Claims that REPL-driven development reduces hallucination or correction cycles. Plausible, unmeasured.

---

## 6. Small models for software engineering, and low-resource languages

### Synthesis

**What limits small and local models in agent loops**, with the evidence for each:

| Limit | Evidence |
|---|---|
| Edit and tool-call fidelity | Well-formed edit rates of 67.6% to 83.6% for 32B-class models on Aider `diff`; 68.6% find-and-replace edit success for Qwen3-8B as an editing subagent; 10 to 14 tool-level edit errors per instance for Qwen3-8B and 32B (section 1). Malformed calls on argument-less tools (section 2). Qwen3-Coder's XML tool-call format broke llama.cpp's JSON-expecting parser until a later fix ([llama.cpp #15012](https://github.com/ggml-org/llama.cpp/issues/15012)) |
| Harness mismatch | Reproducing gpt-oss's published 60.7% on SWE-bench Verified (60.4% achieved) needed a harness that speaks the model's native format, because Chat Completions conversion is "lossy" ([arXiv:2604.00362](https://arxiv.org/abs/2604.00362)) |
| Long horizons | AgentFloor: small open-weight models are "already sufficient for much of the short-horizon, structured tool use work"; "the gap appears most clearly on long-horizon planning tasks" ([arXiv:2605.00334](https://arxiv.org/abs/2605.00334)). Terminal-Bench 2.0: GPT-OSS-20B 3.4% |
| Context | 7% at 64k tokens single-shot for Qwen3-Coder-30B-A3B (section 0) |
| Turn budget | Qwen3.8-27B in Pi often used up its 100-call budget; a harness-tuned adapter cut median turns from 59 to 23 (section 7) |
| Output speed | Re-emitting unchanged code dominates wall-clock time on local hardware (Böckeler) |

**Quantisation.** In the one study of quantised coding agents (four models, 7B to 32B, three seeds),
four-bit weights caused "no statistically significant accuracy loss" but changed behaviour: for
Qwen2.5-Coder-7B under AWQ, one-shot solves went "from 17 to 0 while increasing loop-based solves from
10 to 25". An earlier study of code models up to 34B likewise found 4-bit quantisation cut memory by
about 70% with no significant loss. llama.cpp's own docs warn that quantising the KV cache degrades
tool calling.

**Low-resource languages.** MultiPL-E has included Clojure since April 2024 (`humaneval-clj`, 161
problems; `mbpp-clj`, 397). The only Clojure number I found is in the pull request that added it:
StarCoder2-15B at 23.85 pass@1, next to 22.4 for Racket. Its author, a Clojure core team member, notes
that most open Clojure code is EPL-licensed and so excluded from permissive-licence training corpora
such as The Stack. That is a concrete reason Clojure may be under-represented in open models beyond its
size.

MultiPL-T shows what moves a low-resource language: translating tested Python into the target language
and keeping only translations that pass. Racket pass@1 rose from 11.8 to 21.0 (StarCoderBase-15B), 15.9
to 29.1 (CodeLlama-34B) and 23.3 to 36.6 (DeepSeekCoder-33B) with about 40k items. Fine-tuning on
natural low-resource code barely helped or hurt. The same fine-tune lowered a Racket style score from
89.5% to 85.2%: more correct, less idiomatic. A follow-up finds fine-tuning "usually the best choice for
smaller LLMs" while in-context learning "becomes more and more effective" with size and very large
models may get worse when fine-tuned.

Functional languages fare worse than imperative ones in a way that matters here: models "frequently
generate non-idiomatic functional code that follows imperative patterns", with higher error rates in
Haskell and OCaml than in Scala or Java, and partial self-repair when given static-analysis feedback.
Across nine open code models and twelve languages, compile errors account for 63.25% of failed best
submissions.

**Lisp delimiters.** There is no quantitative study of delimiter errors for current models in any Lisp.
The evidence is mechanistic (balanced-parenthesis failures in models up to 7B), practitioner tooling
(an Emacs Lisp checker that reports the line of the mismatch, because its author found that models
cannot repair delimiters by counting them), and one small benchmark in which nine of ten 2026 models
solved ten Advent of Code parts in Clojure. Its author writes that "No model got stuck on S-expression
syntax", though one Qwen model hit "runtime exceptions, unmatched parens" while rewriting a solution.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Karmakar and Chatterjee, "AgentFloor", [arXiv:2605.00334](https://arxiv.org/abs/2605.00334) | 2026 | 16 open-weight models, 0.27B to 32B, 16,542 scored runs, six-tier ladder. Short-horizon structured tool use is within reach; long-horizon planning is where the gap is | B |
| 2 | Mehboob et al., "How Quantization Affects Coding Agents", [arXiv:2611.02368](https://arxiv.org/abs/2611.02368) | Nov 2026 | BF16 against 4-bit AWQ and GPTQ: "no statistically significant accuracy loss", but solve paths, tool use and failure modes shift. "Devstral rarely makes a valid executor call" | B |
| 3 | Cassano et al., "MultiPL-E", IEEE TSE 2023 (per the project's `CITATION.cff`, checked in vendored source), [arXiv:2208.08227](https://arxiv.org/abs/2208.08227); dataset [nuprl/MultiPL-E](https://huggingface.co/datasets/nuprl/MultiPL-E); Clojure PR [#136](https://github.com/nuprl/MultiPL-E/pull/136) | 2022-24 | 24 languages today including Clojure and Racket. StarCoder2-15B: 23.85 pass@1 on Clojure. Reported pitfalls when running Clojure: dependency download, timeouts, concurrent writes to `~/.clojure` | A / C |
| 4 | Cassano et al., "MultiPL-T", OOPSLA 2024, [arXiv:2308.09895](https://arxiv.org/abs/2308.09895) | 2024 | Numbers in the synthesis. 37,592 to 48,194 validated items per language. "Training longer on several low-resource languages is not only inefficient, but can actually hurt performance" | A |
| 5 | Giagnorio et al., "No Silver Bullet", [arXiv:2501.19085](https://arxiv.org/abs/2501.19085) | 2025 | Fine-tuning best for small models; in-context learning gains grow with size; "very large LLMs may deteriorate their performance on low-resource languages when fine-tuning is performed" | B |
| 6 | Giagnorio et al., "No Resource, No Benchmarks, No Problem?", [arXiv:2606.16827](https://arxiv.org/abs/2606.16827) | 2026 | Zero-shot pass@1 on McEval-Hard: 0% to 1% for no-resource languages, 27% to 84% low-resource, 59% to 89% high-resource. Further pre-training helps most but "harms their ability to follow instructions" when applied to instruction-tuned models | B |
| 7 | Lang et al., "Perish or Flourish?", [arXiv:2601.02060](https://arxiv.org/abs/2601.02060) | 2026 | Haskell, OCaml, Scala against Java. Higher error rates in the pure functional languages; imperative-style output; partial repair "when provided with static analysis feedback". No Lisp | B |
| 8 | Arefin, "Beyond Pass Rate", [arXiv:2606.08840](https://arxiv.org/abs/2606.08840) | 2026 | Nine open code models, 12 languages (not named in the abstract), 2,707 LeetCode problems, 325,343 jobs. Best mean correctness 23.64%. Compile errors account for "63.25% of non-accepted best submissions". Lint-clean and correct diverge | B |
| 9 | Mora et al., "SPEAC", [arXiv:2406.03636](https://arxiv.org/abs/2406.03636) | 2024 | For very-low-resource languages: generate in an intermediate language the model knows, repair with compiler techniques, compile to the target. More syntactically correct programs "without sacrificing semantic correctness" | B |
| 10 | Thomas, AoC 2025 in Clojure, [benjamin-thomas.github.io](https://benjamin-thomas.github.io/posts/aoc-2025-llm-benchmark-clojure) | Feb 2026 | 10 models (provider-hosted, judging by the per-run costs reported; none local), 10 puzzle parts each, standalone `clj` scripts, Pi harness. 9 of 10 completed all parts. The post says JVM start-up latency penalised models that did not plan how they ran their code. Qwen3-coder-next was ejected after three wrong answers; Qwen3.5-plus wrote an infinite loop that ran for over 16 minutes | C |
| 11 | kiyoka, agent-lisp-paren-aid, [zenn.dev](https://zenn.dev/kiyoka/articles/coding-agent-3) | 2025 | Emacs Lisp. Models miscount closing parentheses and cannot fix by counting. Tool re-indents and reports the first line whose indentation changes: "Error: line 8: There are extra 1 closing parentheses." No measurements | C |
| 12 | Joel et al., survey of low-resource and domain-specific code generation, [arXiv:2410.03981](https://arxiv.org/abs/2410.03981) | 2024 | 111 papers from over 27,000 screened; six families of improvement methods | B |

Also consulted:
McEval (40 languages, 16K samples; [arXiv:2406.07436](https://arxiv.org/abs/2406.07436));
an older result that error rates in structured output rise with length for small models
([arXiv:2404.05499](https://arxiv.org/abs/2404.05499));
Giagnorio et al. on quantising code models up to 34B (4-bit: "average memory footprint reduction of
70%" with no significant decrease in performance;
[arXiv:2503.07103](https://arxiv.org/abs/2503.07103)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Verify harness fit before measuring anything else.** Confirm the chat template, the tool-call
  parser and the reasoning format end to end with the served model, do not quantise the KV cache, and
  record sampling settings. A mismatch here looks exactly like a weak model.
- **Design for short horizons.** Small verifiable steps, an explicit turn budget, an explicit
  completion signal. This is where the class is competent.
- **Minimise output tokens.** On local hardware generation time dominates, so any interface that makes
  the model re-emit unchanged code costs minutes.
- **Put a compile-and-lint gate in front of everything.** In a 12-language study of open code models,
  63% of failed best submissions failed at compile time, which is the class of failure deterministic
  tools catch.

Suggestive:

- **Expect wrong APIs and imperative style more than delimiter chaos** from a 2026 35B model, but keep
  deterministic delimiter checking and repair: it is cheap, and the failure is total when it happens.
  Report mismatches by location, since asking a model to count does not work.
- **Try in-context help before fine-tuning for Clojure knowledge**: docstrings and arglists from the
  running system, short curated examples. It is cheap and reversible. The one comparative study finds
  in-context learning more effective as models grow and fine-tuning better for smaller ones, but its
  abstract does not say where the boundary lies, and a 3B-active MoE could fall on either side.
- **Run `humaneval-clj` and `mbpp-clj` as a baseline** to place the model against the one published
  Clojure number, and budget for JVM start-up in any harness.

Weak:

- Any specific expectation about how often this model unbalances delimiters. Unmeasured.

---

## 7. Fine-tuning and specialisation for coding agents

### Synthesis

**What data works.**

- *Edits and commits.* Commit-derived instruction data (CommitPack: 4 TB across 350 languages) and
  edit-instruction fine-tuning (EditCoder: +10.7% overall, +45.1% at 6.7B on CanItEdit) improve
  editing. Synthetic edit sequences (LintSeq) let 2.6B to 14B models "match or outperform baselines on
  pass@1". NextCoder adds a selective update rule to keep general ability.
- *Edit format as a trained skill.* A GRPO-trained Qwen3-8B editor went from 68.6% to 81.1% edit
  success; fine-tuning 7B models per format is how FuncDiff was shown to match full rewrite.
- *Agent trajectories from a teacher.* SWE-smith: 5,016 Claude 3.7 Sonnet trajectories take
  Qwen2.5-Coder-32B to 40.2% on SWE-bench Verified. SWE-Gym: up to +19 points absolute. Skywork-SWE:
  38.0% from about 8,000 trajectories with "no signs of saturation". SWE-Master: 61.4% for the same 32B
  base after SFT plus RL.
- *Cheaper trajectories.* SERA checks generated patches by line-level overlap instead of running
  tests, and reports parity with RL at 26x lower cost and with earlier synthetic data at 57x: a
  Qwen3-32B student reaches 49.5% at a 32K context for about $2,000 of compute.
- *Reinforcement learning on verifiable rewards.* DeepSWE: Qwen3-32B from 23% to 42.2% Pass@1 with RL
  alone on 4,500 tasks, six days on 64 H100s; starting from SFT on Claude trajectories gave no
  improvement. SWE-RL: 41.0% with a 70B model, and RL improved five out-of-domain tasks where an SFT
  baseline "leads to performance degradation on average". Agent-RLVR: 9.4% to 22.4%.
- *Our model class specifically.* Nemotron-Cascade 2 post-trains a 30B-A3B MoE with 125K agentic plus
  389K agentless samples (Pass@1 49.9 against 48.9 for agentic only) and reaches 50.2 on SWE-bench
  Verified in OpenHands.
- *Small data can be enough for a narrow gap.* STITCH reports a fine-tuned GLM-4.7 raising its ArkTS
  compilation pass rate to 61.31% (+43.34%) "with less than 1K training trajectories" after filtering
  trajectories for decision-critical steps. GLM-4.7 is a much larger model than the target here.

**Harness-specific adapters cut both ways.** An RL-trained LoRA (r = 32 on attention and expert
projections; 750 + 300 tasks; two B200 GPUs) took Qwen3.8-27B in the Pi harness from 39.2% to 64.7% on
SWE-bench Pro hard-51 and cut median turns from 59 to 23, with the checkpoint chosen partly on the
test tasks and n = 51. The same base model with thinking at maximum effort scores 74.5%, so the
adapter bought efficiency (about a fifth of the generated tokens), not capability.

An independent QLoRA SFT of Qwen3.6-27B on about 1,000 to 1,600 distilled trajectories went the other
way: in Pi the base scored 42.70% on Terminal-Bench 2.0, version 1 scored 28.09% with tool-call
failures, refusals and reasoning loops, and version 2 scored 40.45%; in OpenHands version 1 gained
about 10 points and version 2 lost about 1. These are single runs with unequal timeouts and, in
OpenHands, an FP8 base against Q4 fine-tunes.

An ICML 2026 workshop study on ALFWorld (household tasks, not code) offers an explanation: the harness
present during post-training shapes robustness, and "a harness applied only after training recovers
little of the benefit of training with it in place".

**LoRA for mixture-of-experts.** Unsloth supports LoRA on MoE models, leaves router training off by
default (it calls tuning the router "not a good idea"), and advises against 4-bit QLoRA for MoE
because bitsandbytes does not support it; Qwen3-30B-A3B with 16-bit LoRA needs 63 GB. An October 2026
study finds adapting expert weights gives the best downstream result with competitive retention.
MoE-Sieve finds that tuning only the 25% most routed experts per layer stays within one point of full
LoRA with 70% to 73% fewer trainable parameters and up to 50% less training time.

**Risks.** LoRA "substantially underperforms full finetuning" on code in standard settings but forgets
less. Function-calling models overfit to naming conventions (Hammer). Fine-tuning improved Racket
correctness while lowering its style score.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Yang et al., "SWE-smith", NeurIPS 2025, [arXiv:2504.21798](https://arxiv.org/abs/2504.21798) | 2025 | 50k task instances from 128 repositories; "5,016 expert trajectories with Claude 3.7 Sonnet"; the resulting SWE-agent-LM-32B (Qwen2.5-Coder-32B base) resolves 40.2% of SWE-bench Verified | A |
| 2 | Luo et al., "DeepSWE", [together.ai/blog/deepswe](https://www.together.ai/blog/deepswe) | 2025 | Numbers in the synthesis. 59% with best-of-16 selection. Masking trajectories that hit the context, step or time limit prevented or delayed reward collapse. RL in non-thinking mode brought only limited improvement | B |
| 3 | Shen et al., "SERA" (Allen Institute for AI), reported as ICML 2026†, [arXiv:2601.20789](https://arxiv.org/abs/2601.20789) | 2026 | "26x cheaper than reinforcement learning"; 57x cheaper than earlier synthetic data; over 200,000 trajectories released. SERA-32B (Qwen3-32B base, GLM-4.6 teacher): 49.5% ±1.9 at 32K context and 54.2% ±1.4 at 64K on SWE-bench Verified, for "40 GPU days ($2,000)". Specialising to one repository matched the teacher on Django and Sympy and fell short on Sphinx | B |
| 4 | Yang et al., "Nemotron-Cascade 2", [arXiv:2603.19220](https://arxiv.org/abs/2603.19220) | 2026 | 30B MoE, 3B active. SFT data mix above; teacher Qwen3-Coder-480B; three harnesses in the data. Execution-free RL with a reward model added 1.0 to 2.4 points. Tool calls in `<tool_call>` tags | B |
| 5 | Ye et al., "STITCH", [arXiv:2604.00824](https://arxiv.org/abs/2604.00824) | 2026 | Fewer, filtered trajectories: up to 63.16% relative gain on SWE-bench Verified; GLM-4.7-STITCH ArkTS compile pass 61.31% (+43.34%) with under 1K trajectories; MiniMax-M2.5-STITCH 43.75% (+16.67%) on Multi-SWE-bench Java. Vendor team, large base models | B |
| 6 | harness-hub, Qwen3.8-27B pi-adapted, [model card](https://huggingface.co/harness-hub/Qwen3.8-27B-pi-adapted) | Nov 2026 | AsyncGRPO; LoRA r = 32, alpha 64 on q, k, v, o, gate, up, down; reward is verifier score plus a 0.1-weight tool-efficiency bonus. Thinking off: 39.2% to 64.7% (SWE-bench Pro hard-51) and 39.5% to 55.8% (Terminal-Bench 2.1). Median generated tokens per solved task 9.6k to 6.9k. The base model with thinking at maximum effort scores 74.5% on the same 51 tasks, ten points above the adapter, at about five times the generated tokens (46.7k against 8.8k). Checkpoint picked partly on these benchmarks; run stopped at step 191 of 1,000 | B (self-reported) |
| 7 | Kim, QLoRA SFT of Qwen3.6-27B across harnesses, [huggingface.co/blog/bytkim](https://huggingface.co/blog/bytkim/qwen36-27b-reasoning) | Jun 2026 | Terminal-Bench 2.0, 89 tasks, passes out of 89. Pi: base 38, v1 25, v2 36. OpenHands: base (FP8) 22, v1 31, v2 21. Single runs; base ran with a 3-hour timeout and v2 with 1 hour; training data private | C |
| 8 | Kim et al., "The Interplay of Harness Design and Post-Training in LLM Agents", ICML 2026 workshop (RLxF), [icml.cc](https://icml.cc/virtual/2026/78142) | 2026 | Benchmark built on ALFWorld (household tasks, not code); no numbers in the abstract. Harness during training "reshapes both in-distribution success and out-of-distribution robustness". For the smaller model a harness is "a prerequisite for post-training to take effect at all" | B |
| 9 | Unsloth, "Faster MoE training", [unsloth.ai/docs/basics/faster-moe](https://unsloth.ai/docs/basics/faster-moe); Manzoni, "MoE-Sieve", [arXiv:2603.24044](https://arxiv.org/abs/2603.24044); Li et al., PEFT for MoE, [arXiv:2610.26370](https://arxiv.org/abs/2610.26370) | 2026 | Numbers in the synthesis. Unsloth's examples target `q_proj`, `k_proj`, `v_proj`, `o_proj`, `gate_up_proj`, `down_proj`. No guidance yet for the Qwen4 architecture | B |
| 10 | Biderman et al., "LoRA Learns Less and Forgets Less", TMLR 2024, [arXiv:2405.09673](https://arxiv.org/abs/2405.09673) | 2024 | In code and maths LoRA "substantially underperforms full finetuning" but keeps more base ability; full fine-tuning learns updates of rank "10-100X greater than typical LoRA configurations" | A |
| 11 | Wei et al., "SWE-RL", NeurIPS 2025, [arXiv:2502.18449](https://arxiv.org/abs/2502.18449) | 2025 | 41.0% on SWE-bench Verified; RL transfers to five out-of-domain tasks where SFT degrades | A |
| 12 | Cassano et al., "MultiPL-T" (section 6) | 2024 | The only validated recipe for a Lisp-family language: translate, test, filter, fine-tune. Correctness up, idiomatic style slightly down | A |

Also consulted:
OctoPack and CommitPack ([arXiv:2308.07124](https://arxiv.org/abs/2308.07124));
NextCoder ([arXiv:2503.03656](https://arxiv.org/abs/2503.03656));
LintSeq ([arXiv:2410.02749](https://arxiv.org/abs/2410.02749));
SWE-Gym ([arXiv:2412.21139](https://arxiv.org/abs/2412.21139));
R2E-Gym (over 8.7K tasks; 34.4% Pass@1, 51% with hybrid verifiers;
[arXiv:2504.07164](https://arxiv.org/abs/2504.07164));
Skywork-SWE ([arXiv:2506.19290](https://arxiv.org/abs/2506.19290));
Agent-RLVR ([arXiv:2506.11425](https://arxiv.org/abs/2506.11425));
SWE-Master ([arXiv:2602.03411](https://arxiv.org/abs/2602.03411));
Devstral ([arXiv:2509.25193](https://arxiv.org/abs/2509.25193));
Hammer ([arXiv:2410.04587](https://arxiv.org/abs/2410.04587));
ESFT, the origin of expert-selective tuning ([arXiv:2407.01906](https://arxiv.org/abs/2407.01906));
NVIDIA's open trajectory sets for specific harnesses, including one for OpenCode
([Nemotron-SFT-OpenCode-v1](https://huggingface.co/datasets/nvidia/Nemotron-SFT-OpenCode-v1));
next-edit work: CoEdPilot (edit location 70.8% to 85.3%;
[arXiv:2408.01733](https://arxiv.org/abs/2408.01733)) and Cursor's online RL for Tab (21% fewer
suggestions, 28% higher accept rate; [cursor.com/blog/tab-rl](https://cursor.com/blog/tab-rl)).

### Design implications for a Clojure agent toolkit

Well supported:

- **Filter training trajectories by a deterministic check** (tests, or at least patch overlap with a
  verified solution), and drop truncated and timed-out ones. Every pipeline above that reports gains
  does some form of this.
- **For Clojure language competence, the validated recipe is translate-and-test**, not more raw
  Clojure. Re-measure idiomatic quality afterwards, because the same recipe lowered style scores in
  Racket.

Suggestive:

- **Fine-tune last.** Freeze the tool schemas, prompts and execution policy first, then generate
  training data inside that harness. The evidence that adapters are harness-specific is thin but
  points one way: two adapters with opposite outcomes across harnesses, and a workshop study outside
  code. One vendor paper (Nemotron-Cascade 2) reports the opposite for repair skill, which carried
  across two scaffolds. The practical reason holds either way: trajectories generated in a harness
  that later changes have to be regenerated.
- **The most promising target is efficiency in our own harness, not general ability.** The one
  RL-trained adapter cut turns by about 60% with about 1,000 tasks, and thinking mode still beat it on
  accuracy. It is also the result most exposed to selection bias, so reproduce before believing.
- **A narrow skill may need little data.** STITCH reports gains from under 1,000 filtered trajectories,
  on a large base model. SWE-Edit trained an 8B editor to 12.5 points more edit success; the size of
  its training set is not in what I read. Edit reliability and tool-call fluency are narrow skills.
- **RL with a verifier reward transfers better than SFT on teacher traces** in the one peer-reviewed
  comparison, which used a 70B model and large compute. The only small-compute example, the pi adapter
  on two GPUs, is self-reported.
- **MoE recipe:** 16-bit LoRA, router frozen, adapters on attention and expert projections, optionally
  only the most-routed experts. Budget about 63 GB for a 30B-A3B. Whether this applies unchanged to an
  architecture with a separate n-gram embedding table and multi-token-prediction head is unknown.

Weak:

- SFT on about a thousand teacher trajectories to teach a harness. The one public attempt regressed in
  the harness where the base model was strongest and helped in another, on single runs.

---

## 8. Evaluating code quality and idiomaticity beyond tests

### Synthesis

**Passing tests overstates quality by a wide margin.** METR had four maintainers of three SWE-bench
repositories review, blind, 296 agent-written PRs that had passed the automated grader. Its headline is
that "roughly half of test-passing SWE-bench Verified PRs" would not be merged; scored by maintainer
decisions, models sat 24.2 points below their grader scores after normalising to the 68% merge rate of
the original human patches. Across successive Claude models the remaining rejections moved toward
code quality alone, and the authors stress that agents had one attempt with no chance to respond to
review. Separately, 7.8% of SWE-bench patches counted as resolved fail the developers' own tests and
29.6% behave differently from the reference.

**Agent-written code degrades as it is extended.** In SlopCodeBench (36 problems, 196 checkpoints, 15
agents) no agent solved any problem end to end, structural erosion rose in 77% of trajectories and
verbosity in 75.5%, and agent code was 2.3x more verbose and 2.0x more eroded than 473 human
repositories. Quality instructions reduced initial verbosity and erosion "by up to a third" without
changing the rate of decay. In the field, Cursor adoption brought a "large, but transient" velocity
gain and a "substantial and persistent increase in static analysis warnings and code complexity".
Functional scores do not predict static quality (4,442 Java tasks, five models).

**Deterministic quality feedback in the loop works.** Static-analysis feedback over ten iterations cut
security issues from over 40% to 13%, readability violations from over 80% to 11% and reliability
warnings from over 50% to 11%. Complexity-metric feedback "significantly reduces erosion … without
affecting held-out correctness". Lint-clean and correct are different properties, so this complements
tests and does not replace them.

**Model judges are usable with controls and unreliable without.** The best of 13 judges "underperform
human annotators by 12-23%", and in chat-based coding they favour longer explanations where humans
prefer shorter. Pairwise beats pointwise, thinking models beat non-thinking, and simply swapping the
order of the two candidates "can substantially impact accuracy". Judge verdicts are "highly sensitive
to prompt biases even when the underlying code snippet is unchanged", enough to change model rankings.
In a TSE study of eight judges, models of "tens of billions parameters" were unable to cope with
judging tasks and even the best judge "frequently misjudges" correctness. Human preference rankings
differ from benchmark rankings (11k pairwise votes).

**Idiomaticity has almost no dedicated measurement.** The closest precedents are a 15-point Racket
style rubric (MultiPL-T; it includes a deduction for dangling parentheses, and the fine-tuned model
more often used nested `if` and iteration where recursion was available), the finding that models
write imperative-shaped functional code, and CanItEdit's ExcessCode metric for unnecessary changes.
Nothing exists for Clojure.

### Sources

| # | Citation | Year | Key numbers | Ev. |
|---|---|---|---|---|
| 1 | Whitfill et al. (METR), "Many SWE-bench-Passing PRs Would Not Be Merged into Main", [metr.org](https://metr.org/notes/2026-03-10-many-swe-bench-passing-prs-would-not-be-merged-into-main/) | Mar 2026 | 4 maintainers, 3 of the 12 SWE-bench Verified repositories, 296 grader-passing agent PRs (an appendix table gives N = 329) and 47 human patches, five models from Claude 3.5 Sonnet to Claude 4.5 Sonnet and GPT-5. Gap 24.2 points (SE 2.7) normalised, 34.9 unnormalised. Human baseline merge rate 68%. One attempt, one harness, no CI, no iteration; self-described as an unpolished research note | B |
| 2 | Orlanski et al., "SlopCodeBench", NeurIPS 2026 ([poster](https://neurips.cc/virtual/2026/poster/138903)), [arXiv:2603.24755](https://arxiv.org/abs/2603.24755) | 2026 | Numbers in the synthesis. Best agent passes 14.8% of checkpoints | A |
| 3 | Chapados et al., "Metrics-in-the-Loop", [arXiv:2611.23817](https://arxiv.org/abs/2611.23817) | Nov 2026 | Three long-horizon benchmarks, four models: complexity feedback reduces erosion with held-out correctness unaffected. Abstract gives no effect sizes | B |
| 4 | Blyth et al., "Static Analysis as a Feedback Loop", [arXiv:2508.14419](https://arxiv.org/abs/2508.14419) | 2025 | GPT-4o, PythonSecurityEval, ten iterations; reductions in the synthesis | B |
| 5 | Mittal et al., "Comparing Developer and LLM Biases in Code Evaluation" (TRACE), [arXiv:2603.24586](https://arxiv.org/abs/2603.24586) | 2026 | 13 judges; best trail humans by 12% to 23%; 35 significant sources of misalignment, most mapping to standard code-quality criteria | B |
| 6 | Jiang et al., "CodeJudgeBench", [arXiv:2507.10535](https://arxiv.org/abs/2507.10535) | 2025 | 26 judges on generation, repair and test-generation. Thinking above non-thinking; pairwise above pointwise; order sensitivity; keeping comments and reasoning in the judged response helps | B |
| 7 | Zhao et al., "Bias in the Loop", [arXiv:2604.16790](https://arxiv.org/abs/2604.16790) | 2026 | "Repeated evaluations of the same case can disagree"; prompt-induced bias can "alter relative model rankings" | B |
| 8 | Crupi et al., "On the Effectiveness of LLM-as-a-judge for Code Generation and Summarization", IEEE TSE, [arXiv:2507.16587](https://arxiv.org/abs/2507.16587) | 2025 | Eight judges on 1,405 Java and 1,281 Python functions. Best judge "frequently misjudges"; smaller models "not being able to cope with judging tasks" | A |
| 9 | Wang et al., "Are 'Solved Issues' in SWE-bench Really Solved Correctly?", [arXiv:2503.15223](https://arxiv.org/abs/2503.15223) | 2025 | 7.8% of accepted patches fail developer tests; 29.6% differ behaviourally; resolution rates inflated by 6.2 points | B |
| 10 | Sabra et al. (Sonar), quality of AI-generated code, [arXiv:2508.14727](https://arxiv.org/abs/2508.14727) | 2025 | 4,442 Java assignments, five models, SonarQube: "functional benchmark performance score is not a good indicator of overall code quality and security" | B |
| 11 | He et al., "Speed at the Cost of Quality", [arXiv:2511.04427](https://arxiv.org/abs/2511.04427) | 2025 | Difference-in-differences on open-source projects adopting Cursor: transient velocity gain, persistent rise in warnings and complexity | B |
| 12 | Chi et al., "Copilot Arena", [arXiv:2502.09328](https://arxiv.org/abs/2502.09328) | 2025 | Over 11k pairwise judgements from real use; "model rankings from Copilot Arena differ from those of existing evaluations" | B |

Also consulted:
Liu et al. on ChatGPT code quality (1,930 of 4,066 programs with maintainability issues; feedback
improved quality "by more than 20%"; [arXiv:2307.12596](https://arxiv.org/abs/2307.12596));
Ahmed et al. on replacing human annotation (model-to-model agreement predicts whether a task suits
model judges; [arXiv:2408.05534](https://arxiv.org/abs/2408.05534));
CodeAlignBench on following developer-preferred constraints and follow-up refinement instructions
([arXiv:2510.27565](https://arxiv.org/abs/2510.27565));
"Edit, But Verify" on tests that miss out-of-scope changes (section 1).

### Design implications for a Clojure agent toolkit

Well supported:

- **Never report test pass rate alone.** Pair it with static measures taken on the same output:
  clj-kondo findings, idiom-lint findings, size and nesting, and diff size relative to a reference
  change (an ExcessCode equivalent).
- **Put lint and complexity feedback inside the agent loop**, not only in the evaluation. Prompt
  guidance lowered the starting level of verbosity and erosion but not the rate of decay; tool feedback
  is the intervention reported to reduce both static-analysis issues and erosion over repeated
  iterations. The erosion result is abstract-level, with no effect sizes.
- **Do not use the local model as a judge.** Use a strong reasoning model, pairwise, both orders,
  fixed prompt, repeated, and report disagreement.
- **Calibrate the judge against human Clojure reviewers on a sample** before trusting it, and expect a
  bias toward longer answers, which runs against Clojure norms.
- **Measure quality across successive extensions of the same code**, not only single tasks, since decay
  appears with iteration.

Suggestive:

- A short written rubric for Clojure idiom, scored by humans on a sample, following the Racket
  precedent, is likely the most defensible idiomaticity measure available.
- An idiom instruction in the prompt may lower non-idiomatic output at the start of a session. If
  SlopCodeBench's pattern carries over, it will not hold over a long session without tool feedback.

Weak:

- Using lint cleanliness as a proxy for idiomatic quality. It measures a different thing.

---

## 9. The ten most actionable, best-supported findings

Ranked by strength of evidence multiplied by how directly the finding turns into a design decision.
"Ev." here is the grade of the strongest sources that support the finding directly; none of them
measured Clojure or the target model, so every row is still a hypothesis to test locally.

| Rank | Finding | Main evidence | Ev. |
|---|---|---|---|
| 1 | **Validate every edit deterministically and return short, located diagnostics; stop automatic repair after two or three rounds.** Syntax and name errors repair at high rates this way; logic errors repair less than half the time, and later rounds add little | SWE-agent lint ablation (18.0 against 15.0); compiler access raises compilation success 5.3 to 79.4 points across 16 models; FeedbackEval and two repair-loop studies on saturation; checker feedback 39% to 84% | A |
| 2 | **Edit whole small syntactic units addressed by name. Never line numbers or hunk arithmetic. Keep exact-match replace as the fallback.** | Aider `whole` against `diff` for weak models (99.6% against 71.6% well-formed); FuncDiff matches full rewrite; line-numbered diffs 37.66 against 57.07; CODESTRUCT; Diff-XYZ | A |
| 3 | **Keep working context small: outline first, forms by name, windows of about 100 lines, mask old tool output.** | SWE-agent viewer ablation (12.7 whole file against 18.0); Context Rot and NoLiMa; successful runs under 20k to 30k tokens; 7% at 64k for a 30B-A3B model; observation masking halves cost | A |
| 4 | **Use few tools with flat schemas, at least one required argument each, in the model's native tool-call format, and hold the malformed-call policy fixed.** | Required-argument fix (93% to 0% violations, 7/40 to 29/40); tool search and RAG-MCP accuracy gains; Aider code-in-JSON; gpt-oss native-format reproduction | B |
| 5 | **Do not grammar-constrain reasoning or code bodies by default. Constrain only the call envelope, after free reasoning, and validate then retry.** | Constraint Tax (accuracy 19.7% to 11.0% at 100% validity); CRANE; incomplete constrainer up to -81%; PDDL (98% semantically wrong under grammar). Counter-evidence limited to sub-4B models on short commands | A / B |
| 6 | **Measure efficiency, not only success: tokens, turns and failed calls per solved task.** Interface choices move these by large factors while pass rate moves a few points | Scaffold Effect (40x tokens, 0 to 8 points); CODESTRUCT (17% to 38% fewer input tokens at roughly equal accuracy for its two small open models); pi adapter (59 to 23 turns) | B |
| 7 | **Start retrieval with exact search plus static analysis and inline structural hints. Add embeddings only if a measured gap remains.** | Embeddings vs. Grep (identifier-aware BM25 matches dense retrieval); Agent Retrieval Bench (repo map best under an 8K budget); ISSTA 2026 structure tags (+3.4 points Pass@1 on medium-scale repositories, variance halved); LSP study (models default to grep for localisation). Counter-evidence: embedding models lead on MRR and Recall@20 in Agent Retrieval Bench; Cursor's vendor result | B |
| 8 | **Evaluate beyond tests, and put lint and complexity feedback in the loop.** About half of test-passing patches would not be merged by maintainers as submitted; agent code erodes with iteration; model judges need pairwise, order-swapped, human-calibrated use | METR; SlopCodeBench; Metrics-in-the-Loop; TRACE; CodeJudgeBench | A / B |
| 9 | **Keep instruction files and skills short, focused and human-written, and test each one.** Model-written skills score below no skills; context files add cost without generally raising success; the effect of curated skills on coding tasks ranges from none to about 12 points | SkillsBench (self-generated skills -8.1 to -11.5 points; compact +19.0 against comprehensive +0.7; software engineering +11.6); ETH AGENTS.md study (+20% cost); SWE-Skills-Bench (92 of 98 no significant effect). Conflicting: one study finds runtime savings | B |
| 10 | **Fine-tune last, inside the final harness, for a narrow measurable skill. For an MoE use 16-bit LoRA with the router frozen.** | Opposite outcomes of two harness-specific adapters; SWE-Edit's trained 8B editor (+12.5 points edit success) and STITCH's result from under 1K trajectories; MoE PEFT studies; an ICML 2026 workshop study of harness and post-training (not on code) | B |

Worth knowing, not in the top ten: code wrapped in JSON lowers code quality (Aider 2024, four models,
never replicated on current models); four-bit quantisation preserves accuracy but changes agent
behaviour; sample-and-verify lets a small model trade time for accuracy; a checkpoint after each
validated edit recovers patches that agents otherwise overwrite.

---

## 10. Open questions the literature does not answer

These need measurement in this project. They are ordered by how much a design decision depends on them.

1. **Edit interfaces for s-expression code.** Every edit-format result is on Python, JS/TS, Java or
   Rust. Does replacing a top-level form by name beat exact-match replace for Clojure on this model,
   in success, failed edits and tokens? What about edits inside a long form?
2. **Delimiter error rates.** How often does a 2026 35B-A3B model at 4-bit unbalance delimiters, as a
   function of form length and nesting depth? No number exists for any current model in any Lisp.
3. **Automatic delimiter repair.** How often does parinfer-style repair restore the intended structure,
   and how often does it silently produce valid code with different meaning? Unstudied.
4. **Grammar constraints for Clojure.** Does a balance-only or full reader grammar help or hurt this
   model, particularly when code sits inside a JSON string argument? The only s-expression evidence is
   PDDL on a 32B dense model: valid syntax, wrong semantics, and no unconstrained baseline reported.
5. **How code should travel in a tool call for this model under llama.cpp.** JSON string, XML-style
   parameter, or fenced block outside the call. The only controlled data is from 2024 on other models.
6. **REPL in the loop.** No controlled comparison exists of a persistent-REPL agent against a
   file-and-test loop, for any Lisp. Effects of stale REPL state on agents are unmeasured.
7. **Structure-aware tools for this model class.** CODESTRUCT's two small open models saved input
   tokens on SWE-bench Verified without gaining accuracy, and one of them used more tokens on the
   paper's second benchmark. An MoE with 3B active parameters, working in a dynamic language that is
   resolved by static analysis instead of a type system, is untested.
8. **Deterministic refactoring operations as tools** (rename, add require, move). The LSP study
   measured navigation queries, not refactorings executed by the tool. No evidence either way.
9. **Tool count and description length in the 5 to 20 tool range for local models.** Published
   tool-overload results concern frontier models or catalogues of hundreds.
10. **EDN as a tool-output format.** No study includes EDN. Token cost under the Qwen tokenizer and
    comprehension accuracy against JSON and plain text are unknown.
11. **Thinking mode in a local agent loop.** How thinking on, off, or preserved across turns affects
    tool-call validity, turn count and KV-cache reuse for this model. Vendor guidance only.
12. **Clojure baselines.** No published MultiPL-E Clojure score for any current model, no Clojure
    agentic benchmark, no Clojure fine-tuning dataset or result.
13. **Idiomatic Clojure measurement.** No rubric, no validated judge, no evidence on whether idiom
    lints track expert preference.
14. **Interactions.** Studies test one intervention at a time. Whether validation, structural edits,
    context masking and retrieval hints add up, overlap or interfere is unknown.
15. **Adapters for the Qwen4 architecture.** Published MoE LoRA guidance covers Qwen3-30B-A3B. Whether
    it carries over to a model with an n-gram embedding table and a multi-token-prediction head, and
    whether such an adapter can be served through GGUF, is undocumented.
16. **Quantisation and this model's agent behaviour.** The one agent study covers dense 7B to 32B
    models. Vendor data for this model shows a function-calling score that is flat between the 8-bit
    and 4-bit files and clearly lower only at 1-bit, which says nothing about multi-turn behaviour.

---

## Appendix A. Verification record, unverified claims and conflicts

### A.1 What the second pass checked

| Check | Result |
|---|---|
| Cited URLs against pages actually retrieved | 193 distinct URLs cited. All were retrieved; one through a redirect and several through a mirror (A.3) |
| Every figure in sections 0 to 10, except one- and two-digit integers, against retrieved text | All appear in the text of a retrieved page or a local source; none rests on a search summary alone. A few differences and ratios are my arithmetic on reported figures (for example Kiro's 34% reduction in LLM calls and the one-fifth token ratio for the pi adapter) |
| Passages in quotation marks | 178 match a passage the page reader returned inside quotation marks. The rest are titles of works or labels |
| Venue of every grade-A source | Confirmed on the arXiv page, the venue's page or the project's citation file. Six sources were regraded from A to B: Diff-XYZ, SPEAC and the Joel et al. survey (no venue stated), The Complexity Trap and the harness and post-training study (workshop papers), SERA (venue not confirmed) |
| Each source row and synthesis claim against the stored extraction of its page | Done for every section; the corrections are in A.2 |

One- and two-digit integers (such as 14 of 16 models, or 44 of 125 runs) were checked by reading, not by
script.

### A.2 Corrections made by that pass

This file was first written at about 09:20 UTC on the research date and corrected over the next half
hour. Anyone who read the first version should note these changes of substance:

- **SkillsBench.** The software-engineering gain is +11.6 points in the current version of the paper,
  not +4.5, and self-generated skills score 8.1 to 11.5 points below no skills. The earlier figures came
  from a search summary of the paper's first version.
- **CODESTRUCT.** Two small open models, not three; their input-token savings are 17.5% and 38.3%; and
  one of them used more tokens on the paper's second benchmark.
- **NVIDIA bash study.** Gains at 3B to 4B are +1 to +10 points, not +1 to +4. Its constrained arm
  generates under the grammar first and falls back to unconstrained generation on a parse error; the
  first version described the reverse order.
- **The Constraint Tax.** The 15,000-generation suite covers 0.5B to 1.7B models, with a separate 3B
  check. Accuracy counted only on valid outputs barely changed.
- **Compiler access (Kjellberg et al.).** The 75% and 87% error reductions hold on the tasks where the
  agent beat its baseline, not across the board.
- **Agent Retrieval Bench.** Embedding models lead on MRR and Recall@20; the first version reported
  only the repo-map result.
- **Language-server study.** Models did use the language server about half the time on reference
  tasks; the first version said they did not reach for semantic tools.
- **pi adapter.** The base model with maximum thinking scores 74.5%, above the adapter's 64.7%.
- **Harness and post-training study.** It is a workshop paper on ALFWorld, not a main-conference paper.
- **METR.** The synthesis now states the sample, the headline in the authors' words and the one-attempt
  caveat.
- **Quotation marks.** About a dozen phrases that were the page reader's paraphrase had been shown as
  quotations. The marks were removed or the source's own words substituted.

### A.3 Sources read through a redirect or mirror

- "The Harness Problem": blog.can.ac redirects to stencil.so, where it was read.
- Chroma's "Context Rot": research.trychroma.com redirects to trychroma.com/research/context-rot.
- llama.cpp documentation: read from raw.githubusercontent.com, master branch on the research date.
- Seven arXiv papers were first read on alphaxiv.org or huggingface.co/papers because those pages
  carry the body text: 2603.24631, 2604.10508, 2605.26128, 2606.16827, 2607.05197, 2607.10569 and
  2611.29162. For each, the arXiv abstract page was read afterwards and agrees on title, authors and
  the abstract-level findings. Body-level numbers for these seven (for example the per-model figures
  for The Constraint Tax and the pass@1 ranges for no-resource languages) rest on the mirror.

### A.4 Claims still unverified

The one † in the text, and claims seen only in search summaries that I chose not to use.

| Claim | Status | To settle |
|---|---|---|
| SERA was published at ICML 2026 | A search summary says so; the arXiv page and the project README name no venue | Check the ICML 2026 proceedings |
| Morph fast-apply accuracy | Shown only in vendor charts from an in-house benchmark; not used above | Independent benchmark |
| HumanMCP: about 10% lower hit rate from 10 to 100 tools | Search summary; not in the abstract, so not used above | Read the paper body |
| "From Docs to Descriptions": description smells shift tool selection by +11.6% and +8.8% | Search summary; not used above | Read the paper |
| CodeAlignBench: about 87% judge-human agreement | Search summary; not in the abstract, so not used above | Read the paper |
| Devstral Small 2 at 68.0% on SWE-bench Verified | Vendor claim seen only in search results; not used above | Vendor post |
| A claimed 68% vendor against 56.4% third-party gap for Devstral Small 2, and 62.4% against 26% for gpt-oss-120b | A search summary attributed these to arXiv:2604.00362, whose abstract does not contain them. Not used above | Find the actual source |
| CliffCompaction threshold results; CompactionBench session statistics | Search summaries; only the abstract-level cost claim is used above | Read the papers |

### A.5 Extraction caveats

- **The Harness Problem.** The per-model table as extracted does not agree with numbers quoted in the
  post's prose (for example a +64.6 point delta against a stated 6.7% to 68.3%). I used only the prose
  figures and the 14-of-16 and 12-of-16 counts.
- **SWE-agent failed edits.** On the paper's HTML page the reader dropped the leading digit of numbers
  written with a thousands separator: it returned 286 of 294 for a result the same table gives as
  12.47%, which is 286 of 2,294. Its failed-edit line (185 of 294, 51.7%, 11 or more failed edits) is
  therefore read as 1,185 of 2,294 trajectories with one or more failed edits, the only reading that
  yields 51.7%. The text above uses only the percentage.
- **METR sample size.** The note gives 296 reviewed agent PRs in its description and N = 329 in an
  appendix table; I could not reconcile the two from the page.
- **llama.cpp lazy grammars.** I could not find `grammar_lazy` or grammar-trigger options in the
  server README sections I was able to read. How tool-call grammars are triggered should be checked
  against the build actually in use.
- **Qwen4 benchmark names** (DeepSWE v1.1, Terminal Bench 4.1) come from one vendor documentation page
  and could not be cross-checked.
- **Abstract-only reads.** Of the 138 arXiv papers cited, 23 were read at body level (HTML page or
  mirror) and 115 from the abstract page only. For those 115, sample sizes, model lists and caveats
  that live in the body are missing unless a row states them, and an abstract reports a paper's best
  case.

### A.6 Where sources disagree

A local measurement is the only resolution for each of these.

| Question | One side | Other side |
|---|---|---|
| Does structured output hurt reasoning? | Tam et al. 2024; Constraint Tax 2026 (0.5B to 3B models) | dottxt rerun with matched prompts; NVIDIA bash (small models gain, less with size) |
| Do embeddings beat grep for code? | Cursor: +12.5% offline accuracy; Agent Retrieval Bench: embedding models best on MRR and Recall@20 | Embeddings vs. Grep: identifier-aware BM25 matches dense retrieval; Agent Retrieval Bench: repo map best under an 8K budget |
| Do agents use and benefit from a language server? | LSP study: used about half the time on reference tasks, with better precision | Same study: ignored for localisation, more tokens, fails renames that grep solves |
| Do repository instruction files help? | Lulla et al.: -28.64% runtime | ETH: no general success gain, over 20% more cost |
| Do skills help coding agents? | SkillsBench: +16.6 points overall, +11.6 in software engineering | SWE-Skills-Bench: 92 of 98 skills no significant effect (76.6% to 76.9%) |
| Does a harness-specific adapter help? | pi-adapted LoRA (RL, Qwen3.8-27B): 39.2% to 64.7% in Pi, turns 59 to 23 | Kim's QLoRA SFT (Qwen3.6-27B): 42.70% to 28.09% in Pi for version 1, 40.45% for version 2; version 1 gained in OpenHands |
| Do structure-aware edit tools help small models? | GPT-5-nano +20.8 points | Qwen3-8B -0.2, Qwen3-32B +1.2 points |
| Do hash-anchored line edits beat replace? | Bölük: yes for 12 of 16 models | nwyin: no clear winner |
| Does extra thinking or an adapter buy more on the same model? | pi adapter, thinking off: 64.7% at about a fifth of the tokens | Base model, maximum thinking: 74.5% |
