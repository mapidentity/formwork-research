# Model specialization: assessment inputs and a reproducible pipeline

Status in one sentence: **no model was trained in this project** — the provided key is
inference-only, the sandbox has no GPU and no weights — so this directory holds the parts of a
fine-tuning pipeline that could be built and verified without training (data selection and
export, measured on the project's own runs) and the parts that could only be written down
(training, adapter deployment), each marked as such.

The recommendation whether to fine-tune at all is in the research report (section "Model
specialization"). Short version: tooling first; fine-tune last, inside the frozen harness, for
*efficiency* (fewer turns and tokens per solved task), and only with at least hundreds of
distinct verified tasks — which this project does not have.

## What is here

| file | what it does | status |
|---|---|---|
| `build_dataset.clj trajectories` | selects passed, self-terminated, clean runs of development-split tasks from `results/`, keeps the most economical ones per task, neutralizes sandbox paths, writes chat-format JSONL (`messages` + `tools` + `meta`) | **verified**: run on this project's experiments, output validated (roles, tool-call ids, no sandbox paths) |
| `build_dataset.clj episodes` | counts repair episodes by class and length in any set of runs, including failed ones: the raw material for correction examples and preference pairs | **verified** |
| `mutants.clj` | generates bug-fix tasks from a Clojure project with tests by seeding single-token faults and keeping those the project's own test suite detects; writes them in the benchmark's task format | **verified** on one project (the benchmark's 15-namespace storefront): 245 possible faults; 40 tried in 92 s → 33 tasks, 6 undetected by the tests, 1 no longer loads; 10 of 10 generated tasks pass the benchmark's validator (tests fail before, pass with the reference). The demonstration output was deleted: that project carries the evaluation tasks |
| `train_unsloth.py` | LoRA training with Unsloth on that JSONL (16-bit base, attention-only LoRA, experts and n-gram table frozen, loss on assistant turns) | **not executed**; follows Unsloth's published Qwen4 recipe, deviations marked in the file; `--dry-run` (tokenize and compare token counts with the serving stack) needs no GPU but does need the tokenizer files |
| this file, "Studio route" | the same training through the Unsloth Studio API of the serving machine | **not executed**; needs a full-access key |

## Pipeline

```
 tasks with hidden tests ──► agent runs in the frozen harness ──► results/<exp>/…/{trace.jsonl,messages.json,tools.json,metrics.edn}
        ▲                                                             │
        │ mutants.clj (seeded faults, verified by the project's       ▼
        │ own tests) / hand-written tasks                 build_dataset.clj trajectories
        │                                                             │  pass ∧ finished ∧ lint-clean ∧ no syntax spiral ∧ top-K per task
        │                                                             ▼
        │                                                  data/trajectories.jsonl
        │                                                             │
        │                                                             ▼
        │                                         train_unsloth.py  (or the Studio API)
        │                                                             │  separate adapter, base model untouched
        │                                                             ▼
        └──────────── evaluation: the same benchmark harness, base vs. base+adapter, on *held-out* tasks
```

1. **Freeze the harness first.** Tool names, schemas, result formats and the system prompt are
   part of what an adapter learns. Trajectories recorded with one tool surface have to be
   regenerated when it changes. (Evidence that adapters are harness-specific is thin but points
   one way; see the report's literature notes.)
2. **Generate tasks** whose solutions are checked by execution. Repository-level separation:
   all tasks derived from one repository go to the same split.
3. **Collect trajectories** with the benchmark runner (`bb -m bench.run run …`), several
   repetitions per task; optionally with a stronger teacher model behind the same harness.
4. **Select** with `build_dataset.clj trajectories`. Every criterion is a fact established by
   execution, none is a model's opinion.
5. **Train** a separate adapter; keep one checkpoint per epoch.
6. **Evaluate** each checkpoint with the benchmark on validation tasks, pick one, and report
   it once on test tasks — pass rate, turns, output tokens, and the idiom metrics
   (`bench/scripts/idiom.clj`), since fine-tuning has been reported to raise correctness while
   lowering style in another Lisp.

## Measured: what the project's own runs would yield

Numbers are produced by the commands shown; re-run them to reproduce.

```
bb training/build_dataset.clj episodes --exp e02-baseline,e05-repl,e06-full,e07-check
bb training/build_dataset.clj trajectories --exp e05-repl --config repl --out /tmp/t.jsonl
```

- Development runs E02/E05–E07 (80 runs, 8 tasks): 170 repair episodes — 77 runtime
  exceptions, 46 failing tests, 30 compile errors, 17 reader errors. 114 of them (67%) are
  resolved within two turns: usable as correction examples as they are. 15 episodes lasted
  more than five turns (spirals), 28 were still open when the run ended.
- `repl` configuration, E05: 20 runs → 12 eligible → 11 trajectories over 6 tasks kept (K = 2).
  Whole-conversation length as counted by the server: median 7,367 tokens, maximum 24,091;
  6 of 11 fit in 8,192 tokens and 8 in 16,384.

Two consequences:

- **Sequence length.** Unsloth's Qwen4 recipe trains at 1,024 tokens. Agent trajectories need
  8k–32k. Memory for activations grows with length; whether 16k-token examples fit on one
  96 GB card with the 16-bit base is not known and must be measured first.
- **Volume.** Eleven trajectories on six tasks is a format test, not a training set. Public
  results that report gains used from about 1,000 (narrow skill, large base model) to 5,000+
  trajectories over hundreds or thousands of distinct tasks.

## Where enough tasks could come from

- **Seeded faults** (`mutants.clj`): single-token faults in a project that has tests; a mutant
  is kept only if the project's own test suite fails on it and still loads. The task is "the
  tests fail — find and fix the bug", the reference solution is the original file. Cheap
  (≈2.3 s per fault on a 76-test project), fully verified, model-free; narrow (bug fixing
  only, the failing tests are visible), and the faults are smaller than real bugs. Measured
  yield on one well-tested project: 33 tasks from 40 faults; a project with thin tests yields
  fewer, because undetected faults are discarded.
- **Commit replay** on open-source Clojure repositories with permissive licences: for a commit
  that changes source and tests, the task is the commit message / issue text, the hidden tests
  are the commit's tests, the reference is the commit. Needs per-repository environment
  preparation (dependencies offline, test command) — the expensive part.
- **Feature removal**: delete a function or a `defmethod` and its uses from a tested project,
  ask to re-implement it from its docstring. Verified by the tests that were there.
- **Translate-and-test** for plain language competence (the only recipe validated for a
  Lisp-family language in the literature): port tested functions from a high-resource
  language, keep what passes the translated tests.

Not recommended as a starting point: training on raw Clojure source (no verification, no
agent behaviour, licence mix), and training the model to balance delimiters or to predict
evaluation results — deterministic tools do both exactly and for free (report, sections on
repair and on the REPL).

## Studio route (the serving machine trains its own adapter)

The Unsloth Studio version on the serving machine supports LoRA training directly on the
served GGUF and attaches such adapters to the GGUF at load time (release notes of
v0.1.930-beta; routes read from the Studio source on 2026-12-11). **None of this was
executed**: every training and model-management route answers 403 to the inference-only key.

Outline, to be checked against the server's own `/openapi.json` before use:

1. `POST /v1/files` (multipart, `purpose=fine-tune`) with the JSONL.
2. `POST /v1/fine_tuning/jobs` with `{"model": "<served model>", "training_file": "<file id>",
   "method": {"type": "supervised", "supervised": {"hyperparameters": {"n_epochs": 2}}}}`.
   The native route `POST /api/train/start` exposes more (`max_seq_length`, `lora_r`,
   `target_modules`, `gguf_variant` to train on the served quantization).
3. `GET /v1/fine_tuning/jobs/{id}`, `/events`, `/checkpoints` to follow it.
4. Attach the resulting adapter GGUF in the model's run settings ("LoRA Adapter"); this
   reloads the model. Evaluate with `bb -m bench.run run …` exactly like the base model.

Operational facts that matter before starting: the machine has one inference slot and loads
one model at a time, so training competes with serving for the GPU, and attaching or
detaching an adapter means a model reload; the adapter is tied to the exact GGUF file it was
trained on; whether tool definitions and `reasoning_content` in the JSONL are rendered by the
Studio's dataset code the same way as by the serving template is unknown — compare token
counts with `meta.sequence_tokens` on a few examples first (`train_unsloth.py --dry-run` does
this for the Python route).

## Required infrastructure (estimates, not measurements)

| route | hardware | notes |
|---|---|---|
| Studio, GGUF base (the served `UD-Q3_K_XL`) | the serving GPU; ≈ inference footprint (≈18 GiB of weights) + activations + adapter state | vendor states training works on GGUF quantizations and, from v0.1.932, on small GPUs by spilling layers to disk; speed and quality at 16k-token sequences unknown |
| Python, 16-bit safetensors | Unsloth's general table: 76–96 GB for a 32–40B model with LoRA, at short sequences | adapter must then be converted to a llama.cpp LoRA GGUF; open upstream issues for Qwen4's merged attention tensors — prefer the Studio route for an adapter meant for the GGUF |
| Data generation | the inference server itself: ≈80 standalone-task runs per hour on one slot | 5,000 trajectories ≈ 60 hours of the single slot; parallel slots or a second machine shorten it proportionally |

## Risks to control

- **Contamination**: tasks from a repository the evaluation uses must not be trained on;
  `build_dataset.clj` refuses runs of validation and test tasks.
- **Overfitting to few tasks**: top-K per task, many tasks, validation by task not by run.
- **Forgetting / regressions outside Clojure**: evaluate the adapter on a small
  general-coding set as well; LoRA forgets less than full fine-tuning but learns less.
- **Harness lock-in**: an adapter trained on one tool surface can do worse on another;
  ship the adapter with the harness version it was trained for.
- **Licences**: Apache-2.0 base model; training tasks from repositories need licences that
  allow it (and the dataset should record repository, commit and licence per task).
- **Inference overhead**: a LoRA attached at load time costs a few percent of speed in
  llama.cpp unless merged; a merged model needs its own quantization.
