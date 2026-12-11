#!/usr/bin/env python3
"""One configuration (or a pool of them), task by task, as a Markdown table.

  python3 scripts/by_task.py EXP:CONFIG[,EXP:CONFIG…]

Per task: runs, passed, turns, output tokens, compute seconds (mean and median; definition as
in scripts/combined.py), turns spent with an unreadable file, runs ended by a limit.
"""
import collections, json, os, statistics, subprocess, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tracelib as TL

PROMPT_MS_PER_TOKEN = 0.1635
READER = ("EOF while reading", "Unmatched delimiter", "does not read as Clojure")


def run_cost(path):
    held = 0; gen = alone = tool = 0.0
    for line in open(path):
        if not line.strip():
            continue
        e = json.loads(line)
        if e.get("type") == "response":
            tm = e.get("timings") or {}; u = e.get("usage") or {}
            gen += (tm.get("predicted_ms") or 0) / 1000
            prompt = u.get("prompt") or 0
            alone += max(0, prompt - held) * PROMPT_MS_PER_TOKEN / 1000
            held = prompt + (u.get("completion") or 0)
        elif e.get("type") == "tool":
            tool += (e.get("ms") or 0) / 1000
    return gen + alone + tool, tool


def main(group):
    rows = collections.defaultdict(list)
    for spec in group.split(","):
        exp, cfg = spec.split(":")
        latest = {}
        for line in open(f"{TL.ROOT}/{exp}/runs.jsonl"):
            r = json.loads(line)
            if r["config"] == cfg:
                latest[(r["task"], r["rep"])] = r
        for (task, rep), r in latest.items():
            f = f"{TL.ROOT}/{exp}/{cfg}/{task}/r{rep}/trace.jsonl"
            if not os.path.exists(f):
                continue
            comp, tool = run_cost(f)
            t = r["totals"]
            rows[task].append(dict(passed=bool(r.get("pass")), turns=t.get("turns") or 0, out=t.get("completion-tokens") or 0,
                                   comp=comp, tool=tool, limit=r.get("outcome") != "finished"))
    print("| Task | Passed | Turns | Output tokens | Compute s: mean (median) | of which tools | Ended by a limit |")
    print("|---|---|---|---|---|---|---|")
    allr = []
    for task in sorted(rows):
        rs = rows[task]; allr += rs
        n = len(rs)
        print(f"| {task} | {sum(r['passed'] for r in rs)} / {n} | {statistics.mean(r['turns'] for r in rs):.1f} | {statistics.mean(r['out'] for r in rs):,.0f} | "
              f"{statistics.mean(r['comp'] for r in rs):.0f} ({statistics.median(r['comp'] for r in rs):.0f}) | {100 * sum(r['tool'] for r in rs) / max(1e-9, sum(r['comp'] for r in rs)):.0f}% | {sum(r['limit'] for r in rs)} |")
    n = len(allr)
    print(f"| **all** | **{sum(r['passed'] for r in allr)} / {n}** | {statistics.mean(r['turns'] for r in allr):.1f} | {statistics.mean(r['out'] for r in allr):,.0f} | "
          f"{statistics.mean(r['comp'] for r in allr):.0f} ({statistics.median(r['comp'] for r in allr):.0f}) | {100 * sum(r['tool'] for r in allr) / max(1e-9, sum(r['comp'] for r in allr)):.0f}% | {sum(r['limit'] for r in allr)} |")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1])
