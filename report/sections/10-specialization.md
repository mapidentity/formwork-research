## 10. Model specialization

### 10.1 What could and could not be done

No model was trained. [M] The provided key is inference-only: every training and model-management route of the server answers 403; the sandbox has no GPU and no weights. (A full-access key was offered during the work but not supplied; the plan for it — read-only discovery first, explicit consent before anything that changes the server — is in the journal.) What follows is therefore an assessment from this project's measurements and from published work, plus the parts of a training pipeline that can be built and verified without training (`training/`).

### 10.2 What would there be to gain?

Specialization can only pay where the model, inside the tooling, still spends effort or fails. The measurements locate that:

- **Syntax** — delimiters, reader errors — is handled deterministically (Sections 5.3, 7.2). Training a model to balance parentheses would spend GPU-days to approximate what an exact algorithm does in a millisecond. [J]
- **Predicting what code evaluates to** is unreliable in exactly the areas where Clojure differs from mainstream languages (Section 4.3) — and asking the runtime is exact and cheap. Not a training target either. [J]
- **Language knowledge** in the narrow sense — unknown functions, wrong arities, hallucinated namespaces — is rare in the traces (Section 8) and is caught by the lint delta at the edit that introduces it.
- **What remains** after tooling is (a) requirements that the code does not implement although the task states them, and (b) turns spent on exploration and on verification the harness now does anyway (Sections 7 and 8). The first is general reasoning and attention, not Clojure skill; the second is *harness-specific behaviour* — the one thing fine-tuning inside a fixed harness is reported to improve.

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

**Not now.** Fine-tuning is not justified by the evidence of this project: the tooling removes the costs that are specific to Clojure, the remaining failures are not Clojure-specific, the available task pool is two orders of magnitude too small, and the one honest target — efficiency inside a frozen harness — presupposes a harness that has stopped changing.

It becomes worth a controlled experiment when three conditions hold: (1) the tool surface is frozen and released; (2) at least several hundred verified tasks from a few dozen repositories exist; (3) measurements with the released tooling show a stable, harness-specific inefficiency worth a constant factor (for example, verification turns that duplicate what the harness reports). The experiment should then be the smallest one: one adapter, trained on selected trajectories of the model itself (no teacher), evaluated on held-out repositories for turns and tokens per solved task *and* pass rate *and* idiom metrics, and discarded if the pass rate drops.

The order of spending, by expected return: tooling first; then inference settings (Section 7.3: the reasoning-effort setting is a larger lever than any adapter reported so far); then, possibly, an adapter.
