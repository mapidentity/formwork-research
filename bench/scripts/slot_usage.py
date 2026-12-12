#!/usr/bin/env python3
"""How was the model slot used in the last N seconds (default 600)?

Reads the traces of the harness experiments given as arguments (default: all under results/)
and sums, for the responses that arrived in the window: turns, slot time (prompt evaluation +
generation), cached and evaluated prompt tokens, mean wall-clock time per turn.
  python3 scripts/slot_usage.py [--window S] [EXP ...]
"""
import collections, glob, json, os, sys, time
import repo

args = sys.argv[1:]
win = 600
if "--window" in args:
    i = args.index("--window"); win = int(args[i + 1]); del args[i:i + 2]
root = f"{repo.ROOT}/results"
exps = args or [d for d in os.listdir(root) if os.path.isdir(os.path.join(root, d))]
now = time.time()
tot = collections.defaultdict(lambda: [0, 0.0, 0.0, 0, 0, 0.0, 0])
for exp in exps:
    for f in glob.glob(f"{root}/{exp}/*/*/r*/trace.jsonl"):
        if now - os.path.getmtime(f) > win + 4000:
            continue
        evs = [json.loads(l) for l in open(f) if l.strip()]
        if not evs:
            continue
        anchor = os.path.getmtime(f) - evs[-1].get("t", 0) / 1000.0
        for e in evs:
            if e.get("type") == "response" and now - (anchor + e.get("t", 0) / 1000.0) <= win:
                t = e.get("timings") or {}
                for k in (exp, "ALL"):
                    a = tot[k]
                    a[0] += 1
                    a[1] += (t.get("prompt_ms") or 0) / 1000
                    a[2] += (t.get("predicted_ms") or 0) / 1000
                    a[3] += t.get("prompt_n") or 0
                    a[4] += t.get("cache_n") or 0
                    a[5] += (e.get("wall-ms") or 0) / 1000
                    a[6] += t.get("predicted_n") or 0
for k in sorted(tot):
    a = tot[k]
    print(f"{k:16s} {a[0]:4d} turns in {win}s | slot {a[1] + a[2]:5.0f}s = prompt {a[1]:4.0f} + gen {a[2]:4.0f} | "
          f"cached {100 * a[4] / max(1, a[3] + a[4]):3.0f}% of {a[3] + a[4]:8d} prompt tok | wall/turn {a[5] / max(1, a[0]):4.0f}s | out tok {a[6]}")
