## 10. Model specialization

### 10.1 What could and could not be done

No model was trained. [M] The provided key is inference-only: every training and model-management route of the server answers 403; the sandbox has no GPU and no weights. (A full-access key was offered during the work but not supplied; the plan for it — read-only discovery first, explicit consent before anything that changes the server — is in the journal.) What follows is therefore an assessment from this project's measurements and from published work, plus the parts of a training pipeline that can be built and verified without training (`training/`).

### 10.2 What would there be to gain?

Specialization can only pay where the model, inside the tooling, still spends effort or fails. The measurements locate that:

- **Syntax** — delimiters, reader errors — is handled deterministically (Sections 5.3, 7.2). Training a model to balance parentheses would spend GPU-days to approximate what an exact algorithm does in a millisecond. [J]
- **Predicting what code evaluates to** is unreliable in exactly the areas where Clojure differs from mainstream languages (Section 4.1) — and asking the runtime is exact and cheap. Not a training target either. [J]
- **Language knowledge in the narrow sense** — unknown functions, wrong arities, invented namespaces — is rare (Section 4.3, rows 1, 5, 8, 9: no invented library function in 48 baseline runs) and is caught by the lint delta at the edit that introduces it.
- **What remains** after tooling, from the 14 failed runs of the arms with checks on the standalone tasks (Section 7.1): five concurrency failures, five from lazy sequences and their edge cases, four requirements the code does not implement although the task states them. The first two groups *are* Clojure knowledge, of a deeper kind than syntax or names: how reference types and laziness behave, and which idiom makes a problem small (a `delay` in an atom instead of a hand-built protocol; no `recur` across `lazy-seq`). This is the one place where the measurements point at what the model knows about the language. The third group is general attention, not Clojure skill.
- **Turns** spent on verification that the harness now does anyway are *harness-specific behaviour* — the one thing fine-tuning inside a fixed harness is reported to improve.

The six training objectives the brief names (§18), against these measurements:

| Objective | What the measurements say | Worth training for? |
|---|---|---|
| A. Language competence | syntax is handled deterministically; no invented library function in 48 baseline runs; the remaining failures sit in the semantics of laziness and concurrency (10 of 14 in the arms with checks) | the only objective with a measured need, and a narrow one; context first |
| B. Idiomatic competence | asked to simplify, every passing run removed all state and loops as the reference does; the style linter finds 0.24 new findings per run (7.5) | no measured need beyond two constructs |
| C. Structural editing competence | an expression-level interface fails on its arguments (31 of 80 applied), text edits with repair do not (7.4) | no: the need disappears with the tooling |
| D. Tool-use competence | no malformed call in 3,040; offered tools are used inconsistently, but the main effect needs no tool selection (7.1) | no |
| E. Efficient trajectories | the model spends turns on verification the harness can do; published adapters gained exactly this, inside one harness | the objective with published evidence; needs a frozen harness |
| F. Self-correction | 114 of 170 repair episodes in early runs were resolved within two turns; the long ones are delimiter spirals, which repair removes | little left to gain |

The data sources, the hazards the brief lists (licensing, contamination, repository-level separation, overfitting, forgetting, adapter portability, inference overhead) and the infrastructure are treated in `training/README.md`; the essentials are in 10.3.

Published evidence, none of it on Clojure (research notes 04 §7):

- An RL-trained LoRA for a 27B model in the Pi harness cut median turns from 59 to 23 and raised the pass rate on 51 tasks from 39.2% to 64.7% with thinking off; the *same base model with thinking at maximum effort* scored 74.5%. The adapter bought efficiency (about a fifth of the generated tokens), not capability. Self-reported; checkpoint chosen partly on the test tasks. [published]
- Supervised fine-tuning of a 27B model on 1,000–1,600 distilled trajectories *lowered* its score in the harness where the base was strongest (42.7% → 28.1% → 40.5% over two versions) and helped in another. Single runs. [published]
- Gains from trajectory fine-tuning that held up used 5,000+ verified trajectories over hundreds to thousands of distinct tasks (SWE-smith, Skywork-SWE, SERA), or reinforcement learning with a verifier (DeepSWE: 64 H100 for six days). [published]
- For a Lisp-family language the only validated recipe is translate-and-test (MultiPL-T, Racket): correctness rose, *style scores fell slightly*. [published]
- LoRA on a mixture-of-experts model: 16-bit base, router frozen; whether the recipe carries over unchanged to this model's architecture is not established. [published / unknown]

[J] Taken together: the expected benefit of an adapter for this model is fewer turns per solved task in one frozen harness — a constant-factor efficiency gain on top of tooling — with a real risk of regression, and no evidence of a gain in what the model can solve.

### 10.3 What it would take

| requirement | status here |
|---|---|
| Verified tasks, hundreds of distinct ones, split by repository | 25 agentic tasks exist; `training/mutants.clj` generates seeded-fault tasks from any tested project ([M] 33 tasks from 40 faults in 92 s on one project) — narrow (bug fixing with visible failing tests) but fully verified and model-free |
| Trajectories from the frozen harness | [M] ≈80 standalone runs per hour on the single slot; E05's `repl` runs yield 11 eligible trajectories on 6 tasks. 5,000 trajectories ≈ 60 slot-hours |
| Selection by execution | `training/build_dataset.clj` (verified): passed, self-terminated, lint-clean, no syntax spiral, cheapest K per task; refuses validation and test tasks |
| Sequence length | [M] whole conversations: median 7,367 tokens, maximum 24,091 — the published recipe trains at 1,024; memory at 16k tokens must be measured before anything else |
| Training route | not executed: `training/train_unsloth.py` (16-bit LoRA, attention modules, loss on assistant turns) or the Studio's own job API on the serving machine, which trains adapters against the served GGUF and attaches them at load time |
| Hardware | estimate from the vendor's tables: 76–96 GB for a 32–40B model at short sequences; the Studio route claims to fit smaller GPUs by spilling to disk — unverified |
| Evaluation | exists: the benchmark, base against base + adapter on held-out tasks, including the idiom metrics |

### 10.4 Recommendation

**Not now.** Fine-tuning is not justified by the evidence of this project. The tooling removes the syntactic costs that are specific to Clojure. The failures that remain are few and concentrated in two semantic areas, laziness and concurrency, for which a far cheaper remedy — one paragraph of idiom in the context, or a diagnostic that explains itself — has not been tried yet and must be tried first (Section 11, roadmap). The available task pool is two orders of magnitude too small. And the one target for which published evidence exists — efficiency inside a frozen harness — presupposes a harness that has stopped changing.

It becomes worth a controlled experiment when three conditions hold: (1) the tool surface is frozen and released; (2) at least several hundred verified tasks from a few dozen repositories exist; (3) measurements with the released tooling show either a stable, harness-specific inefficiency worth a constant factor (for example, verification turns that duplicate what the harness reports) or semantic failures that context did not remove. The experiment should then be the smallest one: one adapter, trained on selected trajectories of the model itself (no teacher), evaluated on held-out repositories for turns and tokens per solved task *and* pass rate *and* idiom metrics, and discarded if the pass rate drops.

The order of spending, by expected return: tooling first; then inference settings (Section 7.3: in agent runs low effort saves 15–25% of the output tokens and thinking off a third, with eight and eleven points fewer passes that the experiment could not establish or exclude); then context for the two semantic areas; then, possibly, an adapter.
