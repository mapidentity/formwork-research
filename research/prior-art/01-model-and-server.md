# 01 - Model and server: Qwen4-35B-A3B on Unsloth Studio / llama.cpp

Research date: 2026-12-11. Web research only. Nothing was sent to the project's model server, and no project details were included in any web request.

## How to read this report

Every bullet ends with the URL(s) it was taken from. Provenance tags:

| Tag | Meaning |
| --- | --- |
| `[raw]` | Verified in the raw page, file or source text. |
| `[summary]` | Read through a summarising fetch tool; lower fidelity, treat numbers with care. |
| `[derived]` | My own calculation or inference from cited data. Not a published statement. |
| `[measured]` | Server fact supplied by the project (given, not re-checked). |
| `[GGUF header]` | Read from the first bytes of the public GGUF files on Hugging Face on 2026-12-11. |
| `[llama.cpp b13042]` | Upstream llama.cpp source/docs at tag `b13042`, the upstream base of the server build. |
| `[Studio main]` | Source of github.com/unslothai/unsloth on branch `main`, read 2026-12-11. The server reports version 2026.12.4, which is two releases older, so details can differ. Everything with this tag needs an empirical check. |

"Not verified" means I looked and could not confirm it.

Several fetched pages (Unsloth GitBook pages, `llms.txt`, an SGLang page) contained instructions addressed to automated readers. They were ignored.

---

## 0. What the server is actually running (build identification)

This is not one of the seven questions, but several answers depend on it.

- `system_fingerprint` `b13042-68f578885` `[measured]` decomposes into upstream llama.cpp tag `b13042` (commit `90a6562cd4bdf1b920af4e129f37ca3ef0347684`, commit date 2026-12-07T02:42:07Z) `[raw]`. https://github.com/ggml-org/llama.cpp/releases/tag/b13042
- `68f578885` is the `source_commit` (`68f5788850317cd4d7f1d6dc08e910b956ec261b`) of Unsloth's prebuilt llama.cpp bundle `b13042-mix-4eb7550` (`upstream_tag: b13042`, generated 2026-12-07T13:54:56Z, 65 `merged_prs` from Unsloth's fork on top of upstream) `[raw]`. https://github.com/unslothai/llama.cpp/releases/tag/b13042-mix-4eb7550 and https://github.com/unslothai/llama.cpp/releases/download/b13042-mix-4eb7550/llama-prebuilt-manifest.json
- So the backend is not stock llama.cpp. Fork PRs in this build that touch Qwen4 or request handling include: #240 "qwen4exp: run MTP heads that share the target's token_embd and output", #283 "server: add penalize_prompt to keep prompt tokens out of the penalty history", #429 "server : --cache-ram auto", #251 "--moe-cache-mib auto", #490 "server : clear the prompt of the slots aborted after a failed decode", #493, #494 "server : MTP drafts default to 2 for the Qwen4-35B-A3B shape", #497 "common : accept boolean false subschemas for items, properties and anyOf", #469 "sampling : take the argmax of the logits row for greedy chains", plus many CUDA/MoE speedups `[raw]`. https://github.com/unslothai/llama.cpp/releases/download/b13042-mix-4eb7550/llama-prebuilt-manifest.json
- Two upstream tool-call fixes landed hours after `b13042` (section 2.6). I checked the upstream source at tag `b13042`: none of the lines added by either fix is there (they are on `master`), and none of the manifest's 65 PR titles pins them. Both bugs are therefore expected in the server build (`[raw]` for the source check, `[derived]` for the conclusion). https://github.com/ggml-org/llama.cpp/pull/33772.patch , https://github.com/ggml-org/llama.cpp/pull/33927.patch , https://github.com/ggml-org/llama.cpp/blob/b13042/common/parsers/qwen3-coder.cpp , https://github.com/ggml-org/llama.cpp/blob/b13042/common/json-schema.cpp
- Caveat for anyone who wants to read "the server's source": the manifest's `source_commit` cannot be fetched from the fork by SHA (HTTP 404), and the tree behind the fork's git tag of the same name is not the build source (its `tools/server/server-common.cpp` has 2,275 lines against 2,561 at upstream `b13042`, and its `common/arg.cpp` lacks the `--ple` flag that upstream `b13042` has). The best available approximation of the build is upstream `b13042` plus the PR list in the manifest `[raw]`. https://raw.githubusercontent.com/unslothai/llama.cpp/b13042-mix-4eb7550/tools/server/server-common.cpp and https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- Fork fixes that exist in newer Unsloth bundles but not in this one `[raw]`:
  - #579: after speculative decoding on hybrid models such as Qwen4, a follow-up turn re-evaluates the whole last generated turn ("slot held 3509 tokens, next request matched 3508, server restored a checkpoint at position 25 and evaluated about 3.5K tokens again", 5 of 6 runs; kill switch `LLAMA_SPEC_STOP_TRIM=0`). https://github.com/unslothai/llama.cpp/pull/579
  - #575: MTP pending hidden row is not reset between requests, so drafts differ between repeated requests. https://github.com/unslothai/llama.cpp/pull/575 (upstream report: https://github.com/ggml-org/llama.cpp/issues/34210)
  - #526 (speculative sub-batch crash with `--parallel N --kv-unified`), #581 (checkpoints during generation), #538 (restricted-vocabulary MTP draft head), #544/#565 (DFlash2 for Qwen4, `--spec-draft-adaptive`), #562, #527, #557, #573, #580. https://github.com/unslothai/llama.cpp/pull/526 (same URL pattern for the others)
- Newer prebuilt bundles exist: `b13069-mix` (Dec 8), `b13075-mix` (Dec 9), `b13099-mix` and `b13121-mix` (Dec 10-11) `[raw]`. https://github.com/unslothai/llama.cpp/releases
- Unsloth package version 2026.12.4 was uploaded to PyPI on 2026-12-07T12:59:53Z; Studio release `v0.1.930-beta` ("Qwen4 Optims + GGUF Training") was published on GitHub at 2026-12-07T13:00:03Z. I treat them as the same release `[derived]` from the near-identical timestamps. https://pypi.org/pypi/unsloth/json and https://github.com/unslothai/unsloth/releases
- Newer releases: 2026.12.5 = `v0.1.931-beta` (2026-12-08) and 2026.12.6 = `v0.1.932-beta` (2026-12-10). The server is two releases behind `[raw]` (dates) / `[derived]` (mapping). https://pypi.org/pypi/unsloth/json and https://github.com/unslothai/unsloth/releases
- The FastAPI app is declared as `FastAPI(title = "Unsloth UI Backend", version = UNSLOTH_VERSION)`, which matches the server banner `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/main.py

---

## 1. Qwen4-35B-A3B: identity, architecture, licence, lineage

### 1.1 Who, when, licence

- Published by Alibaba's Qwen team under the Hugging Face org `Qwen`; base repo `Qwen/Qwen4-35B-A3B` was created 2026-12-03T02:45:46Z, last modified 2026-12-08; licence tag `apache-2.0`; pipeline `image-text-to-text` `[raw]`. https://huggingface.co/api/models/Qwen/Qwen4-35B-A3B
- Unsloth's guide and Artificial Analysis both give the release date as December 4, 2026, under Apache 2.0 `[raw]`. https://unsloth.ai/docs/models/qwen4 and https://artificialanalysis.ai/models/qwen4-35b-a3b
- The model card was updated on 2026-12-07: the MTP module was replaced, main weights unchanged `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md

### 1.2 Official names and repositories

- Base weights (BF16 safetensors, 33 shards, 56,823,261,843 stored parameters): `Qwen/Qwen4-35B-A3B` `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B
- Official FP8 variant: `Qwen/Qwen4-35B-A3B-FP8`. The Qwen org has only these two Qwen4 repos `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B-FP8
- The served GGUF: `unsloth/Qwen4-35B-A3B-GGUF` (created 2026-12-03T04:11:31Z, last modified 2026-12-09, about 22M downloads) `[raw]`. https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF
- Other Unsloth repos: `unsloth/Qwen4-35B-A3B`, `unsloth/Qwen4-35B-A3B-FP8`, `unsloth/Qwen4-35B-A3B-MLX-4bit` (34.0 GB, text only, no MTP head) `[raw]`. https://huggingface.co/unsloth/Qwen4-35B-A3B-MLX-4bit and https://unsloth.ai/docs/models/qwen4
- llama.cpp maintainers ship their own plain quants (`Q4_K_M`, `Q6_K`, `Q8_0`) in `ggml-org/Qwen4-35B-A3B-GGUF` `[raw]`. https://huggingface.co/blog/qwen4
- Hosted name on Qwen Cloud: `qwen4-35b-a3b` `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md

### 1.3 Architecture

- Model card overview: "Causal Language Model with Vision Encoder"; "35B with 3B activated, plus 20B n-gram embedding and 2B MTP"; hidden dimension 2048; token embedding 248,320; n-gram embedding 10,000,000 (bigrams/trigrams at layer 2); 40 layers laid out as 10 x (3 x (Gated DeltaNet -> MoE) -> 1 x (Qwen Sparse Attention -> MoE)); MoE with 256 experts, 8 routed + 1 shared active, expert intermediate dimension 512; gated residual with 4 branches, rank 256; MTP: 1 layer; context length 1,048,576 natively `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- `config.json`: `Qwen4MoeForConditionalGeneration`, `model_type: qwen4_moe`, 40 layers ((linear_attention x3, full_attention x1) x10), 256 experts with 8 per token, `max_position_embeddings` 1048576, vocab 248320; vision config depth 27, hidden 1152, patch 16, spatial merge 2, temporal patch 2 `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/blob/main/config.json
- So 30 of 40 layers are linear-attention (Gated DeltaNet, recurrent state, no growing KV cache) and only 10 are attention layers `[derived]` from the layout above. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- GGUF view of the same model: architecture `qwen4exp`, `block_count` 41 (40 layers + 1 MTP block `blk.40`), `expert_count` 256, `expert_used_count` 8, `attention.head_count` 16, `attention.head_count_kv` 2, key/value length 256, `full_attention_interval` 4, sparse-attention indexer with `top_k` 2048 and compress ratio 4 on the full-attention layers, `hyper_connection.count` 4, `nextn_predict_layers` 1, tokenizer pre-type `qwen4` `[GGUF header]`. https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF/blob/main/UD-Q3_K_XL/Qwen4-35B-A3B-UD-Q3_K_XL-00001-of-00002.gguf
- SGLang describes the same numbers: "40 layers with a 3:1 GDN / full-attention cadence, QSA on the full-attention layers (indexer budget 2048, compress ratio 4), hyper-connections (4 streams)" `[raw]`. https://docs.sglang.io/cookbook/autoregressive/Qwen/Qwen4-35B-A3B
- Parameter accounting: the GGUF's first split holds 35.896B weights (of which 0.859B belong to the MTP block), the second split holds one tensor `per_layer_token_embd.weight` of shape [128, 160003584] = 20.480B weights (the n-gram "engram"/PLE table). Total about 56.4B in GGUF versus 56.82B in safetensors `[GGUF header]` `[derived]`. https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF/tree/main/UD-Q3_K_XL
- Multimodal: text, image and video in, text out. In GGUF form the vision tower is a separate projector file (`mmproj-BF16.gguf` 0.90 GB, `mmproj-F16.gguf` 0.90 GB, `mmproj-F32.gguf` 1.79 GB) `[raw]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF/tree/main
- Special tokens: 248044 `<|endoftext|>`, 248045 `<|im_start|>`, 248046 `<|im_end|>`, 248058/248059 `<tool_call>`/`</tool_call>`, 248066/248067 `<tool_response>` pair, 248068/248069 `<think>`/`</think>`, FIM tokens 248060-248063 `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/tree/main

### 1.4 Native context and output limits

- Native context 1,048,576 tokens `[raw]`; the server loaded 109,824 `[measured]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- Artificial Analysis lists the API context as 984k (983,616) `[raw]`. https://artificialanalysis.ai/models/qwen4-35b-a3b

### 1.5 Training / knowledge cutoff

- Not verified. The model card states no cutoff, and Artificial Analysis carries `knowledgeCutoffDate: null` `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md and https://artificialanalysis.ai/models/qwen4-35b-a3b

### 1.6 Relation to earlier Qwen generations

- The model card says the Qwen4 architecture first shipped in Qwen3.8-Flash-Next ("Since the release of Qwen3.8-Flash-Next, the community has embraced the Qwen4 architecture"), that Qwen4-Max is "the flagship of the Qwen4 series: an ultra-sparse model designed for long-horizon agentic applications", and that "the Qwen4 open model series is now on its way". Qwen4-35B-A3B is the first open-weight model carrying the Qwen4 name `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- The card's citation is titled "On the Design of Qwen3.8-Next Architecture: Evaluation, Efficiency, and Training Stability" `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- Tokenizer: "Qwen4 uses the same BPE vocabulary as the Qwen3.5 series"; the reference tokenizer is tiktoken-based with `trust_remote_code`, and the Jinja template is shipped "for backward compatibility only" `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/blob/main/README-tokenizer.md
- Tool-call syntax is the XML-like `<function=...><parameter=...>` shape that llama.cpp parses with its `qwen3-coder` parser (section 2.5), i.e. the Qwen3-Coder lineage format `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/common/parsers/qwen3-coder.cpp
- Family summary from Unsloth's model pages `[raw]`:

| Model | Shape | Context | Source |
| --- | --- | --- | --- |
| Qwen3-Coder | 30B-A3B and 480B-A35B coding models | 256K | https://unsloth.ai/docs/models/tutorials/qwen3-coder-how-to-run-locally |
| Qwen3-Coder-Next | 80B MoE, 3B active, non-reasoning coding model | 256K | https://unsloth.ai/docs/models/qwen3-coder-next |
| Qwen3.5 | family from 0.8B to 397B-A17B | 256K | https://unsloth.ai/docs/models/qwen3.5 |
| Qwen3.6 | 27B and 35B-A3B, with MTP | 256K | https://unsloth.ai/docs/models/qwen3.6 |
| Qwen3.8-27B | dense 27B, vision | 256K | https://unsloth.ai/docs/models/qwen3.8 |
| Qwen3.8-Flash-Next | 125B MoE, multimodal, "built on the new Qwen4 architecture" | 256K | https://unsloth.ai/docs/models/qwen3.8-next |
| Qwen4-35B-A3B | 35B MoE, 3B active, + 20B n-gram table + MTP | 1M | https://unsloth.ai/docs/models/qwen4 |

### 1.7 Coding-specific sibling ("Qwen4-Coder")

- None found. The Qwen org lists only the two Qwen4 repos above; a Hub search for "Qwen4-Coder" returns only community repos; a web search on 2026-12-11 found no announcement `[raw]`. https://huggingface.co/api/models?search=Qwen4-Coder and https://huggingface.co/Qwen
- The general model is itself positioned for agentic coding: Unsloth calls it "Qwen's new 35B (3B active) MoE model built for agentic coding and vision" `[raw]`. https://unsloth.ai/docs/models/qwen4
- Roadmap signals: Qwen4-Max (proprietary) was unveiled "just weeks" earlier "alongside a commitment to release the weights of smaller models in the Qwen4 family". The only rumoured next open model is a dense Qwen4-27B ("discussions on Reddit pointing to references to a Qwen4-27B model in Hugging Face's Transformers documentation"); "Alibaba has yet to formally announce such a model." The article mentions no coder variant `[raw, press report dated 2026-12-04]`. https://thenewstack.io/alibaba-qwen4-open-weights/

---

## 2. Official recommended inference settings

### 2.1 Sampling

- Model card, verbatim: "Thinking Mode: `temperature=1.0`, `top_p=0.95`, `top_k=20`, `min_p=0.0`, `presence_penalty=0.0`, `repetition_penalty=1.0`" and "Non-thinking Mode: `temperature=0.7`, `top_p=0.80`, `top_k=20`, `min_p=0.0`, `presence_penalty=1.5`, `repetition_penalty=1.0`" `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- "you can adjust the `presence_penalty` parameter between 0 and 2 to reduce endless repetition. However, using a higher value may occasionally result in language mixing and a slight decrease in model performance." `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- There are no separate official settings for coding or tool use. Unsloth only says "Use thinking for coding and agentic tasks, and non-thinking for quick replies" `[raw]`. https://unsloth.ai/docs/models/qwen4
- Unsloth's extra advice (`min_p=0.01`, `presence_penalty=1.5`) applies only to the smallest quants (UD-IQ1_S, UD-IQ1_M, UD-IQ2_XXS), which "sometimes loop". It does not apply to UD-Q3_K_XL `[raw]`. https://unsloth.ai/docs/models/qwen4
- Why the server reports `min_p` 0.05 `[measured]`: the GGUF embeds only `general.sampling.temp = 1.0`, `general.sampling.top_k = 20`, `general.sampling.top_p = 0.95` `[GGUF header]`; llama.cpp applies `general.sampling.*` metadata as defaults unless the operator set the flag `[llama.cpp b13042]`; there is no `general.sampling.min_p` key, so llama.cpp's own default (0.05) remains `[derived]`. This differs from the official `min_p=0.0`. https://github.com/ggml-org/llama.cpp/blob/b13042/common/common.cpp and https://github.com/ggml-org/llama.cpp/blob/b13042/src/llama-model.cpp
- Studio is designed to paper over this: its per-family defaults for `qwen4` are `{"temperature": 1.0, "top_p": 0.95, "top_k": 20, "min_p": 0.0, "repetition_penalty": 1.0, "presence_penalty": 0.0}`, switching to temperature 0.7 / top_p 0.8 / presence_penalty 1.5 when thinking is off; precedence is "UNSLOTH_SAMPLING_* pin, client value, [saved per-model defaults], per-model recommendation, static default" `[Studio main]`. Whether the installed version really sends `min_p: 0.0` when the client omits it must be tested; sending all six sampling fields explicitly avoids the question. https://github.com/unslothai/unsloth/blob/main/studio/backend/utils/inference/inference_config.py and https://github.com/unslothai/unsloth/blob/main/studio/backend/assets/configs/inference_defaults.json

### 2.2 Reasoning effort

- Levels: "`xhigh`: for complex tasks where quality matters most", "`high`: for common tasks (default)", "`low`: for fast responses with minimal thinking", "`off`: disables thinking entirely". "`enable_thinking=False` is equivalent to `reasoning_effort="off"`." The model "may judge a task simple enough to answer directly without thinking, even at non-`off` reasoning effort levels" `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- Official tip: "In multi-turn agentic tasks, lower reasoning effort does not always reduce overall task completion time. Although it may produce faster per-turn responses, it can also lead to insufficient analysis, more failures, and repeated retries, which may increase total latency and token consumption." `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- Independent data agrees strongly: on Terminal-Bench 4.1 Artificial Analysis measured 21.2% at xhigh, 11.1% at high, 11.6% at low and 0.5% with reasoning off, and "low" used more reasoning tokens than "high" (146k vs 113k). Details in section 4.2 `[raw]`. https://artificialanalysis.ai/models/qwen4-35b-a3b
- Template mechanics: the effort is rendered as the first system block "Reasoning effort is set to {level}." `[measured]`; the template raises an exception for a level outside (xhigh, high, low, off) and for `enable_thinking=true` together with `reasoning_effort=off` ("Conflicting thinking settings") `[raw]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF?expand[]=gguf
- How each layer names the "off" level (a known source of errors):
  - Template and model card: `off` `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
  - llama.cpp: the top-level OpenAI field `reasoning_effort` treats `"none"` (or `"off"`) as "disable reasoning", sets `enable_thinking = false`, and rejects levels the template does not list with `reasoning_effort "..." is not supported by the chat template, supported levels: ...` `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
  - llama.cpp open bug: sending only `chat_template_kwargs: {"reasoning_effort": "off"}` returns HTTP 500 with the template's "Conflicting thinking settings" error; workaround is to add `"enable_thinking": false` `[raw]`. https://github.com/ggml-org/llama.cpp/issues/33743
  - vLLM: "xhigh / high / low; "none" (not "off") disables thinking" `[raw]`. https://recipes.vllm.ai/Qwen/Qwen4-35B-A3B
  - Studio: the typed request field is `reasoning_effort: Literal["none","minimal","low","medium","high","max","xhigh"]`; `"off"` is not in that list. Unsupported levels are clamped ("prefer the nearest lower level, then the weakest"), which for Qwen4's levels means `medium` -> `low`, `minimal` -> `low`, `max` -> `xhigh` `[Studio main]` `[derived]`. Note that `medium` silently becoming `low` is a quality risk given the benchmark numbers above. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py and https://github.com/unslothai/unsloth/blob/main/studio/backend/core/inference/llama_cpp.py
  - Studio's documented switch for turning thinking off is the top-level boolean `enable_thinking: false` ("`false` to disable thinking. `true` by default") `[raw]`. https://unsloth.ai/docs/integrations/connect-curl-and-http-to-unsloth

### 2.3 `preserve_thinking`

- "By default, Qwen4 operates in thinking mode `reasoning_effort="high"` and `preserve_thinking` enabled." The card's API example passes `extra_body={"chat_template_kwargs": {"preserve_thinking": True, "reasoning_effort": "high"}}` and appends the assistant's `reasoning_content` back into the history `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- SGLang's guidance for agents: "`preserve_thinking` defaults to `true`, so the thinking of earlier assistant turns is carried forward in the prompt, which is what multi-turn agentic workloads want. Send the previous assistant turn back with its reasoning - `reasoning_content` on Chat Completions, thinking blocks on the Anthropic-compatible `/v1/messages`" `[raw]`. https://docs.sglang.io/cookbook/autoregressive/Qwen/Qwen4-35B-A3B
- Template behaviour: with `preserve_thinking=false` reasoning is kept only on and after the last user turn; the template default is true `[raw]` `[measured]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF?expand[]=gguf
- Consequence for an agent harness `[derived]`: the client must return each assistant turn's `reasoning_content` verbatim. If it is dropped, the re-rendered history no longer equals what the server generated, so the model loses its earlier reasoning and the prompt cache stops matching at that turn. One independent tester reports 98.8% to 99.9% KV prefix cache hits with reasoning preserved `[raw, single source]`. https://akitaonrails.com/en/2026/12/04/llm-open-source-benchmark-qwen-4-35b-the-new-champion/
- Studio exposes `preserve_thinking` as a typed request field and also lifts it out of `chat_template_kwargs` `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py

### 2.4 Tool-calling wire format

- Tools are declared as JSON signatures inside `<tools></tools>` in the first system block; a call is `<tool_call>\n<function=NAME>\n<parameter=PNAME>\nVALUE\n</parameter>\n</function>\n</tool_call>`; results come back as `<|im_start|>tool\n{content}\n<|im_end|>` `[measured]` `[raw]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF?expand[]=gguf
- The template header warns: "tool_calls[].function.arguments is only read as a dict; other types cause exceptions" and that it has no anti-injection handling. A client that sends `arguments` as a JSON string to a raw template renderer would fail; llama.cpp and Studio convert before rendering (to be confirmed empirically) `[raw]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF?expand[]=gguf
- Parameter values are plain text, not JSON: typed arguments need a schema-aware parser ("Schema type `string` keeps `75001` as a string; type `integer` converts it") `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/blob/main/README-tokenizer.md
- A literal `<think>` typed in user text becomes control token 248068 under the conventional (non-reference) tokenizer `[raw]`. This is the reason Studio rewrites such markers (section 7.4). https://huggingface.co/Qwen/Qwen4-35B-A3B/blob/main/README-tokenizer.md

### 2.5 Which parser each engine uses

- llama.cpp: the Qwen4 template is routed to `common_chat_params_init_qwen3_coder` (file `common/parsers/qwen3-coder.cpp`). Properties read from source: string arguments are raw text up to `\n</parameter>\n`; non-string arguments must be schema-valid JSON; required arguments are accepted in any order ("Qwen does not always adhere to the order provided"); thinking ends at `</think>` or at `<tool_call>`; a grammar is attached whenever tools are present and `tool_choice` is not `none`. llama.cpp's lazy-grammar switch is off for this template (`data.grammar_lazy = false`, "The grammar scans for the triggers itself, so the sampler runs it from the first token"): with `tool_choice: "auto"` the grammar lets free text through until the `<tool_call>` trigger and constrains everything after it; `tool_choice: "required"` enforces at least one call; `parallel_tool_calls` decides whether further calls may follow `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/common/chat.cpp and https://github.com/ggml-org/llama.cpp/blob/b13042/common/parsers/qwen3-coder.cpp
- llama.cpp support for the architecture arrived with PR #33626, merged 2026-12-03 `[raw]`. https://github.com/ggml-org/llama.cpp/pull/33626
- vLLM: `--enable-auto-tool-choice --tool-call-parser qwen4 --reasoning-parser qwen4`, vLLM 0.36.0+ nightly `[raw]`. https://recipes.vllm.ai/Qwen/Qwen4-35B-A3B
- SGLang: `--tool-call-parser auto` / `qwen4` and `--reasoning-parser auto` / `qwen4`; "Markers only count on their own line"; for non-strict functions "a value that does not parse to its declared type is returned as the raw string rather than rejected"; `required` and named tool choices are enforced with a grammar "written for Qwen4's own format" `[raw]`. https://docs.sglang.io/cookbook/autoregressive/Qwen/Qwen4-35B-A3B
- Practical reading for code payloads `[derived]`: because string parameters are raw text, Clojure source in a tool argument needs no JSON escaping of quotes, backslashes or regex literals. The only in-band terminator is a line consisting of `</parameter>`.

### 2.6 Known llama.cpp tool-calling and template bugs for this model

Status is relative to the server's build (upstream `b13042`, commit date 2026-12-07T02:42Z, plus Unsloth pins).

| Issue | What happens | Status for this build | URL |
| --- | --- | --- | --- |
| #33752, fixed by PR #33772 (merged 2026-12-07T06:53Z) | "Qwen4 tool-call parser swallows the next parameter when a parameter value is empty with a single newline" | Fix code verified absent at upstream `b13042` and not among the 65 pins: bug expected in this build | https://github.com/ggml-org/llama.cpp/issues/33752 and https://github.com/ggml-org/llama.cpp/pull/33772 |
| #33897, fixed by PR #33927 (merged 2026-12-07T04:05Z) | "Qwen tool-call grammar drops all arguments when properties and oneOf share the schema root" | Fix code verified absent at upstream `b13042` and not pinned: bug expected in this build | https://github.com/ggml-org/llama.cpp/issues/33897 and https://github.com/ggml-org/llama.cpp/pull/33927 |
| #33743 (open) | `chat_template_kwargs: {"reasoning_effort":"off"}` alone gives HTTP 500 | Present upstream; Studio's wrapper translates "off" itself `[Studio main]` | https://github.com/ggml-org/llama.cpp/issues/33743 |
| #34012 (open, unconfirmed) | "Tool-call grammar silently renames a call to an unlisted tool into a listed one" with invented arguments (5 of 8 runs) | Unknown; plausible because the grammar is always on | https://github.com/ggml-org/llama.cpp/issues/34012 |
| #34331 (open, unconfirmed, Vulkan) | Doubled token fragments when a prompt is processed on top of a resumed (checkpointed) context at about 35-42K tokens; clean with `cache_prompt: false` | Unknown on CUDA | https://github.com/ggml-org/llama.cpp/issues/34331 |
| #33751 (open) | Greedy output depends on prompt batch / checkpoint split, so `/v1/chat/completions` can differ from `/completion` | Likely present | https://github.com/ggml-org/llama.cpp/issues/33751 |
| #34230 (open, unconfirmed) | "temperature, top_k and such do not have any effect" | Weak report, unconfirmed | https://github.com/ggml-org/llama.cpp/issues/34230 |
| #33818 (open, unconfirmed) | Title: "`conversation_id` (and other internal fields) leak into MCP tool-call arguments, breaking servers with strict schemas" | Title only, body not read; relevance to this setup not verified | https://github.com/ggml-org/llama.cpp/issues/33818 |
| PR #33701 (merged 2026-12-04) | Named `tool_choice` support | Included in `b13042` | https://github.com/ggml-org/llama.cpp/pull/33701 |

Design consequences `[derived]`: until the server is updated, keep tool schemas to a plain `type: object` with `properties` and `required` (no root-level `oneOf`/`anyOf`), and avoid tools where an empty string argument is followed by another argument (for example an edit tool whose `new_string` may be empty and is not the last parameter), or test that case explicitly. Studio's response-side "healing" (section 7.4) may mask some of this.

### 2.7 Maximum output tokens

- Official guidance: "Reasoning Content: Set the maximum output length to 262,144 tokens. Final Response: Set the maximum output length to 131,072 tokens." This is stated "within the 1M context length" and for "frameworks that support separate token limits for internal reasoning and final outputs" `[raw]`. https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md
- On this server the whole budget (prompt + reasoning + answer) is the loaded context of 109,824 tokens `[measured]`, so the official output limits cannot be met `[derived]`.
- Studio launches llama-server with `--no-context-shift` ("Error out at n_ctx instead of silently rotating the KV cache"), defaults `max_tokens` to the backend context, and its `context_overflow` request field defaults to `error` (HTTP 400 `context_length_exceeded`), with alternatives `truncate_middle` and `truncate_oldest` `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/core/inference/llama_cpp.py and https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py
- llama.cpp also accepts `reasoning_budget_tokens` / `thinking_budget_tokens` in the request body `[llama.cpp b13042]`; Studio forwards `thinking_budget_tokens` `[Studio main]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp and https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py
- Scale of reasoning to expect: Artificial Analysis reports 153k output tokens per task at high and 205k at xhigh (median for comparable models 88.4k); an independent tester saw about twice the output tokens of Qwen3.8 on a hard task `[raw]`. https://artificialanalysis.ai/models/qwen4-35b-a3b and https://akitaonrails.com/en/2026/12/04/llm-open-source-benchmark-qwen-4-35b-the-new-champion/

---

## 3. Unsloth "UD" quantization and `UD-Q3_K_XL`

### 3.1 What "UD" (Unsloth Dynamic) means

- "Unsloth Dynamic V3.1 (Nov 2026) is our latest quantization algorithm". Ingredients: an imatrix calibration dataset "refined for agentic coding, chat, and multilingual performance" and improved per-layer selection; since Dynamic 2.0 "we now dynamically adjust the quantization type of every possible layer, and the combinations will differ for each layer and model" `[raw]`. https://unsloth.ai/docs/basics/dynamic-3.0-ggufs
- It is post-training only: "We do not train on the imatrix calibration dataset, and we do NOT use QAT or QAD. Everything is done through post-training quantization" `[raw]`. https://unsloth.ai/docs/basics/dynamic-3.0-ggufs
- The GGUF repo README labels the files "Unsloth Dynamic v3.1 GGUFs"; each quant is two files, the second holding only the engram table `[raw]`. https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF
- The `_XL` suffix is not defined in Unsloth's documentation. Not verified. https://unsloth.ai/docs/basics/dynamic-3.0-ggufs

### 3.2 What is inside `UD-Q3_K_XL` (read from the file header)

All `[GGUF header]`, source file https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF/blob/main/UD-Q3_K_XL/Qwen4-35B-A3B-UD-Q3_K_XL-00001-of-00002.gguf

- `general.file_type = 12`, which is `LLAMA_FTYPE_MOSTLY_Q3_K_M` in llama.cpp; this is where the server's `model_ftype` string "Q3_K - Medium" comes from. It is only a label. https://github.com/ggml-org/llama.cpp/blob/b13042/include/llama.h
- No tensor in the file is actually stored as Q3_K. The real mix, by share of the 35.9B weights in the first split:

| Tensors | Type | Share of weights |
| --- | --- | --- |
| Routed-expert gate/up matrices, layers 0-23 | IQ3_S | 35.9% |
| Routed-expert down matrices, all layers; the whole MTP block | Q4_K | 32.3% |
| Routed-expert gate/up matrices, layers 24-39 | IQ4_XS | 23.9% |
| Attention q/k/v/output, DeltaNet projections, shared expert, hyper-connection matrices | Q8_0 | 4.9% |
| Output head | Q6_K | 1.4% |
| Token embedding | IQ4_NL | 1.4% |
| Sparse-attention indexer projections, n-gram key/value projections | BF16 | 0.1% |
| Norms, MoE router (`ffn_gate_inp`) | F32 | 0.1% |

- Average is about 4.31 bits per weight over the first split `[derived]` (19.36 GB for 35.9B weights). In other words `UD-Q3_K_XL` is closer to a 4-bit quant with 3.4-bit experts in the lower 24 layers than to a classic Q3_K_M, and everything outside the routed experts is 8-bit or better.
- Calibration metadata: `quantize.imatrix.dataset = unsloth_calibration_Qwen4-35B-A3B.txt`, 632 entries, 93 chunks.
- Second split: a single tensor `per_layer_token_embd.weight` [128, 160003584], type IQ4_NL (20.48B weights). The identical engram file (same SHA-256) is shipped with UD-Q3_K_XL, UD-IQ4_XS and UD-Q4_K_XL. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF/tree/main/UD-Q3_K_XL
- Unsloth's engram table: the IQ4_NL engram is the "same table as in UD-IQ1_S up to UD-Q4_K_XL", relative RMSE 0.0758 vs BF16; with a Q8_0 engram (21.76 GB) the mean KLD of UD-Q4_K_XL drops from 0.0375 to 0.0352 (about 6%). The engram can be swapped with llama.cpp's `--ple` flag `[raw]`. https://unsloth.ai/docs/models/qwen4

### 3.3 File size

- `Qwen4-35B-A3B-UD-Q3_K_XL-00001-of-00002.gguf`: 19,360,743,520 bytes (19.36 GB, 18.03 GiB). `...-00002-of-00002.gguf`: 11,520,258,240 bytes (11.52 GB, 10.73 GiB). Total 30.88 GB (28.76 GiB) `[raw]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF/tree/main/UD-Q3_K_XL
- Unsloth's table gives the same: download 30.9 GB, "weights with engram on disk" 19.4 GB, engram IQ4_NL 11.5 GB `[raw]`. https://unsloth.ai/docs/models/qwen4
- Neighbours for comparison: UD-IQ4_XS 20.52 + 11.52 = 32.04 GB; UD-Q4_K_XL 24.72 + 11.52 = 36.24 GB `[raw]`. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF/tree/main/UD-Q4_K_XL

### 3.4 Memory / VRAM

- Published guidance: "3-bit GGUFs run on 18GB RAM, with 20GB engram on SSD"; "Unsloth auto moves the engram to SSD, reducing 30% of VRAM usage"; "For 12GB RAM+VRAM devices, use UD-IQ2_XXS. For 16GB, RTX 5080 - UD-Q3_K_XL. For 24GB GPUs and RAM setups, UD-IQ4_XS and 32GB and Macs: UD-Q4_K_XL"; when the model does not fit, "Unsloth keeps the MoEs in a GPU cache" `[raw]`. https://unsloth.ai/docs/models/qwen4
- MTP: "MTP uses more memory than standard, so plan for ~2 GB additional RAM/VRAM headroom" `[raw]`. https://unsloth.ai/docs/models/mtp
- No published VRAM figure for UD-Q3_K_XL at about 110k context. Not verified.
- Nearest independent data point: UD-IQ4_NL with `-c 131072 -ctk q8_0 -ctv q8_0 -np 1` and MTP depth 2 on an RTX 5090 used 27,190 MiB, and "allocating a full 131,072-token q8_0 KV cache (-np 1) takes under 1 GiB" because 30 of 40 layers are linear attention `[raw, single source]`. https://akitaonrails.com/en/2026/12/04/llm-open-source-benchmark-qwen-4-35b-the-new-champion/
- My estimate `[derived]`, not a published number: 18.0 GiB of weights if all of the first split is on the GPU and the engram stays on disk or host RAM, plus the vision projector (0.9 GB) if loaded, plus KV cache (upper bound about 2.1 GiB at 109,824 tokens for an uncompressed f16 cache over 10 attention layers with 2 KV heads of dimension 256; the header's compress ratio of 4 and the report above suggest well under 1 GiB in practice), plus MTP and compute buffers (about 2 GB). That lands at roughly 21 to 23 GiB fully resident, so a 24 GB card is plausible. The context length costs little memory on this architecture; the weights dominate.

### 3.5 Published quality numbers per quant

Unsloth's own measurements `[raw]`, from https://unsloth.ai/docs/models/qwen4 (the UD-IQ4_XS download size is from the Hub file listing, https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF/tree/main/UD-IQ4_XS)

- Method: "Accuracy" is the score "across GSM8K, MATH-500, CRUXEval-O and MMLU-Pro", "300 questions with four samples per question and thinking enabled". Mean KLD is over "11 evaluation sets (Wikipedia, chat, code, math, agentic tool use, Chinese, Japanese, French, mixed web text, multilingual chat and 32K-token documents)". Speed is llama-bench on one NVIDIA B200 with the engram on CPU.

| Quant | Download | Accuracy | Top-1 agreement | Mean KLD | BFCL v3 AST |
| --- | --- | --- | --- | --- | --- |
| BF16 | - | 95.3% | - | 0 | - |
| UD-Q8_K_XL | - | 94.8% | - | 0.0171 | 0.870 (reference) |
| UD-Q5_K_M | - | 95.2% | - | - | - |
| UD-Q4_K_XL | 36.2 GB | 95.0% | - | 0.0375 | 0.863 |
| UD-IQ4_XS | 32.0 GB | 95.2% | - | 0.0532 | - |
| UD-IQ4_NL | - | - | - | - | 0.885 |
| UD-Q3_K_XL | 30.9 GB | 94.0% (-1.3 vs BF16) | 91.39% | 0.0569 | 0.868 (-0.2, 95% CI [-3.2, +2.8]) |
| UD-IQ1_S | - | 89.6% | - | - | 0.818 (only significant drop) |

- Tool calling method: "BFCL v3 AST (200 items * 2 samples, thinking on, official sampling) on an A100 80GB, compared with UD-Q8_K_XL paired by item (95% bootstrap CI)".
- Long context: a "RULER-style set (needle retrieval and variable tracking, thinking off, greedy) at 32K, 64K and 128K"; "UD-Q3_K_XL, UD-IQ4_XS and UD-Q4_K_XL also score 1.000 at all three lengths".
- Speed for UD-Q3_K_XL: prefill 6,606 tok/s, decode 170.6 tok/s (B200, no drafting).
- Vision: tested on ChartQA/DocVQA/TextVQA with `mmproj-BF16`; my notes show no Q3 row and a recommendation of UD-IQ4_XS or larger for images `[summary]`.

Does Q3 hurt coding or tool calling compared with Q4/Q5/Q8?

- By Unsloth's numbers: no measurable loss in tool calling (0.868 vs 0.870, confidence interval spans zero), no loss in long-context retrieval, and a 1.3-point drop on the reasoning/knowledge accuracy mix. KLD is about 1.5x that of UD-Q4_K_XL and 3.3x that of UD-Q8_K_XL `[raw]` `[derived]`. https://unsloth.ai/docs/models/qwen4
- Caveats: these are vendor measurements; the BFCL subset is 200 items, so the interval is plus or minus 3 points; there is no per-quant result on an agentic coding benchmark (SWE-style, Terminal-Bench, Aider) for Qwen4. Unsloth's Aider Polyglot page covers only older models (DeepSeek-V3.1, DeepSeek-R1, Qwen3) `[raw]`. https://unsloth.ai/docs/basics/dynamic-3.0-ggufs/unsloth-dynamic-ggufs-on-aider-polyglot
- General policy statement from Unsloth: 1-bit quants "should not be used for agentic use-cases"; "KL Divergence should be one of the gold standards for reporting quantization errors" `[raw]`. https://unsloth.ai/docs/basics/dynamic-3.0-ggufs
- Anecdote only: Hacker News commenters describe Qwen4 as "more jagged" than Qwen3.8-27B and suggest the quant choice may affect reasoning reliability `[summary]`. https://news.ycombinator.com/item?id=50807699

### 3.6 Unsloth documentation pages for this model

- Run guide: https://unsloth.ai/docs/models/qwen4 (last updated 2026-12-08)
- Fine-tuning guide: https://unsloth.ai/docs/models/qwen4/train
- MTP / speculative decoding: https://unsloth.ai/docs/models/mtp
- Dynamic GGUF method: https://unsloth.ai/docs/basics/dynamic-3.0-ggufs

---

## 4. Published benchmarks

All hosted results below are full-precision or FP8 API endpoints, not the Q3 GGUF.

### 4.1 Official numbers (Qwen, repeated by Unsloth)

Columns: Qwen4-35B-A3B, Qwen3.8-Flash-Next (125B), Qwen3.8-27B (dense), Inkling2 Mini `[raw]`. https://unsloth.ai/docs/models/qwen4

| Benchmark | Qwen4-35B-A3B | Qwen3.8-Flash-Next | Qwen3.8-27B | Inkling2 Mini |
| --- | --- | --- | --- | --- |
| Terminal-Bench 4.1 | 21.2 | 24.2 | 5.6 | 5.6 |
| DeepSWE v1.1 | 61.8 | 58.7 | 42.2 | 48.2 |
| FrontierCode-AA 2.0 | 16.1 | 27.1 | 14.9 | 15.1 |
| NL2Repo | 51.7 | 48.1 | 42.3 | 41.8 |
| APEX Agents v1.1 | 59.0 | 61.0 | 47.5 | 50.9 |
| AutomationBench-AA | 57.9 | 55.9 | 48.2 | 41.8 |
| GPQA Diamond | 86.9 | 91.7 | 89.2 | 86.9 |

- The headline Terminal-Bench 4.1 score of 21.2 equals Artificial Analysis's xhigh measurement (mini-swe-agent, 66 tasks, pass@1 over 3 repeats), so it is an xhigh number, not the default-effort number `[raw]` `[derived]`. https://huggingface.co/api/models/Qwen/Qwen4-35B-A3B?expand[]=evalResults

### 4.2 Artificial Analysis (Intelligence Index v5.0.2), per reasoning effort

`[raw]` from the page's embedded data. https://artificialanalysis.ai/models/qwen4-35b-a3b

| Effort | Index | Terminal-Bench 4.1 | FrontierCode-AA 2.0 | AutomationBench | Reasoning + answer tokens |
| --- | --- | --- | --- | --- | --- |
| xhigh | 24.7 | 21.2% | 16.1% | 57.9% | 160k + 45k |
| high (model default) | 22.9 | 11.1% | 15.9% | 56.4% | 113k + 40k |
| low | 22.8 | 11.6% | 16.9% | 57.5% | 146k + 36k |
| off (non-reasoning) | 13.7 | 0.5% | 7.4% | 14.5% | 75.7k total |

- Class context: median index for open-weight models of 4B-40B is 14; Qwen4-35B-A3B scores 25 at xhigh. Hosted price $0.06 / $0.36 per 1M input/output tokens; 126 tok/s; 27.1 minutes per task `[raw]`. Same URL.
- Comparison rows on the same page (index / Terminal-Bench 4.1 / FrontierCode-AA 2.0) `[raw]`: Solar Mini 4.5 (34B, 3B active, not open) 24.5 / 11.6 / 16.8; Mistral Large 4 (1050B, 52B active, open) 26.1 / 24.7 / 15.0; Inkling 2 Small (594B/17B) 30.7 / 13.6 / 25.4; DeepSeek V4.1 Flash 1017 (552B/16B) 32.4 / 32.3 / 28.2; Ling 3.2 Flash (560B/25B) 32.7 / 35.4 / 17.4; Tencent Hy4 (774B/50B) 34.6 / 37.9 / 31.2; Amazon Ergo (1100B/55B) 38.0 / 49.0 / 28.8; Kimi K3.1 Pro (2800B/104B) 46.6 / 68.2 / 25.5; K2 Horizon 375B A23B 17.8 / 1.5 / 11.6; Beam 1.0 17.7 / 3.0 / 5.1; Nemotron 3.5 Super VL 13.6 / 0.0 / 6.1; Qwen4 Max (proprietary) 42.8 / 47.5 / 26.5; Qwen3.8-Flash-Next index 28; frontier: Claude Fable 5.2 (Max) 64.8 / 61.6 / 48.8, GPT-6.2 Astra 62.2 / 64.6 / 45.4, Gemini 4 Neon 61.5 / 65.2 / 44.4. Same URL.
- Press summary of the same data: "Qwen4-35B-A3B uses an average of 205,000 output tokens per task, including 160,000 reasoning tokens. That's nearly twice as many output tokens as Alibaba's flagship Qwen4-Max and five times as many as OpenAI's GPT-6.2 Astra at its highest reasoning setting"; average cost $0.55 per task on the hosted API versus $3.27 for Qwen4-Max. Headline: "the smartest in its size class, but burns way more tokens" `[raw]`. https://thenewstack.io/alibaba-qwen4-open-weights/
- Reading `[derived]`: for agentic terminal work the model is roughly 3x below the frontier even at xhigh, and reasoning effort is the dominant lever (21.2% vs 11.1% vs 0.5%). "low" does not save tokens relative to "high". On a local server the token appetite translates directly into wall-clock time and context pressure (109,824 tokens loaded).

### 4.3 Community-submitted evaluation records on the Hub

All marked `verified: false` `[raw]`. https://huggingface.co/api/models/Qwen/Qwen4-35B-A3B?expand[]=evalResults

- DeepSWE v1.1 61.8 (source: model card); GPQA Diamond 86.9; Terminal-Bench 4.1 21.2 (Artificial Analysis, xhigh, mini-swe-agent).
- LHTB 2.0: 13 of 77 tasks solved, mean reward 51.2 (terminus-2 harness, reasoning effort high, FP8 provider, context capped at 262,144). https://github.com/zli12321/LHTB/issues/38
- PLE: 24.8 with the Codex harness, 27.7 with terminus-2. https://github.com/NielsRogge/harbor-hf-jobs/blob/main/docs/ple-results.md

### 4.4 Independent local test (GGUF, llama.cpp)

- AkitaOnRails, 2026-12-04: `UD-IQ4_NL` on mainline llama.cpp, RTX 5090, official sampling, MTP depth 2; 18 multi-language tasks (Ruby, Go, Rust, Python) with hidden tests: mean 99.9/100, 16 of 18 perfect, no timeouts, 747.1k output tokens. Same suite: stock Qwen3.8 IQ3_S 98.4, Inkling 2 Mini 94.3. MTP draft acceptance 59% to 78.5%. No Clojure or other Lisp in the suite `[raw, single source]`. https://akitaonrails.com/en/2026/12/04/llm-open-source-benchmark-qwen-4-35b-the-new-champion/
- Same post's operational advice: pass `-np 1` explicitly; do not send a bare `reasoning_effort: "off"` (HTTP 500) `[raw, single source]`. Same URL.

### 4.5 What I could not find (searched 2026-12-11)

- No SWE-bench Verified, Aider polyglot, LiveCodeBench or official BFCL leaderboard result for Qwen4-35B-A3B. Not verified / not found. (The only BFCL-style number is Unsloth's 200-item quant comparison in section 3.5.)
- No evaluation of Qwen4 on Clojure, any Lisp, or low-resource programming languages. Not found.
- Leads I did not verify: an arena.ai coding rank (#37 of 78, score 1,120), a LiveBench Reasoning figure of 75.8 on llmrun.dev, and listings on benchlm.ai and llm-stats.com. Treat as unverified.

### 4.6 Nearest Clojure data point (older Qwen models, not Qwen4)

- Advent of Code 2025 days 1-5 in Clojure, run with an agent on 10 models, posted 2026-02-27. `alibaba/qwen3.5-plus` solved everything; `alibaba/qwen3-coder-next` was ejected ("Day 1 Part 2: wrong answer on all 3 clean attempts"). The author's observation: "The JVM startup cost is real - one model got trapped in repeated slow clj invocations on a single part, ballooning its wall-clock time - but the language itself posed no conceptual difficulty." No scaffolding was provided `[raw, single source]`. https://benjamin-thomas.github.io/posts/aoc-2025-llm-benchmark-clojure
- Reading `[derived]`: this says nothing about Qwen4 directly. It suggests that for small tasks the bottleneck was tool latency (JVM startup per `clj` call), which argues for a persistent REPL in the harness rather than a fresh JVM per evaluation.

---

## 5. Unsloth Studio

### 5.1 What it is

- The web UI + backend that ships inside the `unsloth` package and repo (`studio/` directory). Changelog milestones: earliest entry 2026-03-17 (`v0.1.0-beta`); 2026-03-25 "First Release post Unsloth Studio"; 2026-05-05 "Unsloth API endpoint" (`v0.1.38/39-beta`); 2026-08-11 "Introducing Unsloth Desktop"; 2026-12-04 "Qwen4"; 2026-12-08 "Qwen4 - Part 2" `[raw]`. https://unsloth.ai/docs/new/changelog
- Current docs call the GUI "Unsloth Desktop"; the backend's API title is still "Unsloth UI Backend" `[raw]` `[Studio main]`. https://unsloth.ai/docs/models/qwen4 and https://github.com/unslothai/unsloth/blob/main/studio/backend/main.py
- Repository: https://github.com/unslothai/unsloth ; PyPI package `unsloth`, latest 2026.12.6 `[raw]`. https://pypi.org/pypi/unsloth/json
- Licence: "Unsloth uses a dual-licensing model of Apache 2.0 and AGPL-3.0. The core Unsloth package remains licensed under Apache 2.0, while certain optional components, such as the Unsloth Studio UI are licensed under ... AGPL-3.0." Studio backend files carry `SPDX-License-Identifier: AGPL-3.0-only` `[raw]`. https://github.com/unslothai/unsloth#license and https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/preview.py
- Documented API surface: OpenAI-compatible chat/completions/responses, Anthropic-compatible `/v1/messages`, local `/docs` and `/openapi.json`; `/v1/responses` has no server-managed history; "Self-healing tool calling, which helps reduce broken or malformed tool calls by 50%" (vendor claim) `[raw]`. https://unsloth.ai/docs/basics/api

### 5.2 API key scopes

`[Studio main]` throughout. https://github.com/unslothai/unsloth/blob/main/studio/backend/auth/storage.py , https://github.com/unslothai/unsloth/blob/main/studio/backend/auth/authentication.py , https://github.com/unslothai/unsloth/blob/main/studio/backend/utils/keyless_api_access.py

- Keys have access level `full` or `inference`. The public docs page does not describe the difference; the source does.
- An inference key outside its allowlist gets HTTP 403: "This API key is inference only: it can chat with and list the loaded models, but cannot load, unload or download models or change settings. Use a full access key from Settings > API for this."
- Allowlist for inference keys. POST: `/v1/chat/completions`, `/v1/chat/count_tokens`, `/v1/completions`, `/v1/embeddings`, `/v1/messages`, `/v1/messages/count_tokens`, `/v1/responses`, `/v1/systemone`, `/mcp/decisions`, `/tokenize`, `/detokenize`. GET: `/v1/models`, `/api/inference/loaded-models`, `/props`, `/v1/props`, `/version`, `/models`.
- Not available to inference keys: everything under `/api/train`, `/api/export`, `/api/models`, `/v1/fine_tuning`, plus `/slots` and `/metrics`. Server-side tools (Python, terminal, web search) are force-disabled for inference keys.
- Other llama-server routes are not exposed at all (404): `/apply-template`, `/completion`, `/infill`, `/lora-adapters`, `/v1/chat/completions/control`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/llama_compat.py

### 5.3 Training API

`[Studio main]`.

- Native routes under `/api/train`: GET `/hardware`, `/offload`, `/drafter-capability`, `/parallel/capabilities`, `/hardware/visible`, `/status`, `/metrics`, `/progress`, `/start-requests/{id}`; POST `/parallel/plan`, `/token-preview`, `/start`, `/stop`, `/reset`; run history GET/PATCH/DELETE `/runs[/{run_id}]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/training.py and https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/training_history.py
- `TrainingStartRequest` fields include `model_name`, `training_type: Literal["LoRA/QLoRA", "Full Finetuning", "Continued Pretraining"]`, `load_in_4bit` (default true), `max_seq_length` (2048), `gguf_variant` ("GGUF quant (or file name) to train on when the selected model is a GGUF folder or repo"), `lora_r` 16, `lora_alpha` 16, `target_modules`, `offload_layers`, `gguf_int8_base` (auto/on/off), `lora_base_precision`, `qat_scheme`, `finetune_*` flags, `learning_rate` "2e-4", `batch_size` 1. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/training.py
- OpenAI-compatible fine-tuning: `/v1/files` and `/v1/fine_tuning/jobs` (with `/{id}`, `/events`, `/checkpoints`, `/cancel`, `/pause`, `/resume`). Only `method.type = "supervised"` is accepted; jobs are mapped to `training_type: "LoRA/QLoRA"`; hyperparameters `n_epochs`, `batch_size`, `learning_rate_multiplier`; training files are `.jsonl`; "queued jobs do not survive a restart". https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/openai_fine_tuning.py
- Preview endpoints: "Per-checkpoint preview endpoints: /p/{run}[/{checkpoint}]/v1/..." (POST `/p/{run}/v1/chat/completions`, POST `/p/{run}/{checkpoint}/v1/chat/completions`, GET `/p/{run}/v1/models`). They are a shareable bearer link (token in `?k=` or Authorization header) gated by a preview-sharing setting, capped at 1,024 output tokens ("cap generation so one call cannot hold the serialized GPU"), and "One model loads at a time, so serialize load+generate" - so previewing a checkpoint swaps the loaded model. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/preview.py
- Export routes under `/api/export`: POST `/load-checkpoint`, `/export/merged`, `/export/base`, `/export/gguf`, `/export/lora`, `/convert/q4nx`, `/cleanup`, `/cancel`; GET `/status`, `/logs`, `/moe-info`. Documented export types: Merged Model (16-bit), LoRA Only, GGUF / llama.cpp. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/export.py and https://unsloth.ai/docs/new/studio/export

### 5.4 Can a Studio-trained LoRA run on the GGUF served by its llama.cpp backend?

Yes, according to release notes for the server's own version and the source; no, not with an inference-only key.

- `v0.1.927/928/929-beta` (2026-12-04): "When training finishes, Unsloth also saves the adapter as a llama.cpp LoRA GGUF." `[raw]`. https://github.com/unslothai/unsloth/releases
- `v0.1.930-beta` (2026-12-07, the server's version): "Qwen4 GGUF training is here and general GGUF training works in Unsloth! LoRAs trained on Qwen4 now load on its GGUF in llama.cpp."; "GGUF training for Qwen4 & others - UD-IQ1_S works to BF16"; "GGUF models now have a LoRA Adapter row in their run settings to attach an adapter GGUF."; "On Qwen4, `finetune_mlp_modules = False` no longer puts LoRA on the experts."; "GGUF int8 base ... up to 1.65x faster" `[raw]`. https://github.com/unslothai/unsloth/releases
- Source: training directly on a GGUF is Unsloth's `gguf_packed = True` mode; `GGUF_TRAINABLE_ARCHITECTURES` includes `"qwen4exp"`; the adapter is written as a GGUF (default out-type `q8_0`) with a record file `unsloth_gguf_lora.json`; training on GGUF "needs an NVIDIA or AMD GPU" `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/utils/models/gguf_training.py
- The adapter GGUF is stamped with the identity of its base file (`adapter.unsloth.base_gguf`, plus size, SHA-256 and repo), and Studio tells the user to "load its base model GGUF and attach this adapter under LoRA Adapter in that model's settings." So the adapter is tied to the exact quant file it was trained on `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/utils/models/gguf_lora.py
- Mechanism: Studio appends `--lora <path>` to the llama-server command line when the model is loaded (`_with_studio_lora`). It is a load-time setting, which requires model-management rights, i.e. a full-access key or the UI `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/core/inference/llama_cpp.py
- A request field `use_adapter` exists ("Adapter control for compare mode") and the preview route sets it for LoRA checkpoints; its effect on a GGUF model through an inference key is not verified `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py
- Upstream limitations to be aware of if adapters are produced outside Unsloth: llama.cpp's `convert_lora_to_gguf.py` writes unmerged `attn_qkv` / `attn_gate` (and `ssm_beta` / `ssm_alpha`) tensors that do not match Qwen4 base GGUFs with merged tensors (the UD-Q3_K_XL header indeed contains merged `attn_qkv_gate` and `ssm_beta_alpha` tensors in the 30 DeltaNet layers); LoRAs on plain q/k/v/o projections load with `--lora` (issue open). A second open issue asks for support of Unsloth's fused 3D expert LoRA tensors `[raw]` `[GGUF header]`. https://github.com/ggml-org/llama.cpp/issues/33843 and https://github.com/ggml-org/llama.cpp/issues/34019

### 5.5 Hardware for LoRA / QLoRA on this model

- No Qwen4-specific VRAM table is published. Not verified.
- Generic Unsloth table ("absolute minimum"): 32B model QLoRA 26 GB / LoRA 76 GB; 40B model QLoRA 30 GB / LoRA 96 GB; 27B QLoRA 22 GB / LoRA 64 GB `[raw]`. https://unsloth.ai/docs/get-started/fine-tuning-for-beginners/unsloth-requirements
- The Qwen4 fine-tuning guide still describes the safetensors recipe (`load_in_4bit = False`, attention-only LoRA, r = 16, 1,024 tokens, batch 1); its only measured data point is for a different model (Qwen3.8-Flash-Next-FP8 LoRA on a 96 GB RTX PRO 6000, 82.8 GiB / 75.4 GiB peak). It has not been updated for GGUF training `[raw]`. https://unsloth.ai/docs/models/qwen4/train
- Newer than the server: `v0.1.932-beta` (2026-12-10) says "Large GGUF models can now train on small GPUs by spilling layers to disk; for example, Qwen4-35B-A3B trains on a free Colab T4", and "LoRA and QLoRA recipes now use 5x higher default learning rates" `[raw]`. https://github.com/unslothai/unsloth/releases
- Reading `[derived]`: training on the served UD-Q3_K_XL file should need roughly its inference footprint (about 18 GiB of weights) plus activations and adapter state; a 24 GB card is the plausible floor on the server's version, and the disk-spill path for smaller cards needs the newer release. This is an estimate, not a published figure.

### 5.6 Is fine-tuning this exact model supported today?

- Yes in the product: GGUF LoRA training for `qwen4exp` is in the server's version (`v0.1.930-beta`) per its release notes, and safetensors LoRA is documented in the guide `[raw]`. https://github.com/unslothai/unsloth/releases and https://unsloth.ai/docs/models/qwen4/train
- Not with the project's current credentials: `/api/train/*`, `/v1/fine_tuning/*`, `/api/export/*` and model loading are outside the inference-only allowlist `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/utils/keyless_api_access.py
- Operational constraint: the server has one slot and one loaded model `[measured]`; training on the same GPU competes with serving for VRAM, and "One model loads at a time" applies to previews `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/preview.py

---

## 6. Speculative decoding for this model

### 6.1 Which draft model

- Qwen4 ships its own draft head: "Every Qwen4 GGUF includes the MTP head, so there is no separate MTP file and no `-md` flag"; "The MTP head is one extra layer that shares the model's token embedding and output layer" `[raw]`. In UD-Q3_K_XL it is block `blk.40` (0.86B weights, Q4_K) `[GGUF header]`. https://unsloth.ai/docs/models/qwen4
- llama.cpp flag: `--spec-type draft-mtp --spec-draft-n-max N`; upstream default depth 3; "MTP predicts multiple future tokens, which the main model verifies in parallel ... only verified tokens are kept" `[raw]`. https://github.com/ggml-org/llama.cpp/blob/b13042/docs/speculative.md and https://unsloth.ai/docs/models/mtp
- Unsloth default: "Draft depth 2 is the recommended default (`--spec-draft-n-max 2`) - we auto set that in Unsloth"; "For Qwen4, leave Speculative Decoding on Auto. Unsloth uses the built-in draft head when it fits." The server's llama.cpp build carries the pin "MTP drafts default to 2 for the Qwen4-35B-A3B shape" `[raw]`. https://unsloth.ai/docs/models/qwen4 , https://unsloth.ai/docs/models/mtp , https://github.com/unslothai/llama.cpp/pull/494
- Expected gain: "We found MTP to allow 1.3x faster decoding"; acceptance "about 0.89 at `--spec-draft-n-max 1`, 0.68 at 2 and 0.48-0.51 at 3"; on an A100 "216-219 tokens/s at depth 2 vs 195-196 at depth 1; at 8K context, 188 vs 175" (UD-Q4_K_XL, greedy, thinking off) `[raw]`. The measured 200+ tok/s with `draft_n` / `draft_n_accepted` in the timings `[measured]` is consistent with this path. https://unsloth.ai/docs/models/qwen4
- Head versions: Qwen replaced the MTP module on 2026-12-07; Unsloth re-uploaded all GGUFs on 2026-12-08 ("GGUFs downloaded before December 7 keep drafting 2 tokens"). The repo's `MTP/README.md` reports acceptance 0.85/0.68/0.54 and 220.8 tok/s (1.51x) for the new head vs 0.87/0.49/0.16 and 192.1 tok/s (1.31x) for the old one on a B200 with UD-Q4_K_XL `[raw]`. https://github.com/unslothai/unsloth/releases and https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF/blob/main/MTP/README.md
- Alternative drafter: a DFlash2 block-diffusion sidecar (`MTP/dflash-Qwen4-35B-A3B-Q4_K_M.gguf` 0.24 GB, `...-Q8_0.gguf` 0.43 GB; original `RadixArk/Qwen4-35B-A3B-Dflash2`). Unsloth's fork PRs for DFlash2 on Qwen4 (#544/#565) are in bundles newer than the server's `[raw]`; whether the server's build can run this drafter at all is not verified. https://huggingface.co/api/models/unsloth/Qwen4-35B-A3B-GGUF/tree/main/MTP and https://github.com/unslothai/llama.cpp/pull/544
- Which head version and depth the project's server is using cannot be determined from outside with an inference key. Not verified.

### 6.2 Interaction with grammars and tool calling

- No documentation states anything about speculative decoding combined with grammar-constrained sampling, JSON schema or tool calls: not in llama.cpp's `docs/speculative.md`, not in Unsloth's MTP page, not in Unsloth's speculative-decoding page `[raw]`. https://github.com/ggml-org/llama.cpp/blob/b13042/docs/speculative.md , https://unsloth.ai/docs/models/mtp , https://unsloth.ai/docs/basics/inference-and-deployment/saving-to-gguf/speculative-decoding
- From source reading: drafted tokens are verified with the slot's own sampler chain, which includes the grammar, so a draft that violates the grammar is rejected rather than emitted. This is my reading of `server-context.cpp` / `common/sampling.cpp`, not a documented guarantee `[llama.cpp b13042]` `[derived]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-context.cpp
- Known correctness and reproducibility issues around drafting `[raw]`:
  - Greedy output with draft-model speculation (including `draft-mtp`) can diverge from non-speculative output on quantized targets, while matching on BF16 (open, unconfirmed, 44 comments). https://github.com/ggml-org/llama.cpp/issues/25618
  - With `draft-mtp`, "the same request with the same seed gives one output for the first request after the server starts and a different output for every request after that" (`pending_h` not reset). Unsloth's fix (#575) is not in the server's bundle. https://github.com/ggml-org/llama.cpp/issues/34210 and https://github.com/unslothai/llama.cpp/pull/575
  - Prompt-cache regression after speculative decoding on hybrid models (Unsloth #579, section 0), not in the server's bundle. https://github.com/unslothai/llama.cpp/pull/579
  - CUDA illegal memory access with `draft-mtp` depth >= 2 and two active slots (the server has one slot, so not applicable). https://github.com/ggml-org/llama.cpp/issues/33673
  - Host RSS grows per request with `draft-mtp` (open). https://github.com/ggml-org/llama.cpp/issues/31392
- Reading `[derived]`: do not expect bit-reproducible outputs from `seed` on this stack; design evaluations around repeated samples rather than a fixed seed.

---

## 7. llama.cpp server capabilities at this build, and how Studio passes them through

Two layers matter: what llama-server documents and accepts, and what Studio's wrapper forwards. The project talks to Studio, not to llama-server directly.

### 7.1 Field-by-field

**`response_format`**

- llama.cpp: accepted `type` values are `text`, `json_object`, `json_schema`. Documented shapes: `{"type":"json_object"}`, `{"type":"json_object","schema":{...}}`, `{"type":"json_schema","schema":{...}}`, and the OpenAI wrapper `{"type":"json_schema","json_schema":{"name":...,"strict":...,"schema":{...}}}` `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/README.md and https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- With this template the chat parser emits reasoning first and then schema-constrained content, so thinking remains possible with `response_format` `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/common/parsers/qwen3-coder.cpp
- It cannot be combined with callable tools: "Cannot use response_format or json_schema with tools." `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- Studio: documents "OpenAI-style structured outputs via `response_format`. Pass a JSON Schema and the model is constrained to produce JSON matching it" `[raw]`. It forwards the field, rewraps `{"type":"json_schema","schema":{...}}` into the OpenAI shape, and when callable tools are also present it drops `response_format` with only a log warning ("Ignoring response_format: callable tools cannot run under a schema") `[Studio main]`. A client would get unconstrained output without an error. https://unsloth.ai/docs/integrations/connect-python-sdk-to-unsloth and https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py

**`json_schema` and `grammar` (llama.cpp-native request fields)**

- llama.cpp: both are body fields on the chat endpoint; "Cannot use both json_schema and grammar"; with tools present, `grammar` is rejected with "Cannot use custom grammar constraints with tools."; if the chat parser produced its own grammar, request `grammar`/`json_schema` are erased `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- Studio: top-level `grammar` (GBNF string) and `json_schema` (object) are forwarded for a loaded GGUF, with validation errors "grammar must be a GBNF string.", "json_schema must be a JSON Schema object.", "Send either grammar or json_schema, not both.", "{param} cannot be combined with a constraining response_format; send only one of them.", "{param} cannot be combined with callable tools; send tool_choice 'none' or no tools." `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py
- Important caveat from Studio's source comment: "a GBNF constrains from the first token, so on a template that pre-opens the think block the constrained text lands in reasoning_content." With thinking on, a raw grammar constrains the reasoning, not the answer. Use `enable_thinking: false` with raw grammars, or use `response_format` `[Studio main]`. Same URL.
- JSON-schema-to-GBNF limits: "The JSON schema is only used to constrain the model output and is not injected into the prompt"; `additionalProperties` defaults to false; unsupported features are skipped silently; `properties` cannot be mixed with `anyOf`/`oneOf`; `prefixItems` is broken; min/max only for integers; nested `$ref` is broken; patterns must start with `^` and end with `$`; no `patternProperties`; formats lack `uri` and `email` `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/grammars/README.md

**Lazy grammars for tool calls**

- Not a user-facing feature: `grammar_lazy`, `grammar_triggers` and `preserved_tokens` are erased from chat requests ("the session owns these"); they are documented only in the internals note `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp and https://github.com/ggml-org/llama.cpp/blob/b13042/docs/autoparser.md
- For this template the lazy switch is off, but the effect is similar: the grammar runs from the first token, passes free text until the `<tool_call>` trigger when `tool_choice` is `auto`, and constrains the call itself (section 2.5). A client cannot disable the tool-call grammar except with `tool_choice: "none"` or by sending no tools `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/common/parsers/qwen3-coder.cpp

**`tools` and `tool_choice`**

- llama.cpp: `tool_choice` defaults to `"auto"`; `"required"` forces at least one call; named tool choice was added by PR #33701, which is in `b13042`. The README documents `tool_choice` only for `/v1/messages` `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp and https://github.com/ggml-org/llama.cpp/pull/33701
- Studio: accepts `'auto' | 'required' | 'none' | {type: function, ...}`. For a forced function it reduces `tools` to that one tool and sends `tool_choice: "required"` (its comment says "llama-server reads tool_choice only as a string and treats an object as 'auto'"). With `tool_choice: "none"` and no tool history it withdraws the tool catalog from the prompt entirely, which changes the prompt prefix and therefore the cache. Tools without `type` get `type: "function"`; a tool without a function name is a 400 `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py
- Anthropic dialect mapping: `auto` -> `auto`, `any` -> `required`, `{type: "tool", name: "x"}` -> named function, `none` -> `none`; `max_tokens` is required on `/v1/messages` `[raw]`. https://unsloth.ai/docs/integrations/connect-curl-and-http-to-unsloth

**`parallel_tool_calls`**

- llama.cpp: README says "only supported on some models, verification is based on jinja template"; in source the default is the template capability: `json_value(body, "parallel_tool_calls", caps.at("supports_parallel_tool_calls").get<bool>())` `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- Studio: does not forward the field ("generation sends no parallel_tool_calls here"). When the client sends `false`, Studio truncates the response to the first tool call ("Honor parallel_tool_calls=false (best-effort) by capping to one call") `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py

**`chat_template_kwargs`, `reasoning_effort`, `enable_thinking`, `reasoning_format`**

- llama.cpp: `chat_template_kwargs` is merged over server-level kwargs; `enable_thinking` there must be a boolean; top-level `reasoning_effort` as in section 2.2; `reasoning_format` can be set per request and overrides the server default (`none` returns raw text); `reasoning_budget_tokens` / `thinking_budget_tokens` exist `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/README.md and https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- Studio: typed top-level fields `enable_thinking`, `reasoning_effort`, `preserve_thinking`, `thinking`. The same three keys inside `chat_template_kwargs` are lifted onto the typed fields and "Studio's resolved reasoning keys win over same-named caller extras"; other kwargs are forwarded as sent. `reasoning_format` does not appear anywhere in Studio's inference route and `--reasoning-format` is not passed at launch `[Studio main]`, so the llama-server default should apply and reasoning should arrive in `reasoning_content` `[derived]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py and https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py

**`cache_prompt` and prompt caching**

- llama.cpp: `cache_prompt` defaults to true; related options `n_cache_reuse`, `--cache-reuse`, `--ctx-checkpoints`, `--cache-ram`, slot save/restore `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/README.md
- Studio: `cache_prompt` does not appear in the chat passthrough, so the default (on) applies and cannot be switched off per chat request `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py
- Cache behaviour improved after the server's version: `v0.1.931-beta` "After a GGUF chat turn that used tools, the next message reuses the prompt cache."; `v0.1.932-beta` "Long tool chats keep more of the prompt cache, and later tool outputs are no longer cut short." Together with fork PR #579 this means the installed version likely re-evaluates more prompt than necessary in tool-heavy sessions `[raw]` `[derived]`. https://github.com/unslothai/unsloth/releases

**Sampling fields, `seed`, `logprobs`, `max_tokens`**

- Studio forwards to llama-server only: messages, `temperature`, `top_p`, `top_k`, `min_p`, `repeat_penalty` (from the client's `repetition_penalty`), `presence_penalty`, `frequency_penalty`, `logit_bias`, `stop`, `seed`, `stream`, `stream_options`, `max_tokens` (default: backend context), `tools`, `tool_choice`, `response_format`, `chat_template_kwargs`, `thinking_budget_tokens` (plus the raw grammar extras above). Its builder is documented as "Forwards only known OpenAI and llama-server fields, so Unsloth extensions never leak." Other llama.cpp-native fields (for example `samplers`, `n_probs`, `id_slot`, `lora`, `cache_prompt`) are therefore not expected to reach llama-server on the chat endpoint `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py
- llama.cpp: "logprobs is not supported with tools + stream" `[llama.cpp b13042]`. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp

**`/v1/completions` (raw prompt)**

- Studio "Proxies to the running llama-server's `/v1/completions`"; it refuses `echo`, `suffix` and `best_of`, fills `max_tokens` and recommended sampling for omitted fields, and "otherwise it is a verbatim proxy". This is the route on which llama.cpp-native fields such as `grammar`, `json_schema`, `cache_prompt`, `n_probs` and `samplers` should pass through, at the price of building the ChatML prompt by hand `[Studio main]` `[derived]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py

**Introspection available to an inference key**

- GET `/props` and `/v1/props` (chat template, default generation settings), POST `/tokenize` and `/detokenize`, POST `/v1/chat/count_tokens`. `/apply-template`, `/slots` and `/metrics` are not available `[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/utils/keyless_api_access.py

### 7.2 Request sketch with the documented field names

Field names as Studio's request model declares them `[Studio main]`; verify against the server's `/openapi.json`. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py

```json
{
  "model": "unsloth/Qwen4-35B-A3B-GGUF",
  "messages": [],
  "temperature": 1.0,
  "top_p": 0.95,
  "top_k": 20,
  "min_p": 0.0,
  "presence_penalty": 0.0,
  "repetition_penalty": 1.0,
  "reasoning_effort": "high",
  "preserve_thinking": true,
  "tools": [],
  "tool_choice": "auto",
  "max_tokens": 16384,
  "auto_heal_tool_calls": true,
  "context_overflow": "error"
}
```

Use `"reasoning_effort": "xhigh"` for hard agentic steps and `"enable_thinking": false` (with temperature 0.7, top_p 0.8, presence_penalty 1.5) for no thinking. Do not send `"off"` or `"medium"` as the effort.

### 7.3 Studio request model: extra fields worth knowing

`[Studio main]`. https://github.com/unslothai/unsloth/blob/main/studio/backend/models/inference.py

- `auto_heal_tool_calls` (default true), `nudge_tool_calls` (default off), `deduplicate_tool_calls`.
- `context_overflow` (`error` default, `truncate_middle`, `truncate_oldest`), `context_policy`, `compact_context`.
- `continue_final_message`, `use_adapter`, `max_completion_tokens`, `n`, `logprobs`, `top_logprobs`.
- The model allows extra fields (`extra: allow`), which is how `grammar`, `json_schema` and `chat_template_kwargs` get in.

### 7.4 Things Studio does to requests and responses that a harness author would not expect

`[Studio main]`.

- Control-markup neutralization: "User, system and tool turns lose every marker; assistant turns keep think and tool markup." Markers such as `<tool_call>` or `<think>` inside user, system or tool-result text are altered by inserting a space after the opening bracket so they are no longer delimiters. Tool descriptions are treated the same way, and "a markup name drops the tool". If the project ever feeds text containing these markers (for example its own prompts, transcripts or tests about tool calling), the model will see modified text. https://github.com/unslothai/unsloth/blob/main/studio/backend/core/inference/chat_template_helpers.py
- Tool-call healing: "Turns text tool calls into structured ones for declared tools only, response side; never deletes unmatched output; response_format requests untouched; auto_heal_tool_calls false and UNSLOTH_DISABLE_TOOL_CALL_HEALING=1 opt out". https://github.com/unslothai/unsloth/blob/main/studio/backend/core/inference/passthrough_healing.py
- Vendor claims about healing ("auto-fixes malformed or broken tool-calls by 50%", "30% to 80% more accurate") were measured on other models such as Qwen3.5-4B `[raw]`. https://unsloth.ai/docs/new/studio/chat
- Response fix-ups: `content: ""` becomes `null` on pure tool-call turns; an empty `content` is added beside `reasoning_content` deltas. https://github.com/unslothai/unsloth/blob/main/studio/backend/routes/inference.py
- Launch flags: `--parallel <n>`, `--ple <engram>`, `--flash-attn`, `--no-context-shift`, `-c <ctx>`, `--metrics`, `--slot-save-path`, `--jinja`; capabilities are probed from `llama-server --help`. https://github.com/unslothai/unsloth/blob/main/studio/backend/core/inference/llama_cpp.py

---

## Unverified / conflicting information

Conflicts between sources

- Active parameters: model card and Artificial Analysis say 3B active; the Hugging Face blog says "~3.8B active parameters per token". https://huggingface.co/Qwen/Qwen4-35B-A3B/raw/main/README.md vs https://huggingface.co/blog/qwen4
- Total parameters: "35B" (name), 35B + 20B + 2B (card), 56.82B stored (safetensors), "~56B total" (HF blog), about 56.4B in the GGUF (MTP head shares embeddings there). These are different accountings of the same model, not a real disagreement. https://huggingface.co/api/models/Qwen/Qwen4-35B-A3B
- Release date: repo created 2026-12-03 UTC; Unsloth and Artificial Analysis say December 4, 2026. https://huggingface.co/api/models/Qwen/Qwen4-35B-A3B vs https://unsloth.ai/docs/models/qwen4
- Context: 1,048,576 native (card) vs 983,616 on Artificial Analysis (hosted API limit). https://artificialanalysis.ai/models/qwen4-35b-a3b
- "Off" spelling: template/card `off`; vLLM `none` ("not off"); llama.cpp accepts both at top level but fails on kwargs-only `off`; Studio's typed field does not list `off`. https://recipes.vllm.ai/Qwen/Qwen4-35B-A3B and https://github.com/ggml-org/llama.cpp/issues/33743
- Quant label vs content: the file is labelled Q3_K_M ("Q3_K - Medium") but contains no Q3_K tensors and averages about 4.31 bits per weight. https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF/tree/main/UD-Q3_K_XL
- Dynamic version: the GGUF README says "Unsloth Dynamic v3.1 GGUFs", while the method page says "We're working on an even better version of Dynamic quants which will be applied to Qwen4". https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF vs https://unsloth.ai/docs/basics/dynamic-3.0-ggufs
- `tool_choice` object: Studio's comment says llama-server treats an object as "auto"; upstream PR #33701 (in `b13042`) added named tool choice. Studio's workaround makes the difference invisible to clients. https://github.com/ggml-org/llama.cpp/pull/33701
- `parallel_tool_calls` default: llama.cpp's function-calling doc says disabled by default; the source takes the default from the template capability. Whether the Qwen4 template reports the capability is not verified. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/server-common.cpp
- `repeat_penalty` default: llama.cpp's README text says 1.1; the server reports 1.0. The measured value wins. https://github.com/ggml-org/llama.cpp/blob/b13042/tools/server/README.md
- LoRA on GGUF: Unsloth says Qwen4 LoRAs load on the GGUF in llama.cpp; upstream issues #33843 and #34019 say the upstream converter cannot handle merged attention tensors and fused expert LoRA tensors. Probably both true (Unsloth uses its own exporter), but I did not verify which llama.cpp builds can load Unsloth's adapter GGUFs. https://github.com/ggml-org/llama.cpp/issues/33843

Not verified

- Training / knowledge cutoff of Qwen4-35B-A3B: not published anywhere I could read.
- Existence of any official coding-specific Qwen4 model: none found. A dense Qwen4-27B is rumoured (press report citing Reddit), not announced.
- SWE-bench Verified, Aider polyglot, LiveCodeBench, official BFCL, and any Clojure/Lisp/low-resource-language results for Qwen4: none found.
- Meaning of the `_XL` suffix in Unsloth quant names.
- VRAM at about 110k context for UD-Q3_K_XL, and QLoRA memory for this model: no published figures; my numbers in sections 3.4 and 5.5 are estimates.
- Which drafter (built-in MTP vs DFlash2), which MTP head version (before or after 2026-12-07) and which draft depth the project's server uses.
- That 2026.12.4 equals `v0.1.930-beta`: inferred from publication timestamps ten seconds apart, not stated by Unsloth.
- That the two upstream tool-call bugs (#33752, #33897) are present in the server build: the fix code is absent at upstream `b13042` and not pinned, but the exact merged build source is not public and I did not test the server. Whether Studio's healing layer hides them is unknown.
- Everything tagged `[Studio main]`: read from a newer source tree than the server runs. Specifically worth testing: forwarding of top-level `grammar` / `json_schema`; whether top-level `json_schema` behaves like `response_format` (reasoning first) or like a raw grammar; silent dropping of `response_format` when tools are present; effort clamping (`medium` -> `low`); rejection or acceptance of `reasoning_effort: "off"`; removal of tools from the prompt under `tool_choice: "none"`; markup neutralization in user/tool text; whether omitted sampling fields are filled with `min_p` 0.0; whether `logprobs` is forwarded; pass-through of native fields on `/v1/completions`.
- Speculative decoding together with grammars: no documentation; my statement that drafts are verified through the grammar-aware sampler comes from source reading only.
- `use_adapter` semantics for GGUF models.
- Unconfirmed upstream bug reports: #34012 (tool renaming), #34331 (doubled fragments on resumed context, Vulkan), #34230 (sampling parameters without effect), #25618 (speculative divergence on quantized targets).
- Single-source or anecdotal items: the AkitaOnRails benchmark and its claim that llama-server enables `--reasoning-preserve` automatically for this template; Hacker News impressions; the Clojure Advent of Code post (older Qwen models only).
- Vendor claims not independently checked: Unsloth's quant accuracy, KLD and BFCL numbers; "strongest model under 50B parameters"; tool-call healing improvement percentages; "Qwen4-35B-A3B trains on a free Colab T4".
- Community evaluation records on the Hub are all `verified: false`.
- Unverified leads: arena.ai coding rank, llmrun.dev LiveBench figure, benchlm.ai and llm-stats.com listings.

Sources I could not read

- https://qwen.ai/blog?id=qwen4-35b-a3b and https://qwen.ai/blog?id=qwen4-max (JavaScript-only pages; the official blog posts themselves were not read, so anything stated only there, such as a knowledge cutoff or roadmap, is missing from this report).
