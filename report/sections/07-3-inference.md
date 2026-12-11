## 7.3 Inference settings: thinking, sampling, context

The brief lists sixteen inference settings to examine (§17). The key gives access to requests only, so the settings fall into three groups: varied in an experiment, measured once, and out of reach.

| Setting | What was done | Where |
|---|---|---|
| Reasoning settings | varied: off / low / high (default), single shot and agentic, with and without tooling | E01, E09, E16 below |
| Temperature, top-p, top-k, presence penalty | varied with thinking off (the case where the server's defaults differ from the model card) | E19, E09c below |
| Context length, "effective" context | probed by adding up to the whole project to a one-request edit task | E20 below |
| Few-shot examples, prompt content | varied for idiom (skill text, examples) | 7.5 |
| Native function calling, tool-call parsing | measured: ⟨final count: 2,796⟩ tool calls in the three agentic experiments on the standalone tasks, none malformed, none emitted as text; ⟨five⟩ calls refused by the harness, all for writing outside the project | section 4 |
| Maximum output tokens | measured: limit 16,384 per response as in the supplied configuration; no response of ⟨final count: 2,494⟩ was cut off; the longest was ⟨8,645⟩ tokens | — |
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
⟨E19 low+t06 row: thinking at low effort with temperature 0.6⟩

Two runs with identical settings differ by 7 problems, with 45 of 161 problems changing sides (26 against 19; p = 0.37). That is the noise floor of this benchmark at one sample per problem, and the sampling variants lie inside it: against the repeated default run, temperature 0.7 gains 26 and loses 19 (p = 0.37), with the presence penalty 24 against 19 (p = 0.54). Pooled, the two default runs pass 64.3% and the two lower-temperature runs 70.2% — a difference of about 6 points in the expected direction that this design cannot confirm. Every thinking-off variant stays far below `low` (p < 0.03 for each).

**Reading** [J]. Sampling settings are a second-order lever here: the best case is a third of what switching thinking from off to low brings, at no cost in tokens. Worth setting (it costs nothing), not worth tuning.

### Do the non-thinking sampling settings hurt exact-text edits? (E09c)

⟨E09c: edit and write × the two sampling variants on the 40 edit items, against E09's thinking-off arms with default sampling; the presence penalty is the suspect, since an exact-text edit has to repeat text⟩

### Can tooling substitute for thinking? (E16)

⟨E16: conv and the tooling arm at thinking off (with the sampling chosen by the rule fixed in advance) and at low effort, 8 tasks × 2 runs each; against the default-effort runs of 7.1 — pass, turns, output tokens, compute⟩

### How much context can be added before a simple edit suffers? (E20)

⟨E20: the 40 edit items with the exact-text interface, with the other sources (≈ 17k tokens) or the whole project (≈ 33k tokens) added to the prompt before or after the file to change; against E09's arm without added context⟩
