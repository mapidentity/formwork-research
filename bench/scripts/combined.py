#!/usr/bin/env python3
"""Combined cost metrics per configuration, failed runs included in the cost (RESEARCH.md §22).

  python3 scripts/combined.py NAME=EXP:CONFIG[#GIT][,EXP:CONFIG…] …      (NAME= is optional;
                                             #GIT keeps only the runs made by that commit)

Pooled over runs (not task means; use bench.compare for paired statistics):
  pass rate with Wilson interval; turns, output tokens, evaluated prompt tokens and compute
  seconds (server-side prompt + generation time, plus tool time) per run and per *passed* run
  (sum over all runs / number of passed runs); passes per million output tokens and per compute
  hour; first change (turn); applied file changes per turn; passing-then-failing test sequences
  (regressions inside a run); diff size; context growth.
"""
import json, math, os, re, sys

PASS = re.compile(r"0 failures, 0 errors|assertions: all passed\.|: all \d+ pass \(")
FAILS = re.compile(r"[1-9]\d* failures|[1-9]\d* errors|FAIL in|ERROR in")
EDIT_TOOLS = {"edit", "write", "clj_replace_form", "clj_insert_form", "file_edit", "file_write", "clojure_edit", "clojure_edit_replace_sexp"}

def wilson(k, n, z=1.96):
    if n == 0: return (0, 0)
    p = k / n; d = 1 + z * z / n
    c = (p + z * z / (2 * n)) / d; h = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / d
    return (100 * (c - h), 100 * (c + h))

rows = []
for arg in sys.argv[1:]:
    name, _, specs = arg.rpartition("=")
    name = name or specs
    A = dict(n=0, k=0, turns=0, out=0, think=0, prompt=0, cached=0, model_s=0.0, tool_s=0.0, first_change=[], changes=0,
             regress=0, diff=0, first_ctx=0, max_ctx=0, limit=0)
    for spec in specs.split(","):
        exp, cfg = spec.split(":")
        cfg, _, git = cfg.partition("#")          # EXP:CONFIG#GIT = only runs made by that commit
        root = f"/workspace/results/{exp}"
        recs = {}
        for line in open(f"{root}/runs.jsonl"):
            r = json.loads(line)
            if git and (r.get("code") or {}).get("git") != git: continue
            if r["config"] == cfg: recs[(r["task"], r["rep"])] = r
        for (task, rep), r in recs.items():
            t = r["totals"]
            A["n"] += 1; A["k"] += 1 if r.get("pass") else 0
            A["turns"] += t.get("turns") or 0; A["out"] += t.get("completion-tokens") or 0
            A["think"] += t.get("reasoning-tokens") or 0
            A["prompt"] += t.get("prompt-tokens") or 0; A["cached"] += t.get("cached-tokens") or 0
            A["diff"] += (r.get("diff") or {}).get("lines-added", 0) + (r.get("diff") or {}).get("lines-removed", 0)
            A["first_ctx"] += t.get("first-prompt-tokens") or 0; A["max_ctx"] += t.get("max-prompt-tokens") or 0
            A["limit"] += 0 if r.get("outcome") == "finished" else 1
            f = f"{root}/{cfg}/{task}/r{rep}/trace.jsonl"
            if not os.path.exists(f): continue
            first = None; green = False
            for line in open(f):
                if not line.strip(): continue
                e = json.loads(line)
                if e.get("type") == "response":
                    tm = e.get("timings") or {}
                    A["model_s"] += ((tm.get("prompt_ms") or 0) + (tm.get("predicted_ms") or 0)) / 1000
                elif e.get("type") == "tool":
                    A["tool_s"] += (e.get("ms") or 0) / 1000
                    res = str(e.get("result"))
                    if e.get("name") in EDIT_TOOLS and not e.get("error?"):
                        A["changes"] += 1
                        if first is None: first = e.get("turn")
                    v = (e.get("meta") or {}).get("verify") or {}
                    passed = (PASS.search(res) and not FAILS.search(res)) or v.get("status") == "pass"
                    failed = bool(FAILS.search(res)) or v.get("status") in ("fail", "load-error")
                    if passed: green = True
                    elif failed and green:
                        A["regress"] += 1; green = False
            if first is not None: A["first_change"].append(first)
    rows.append((name, A))

def per(x, d): return x / d if d else float("nan")
print(f"{'configuration':24s} {'runs':>4s} {'pass':>5s} {'rate':>6s} {'95% CI':>11s} | {'turns/run':>9s} {'/pass':>6s} | {'out tok/run':>11s} {'/pass':>7s} {'think%':>6s} | {'eval. prompt tok/run':>20s} {'cached%':>7s} | {'compute s/run':>13s} {'/pass':>6s} {'tool%':>5s} | {'pass/M out tok':>14s} {'pass/compute h':>14s} | {'1st change':>10s} {'changes/turn':>12s} {'regress/run':>11s} {'diff lines':>10s} | {'ctx first→max':>14s} {'limit':>5s}")
for name, A in rows:
    n, k = A["n"], A["k"]
    lo, hi = wilson(k, n)
    comp = A["model_s"] + A["tool_s"]
    fc = sorted(A["first_change"])
    print(f"{name:24s} {n:4d} {k:5d} {100 * per(k, n):5.1f}% {lo:4.0f}–{hi:<4.0f}   | {per(A['turns'], n):9.1f} {per(A['turns'], k):6.1f} | {per(A['out'], n):11.0f} {per(A['out'], k):7.0f} {100 * per(A['think'], A['out']):5.0f}% | {per(A['prompt'] - A['cached'], n):20.0f} {100 * per(A['cached'], A['prompt']):6.0f}% | {per(comp, n):13.1f} {per(comp, k):6.1f} {100 * per(A['tool_s'], comp):4.0f}% | {per(k, A['out'] / 1e6):14.1f} {per(k, comp / 3600):14.1f} | {(fc[len(fc) // 2] if fc else 0):10d} {per(A['changes'], A['turns']):12.2f} {per(A['regress'], n):11.2f} {per(A['diff'], n):10.0f} | {per(A['first_ctx'], n):6.0f}→{per(A['max_ctx'], n):<7.0f} {A['limit']:5d}")
