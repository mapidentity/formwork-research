## 7.9 Retrieval: which method would put the right code in view? (offline, no model calls)

**Question.** The brief lists more than a dozen ways to select context (§15). Before building any of them into the agent, a cheaper question can be answered without the model: given only the text of a task, does the method *rank the code that has to change* near the top, and how much context does it cost to get all of it?

**Set-up** (`bench/scripts/retrieval_eval.py`). The unit is a top-level definition of the storefront project, in `src/` or `test/` (251 definitions; about 27,300 tokens in all, 13,100 of them sources). The gold set of a task is the existing definitions that its reference solution modifies or removes. This is evaluator-side use of the references; nothing of it reaches the agent. Two sets of queries:

- the prompts of the 9 storefront **development tasks**, which describe symptoms the way a bug report does (8 of them change an existing definition; 24 gold definitions). The held-out tasks were not read;
- the 40 **edit-benchmark instructions**, one sentence each, most of which name the function to change (39 concern Clojure source files, and 36 of those change an existing definition; 45 gold definitions).

Each method produces a ranked list of definitions. Recall is read off at a context budget, because a method that returns whole files or adds neighbours must pay for them.

| Method | Symptom prompts: MRR¹ | recall within 1k tokens | 2k | 4k | 8k | every gold definition within 4k | Instructions: MRR | recall within 1k |
|---|---|---|---|---|---|---|---|---|
| Names in the task text that are vars or namespaces of the project | 0.35 | 29% | 53% | 55% | 57% | 3 of 8 | 0.88 | 99% |
| Keyword ranking (BM25) over definitions | 0.47 | 33% | 56% | 67% | 86% | 4 of 8 | 0.91 | 100% |
| Keyword ranking over files, definitions returned file by file | 0.14 | 43% | 66% | 82% | 84% | 6 of 8 | 0.26 | 62% |
| Text embeddings over definitions (bge-small-en-v1.5, local, CPU) | 0.63 | 59% | 63% | 72% | 77% | 4 of 8 | 0.88 | 97% |
| Rank fusion of names, keywords and embeddings | 0.70 | 48% | 60% | 79% | 86% | 5 of 8 | 0.99 | 100% |
| Rank fusion of names and keywords | 0.48 | 26% | 61% | 78% | 86% | 5 of 8 | 0.94 | 100% |
| Keywords, plus one hop in the call graph after each hit | 0.45 | 30% | 38% | 68% | 79% | 4 of 8 | 0.90 | 95% |
| Names and keywords, plus the tests that use each hit | 0.32 | 29% | 44% | 61% | 71% | 4 of 8 | 0.86 | 99% |
| *Reference:* the project map (file, namespace, names; 1,490 tokens) | names 19 of 24 | | | | | | names 33 of 45 | |
| *Reference:* the whole project (27,300 tokens) | 100% | | | | | | 100% | |

¹ Mean reciprocal rank of the first gold definition. Tokens are estimated as characters / 3.4.

**Findings** [M], with their reading [J]:

1. **How the task is phrased matters more than how the context is retrieved.** For instructions that name what to change, the plainest method is enough: exact names or keywords put the definition first or second and everything needed inside 1,000 tokens. For symptom descriptions no method is reliable at a small budget: the best one gets every definition to change into 4,000 tokens for 5 of 8 tasks (6 of 8 for whole files).
2. **Methods fail on different tasks.** Name matching returns nothing useful for the two tasks whose prompts name no function; keyword ranking places the only gold definition of one task at rank 25 because the prompt talks about the symptom's vocabulary (HTTP status, tags) and not the cause's. Embeddings give the best first hit (0.63 against 0.47), fusion the best ranking overall, and still a fifth of the gold definitions lie outside 4,000 tokens.
3. **Call-graph expansion and attached tests cost more context than they return** when used to fill the context in advance: at 2,000 tokens recall drops from 56% to 38% with one hop. They are navigation aids for an agent that already stands in the right place, which is how the prototype offers them (an outline tool, and plain `grep`).
4. **At this project size the trivial options dominate.** The map costs 1,490 tokens and names 79% of the definitions to change (the rest are private helpers). The whole project costs 27,300 tokens, a quarter of the loaded context window. An embedding index would add a second model, an index to keep fresh after every edit, and a retrieval step that still misses a fifth of the definitions at 4,000 tokens.

**What this does not show.** Recall of definitions is not task success: the brief asks for the downstream effect, and that is measured by the `+map` arm of the storefront experiment (7.7) and by the context-dilution probe (7.3). The sample is one project and eight symptom-style tasks; reference solutions are one of several valid sets of changes; nothing here says how retrieval behaves in a project ten or a hundred times larger, where neither the map nor the whole tree fits. For that case the table suggests the order in which to try things: a map, then keyword ranking over definitions, then fusion with embeddings — and it suggests measuring against symptom-style prompts, since instruction-style prompts make every method look good.

**Not compared.** Of the brief's list: static namespace dependency graphs and call graphs appear as the expansion step; symbol lookup as name matching; keyword search, embeddings and hybrid retrieval as shown; full-file context as the file-level row. Semantic code search by a hosted service, long-term project memory, summaries and conversation compaction were not evaluated — the agent runs of this study stayed within about half of the context window on the tasks used (largest prompt of any storefront development run: 56,490 tokens of 109,824; mean of the largest prompts 25–32k by arm), so there was nothing for compaction to do.
