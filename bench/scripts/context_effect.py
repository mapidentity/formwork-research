#!/usr/bin/env python3
"""Does the model's precision fall as the conversation grows?  (descriptive, no model calls)

  python3 scripts/context_effect.py EXP[:CONFIG] [EXP[:CONFIG] ...]

Every model response is put in a bucket by the size of the prompt it answered. Per bucket:
responses, exact-text edits and the share that found no match (the model's copy of the file
text was not exact), output and thinking tokens per response, and the share of responses that
contain several tool calls. Later turns are also harder turns (the easy runs have ended), so
this is a description, not an experiment; the controlled probe is E20.
"""
import collections, glob, json, sys
import repo

BUCKETS = [(0, 8000, "under 8k"), (8000, 16000, "8k-16k"), (16000, 24000, "16k-24k"),
           (24000, 32000, "24k-32k"), (32000, 48000, "32k-48k"), (48000, 10**9, "48k and more")]

def bucket(n):
    for lo, hi, name in BUCKETS:
        if lo <= n < hi:
            return name

def main():
    specs = sys.argv[1:]
    if not specs:
        sys.exit(__doc__)
    files = []
    for s in specs:
        exp, _, cfg = s.partition(":")
        files += glob.glob(f"{repo.ROOT}/results/{exp}/{cfg or '*'}/*/r*/trace.jsonl")
    agg = collections.defaultdict(lambda: collections.Counter())
    runs = collections.defaultdict(set)
    for f in files:
        prompt_of_turn = {}
        for line in open(f):
            if not line.strip():
                continue
            e = json.loads(line)
            if e.get("type") == "response":
                u = e.get("usage") or {}
                b = bucket(u.get("prompt") or 0)
                prompt_of_turn[e.get("turn")] = b
                a = agg[b]
                a["responses"] += 1
                a["out"] += u.get("completion") or 0
                a["think"] += u.get("reasoning") or 0
                a["multi"] += 1 if len(e.get("tool-calls") or []) > 1 else 0
                runs[b].add(f)
            elif e.get("type") == "tool":
                b = prompt_of_turn.get(e.get("turn"))
                if b is None:
                    continue
                a = agg[b]
                if e.get("name") == "edit":
                    a["edits"] += 1
                    if "Could not find the exact text" in str(e.get("result") or ""):
                        a["nomatch"] += 1
    print(f"{len(files)} runs: {' '.join(specs)}")
    print(f"{'prompt tokens':14} {'responses':>9} {'runs':>5} {'edits':>6} {'no match':>9} {'share':>6} {'out tok/resp':>13} {'thinking/resp':>14} {'several calls':>14}")
    for _, _, name in BUCKETS:
        a = agg.get(name)
        if not a:
            continue
        share = f"{100 * a['nomatch'] / a['edits']:.1f}%" if a["edits"] else "-"
        print(f"{name:14} {a['responses']:9d} {len(runs[name]):5d} {a['edits']:6d} {a['nomatch']:9d} {share:>6} "
              f"{a['out'] / a['responses']:13.0f} {a['think'] / a['responses']:14.0f} {100 * a['multi'] / a['responses']:13.0f}%")

if __name__ == "__main__":
    main()
