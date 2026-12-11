## 7.3 Inference settings: thinking, sampling, context

The brief lists sixteen inference settings to examine (§17). The key gives access to requests only, so the settings fall into three groups: varied in an experiment, measured once, and out of reach.

| Setting | What was done | Where |
|---|---|---|
| Reasoning settings | varied: off / low / high (default), single shot and agentic, with and without tooling | E01, E09, E16 below |
| Temperature, top-p, top-k, presence penalty | varied with thinking off (the case where the server's defaults differ from the model card) | E19, E09c below |
| Context length, "effective" context | probed by adding up to the whole project to a one-request edit task | E20 below |
| Few-shot examples, prompt content | varied for idiom (skill text, examples) | 7.5 |
| Native function calling, tool-call parsing | measured: 3,040 tool calls in the three agentic experiments on the standalone tasks (168 runs), none malformed, none emitted as text; six calls refused by the harness, all for a file path outside the project | section 4 |
| Maximum output tokens | measured: limit 16,384 per response as in the supplied configuration; none of the 2,703 responses in those runs was cut off; the longest was 8,645 tokens | — |
| Prefix caching | measured: works per conversation, survives a few interleaved conversations, is switched off by `seed`, and is lost when too many conversations share the single slot | section 2, appendix on method |
| Structured output, grammar-constrained decoding | measured once: JSON schema and GBNF grammars are accepted; with thinking on, the grammar is applied to the thinking block and the visible answer stays empty, so constrained output needs thinking off. Not used further: tool calls were already well-formed without it | section 2 |
| Stop conditions | not varied; every agent turn ends in tool calls or a final answer | — |
| Prompt template | fixed by the server (Qwen chat template; the effort setting is written into the first system block by the template) | section 2 |
| Quantization alternatives, context size, parallel slots, speculative decoding | **out of reach**: one model file (a 3-bit dynamic quantization) is loaded with one slot; changing any of it needs the management interface, which the key does not open | section 12 |

### Thinking, single shot (E01)

161 HumanEval problems in Clojure (MultiPL-E, with 71 unreadable prompts repaired), one request each, no tools, hidden tests in a fresh JVM.

| Effort | Pass | 95% interval | Output tokens per problem | of which thinking | Unreadable code |
|---|---|---|---|---|---|
| none (thinking off) | 100 / 161 = 62.1% | 54–69 | 250 | 0 | 11 |
| low | 129 / 161 = 80.1% | 73–86 | 584 | 347 | 1 |
| high (server default) | 133 / 161 = 82.6% | 76–88 | 942 | 695 | 2 |

Thinking is worth 18 points (39 problems gained, 10 lost; p < 0.0001). `high` over `low` costs 61% more output tokens for a difference that cannot be told from noise (21 gained, 17 lost; p = 0.63). Unreadable code is a thinking-off phenomenon in single functions: 6.8% of the answers without thinking, about 1% with.

### Sampling with thinking off (E19)

A seeded probe showed that the server keeps its thinking-mode sampling (temperature 1.0, top-p 0.95, top-k 20) when thinking is switched off; the model card recommends other values for that mode (temperature 0.7, top-p 0.8, and a presence penalty of 1.5). Same 161 problems, one sample each:

| Variant (thinking off) | Pass | 95% interval | Unreadable | Compile errors |
|---|---|---|---|---|
| server default — E01's run | 100 = 62.1% | 54–69 | 11 | 4 |
| server default — repeated | 107 = 66.5% | 59–73 | 4 | 8 |
| temperature 0.7, top-p 0.8 | 114 = 70.8% | 63–77 | 4 | 3 |
| the same with presence penalty 1.5 | 112 = 69.6% | 62–76 | 8 | 4 |
| *for scale:* low effort, default sampling | 129 = 80.1% | 73–86 | 1 | 3 |
| low effort, temperature 0.6 (what the predecessor model's card recommends for precise coding with thinking on; this model's card gives only 1.0) | 135 = 83.9% | 77–89 | 1 | 1 |

Two runs with identical settings differ by 7 problems, with 45 of 161 problems changing sides (26 against 19; p = 0.37). That is the noise floor of this benchmark at one sample per problem, and the sampling variants lie inside it: against the repeated default run, temperature 0.7 gains 26 and loses 19 (p = 0.37), with the presence penalty 24 against 19 (p = 0.54). Pooled, the two default runs pass 64.3% and the two lower-temperature runs 70.2% — a difference of about 6 points in the expected direction that this design cannot confirm. Every thinking-off variant stays far below `low` (p < 0.03 for each). With thinking at low effort, lowering the temperature from the server's 1.0 to 0.6 changes 30 problems, 18 for the better and 12 for the worse (p = 0.36): again inside the noise.

**Reading** [J]. Sampling settings are a second-order lever here: the best case is a third of what switching thinking from off to low brings, at no cost in tokens. Worth setting (it costs nothing), not worth tuning.

### Do the non-thinking sampling settings hurt exact-text edits? (E09c)

A presence penalty discourages repeating tokens, and an exact-text edit consists of repeating text. The 40 edit items of Section 7.4, thinking off, one request per trial:

| Interface | Default sampling | Temperature 0.7 | Temperature 0.7 + presence penalty 1.5 |
|---|---|---|---|
| `edit` (exact text): pass of 40 | 28 | 28 | 26 |
| `edit`: old text not found | 0 | 0 | 1 |
| `write` (whole file): pass of 40 | 38 | 38 | 37 |
| Output tokens per trial, `edit` / `write` | 150 / 1,756 | 155 / 1,802 | 146 / 1,760 |

No difference is distinguishable (discordant pairs 1 / 1, 4 / 2 and 1 / 0). The presence penalty produced the only mismatch of old text in 120 thinking-off `edit` trials — the suspected mechanism exists and is rare.

The same data answers a question of the brief's taxonomy, "lost comments or metadata": the 80 whole-file rewrites were compared with the original files outside the top-level forms the change concerns. Of 9,824 non-blank lines there (86 comment lines, 1,964 docstring lines) **none was changed, dropped or re-indented**. Whole-file rewriting is expensive (twelve times the output tokens of an exact-text edit) but, on files up to 287 lines, not lossy.

By the rule fixed beforehand (highest single-shot pass count among the thinking-off variants, provided exact-text edits do not suffer), the thinking-off arms of the next experiment use temperature 0.7 and top-p 0.8 without the presence penalty.

### Can tooling substitute for thinking? (E16)

**Design.** The baseline and the arm with checks (`check`), each at low effort and with thinking switched off (sampling as chosen above), on the eight standalone tasks, two runs each: 64 runs, interleaved. The default-effort rows are the 24 runs per arm of 7.1, made earlier the same day; they are a reference, not part of the interleaving.

{{table e16-status.txt}}

{{table e16-combined-md.txt}}

`check` against `conv` at low effort, and with thinking off:

{{table e16-compare-low-md.txt}}

{{table e16-compare-none-md.txt}}

Each arm against its own default-effort runs:

{{table e16-compare-conv-md.txt}}

{{table e16-compare-check-md.txt}}

By task:

{{table e16-task-matrix.txt}}

{{table e16-failures-md.txt}}

⟨E16: reading — does the arm with checks lose less than the baseline when thinking is reduced; what low effort saves in agent runs; failures read.⟩

### Does precision fall as the conversation grows? (from the agent runs)

[M] Every response of the agent runs, put in a class by the size of the prompt it answered; per class, the exact-text edits it contains and how many of them found no match because the model's copy of the file text was not exact (`scripts/context_effect.py`):

| Prompt answered | Standalone tasks, 168 runs: edits without a match | Storefront development tasks, 108 runs |
|---|---|---|
| under 8k tokens | 27 of 641 (4.2%) | 6 of 51 (11.8%) |
| 8k–16k | 10 of 208 (4.8%) | 17 of 299 (5.7%) |
| 16k–24k | 5 of 96 (5.2%) | 16 of 327 (4.9%) |
| 24k–32k | 0 of 27 | 7 of 206 (3.4%) |
| 32k–48k | 0 of 3 | 4 of 131 (3.1%) |
| 48k and more | — | 0 of 5 |

On the storefront the output per response falls from 560 tokens in the first class to 405 in the fifth, and the thinking in it from 379 to 159.

[J] Up to 48k tokens — the range these runs reach, less than half the window — the model's copying does not get less exact as the prompt grows; if anything the reverse. This is a description, not an experiment: late responses belong to the longer and harder runs and do different work from early ones. The controlled version of the question follows.

### How much context can be added before a simple edit suffers? (E20)

**Design, reduced in advance** (journal 15:05): the 40 edit items with the exact-text interface and the whole project (about 33k tokens) placed in the prompt before the file to change, at default effort and, if time allowed, with thinking off; against E09's arm without added context (36 of 40 at default effort, 28 of 40 with thinking off). Reading rule fixed in advance: "no detectable effect up to about 33k tokens" if the result is within four items of E09's.

{{pre e20-ctx-all-before-summary.txt}}

⟨E20: reading by the rule above.⟩
