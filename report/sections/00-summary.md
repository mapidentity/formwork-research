# What a local model needs to write good Clojure: measurements, a prototype, a recommendation

*Research report (deliverable A of `RESEARCH.md`). Experimental subject: `Qwen4-35B-A3B`, 3-bit GGUF quantization, served by Unsloth Studio on one llama.cpp slot, reached with an inference-only key. All experiments were run on 2026-12-11. Evidence labels: [M] measured here, [J] judgment, [H] untested hypothesis.*

*⟨Version note: passages in angle brackets like this one mark results that were not yet available when this version was built; `sh report/build.sh` lists them. The experiments concerned were still running: the larger project (E17), the held-out tasks (E18), reasoning effort in agent runs (E16), clojure-mcp and Pi on the standalone tasks (E11, E13), idiom interventions (E14), context dilution (E20).⟩*

## Summary

**The question.** How can the intelligence, context, computation and correction that a model must supply to develop correct, simple, idiomatic Clojure be minimized, in particular for an open-weight model that runs locally?

**The answer in one paragraph.** For this model, the costly part of Clojure development is not knowledge of the language and not the editing interface. It is a small set of questions with deterministic answers that the model has to answer by itself, turn after turn: do my delimiters balance, what did my edit break, do the tests still pass, why does this command not return. Answering them with ordinary Clojure tooling, and attaching the answers to the results of the tools the model already uses, removed most of that work without asking the model to learn anything. Making the model's interface more structural made things worse. What remains difficult afterwards is semantic — concurrency, laziness, requirements the visible tests do not check — and no tool measured here touches it.

**What was measured.** ⟨SUMMARY-STATUS: the numbers on the larger project and on the held-out tasks are added when those experiments end.⟩

1. *Baseline* (Section 4). With the four conventional tools the model passes 42 of 48 runs on eight small projects. 13% of all turns go into finding unbalanced delimiters by hand, another 8% into compile errors; twenty shell commands that hang hold 78% of all tool time; three of the six failed runs are delimiter spirals.
2. *Deterministic feedback* (Sections 5, 7.1). A check after every change — delimiter repair that is reported, only the new linter findings, bounded and condensed test runs — cut the turns spent on unreadable files by 81% (2.3 to 0.4 per run, p < 0.001) and total turns by 13% (p = 0.05) — 120 runs with the check pooled against the 48 baseline runs; with a watched REPL, compute time per run fell by 50–64% because hangs disappeared. The pass rate did not change measurably (20 to 23 of 24 in every configuration), nor did output tokens.
3. *Repair is safe when it is shown* (7.2). On 2,649 synthetic errors in closing delimiters the repair restored the original 2,648 times and was never wrong. In the agent runs 63 of 67 repairs gave the structure the model meant; the other four were not closer errors, and the model noticed each in its next turn because the repair is always reported.
4. *Structural editing as a model interface fails* (7.4). An expression-level replace applied in 31 of 80 requests, against 80 of 80 for the exact-text edit the model already knows; more thinking made it worse. Form-level tools offered next to text editing were used in a third of the runs, with no measurable benefit.
5. *Help the model must choose is chosen inconsistently* (7.1, 7.6, 7.7). The effect above comes with no added tool. ⟨SUMMARY-EXISTING: clojure-mcp and Pi.⟩
6. *Inference settings* (7.3). Thinking is worth 18 points on single functions; the default effort costs 61% more output than low effort for a gain that cannot be told from noise; four sampling variants moved nothing measurable. ⟨SUMMARY-E16.⟩
7. *Context* (7.7, 7.9). ⟨SUMMARY-MAP.⟩ Offline, a generated one-page map names 79% of the definitions a task changes for 1,500 tokens; no retrieval method tried put all of them within 4,000 tokens for more than six of eight symptom-style tasks.
8. *Idiom* (7.5). Asked to simplify, the model removes state and loops as the reference solution does; a style linter finds one new nit in every fourth passing solution. Where the code is longer and more fragile than the reference, the cause is a missing concept (`delay` for once-only computation), not style.
9. *Larger project and held-out tasks* (7.7, 7.8). ⟨SUMMARY-E17-E18.⟩
10. *Fine-tuning* (Section 10) could not be tried (no training access). On the evidence it is not justified now: the syntactic costs are gone without it, the remaining failures are few and semantic, and the task pool is two orders of magnitude too small.

**What was built.** `formwork/`: a library and command-line tool of about 3,000 lines (Babashka, edamame, rewrite-clj, clj-kondo; no model calls), with a Pi extension, a hook command run inside Qwen Code, and an MCP server. `bench/`: tasks with hidden tests, a sandboxed runner, and the scripts behind every table. `training/`: a data pipeline for fine-tuning, verified up to the training step.

**What is recommended** (Section 11). Build the small, harness-neutral feedback layer and publish the benchmark with it. Do not build another harness, an expression-level structural editor for this class of model, retrieval infrastructure for projects of this size, or a fine-tuned model. Next, in this order: package it; repeat the measurements with other models and a second code base; bound everything the agent runs; then test two cheap hypotheses about the failures that remain (a line of context for `delay`, a completion check against the stated requirements).

**How far the evidence goes** (Section 12). One model in one quantization; small projects written for this study; two or three runs per task and configuration. Differences in cost of a quarter or more are detectable, differences in pass rate below about twenty points are not. No human reviewed the generated code. The supervisor that built the tools, wrote the tasks and wrote this report is itself an AI model.

**Where things are.** This report; `report/PROPOSAL.md` (the open-source product proposal); `journal/JOURNAL.md` (the chronological record with every decision and correction); `results/` (every request, response, tool result, diff and hidden-test output); Appendix A (how to reproduce each table).

