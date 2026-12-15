#!/usr/bin/python3 -I
"""The coding sample of CODING.md §3, drawn from the schedule before the batch.

    python3 -I loop/analysis/coding_sample.py SCHEDULE.csv SEED > sample.csv

SCHEDULE.csv: one row per planned trial with columns task, category, arm, rep (the schedule
is fixed before any run, so the sample cannot depend on an outcome). Output: the same columns
plus `double` (true for the 32 double-coded runs). Per arm 24 runs, allocated over the categories
in proportion to their task counts (largest remainders); within an arm-category cell, tasks are
drawn without replacement first, then repetitions. Standard library only."""
import csv, random, sys
from collections import defaultdict

PER_ARM, DOUBLE_PER_ARM = 24, 8


def allocate(total, weights):
    """Largest-remainder allocation of `total` over the keys of `weights` (ties: by key)."""
    w = sum(weights.values())
    raw = {k: total * v / w for k, v in weights.items()}
    out = {k: int(x) for k, x in raw.items()}
    for k in sorted(raw, key=lambda k: (-(raw[k] - out[k]), k))[: total - sum(out.values())]:
        out[k] += 1
    return out


def draw(rows, n, rnd):
    """n rows: tasks without replacement first, then further repetitions."""
    by_task = defaultdict(list)
    for r in rows:
        by_task[r["task"]].append(r)
    for t in by_task:
        rnd.shuffle(by_task[t])
    tasks = sorted(by_task); rnd.shuffle(tasks)
    picked, round_ = [], 0
    while len(picked) < n and any(len(v) > round_ for v in by_task.values()):
        for t in tasks:
            if len(picked) < n and len(by_task[t]) > round_:
                picked.append(by_task[t][round_])
        round_ += 1
    return picked


def main(path, seed):
    rnd = random.Random(int(seed))
    rows = list(csv.DictReader(open(path)))
    tasks_per_cat = defaultdict(set)
    for r in rows:
        tasks_per_cat[r["category"]].add(r["task"])
    alloc = allocate(PER_ARM, {c: len(ts) for c, ts in sorted(tasks_per_cat.items())})
    sample = []
    for arm in sorted({r["arm"] for r in rows}):
        arm_sample = []
        for cat in sorted(alloc):
            cell = [r for r in rows if r["arm"] == arm and r["category"] == cat]
            arm_sample += draw(cell, alloc[cat], rnd)
        doubles = set(id(r) for r in draw_spread(arm_sample, DOUBLE_PER_ARM, rnd))
        sample += [dict(r, double=str(id(r) in doubles).lower()) for r in arm_sample]
    w = csv.DictWriter(sys.stdout, fieldnames=["task", "category", "arm", "rep", "double"], extrasaction="ignore")
    w.writeheader()
    for r in sorted(sample, key=lambda r: (r["arm"], r["category"], r["task"], int(r["rep"]))):
        w.writerow(r)


def draw_spread(rows, n, rnd):
    """n rows spread over categories (round robin over a shuffled category order)."""
    by_cat = defaultdict(list)
    for r in rows:
        by_cat[r["category"]].append(r)
    for c in by_cat:
        rnd.shuffle(by_cat[c])
    cats = sorted(by_cat); rnd.shuffle(cats)
    out, i = [], 0
    while len(out) < n and any(by_cat.values()):
        c = cats[i % len(cats)]
        if by_cat[c]:
            out.append(by_cat[c].pop())
        i += 1
    return out


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
