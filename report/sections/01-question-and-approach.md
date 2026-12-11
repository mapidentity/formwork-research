## 1. The question and the approach

**Question.** How can the intelligence, context, computation and correction that an AI model must supply to develop correct, simple, idiomatic Clojure be minimized — in particular for an open-weight model that runs locally?

**Approach.** Treat the question as an engineering measurement problem, not a design exercise:

1. Establish what the model and its server actually do (Section 2).
2. Build a benchmark of Clojure development tasks with hidden tests, a sandbox, and a minimal agent harness whose every request, response and tool call is logged (Section 3).
3. Measure the baseline with the tools every general-purpose harness has — read, write, exact-text edit, shell — and attribute every turn of every run to what the agent was doing (Section 4). The attribution, not intuition, decides what to build.
4. Build the smallest intervention that removes the largest measured cost, evaluate it against the baseline under identical conditions, read the traces of every failure, and iterate (Sections 5 and 7).
5. Compare with the existing tools for the same purpose and with a real harness (Sections 6 and 7).
6. Hold tasks out, and evaluate the final configuration on them once (Section 7).

**Roles.** The experimental subject is the locally served model. The author of this report (an AI model of a different family, acting as supervisor) wrote the tasks, the harness and the tools, and analysed the results; it never wrote or repaired task solutions for the subject, and nothing from reference solutions or hidden tests entered the subject's context. Where sub-agents of the supervisor wrote tasks or integration code, their work was validated mechanically and is marked as such.

**Evidence labels.** **[M]** measured here; **[J]** engineering judgment; **[H]** hypothesis that was not tested; **[S]** speculation. Numbers without a label in tables are measurements. All raw data (requests, responses, tool results, diffs, hidden-test output) is in `results/`; the chronological record is `journal/JOURNAL.md`.

**What "minimize" means here.** The model's work is counted in three currencies, in this order of importance for a local deployment (Section 2 explains the order):

- *inference cycles* (turns): each is a round trip, re-reads the conversation and tends to trigger new reasoning;
- *output tokens* (including reasoning tokens): they cost ≈5 ms each on the measured server, 30 times more than an uncached input token;
- *input tokens / context*: cheap in time when the prefix is cached, but bounded, and a source of distraction.

Deterministic computation done by tools (parsing, linting, running tests) is counted too — as tool time inside "compute seconds" — but it is the currency we are willing to spend: a test run costs about a second of CPU and no model capacity.

**Where the brief's topics are treated.**

| topic | section |
|---|---|
| Clojure-specific opportunities | 5.6 (which properties of the language the design uses), 2 (what the model knows without tools) |
| Existing ecosystem and prior art | 6; measured comparison with clojure-mcp and Pi in 7.6 and 7.7 |
| Observed failure modes of the model | 4 (baseline and taxonomy), 8 (trajectories) |
| Structural editing | 7.4 (edit interfaces compared), 5.3 and 7.2 (delimiter repair) |
| Idiomatic Clojure | 7.5 |
| Deterministic tooling | 5 (design; 5.7 which work belongs to the model; 5.8 prototypes and what became of them), 7.1 (ablation), 7.2 |
| Tool interface | 7.4 (edit interfaces; the brief's list of interface questions), 7.1 (tools the model must choose) |
| Context engineering and retrieval | 7.9 (retrieval methods compared offline), 7.7 (a project map in agent runs), 7.3 (how much context an edit tolerates), 8 |
| REPL-driven development | 7.1 (what the REPL tools add), 5.2 |
| Inference optimization | 2, 7.3 |
| Model specialization | 10 |
| Harness integration | 6.5 (what harnesses let an extension do), 7.6, 9.2 (where each responsibility belongs), and the product proposal |
| Alternative architectures | 9 |
| Recommended architecture and roadmap | 11 |
| Risks and limitations | 12 |
| References | after 12; Appendix A reproduction, B defects found in existing software, C experiment index |
