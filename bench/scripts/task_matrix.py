#!/usr/bin/env python3
"""Markdown table: one row per task, one column per configuration; each cell is
passed / runs and the mean number of turns.

    python3 scripts/task_matrix.py EXP [CONFIG ...] [--reps N]   (default: every configuration, `conv` first;
                                                                   --reps N: repetitions 1..N only)
"""
import collections
import json
import sys
import repo

R = f"{repo.ROOT}/results"


def main():
    exp, wanted = sys.argv[1], sys.argv[2:]
    max_rep = None
    if "--reps" in wanted:
        i = wanted.index("--reps")
        max_rep = int(wanted[i + 1])
        wanted = wanted[:i] + wanted[i + 2:]
    latest = {}
    for line in open(f"{R}/{exp}/runs.jsonl"):
        r = json.loads(line)
        if max_rep is None or r["rep"] <= max_rep:
            latest[(r["config"], r["task"], r["rep"])] = r
    cell = collections.defaultdict(list)
    order = []
    for r in latest.values():
        if r["config"] not in order:
            order.append(r["config"])
        cell[(r["task"], r["config"])].append(r)
    configs = wanted or sorted(order, key=lambda c: (c != "conv", order.index(c)))
    tasks = sorted({t for t, _ in cell})
    print("| Task | " + " | ".join(f"`{c}`" for c in configs) + " |")
    print("|---|" + "---|" * len(configs))
    total = collections.Counter()
    runs = collections.Counter()
    for t in tasks:
        row = []
        for c in configs:
            rs = cell.get((t, c), [])
            if not rs:
                row.append("")
                continue
            p = sum(1 for r in rs if r["pass"])
            total[c] += p
            runs[c] += len(rs)
            turns = sum(r["totals"]["turns"] for r in rs) / len(rs)
            s = f"{p}/{len(rs)} ({turns:.0f})"
            row.append(f"**{s}**" if p < len(rs) else s)
        print(f"| {t} | " + " | ".join(row) + " |")
    print("| **all** | " + " | ".join(f"**{total[c]}/{runs[c]}**" for c in configs) + " |")
    print()
    print("*Cells: runs passed / runs, and in parentheses the mean number of turns; bold where a run failed.*")


if __name__ == "__main__":
    main()
