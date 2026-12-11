#!/usr/bin/env python3
"""LoRA fine-tuning of Qwen4-35B-A3B on agent trajectories with Unsloth.

STATUS: NOT EXECUTED. No GPU, model weights or training endpoint were available where this was
written. The calls follow Unsloth's published Qwen4 recipe (https://unsloth.ai/docs/models/qwen4/train,
read 2026-12-11): 16-bit base, LoRA on attention modules only, routed experts / vision tower /
n-gram table frozen. Everything that deviates from that recipe is marked DEVIATION and is
untested. Run the --dry-run mode first: it only tokenizes and reports, which needs no GPU.

Input: the JSONL written by `bb training/build_dataset.clj trajectories` — one conversation per
line: {"messages": [...], "tools": [...], "meta": {...}}.

  python train_unsloth.py --data data/trajectories.jsonl --dry-run
  python train_unsloth.py --data data/trajectories.jsonl --out outputs/clj-agent-lora --max-length 16384

The base model is never modified: the result is a separate adapter directory.
"""
import argparse
import json
import os
import statistics

CHECKPOINT = os.environ.get("QWEN4_CHECKPOINT", "Qwen/Qwen4-35B-A3B")


def load_rows(path):
    with open(path) as f:
        return [json.loads(line) for line in f if line.strip()]


def to_template_messages(messages):
    """Tool-call arguments are stored as JSON strings (OpenAI wire format); chat templates
    expect them as objects."""
    out = []
    for m in messages:
        m = dict(m)
        if m.get("tool_calls"):
            calls = []
            for tc in m["tool_calls"]:
                fn = dict(tc["function"])
                if isinstance(fn.get("arguments"), str):
                    try:
                        fn["arguments"] = json.loads(fn["arguments"])
                    except json.JSONDecodeError:
                        pass  # a malformed call the model really made; keep it as text
                calls.append({"type": "function", "id": tc.get("id"), "function": fn})
            m["tool_calls"] = calls
        if m.get("content") is None:
            m["content"] = ""
        out.append(m)
    return out


def tokenize(rows, tokenizer, max_length):
    """Renders every conversation with the model's own chat template (system prompt, tool
    definitions, reasoning, tool calls and tool results exactly as at inference time)."""
    kept, lengths, dropped = [], [], 0
    for row in rows:
        enc = tokenizer.apply_chat_template(
            to_template_messages(row["messages"]),
            tools=row.get("tools"),            # DEVIATION: the published recipe has no tools
            tokenize=True,
            add_generation_prompt=False,
            return_dict=True,
            return_tensors="pt",
        )
        ids = enc["input_ids"][0].tolist()
        lengths.append(len(ids))
        if 0 < len(ids) <= max_length:
            kept.append({"input_ids": ids, "meta": row.get("meta")})
        else:
            dropped += 1                       # never truncate: a cut trajectory teaches a cut answer
    return kept, lengths, dropped


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True)
    ap.add_argument("--out", default="outputs/clj-agent-lora")
    ap.add_argument("--max-length", type=int, default=16384)   # DEVIATION: the recipe uses 1,024
    ap.add_argument("--epochs", type=float, default=2.0)
    ap.add_argument("--rank", type=int, default=16)
    ap.add_argument("--lr", type=float, default=2e-4)
    ap.add_argument("--dry-run", action="store_true", help="tokenize and report only")
    args = ap.parse_args()

    from transformers import AutoTokenizer
    tokenizer = AutoTokenizer.from_pretrained(CHECKPOINT, trust_remote_code=True)

    rows = load_rows(args.data)
    kept, lengths, dropped = tokenize(rows, tokenizer, args.max_length)
    print(f"{len(rows)} conversations; tokens: median {int(statistics.median(lengths))}, max {max(lengths)}; "
          f"{len(kept)} fit in {args.max_length}, {dropped} dropped")
    # Compare with meta.sequence_tokens (the serving stack's own count for the same conversation).
    # A systematic difference means the template used here is not the one the server applies.
    diffs = [abs(n - r["meta"]["sequence_tokens"]) for n, r in zip(lengths, rows)
             if r.get("meta", {}).get("sequence_tokens")]
    if diffs:
        print(f"difference to the serving stack's token count: median {int(statistics.median(diffs))}, max {max(diffs)}")
    if args.dry_run:
        print(tokenizer.decode(kept[0]["input_ids"][:600]) if kept else "nothing kept")
        return

    from datasets import Dataset
    from trl import SFTConfig, SFTTrainer
    from unsloth import FastModel

    model, processor = FastModel.from_pretrained(
        model_name=CHECKPOINT,
        max_seq_length=args.max_length,
        load_in_4bit=False,          # Unsloth advises against 4-bit QLoRA for MoE models
        full_finetuning=False,
        trust_remote_code=True,
    )
    model = FastModel.get_peft_model(
        model,
        finetune_vision_layers=False,
        finetune_language_layers=True,
        finetune_attention_modules=True,
        finetune_mlp_modules=False,  # routed experts stay frozen (and the router with them)
        r=args.rank,
        lora_alpha=args.rank,
        lora_dropout=0,
        bias="none",
        use_gradient_checkpointing="unsloth",
        random_state=3407,
    )

    train = Dataset.from_list([{"input_ids": k["input_ids"]} for k in kept])
    steps_per_epoch = max(1, len(kept) // 4)
    trainer = SFTTrainer(
        model=model,
        processing_class=getattr(processor, "tokenizer", processor),
        train_dataset=train,
        args=SFTConfig(
            max_length=args.max_length,
            packing=False,
            per_device_train_batch_size=1,
            gradient_accumulation_steps=4,
            max_steps=int(steps_per_epoch * args.epochs),
            learning_rate=args.lr,
            logging_steps=1,
            save_steps=steps_per_epoch,      # one checkpoint per epoch, each evaluated on the validation tasks
            output_dir=args.out,
            report_to="none",
            seed=3407,
        ),
    )
    # DEVIATION (untested with this model): compute the loss on assistant turns only, so the model
    # is not trained to produce tool results or user text. Verify on the first run by decoding
    # the labels of one example: everything outside assistant turns must be masked (-100).
    from unsloth.chat_templates import train_on_responses_only
    trainer = train_on_responses_only(
        trainer,
        instruction_part="<|im_start|>user\n",
        response_part="<|im_start|>assistant\n",
    )
    trainer.train()
    model.save_pretrained(os.path.join(args.out, "adapter"))      # adapter only; base untouched
    getattr(processor, "tokenizer", processor).save_pretrained(os.path.join(args.out, "adapter"))


if __name__ == "__main__":
    main()
