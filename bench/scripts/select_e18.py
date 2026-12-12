#!/usr/bin/env python3
"""Applies the selection rule for the held-out evaluation (journal 13:27, amended 14:22) to the
storefront development experiment, mechanically.

  python3 scripts/select_e18.py [EXP]          (default e17-sf-dev)

Rule: among the candidates, in order of simplicity, check < auto < auto-repl < auto-repl+map:
the highest pass count; candidates within one pass of the best are compared by output tokens
per run (failed runs included); if those are within 5% of the fewest, the simpler one wins.
"""
import json, sys
import repo

CANDIDATES = ["check", "auto", "auto-repl", "auto-repl+map"]
EXPECTED_RUNS = 18

def main():
    exp = sys.argv[1] if len(sys.argv) > 1 else "e17-sf-dev"
    latest = {}
    for line in open(f"{repo.ROOT}/results/{exp}/runs.jsonl"):
        r = json.loads(line)
        latest[(r["config"], r["task"], r["rep"])] = r
    stats = {}
    for c in CANDIDATES:
        rs = [r for (cfg, _, _), r in latest.items() if cfg == c]
        if not rs:
            continue
        stats[c] = {"runs": len(rs), "passes": sum(1 for r in rs if r.get("pass")),
                    "tokens": sum(r["totals"]["completion-tokens"] for r in rs) / len(rs)}
    for c in CANDIDATES:
        if c in stats:
            s = stats[c]
            print(f"{c:15} runs {s['runs']:2d}  passes {s['passes']:2d}  output tokens per run {s['tokens']:8.0f}")
    incomplete = [c for c in CANDIDATES if stats.get(c, {}).get("runs") != EXPECTED_RUNS]
    if incomplete:
        print(f"NOT FINAL: arms without {EXPECTED_RUNS} runs: {', '.join(incomplete)}")
    best = max(s["passes"] for s in stats.values())
    near = [c for c in CANDIDATES if c in stats and stats[c]["passes"] >= best - 1]
    fewest = min(stats[c]["tokens"] for c in near)
    close = [c for c in near if stats[c]["tokens"] <= 1.05 * fewest]
    print(f"highest pass count {best}; within one pass: {', '.join(near)}")
    print(f"fewest output tokens per run among those {fewest:.0f}; within 5%: {', '.join(close)}")
    print(f"selected: {close[0]}")

if __name__ == "__main__":
    main()
