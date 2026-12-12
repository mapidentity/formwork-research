#!/usr/bin/env python3
"""Where the turns went, compared between two configurations and paired by task.

    python3 scripts/phase_compare.py EXP[+EXP…]:BASE EXP[+EXP…]:OTHER

Takes the per-run attribution of turns to phases from `bb -m bench.analyze runs` (build, repairing
an unreadable file, compile error, runtime error, failing test) and reports, for each phase and for
three sums, the mean over tasks of the per-task difference OTHER - BASE and a permutation p with the
configuration labels shuffled within each task (5,000 draws, seed 7), as in bench.compare.

Several experiments joined by `+` are pooled (tasks of all of them). That is a description of all
runs together, not an independent confirmation, when one of the experiments was used for selection.

These comparisons were not planned before the runs; they are exploratory.
"""
import random
import re
import subprocess
import sys
import repo

BENCH = f"{repo.ROOT}/bench"
PHASES = ["build", "task-tests", "reader", "compile", "exec", "test"]
ROW = re.compile(r"^(\S+)\s+(\S+)\s+(\d+)\s+(true|false)\s+(\d+) \|\s*(\d+) /\s*(\d+) /\s*(\d+) /\s*(\d+) /\s*(\d+) /\s*(\d+)")


def runs(exp):
    out = subprocess.run(["bb", "-m", "bench.analyze", "runs", "--exp", exp], cwd=BENCH,
                         capture_output=True, text=True, check=True).stdout
    rows = []
    for line in out.splitlines():
        m = ROW.match(line)
        if not m:
            continue
        r = {"config": m.group(1), "task": m.group(2), "rep": int(m.group(3)), "pass": m.group(4) == "true",
             "turns": int(m.group(5))}
        for name, v in zip(PHASES, m.groups()[5:]):
            r[name] = int(v)
        r["reader+compile"] = r["reader"] + r["compile"]
        r["exec+test"] = r["exec"] + r["test"]
        r["all but reader"] = r["turns"] - r["reader"]
        rows.append(r)
    return rows


def select(spec):
    exps, config = spec.rsplit(":", 1)
    rows = []
    for exp in exps.split("+"):
        rows += [dict(r, task=r["task"]) for r in runs(exp) if r["config"] == config]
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
    return obs, (hits + 1) / (draws + 1), len(tasks)


def main():
    base, other = sys.argv[1:3]
    a, b = select(base), select(other)
    print(f"{base} (n={len(a)}) against {other} (n={len(b)})")
    print(f"{'turns per run':28s} {'base':>7s} {'other':>7s} {'diff over tasks':>16s} {'p':>7s}")
    for key in ["turns", "build", "reader", "compile", "exec", "test", "reader+compile", "exec+test", "all but reader"]:
        ma = sum(r[key] for r in a) / len(a)
        mb = sum(r[key] for r in b) / len(b)
        d, p, n = perm(a, b, key)
        print(f"{key:28s} {ma:7.2f} {mb:7.2f} {d:+16.2f} {p:7.3f}")
    print(f"tasks: {n}; runs with at least one turn in the phase, base / other: " + ", ".join(
        f"{k} {sum(1 for r in a if r[k] > 0)}/{sum(1 for r in b if r[k] > 0)}" for k in ["reader", "compile", "exec", "test"]))


if __name__ == "__main__":
    main()
