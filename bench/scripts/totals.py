#!/usr/bin/env python3
"""What the whole programme cost: requests, tokens and model seconds per experiment.

  python3 scripts/totals.py [--md]

Reads every results directory: agent runs (runs.jsonl; every record, including runs of stopped
experiments), single-shot items (items.jsonl) and edit trials (trials.jsonl). Model requests of
agent runs are their turns; a single-shot item counts two requests when its variant made a second
one. Not counted: the requests Pi makes to compact a conversation (two in one run of E13), and
runs that were discarded before a record was written.

Server time is what the single model slot was busy for: for agent runs with a trace, the server's
own timings (generation + prompt evaluation) summed over the requests; for everything else it is
derived from the token counts with the rates measured on those traces (median generation speed;
0.1635 ms per evaluated prompt token). Wall time of requests is not used: it is mostly queueing.
"""
import collections, glob, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tracelib as TL

MD = "--md" in sys.argv


PROMPT_MS_PER_TOKEN = 0.1635
RATES = []                                   # generation speed of every traced response, tokens/s


def add(acc, exp, kind, n, req, prompt, out, think, secs=None, cached=0):
    a = acc[exp]
    a["kind"] = kind
    a["n"] += n; a["req"] += req; a["prompt"] += prompt; a["out"] += out; a["think"] += think
    if secs is None:                          # derived later, when the generation rate is known
        a["derive_out"] += out; a["derive_prompt"] += max(0, prompt - cached)
    else:
        a["s"] += secs


def trace_seconds(path):
    """Server-side seconds of one run, or None when the trace has no timings."""
    if not os.path.exists(path):
        return None
    total = 0.0; seen = False
    for line in open(path):
        if not line.strip():
            continue
        e = json.loads(line)
        tm = e.get("timings") if e.get("type") == "response" else None
        if tm and tm.get("predicted_ms") is not None:
            seen = True
            total += ((tm.get("predicted_ms") or 0) + (tm.get("prompt_ms") or 0)) / 1000
            if (tm.get("predicted_n") or 0) >= 50 and tm.get("predicted_ms"):
                RATES.append(tm["predicted_n"] / (tm["predicted_ms"] / 1000))
    return total if seen else None


acc = collections.defaultdict(lambda: collections.Counter())
for d in sorted(glob.glob(f"{TL.ROOT}/*/")):
    exp = os.path.basename(d.rstrip("/"))
    if exp in ("logs",) or exp.startswith("_"):
        continue
    f = d + "runs.jsonl"
    if os.path.exists(f):
        for line in open(f):
            if not line.strip():
                continue
            r = json.loads(line); t = r.get("totals") or {}
            secs = trace_seconds(f"{d}{r.get('config')}/{r.get('task')}/r{r.get('rep')}/trace.jsonl")
            add(acc, exp, "agent runs", 1, t.get("turns") or 0, t.get("prompt-tokens") or 0, t.get("completion-tokens") or 0,
                t.get("reasoning-tokens") or 0, secs, t.get("cached-tokens") or 0)
    for f in glob.glob(d + "*/*/items.jsonl"):
        for line in open(f):
            if not line.strip():
                continue
            r = json.loads(line); u = r.get("usage") or {}
            # a two-request variant (lint feedback, review) made a second request when `revised` is set
            add(acc, exp, "single-shot items", 1, r.get("requests") or (2 if r.get("revised") else 1), u.get("prompt") or 0, u.get("completion") or 0,
                u.get("reasoning") or 0, None, u.get("cached") or 0)
    f = d + "trials.jsonl"
    if os.path.exists(f):
        for line in open(f):
            if not line.strip():
                continue
            r = json.loads(line); u = r.get("usage") or {}
            add(acc, exp, "edit trials", 1, 1, u.get("prompt") or 0, u.get("completion") or 0, u.get("reasoning") or 0,
                None, u.get("cached") or 0)

import statistics
RATE = statistics.median(RATES) if RATES else 215.0
tot = collections.Counter()
rows = []
for exp, a in acc.items():
    a["s"] += a["derive_out"] / RATE + a["derive_prompt"] * PROMPT_MS_PER_TOKEN / 1000
    rows.append((exp, a["kind"], a["n"], a["req"], a["prompt"], a["out"], a["think"], a["s"]))
    for k in ("n", "req", "prompt", "out", "think", "s"):
        tot[k] += a[k]
if MD:
    print("| Experiment | Unit | Units | Model requests | Prompt tokens evaluated or cached | Output tokens | of which thinking | Server time (h) |")
    print("|---|---|---|---|---|---|---|---|")
    for exp, kind, n, req, p, o, th, s in rows:
        print(f"| `{exp}` | {kind} | {n:,} | {req:,} | {p:,} | {o:,} | {th:,} | {s / 3600:.2f} |")
    print(f"| **all** | | {tot['n']:,} | {tot['req']:,} | {tot['prompt']:,} | {tot['out']:,} | {tot['think']:,} | {tot['s'] / 3600:.1f} |")
else:
    print(f"{'experiment':28} {'unit':18} {'units':>6} {'requests':>9} {'prompt tok':>13} {'output tok':>11} {'thinking':>10} {'server h':>8}")
    for exp, kind, n, req, p, o, th, s in rows:
        print(f"{exp:28} {kind:18} {n:6d} {req:9d} {p:13,d} {o:11,d} {th:10,d} {s / 3600:8.2f}")
    print(f"{'all':28} {'':18} {tot['n']:6d} {tot['req']:9d} {tot['prompt']:13,d} {tot['out']:11,d} {tot['think']:10,d} {tot['s'] / 3600:8.1f}")
print(f"\nmedian generation speed over {len(RATES):,} traced responses: {RATE:.0f} tokens/s")
