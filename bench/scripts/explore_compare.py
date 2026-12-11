#!/usr/bin/env python3
"""Exploration before the first change, compared between two configurations, paired by task.

    python3 scripts/explore_compare.py EXP:BASE EXP:OTHER

Uses the definitions of behaviour.py (a change is what `tracelib.changes_files` says): turns and
tool calls before the first change to a file, per run; mean over tasks of the per-task means;
permutation test with the configuration labels shuffled within each task (5,000 draws, seed 7),
as in bench.compare. Also: what the calls before the first change were.
"""
import collections
import importlib.util
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.argv, ARGS = [sys.argv[0], "--help-none"], sys.argv[1:]
spec = importlib.util.spec_from_file_location("behaviour", os.path.join(HERE, "behaviour.py"))


def per_run(spec_name, B):
    rows = []
    for r, ev in B.load(spec_name):
        turns = r["totals"].get("turns") or 0
        first = None
        calls = collections.Counter()
        for e in ev:
            if e.get("type") != "tool":
                continue
            if B.is_change(e):
                first = e.get("turn")
                break
            calls[B.kind(e)] += 1
        rows.append({"task": r["task"], "turns": (first - 1) if first else turns, "calls": sum(calls.values()), "kinds": calls})
    return rows


def task_mean_diff(a, b, key):
    tasks = sorted({r["task"] for r in a} & {r["task"] for r in b})
    ds = []
    for t in tasks:
        xa = [r[key] for r in a if r["task"] == t]
        xb = [r[key] for r in b if r["task"] == t]
        ds.append(sum(xb) / len(xb) - sum(xa) / len(xa))
    return sum(ds) / len(ds), tasks


def perm(a, b, key, draws=5000):
    obs, tasks = task_mean_diff(a, b, key)
    rng = random.Random(7)
    hits = 0
    strata = [([r[key] for r in a if r["task"] == t], [r[key] for r in b if r["task"] == t]) for t in tasks]
    for _ in range(draws):
        ds = []
        for xa, xb in strata:
            allv = xa + xb
            rng.shuffle(allv)
            na = len(xa)
            ds.append(sum(allv[na:]) / len(xb) - sum(allv[:na]) / na)
        if abs(sum(ds) / len(ds)) >= abs(obs) - 1e-12:
            hits += 1
    return obs, (hits + 1) / (draws + 1)


def main():
    import types
    src = open(os.path.join(HERE, "behaviour.py")).read()
    # behaviour.py runs its report at import time; take only its definitions
    head = src.split("\nfor group in ")[0] if "\nfor group in " in src else src
    B = types.ModuleType("behaviour_defs")
    B.__dict__["__file__"] = os.path.join(HERE, "behaviour.py")
    exec(compile(head, "behaviour.py", "exec"), B.__dict__)
    base, other = ARGS
    a, b = per_run(base, B), per_run(other, B)
    for key, label in (("turns", "turns before the first change"), ("calls", "tool calls before the first change")):
        ma = sum(r[key] for r in a) / len(a)
        mb = sum(r[key] for r in b) / len(b)
        d, p = perm(a, b, key)
        print(f"{label}: {base.split(':')[1]} {ma:.2f}, {other.split(':')[1]} {mb:.2f}; paired difference over tasks {d:+.2f}, permutation p = {p:.3f}  (n = {len(a)} and {len(b)} runs)")
    for name, rows in ((base, a), (other, b)):
        tot = collections.Counter()
        for r in rows:
            tot.update(r["kinds"])
        n = sum(tot.values())
        print(f"  {name.split(':')[1]}: calls before the first change per run: " + ", ".join(f"{k} {v / len(rows):.1f}" for k, v in tot.most_common()))


if __name__ == "__main__":
    main()
