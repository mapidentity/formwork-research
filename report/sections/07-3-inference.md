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

Two runs with identical settings differ by 7 problems, with 45 of 161 problems changing sides (26 against 19; p = 0.37). That is the noise floor of this benchmark at one sample per problem within a few hours — a later experiment found a larger difference, eleven points, between early and late runs of an identical request on the same day (Section 7.5) — and the sampling variants lie inside it: against the repeated default run, temperature 0.7 gains 26 and loses 19 (p = 0.37), with the presence penalty 24 against 19 (p = 0.54). Pooled, the two default runs pass 64.3% and the two lower-temperature runs 70.2% — a difference of about 6 points in the expected direction that this design cannot confirm. Every thinking-off variant stays far below `low` (p < 0.03 for each). With thinking at low effort, lowering the temperature from the server's 1.0 to 0.6 changes 30 problems, 18 for the better and 12 for the worse (p = 0.36): again inside the noise.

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

`check` against `conv` over the two reduced settings together (32 runs per arm, interleaved; added after the fact, since neither setting alone has the runs to show anything):

{{table e16-compare-pooled-md.txt}}

**Reading** [M unless marked].

- **The checks do not stand in for thinking.** At both reduced settings the arm with checks and the baseline pass about equally often: 14 and 12 of 16 at low effort, 12 and 13 of 16 with thinking off; together 26 and 25 of 32 (+3 points, interval −14 to +21). The hypothesis that tooling lets the model get by with less reasoning is not supported.
- **What the checks do, they do at every setting.** Turns on unreadable files fall from 2.6 to 0.5 per run over the two settings together (−82%, p = 0.028; −77% at low effort, −90% with thinking off, −51% at default effort in Section 7.1). This is the fourth interleaved comparison with that result, and the first at other inference settings. Turns −15% (p = 0.11), output tokens −3% (p = 0.83), compute time −8% (p = 0.83): as elsewhere, nothing established for the run as a whole.
- **What less thinking saves.** Against the default-effort runs of Section 7.1 (earlier the same day, not interleaved): low effort saves 15% of the output tokens in the baseline (p = 0.31) and 25% with the checks (p = 0.060); thinking off saves 32% (p = 0.036) and 36% (p = 0.080). The number of turns does not move (baseline 17.7, 17.5, 18.2). At default effort the model already thinks little in an agent run (median 17 tokens per response, Section 4), so there is less to save than in single requests, where low effort saved 38%.
- **What it may cost.** Passes over both arms: 43 of 48 at default effort, 26 of 32 at low effort, 25 of 32 with thinking off — eight and eleven points fewer, in the direction of the single-request result and not established here (exact tests against default effort: p = 0.33 and 0.21). The single largest difference, the arm with checks without thinking against its default-effort runs, is −21 points (permutation p = 0.14). Switching thinking off costs a single request 18 to 21 points (above); it cost these agent runs 11 points against default effort and 3 against low effort — less, as one would expect of a loop that can test what it wrote, and not established.
- **Failures** (13 of 64, each read). Twelve are finished runs in which a stated detail or an edge case is wrong, ten of them after a green run of the visible tests: the printed form of `:in` in `describe` (3 runs), `dedupe-by` on empty or `nil` input (3), duplicate ids within one file (2), and one each for cache invalidation, the order of ties after a refactoring, a window of one, and the text of one validation message. None is syntactic, and the checks cannot see any of them. Runs that finish with such an error: 3 of 48 at default effort, 5 of 32 at low effort, 7 of 32 with thinking off (default against both reduced settings: p = 0.09, exact test, not interleaved). The thirteenth is a delimiter spiral in the baseline at low effort: a test appended through the shell at turn 4 ended one `)` short; looking for the gap, the model added closers in the wrong places (at turn 16 a fourth `)` to a line that needed three, which it then counted and found right); 36 turns of reading, counting and reader experiments, the turn limit, and an implementation that never ran. It is the only run of the experiment that ended with a file that does not read.
- **A check that was not believed.** One run with checks (low effort, st-08) carried an unreadable file for eight turns. The edit had written a destructuring map with an odd number of forms, `{:keys [pass?] sub-trace}`, which the repair does not cover; the check reported it in the result of the edit, with line and column. The model took the warning for a linter's false positive ("The linter's warning might be a false positive"), went on with a restructuring, and corrected the map at turn 12. The run passed. [H] A note for a file that cannot be read and is not repaired should quote the text it stumbles on, so that it cannot be taken for an opinion.

[J] For agent work with this model the effort setting is a smaller lever than in single requests, and the trade is unattractive at both ends: low effort saves 15–25% of the output and thinking off about a third, the turns stay, and the failures that reduced effort may add are of the kind nobody notices — finished runs, green visible tests, a stated detail wrong. The default effort is the reasonable setting where correctness counts; low effort where tokens are the constraint and the tests are strong. The checks are independent of the choice.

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

**Reading.** [M] By the rule, the result at default effort is not "no detectable effect": 31 of 40 against 36, five items fewer, where four were allowed. With thinking off it is within the rule: 27 against 28.

- *Where the five went.* Paired by item, default effort: 6 items lost and 1 gained (p = 0.13). Four of the six were edits whose old text did not match; in all, the old text failed to match in 5 of the 40 trials with the project in the prompt (and once with thinking off) against none of the 80 trials of E09. Of those six mismatches two differ from the file only in indentation and four give text that is not in the file; none was copied from another file of the project.
- *What it cost otherwise.* Nothing visible in the output: 216 output tokens per trial against 226, the same share of reasoning. The prompt grew from 2,040 to 34,450 tokens.
- *What limits the comparison.* E09 was run between 11:34 and 13:40 and E20 at 19:32, and E14 showed, half an hour earlier, that an identical single request can differ by eleven points between such batches (Section 7.5). A difference of five items in 40 between runs made hours apart is therefore not evidence of an effect; the mismatching old text, a kind of failure absent from 80 earlier trials, is the part that is hard to explain by a batch difference alone.

[J] The careful statement: adding the whole of a 33k-token project in front of a simple edit did not leave the edit visibly intact at default effort, and it was not shown to harm it. If there is a cost, it is in copying exactly, which is what the exact-text interface depends on — a reason to keep added context small and close to the change (Section 7.9), and no reason to fear the context sizes the agent runs reached (above: no loss of exactness up to 48k tokens within runs).
