#!/usr/bin/env python3
"""Combined cost metrics per configuration, failed runs included in the cost (RESEARCH.md §22).

  python3 scripts/combined.py [--md] NAME=EXP:CONFIG[#GIT][,EXP:CONFIG…] …   (NAME= is optional;
                                             #GIT keeps only the runs made by that commit;
                                             --md prints the report's columns as Markdown)

Pooled over runs (not task means; use bench.compare for paired statistics):
  pass rate with Wilson interval; turns, output tokens, evaluated prompt tokens and compute
  seconds per run and per *passed* run (sum over all runs / number of passed runs); medians of
  output tokens and compute seconds (the means are carried by a few long runs); passes per
  million output tokens and per compute hour; first change (turn); applied file changes per
  turn; diff size; context growth.

Compute seconds = generation time + tool time + the prompt evaluation time the run would have
needed alone on the server (tokens added since its previous request × PROMPT_MS_PER_TOKEN).
The prompt time the server actually spent depends on what else was running (a conversation that
loses the slot loses its cached prefix); it is shown as "meas. prompt s" for comparison only.
"""
import json, math, os, statistics, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import repo
import tracelib as TL

PROMPT_MS_PER_TOKEN = 0.1635      # measured on evaluations of more than 2,000 tokens (E08 conv, 2026-12-11)

def wilson(k, n, z=1.96):
    if n == 0: return (0, 0)
    p = k / n; d = 1 + z * z / n
    c = (p + z * z / (2 * n)) / d; h = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / d
    return (100 * (c - h), 100 * (c + h))

MD = "--md" in sys.argv
rows = []
for arg in [a for a in sys.argv[1:] if a != "--md"]:
    name, _, specs = arg.rpartition("=")
    name = name or specs
    A = dict(n=0, k=0, turns=0, out=0, think=0, prompt=0, cached=0, gen_s=0.0, alone_prompt_s=0.0, meas_prompt_s=0.0, tool_s=0.0,
             first_change=[], changes=0, diff=0, first_ctx=0, max_ctx=0, limit=0, run_out=[], run_comp=[], no_trace=0)
    for spec in specs.split(","):
        exp, cfg = spec.split(":")
        cfg, _, git = cfg.partition("#")          # EXP:CONFIG#GIT = only runs made by that commit
        root = f"{repo.ROOT}/results/{exp}"
        recs = {}
        for line in open(f"{root}/runs.jsonl"):
            r = json.loads(line)
            if git and (r.get("code") or {}).get("git") != git: continue
            if r["config"] == cfg: recs[(r["task"], r["rep"])] = r
        for (task, rep), r in recs.items():
            t = r["totals"]
            f = f"{root}/{cfg}/{task}/r{rep}/trace.jsonl"
            if not os.path.exists(f):
                A["no_trace"] += 1          # without the trace the cost is unknown: leave the run out
                continue
            A["n"] += 1; A["k"] += 1 if r.get("pass") else 0
            A["turns"] += t.get("turns") or 0; A["out"] += t.get("completion-tokens") or 0
            A["think"] += t.get("reasoning-tokens") or 0
            A["prompt"] += t.get("prompt-tokens") or 0; A["cached"] += t.get("cached-tokens") or 0
            A["diff"] += (r.get("diff") or {}).get("lines-added", 0) + (r.get("diff") or {}).get("lines-removed", 0)
            A["first_ctx"] += t.get("first-prompt-tokens") or 0; A["max_ctx"] += t.get("max-prompt-tokens") or 0
            A["limit"] += 0 if r.get("outcome") == "finished" else 1
            first = None; held = 0; gen = alone = tool = 0.0
            for line in open(f):
                if not line.strip(): continue
                e = json.loads(line)
                if e.get("type") == "response":
                    tm = e.get("timings") or {}; u = e.get("usage") or {}
                    gen += (tm.get("predicted_ms") or 0) / 1000
                    A["meas_prompt_s"] += (tm.get("prompt_ms") or 0) / 1000
                    prompt = u.get("prompt") or 0
                    alone += max(0, prompt - held) * PROMPT_MS_PER_TOKEN / 1000
                    held = prompt + (u.get("completion") or 0)
                elif e.get("type") == "tool":
                    tool += (e.get("ms") or 0) / 1000
                    if TL.changes_files(e):
                        A["changes"] += 1
                        if first is None: first = e.get("turn")
            A["gen_s"] += gen; A["alone_prompt_s"] += alone; A["tool_s"] += tool
            A["run_out"].append(t.get("completion-tokens") or 0); A["run_comp"].append(gen + alone + tool)
            if first is not None: A["first_change"].append(first)
    rows.append((name, A))

def per(x, d): return x / d if d else float("nan")
def med(xs): return statistics.median(xs) if xs else float("nan")
if MD:                                    # the columns the report uses, as a Markdown table
    print("| Configuration | Runs | Passed | 95% interval | Turns per run | Output tokens per run: mean (median) | Output tokens per pass (all runs ÷ passes) | Compute s per run: mean (median) | of which tools | Passes per million output tokens | Passes per compute hour | Runs ended by a limit |")
    print("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for name, A in rows:
        n, k = A["n"], A["k"]; lo, hi = wilson(k, n)
        comp = A["gen_s"] + A["alone_prompt_s"] + A["tool_s"]
        print(f"| `{name}` | {n} | {k} ({100 * per(k, n):.0f}%) | {lo:.0f}–{hi:.0f} | {per(A['turns'], n):.1f} | {per(A['out'], n):,.0f} ({med(A['run_out']):,.0f}) | {per(A['out'], k):,.0f} | {per(comp, n):.0f} ({med(A['run_comp']):.0f}) | {100 * per(A['tool_s'], comp):.0f}% | {per(k, A['out'] / 1e6):.0f} | {per(k, comp / 3600):.0f} | {A['limit']} |")
    sys.exit(0)
print(f"{'configuration':24s} {'runs':>4s} {'pass':>5s} {'rate':>6s} {'95% CI':>11s} | {'turns/run':>9s} {'/pass':>6s} | {'out tok/run':>11s} {'median':>7s} {'/pass':>7s} {'think%':>6s} | {'eval. prompt tok/run':>20s} {'cached%':>7s} | {'compute s/run':>13s} {'median':>7s} {'/pass':>6s} {'tool%':>5s} {'meas. prompt s':>14s} | {'pass/M out tok':>14s} {'pass/compute h':>14s} | {'1st change':>10s} {'changes/turn':>12s} {'diff lines':>10s} | {'ctx first→max':>14s} {'limit':>5s}")
for name, A in rows:
    n, k = A["n"], A["k"]
    lo, hi = wilson(k, n)
    comp = A["gen_s"] + A["alone_prompt_s"] + A["tool_s"]
    fc = sorted(A["first_change"])
    print(f"{name:24s} {n:4d} {k:5d} {100 * per(k, n):5.1f}% {lo:4.0f}–{hi:<4.0f}   | {per(A['turns'], n):9.1f} {per(A['turns'], k):6.1f} | {per(A['out'], n):11.0f} {med(A['run_out']):7.0f} {per(A['out'], k):7.0f} {100 * per(A['think'], A['out']):5.0f}% | {per(A['prompt'] - A['cached'], n):20.0f} {100 * per(A['cached'], A['prompt']):6.0f}% | {per(comp, n):13.1f} {med(A['run_comp']):7.1f} {per(comp, k):6.1f} {100 * per(A['tool_s'], comp):4.0f}% {per(A['meas_prompt_s'], n):14.1f} | {per(k, A['out'] / 1e6):14.1f} {per(k, comp / 3600):14.1f} | {(fc[len(fc) // 2] if fc else 0):10d} {per(A['changes'], A['turns']):12.2f} {per(A['diff'], n):10.0f} | {per(A['first_ctx'], n):6.0f}→{per(A['max_ctx'], n):<7.0f} {A['limit']:5d}")
    if A["no_trace"]:
        print(f"  note: {name}: {A['no_trace']} run(s) without a trace left out", file=sys.stderr)
