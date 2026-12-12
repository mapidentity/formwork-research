# Datasets: origin and licenses

| file | origin | license |
|---|---|---|
| `humaneval-clj.jsonl` | MultiPL-E's Clojure translation of HumanEval (`nuprl/MultiPL-E` on Hugging Face, configuration `humaneval-clj`, 161 problems), unchanged | see below |
| `humaneval-clj-fixed.jsonl` | the same, with the 71 prompts whose docstrings were not valid Clojure repaired for this study (journal entry E01) | see below; the repairs are offered under CC BY 4.0 as far as they are separable |
| `mbpp-clj.jsonl` | MultiPL-E's Clojure translation of MBPP (configuration `mbpp-clj`, 397 problems), unchanged | see below |
| `mbpp-clj-fixed.jsonl` | the same, with one prompt repaired | see below |
| `clj-semantics.jsonl`, `src/clj-semantics.txt` | written for this study; answers from a Clojure REPL | CC BY 4.0 (this repository's research license) |

## Terms of the third-party data

- **HumanEval** (Chen et al., 2021, "Evaluating Large Language Models Trained on Code"):
  Copyright (c) OpenAI, MIT License; the text is in
  [LICENSES/HumanEval-MIT.txt](LICENSES/HumanEval-MIT.txt).
- **MBPP** (Austin et al., 2021, "Program Synthesis with Large Language Models"), Google
  Research: CC BY 4.0, as declared on its dataset card
  (`google-research-datasets/mbpp` on Hugging Face). The license text is in
  [../../LICENSES/CC-BY-4.0.txt](../../LICENSES/CC-BY-4.0.txt). The Clojure files here are
  translations made by MultiPL-E, with changes as listed above.
- **MultiPL-E** (Cassano et al., 2023, "MultiPL-E: A Scalable and Polyglot Approach to
  Benchmarking Neural Code Generation"), which made the Clojure translations: its Hugging Face
  dataset card declares the MIT License. Its code repository
  (`github.com/nuprl/MultiPL-E`, read at commit `c9c7ed06b74d`) is under a "BSD 3-Clause
  License with Machine Learning Restriction", whose fourth condition reads: "The contents of
  this repository may not be used as training data for any machine learning model, including
  but not limited to neural networks." The full text is in
  [LICENSES/MultiPL-E-BSD-3-Clause-ML-restriction.txt](LICENSES/MultiPL-E-BSD-3-Clause-ML-restriction.txt).

Whether that condition covers the dataset as distributed on Hugging Face is not stated by its
authors. This repository keeps all notices and takes the cautious reading: **do not use these
files, or results that contain their prompts and tests, as training data.**
