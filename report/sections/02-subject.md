## 2. The experimental subject

All facts in this section were measured through the provided endpoint with the provided key [M]; details and raw probes are in journal entries E00 and E00b.

| | |
|---|---|
| Model | `unsloth/Qwen4-35B-A3B-GGUF`, quantization file `UD-Q3_K_XL` (Unsloth "dynamic" quantization; despite the name, the file's headers show no Q3_K tensors and about 4.3 bits per weight on average), text + vision |
| Server | Unsloth Studio (API version 2026.12.4), a FastAPI proxy in front of llama.cpp |
| Context | 109,824 tokens loaded (native 1,048,576); the supplied harness configuration declares 102,400 with at most 16,384 output tokens per response |
| Concurrency | **one slot**: requests are served strictly one after another |
| Speed | ≈205–230 output tokens/s in the first probe (median 218 over all traced responses of the study); prompt evaluation ≈2,000–5,900 tokens/s; time to first token ≈120 ms |
| Prefix cache | works, also across interleaved conversations; **disabled when a `seed` is sent** |
| Sampling defaults | temperature 1.0, top-k 20, top-p 0.95, min-p 0.05 |
| Reasoning | `reasoning_effort` none / low / high (default) / xhigh; reasoning text is returned separately and kept in context |
| Tool calls | native format with raw (not JSON-escaped) string parameters; parsed by the server into OpenAI `tool_calls` |
| Constrained output | JSON schema and GBNF grammars are accepted; a grammar collides with thinking (it is applied inside the reasoning block) |
| Access | **inference only**. Every management, training, adapter and metrics endpoint answers 403 |

Consequences for the method:

- **No fine-tuning experiments were possible** (no training endpoint, no GPU in the sandbox, no access to weights). Section 10 therefore assesses fine-tuning from the measured failure distribution and specifies a pipeline, as the brief asks for that case.
- **No seeds.** A seed disables the prefix cache, which would change the cost profile under study. Stochasticity is handled by repetitions and paired statistics.
- **One slot bounds the experimental capacity** at roughly 700k output tokens per hour regardless of the number of parallel workers. Experiments were sized in output tokens; what the whole programme used is in Appendix A.6.
- **Output tokens dominate latency.** A cached input token is nearly free and an uncached one costs ≈0.2–0.5 ms; an output token costs ≈4–5 ms. For this deployment the order of optimization targets is therefore: fewer inference cycles and output tokens first, input tokens second. The order would differ for a deployment that pays per input token or has no prefix cache.
- **The JSON-escaping failure class does not exist for this model family.** Code inside tool parameters is emitted raw. Results about edit formats elsewhere that are driven by escaping errors do not transfer.

What the model knows about Clojure without tools was measured in two probes (journal E01, E03):

| probe | effort none | low | high |
|---|---|---|---|
| Write one function (MultiPL-E HumanEval-Clojure, 161 problems, prompts repaired — see below), hidden tests pass | 62.1% | 80.1% | 82.6% |
| … generated code does not read (delimiters) | 6.8% | 0.6% | 1.2% |
| Predict what an expression evaluates to (130 expressions, 17 categories; ground truth from the REPL) | 43.8% | 70.8% | 77.7% |
| … no answer: reasoning ran into the 8,192-token limit | 0 | 9 | 15 |

- [M] Thinking is worth about 18 points when writing a function and 27–34 points when predicting evaluation; `high` over `low` buys little (not distinguishable at these sample sizes) for 55–61% more output tokens.
- [M] Even with thinking the model mispredicts or stalls on more than a fifth of small Clojure expressions (laziness, nil-punning, `partition` and `group-by` results, metadata, numeric edge cases). An evaluator answers these exactly in milliseconds.
- [M] **Runaway reasoning**: in 9–15 of 130 comprehension items the model reasoned until the token limit about facts as simple as `(conj nil 1)`; the same item re-asked succeeded in ≈150 tokens two times out of three. Those few items consumed 69–74% of all output tokens of the probe.
- [M] A dataset defect worth knowing: 71 of the 161 MultiPL-E HumanEval-Clojure prompts are not valid Clojure (unescaped double quotes inside the docstring). Scores on the unrepaired dataset understate a model's ability.
- [M] 80% of single-shot failures are logic errors that static analysis cannot see; clj-kondo flags about a fifth of the failing solutions, and also a latent defect in 8–12% of the *passing* ones (use of `clojure.string` without requiring it).
