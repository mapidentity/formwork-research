# Licensing

This repository holds two kinds of original work, under two licenses, and some third-party
material that keeps its own. No license here applies to anything the project does not own.

| what | where | license |
|---|---|---|
| **Research materials**: the report, the product proposal, the journal, the prior-art studies, the research brief, the methodology and task documentation, the experimental results (traces, diffs, test output, tables), the evaluation-prediction dataset | `report/`, `journal/`, `research/`, `results/`, `RESEARCH.md`, `README.md`, `MIGRATION.md`, `bench/README.md`, `bench/TASKS.md`, `training/README.md`, `bench/datasets/clj-semantics.jsonl`, `bench/datasets/src/`; the live-loop programme's documents: `loop/*.md`, `loop/heldout/*.md`, `loop/analysis/*.md`, `loop/tasks/*.md` | [CC BY 4.0](LICENSES/CC-BY-4.0.txt) |
| **Research software**: the benchmark harness, runners, sandbox, analysis scripts, task projects with their tests and reference solutions, edit items, the training pipeline, the research-era formwork implementation, the development container | `bench/` (except the documents and datasets named in the other rows), `training/` (code), `formwork/`, `.devcontainer/`; the live-loop programme's harness, sandbox, scripts, analysis code, tests, the pantry fixture and the development and calibration tasks (`loop/`, except its documents and the third-party material below) | [MIT](LICENSES/MIT.txt) |
| **Third-party datasets**: HumanEval and MBPP translated to Clojure by MultiPL-E, and the copies with repaired prompts derived from them | `bench/datasets/humaneval-clj*.jsonl`, `bench/datasets/mbpp-clj*.jsonl` | their own terms: see [bench/datasets/NOTICE.md](bench/datasets/NOTICE.md) |

Copyright (c) 2026 mapidentity, for the original work in both rows.

## Third-party material inside the original work

- **The live-loop programme's substrates.** conj-2026 and parens-to-production are third-party
  projects under the MIT License, used at the commits named in `loop/substrates.edn`. Their
  copyright notices are in their own repositories. The repository does not include their source
  trees, but parts of their code appear in:
  - the tasks' patches (context lines);
  - the results (agents' tool output and diffs).

  That code stays under its own license and notices. The live-loop results also contain text
  from Pi (MIT) and from formwork (MIT, this project's).

- **Experimental traces** in `results/` contain text produced by the tools the experiments ran:
  Pi's system prompt and tool descriptions (MIT), clojure-mcp's tool descriptions and output
  (EPL-2.0), clj-kondo, Babashka and Clojure messages, and the prompts and tests of the
  MultiPL-E problems in `results/e01`, `results/e14-*` and `results/e19-sampling` (see the
  dataset notice). That text stays under its own license; the CC BY 4.0 grant covers what the
  project contributed (the records, their structure, the analysis).
- **Model output.** Code and text in `results/` written by the models under study were
  generated during the experiments. They are research data; no claim is made on them beyond
  what the project may grant.
- **Quotations** in `research/prior-art/` and `report/` from other projects' source code,
  documentation and issues are attributed where they appear (repository and commit) and remain
  under their own licenses. No third-party code is redistributed in this repository otherwise.
- The **clones studied** for the prior-art reports were never part of this repository.

## Restrictions to keep in mind

The MultiPL-E code repository's license adds a condition that its contents "may not be used as
training data for any machine learning model". The Hugging Face dataset the files here were
taken from is labelled MIT. Until that is settled, treat the MultiPL-E-derived files, and the
results that contain their prompts and tests, as **not for use as training data**. The training
pipeline in `training/` builds its data from the agentic tasks written for this study, not from
these files, and no model was trained.

## Reviewed before publication

The whole history (every file of every commit) was checked on 2026-12-12 for credentials, API
keys, environment dumps, personal data, host-specific paths and caches: none were found. The
traces name the model server only by its container-network host name, which is not reachable
from outside that setup.
