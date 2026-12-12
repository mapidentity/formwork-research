#!/usr/bin/env python3
"""Markdown table: how complete the last experiments are, counted from the recorded data.

    python3 scripts/status_table.py

"Design" is the design as reduced in advance (journal 15:05) where it was reduced; the counts are
of records on disk at the time of the call, so the table is right whenever it is regenerated.
"""
import collections
import json
import os
import time
import repo

R = f"{repo.ROOT}/results"


def runs(exp, reps):
    """-> (cells filled per arm, runs recorded per arm): a cell is one (arm, task) of the design and
    counts up to `reps` runs; runs beyond that (recorded before a design was reduced) are extra."""
    p = f"{R}/{exp}/runs.jsonl"
    filled, recorded = collections.Counter(), collections.Counter()
    if not os.path.exists(p):
        return filled, recorded
    latest = {}
    for line in open(p):
        r = json.loads(line)
        latest[(r["config"], r["task"], r["rep"])] = r
    per_cell = collections.Counter((cfg, task) for (cfg, task, _rep) in latest)
    for (cfg, _task), n in per_cell.items():
        filled[cfg] += min(n, reps)
        recorded[cfg] += n
    return filled, recorded


def lines(path):
    try:
        return sum(1 for l in open(path) if l.strip())
    except OSError:
        return 0


def fmt(counter, order=None):
    keys = order or sorted(counter)
    return ", ".join(f"`{k}` {counter.get(k, 0)}" for k in keys) or "none"


def main():
    rows = []

    def row(name, design, expected, counter, order=None, note="", recorded=None, extra_used=True):
        order = order or sorted(counter)
        n = sum(counter.get(k, 0) for k in order)
        state = "complete" if n >= expected else ("not started" if n == 0 else "**incomplete**")
        if recorded:
            extra = sum(recorded.get(k, 0) for k in order) - n
            if extra > 0:
                note += (f"; {extra} further runs of a repetition dropped from the design are in the data and are "
                         + ("used" if extra_used else "not used in the tables"))
        rows.append(f"| {name} | {design} | {n} of {expected} | {fmt(counter, order)} | {state}{note} |")

    f, rec = runs("e17-sf-dev", 2)
    row("E17", "9 development tasks × 6 arms × 2", 108, f,
        ["conv", "check", "auto", "auto-repl", "auto-repl+map", "cmcp-repl"], recorded=rec)
    f, rec = runs("e18-sf-heldout", 3)
    row("E18", "8 held-out tasks × 2 arms × 3", 48, f, sorted(f, key=lambda c: (c != "conv", c)) or None, recorded=rec)
    f, rec = runs("e16-effort", 2)
    row("E16", "8 standalone tasks × 4 arms × 2", 64, f,
        ["conv@low", "check@low", "conv@none_t07", "check@none_t07"], recorded=rec)
    f, rec = runs("e11-cmcp-st", 2)
    row("E11", "8 standalone tasks × 2 arms × 2 (reduced from 3)", 32, f, ["cmcp-repl", "cmcp-full"], recorded=rec)
    f, rec = runs("e13-pi-st", 1)
    row("E13", "8 standalone tasks × 2 arms × 1 (reduced from 2)", 16, f, ["pi", "pi+formwork-next"], recorded=rec,
        extra_used=False,
        note=f"; `pi+formwork` (the earlier extension, {rec.get('pi+formwork', 0)} runs) is kept and not compared"
        if rec.get("pi+formwork") else "")
    e14 = collections.Counter()
    for v in ("low", "low+skill", "low+examples", "low+lint", "low+review"):
        e14[v] = lines(f"{R}/e14-idiom/humaneval-clj-fixed/{v}/items.jsonl")
    row("E14", "first 81 problems × 5 variants (reduced from 161)", 405,
        collections.Counter({k: min(v, 81) for k, v in e14.items()}),
        ["low", "low+skill", "low+examples", "low+lint", "low+review"])
    e20 = collections.Counter()
    p = f"{R}/e20-ctx-all-before/trials.jsonl"
    if os.path.exists(p):
        seen = set()
        for line in open(p):
            t = json.loads(line)
            k = (t.get("item"), t.get("iface"), t.get("variant") or t.get("effort"))
            if k not in seen:
                seen.add(k)
                e20[str(k[2])] += 1
    row("E20", "40 edit items × whole project before the file × effort default, then off (reduced from 4 conditions)",
        80, e20, ["high", "none"])
    print(f"*Counted from the records on disk at {time.strftime('%H:%M')}.*")
    print()
    print("| Experiment | Design | Runs recorded | By arm | State |")
    print("|---|---|---|---|---|")
    for r in rows:
        print(r)


if __name__ == "__main__":
    main()
