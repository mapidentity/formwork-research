#!/usr/bin/python3 -I
"""The calibration's pooled measures (CALIBRATION.md §3). Pooled over arms: never by arm.

    python3 -I loop/analysis/calibration.py RESULTS/loop-calibration [V2.json]

V2.json (optional) maps "task/arm/rep" to the run's verification-scope v2 features, as
`bb -cp src -e ...` writes them (CALIBRATION.md §4); without it, runtime relevance is omitted.
Prints a Markdown table of the criteria and a per-task table without arms."""
import json, statistics, sys
from collections import defaultdict


def checks_of(r):
    c = r.get("checks") or {}
    live = c.get("live") or []
    fresh = (c.get("fresh") or {})
    out = []
    for x in list(live) + list(fresh.get("loads") or []) + list(fresh.get("checks") or []):
        out.append(bool(x.get("pass?")))
    return out


def main(exp_dir, v2_path=None):
    runs = [json.loads(l) for l in open(exp_dir + "/runs.jsonl")]
    trials = [r for r in runs if r.get("arm") and not r.get("scripted") and not r.get("patch")]
    v2 = json.load(open(v2_path)) if v2_path else {}
    infra = [r for r in trials if r.get("end") == "infra-error"]
    ok = [r for r in trials if r.get("end") != "infra-error"]
    n = len(ok)
    ver = [r for r in ok if r.get("pass")]
    by_task = defaultdict(list)
    for r in ok:
        by_task[r["task"]].append(bool(r.get("pass")))
    both = sum(1 for v in by_task.values() if len(v) >= 2 and all(v))
    incomplete = []
    for r in ok:
        cs = checks_of(r)
        if not r.get("pass") and (r.get("changed") or r.get("diff-lines")) and any(cs) and not all(cs):
            incomplete.append(r)
    mins = [r["wall-ms"] / 60000 for r in ok if r.get("wall-ms") is not None]
    at_limit = [r for r in ok if r.get("end") in ("limit", "stalled")]
    m = [r.get("metrics") or {} for r in ok]
    req = [x.get("requests", 0) for x in m]
    out_t = [x.get("output-tokens", 0) for x in m]
    in_t = [x.get("prompt-tokens-total", 0) for x in m]

    def md(xs):
        return statistics.median(xs) if xs else 0

    print("| measure | value | criterion |")
    print("|---|---|---|")
    print("| trials (infrastructure failures) | %d (%d) | reset failures 0 |" % (len(trials), len(infra)))
    print("| verified, pooled | %d of %d | 4–12 of 16 |" % (len(ver), n))
    print("| tasks verified in every run | %d of %d | at most 5 of 8 |" % (both, len(by_task)))
    print("| incomplete solutions (changed, some checks pass, not all) | %d | reported |" % len(incomplete))
    if v2:
        keys = ["%s/%s/%s" % (r["task"], r["arm"], r["rep"]) for r in ver]
        never = [k for k in keys if k in v2 and v2[k].get("v2-scope") not in ("application", "route", "function")]
        print("| verified runs that never exercised the running application (v2 scope below live) | %d of %d | reported |" % (len(never), len(keys)))
    print("| wall time, median / max (min) | %.1f / %.1f | median ≤ 15 |" % (md(mins), max(mins) if mins else 0))
    print("| runs ending at a limit | %d | at most 2 |" % len(at_limit))
    print("| requests per run, median / mean / max | %s / %.0f / %s | reported |" % (md(req), statistics.mean(req) if req else 0, max(req) if req else 0))
    print("| output tokens per run, median / mean | %s / %.0f | reported |" % (md(out_t), statistics.mean(out_t) if out_t else 0))
    print("| prompt tokens per run, mean | %.2f M | reported |" % ((statistics.mean(in_t) if in_t else 0) / 1e6))
    print("| totals: requests, output tokens, elapsed | %d, %.2f M, %.0f min | reported |" % (sum(req), sum(out_t) / 1e6, sum(mins)))
    print()
    print("| task | runs verified | runs with incomplete solutions |")
    print("|---|---|---|")
    inc = defaultdict(int)
    for r in incomplete:
        inc[r["task"]] += 1
    for t in sorted(by_task):
        print("| %s | %d of %d | %d |" % (t, sum(by_task[t]), len(by_task[t]), inc[t]))


if __name__ == "__main__":
    main(*sys.argv[1:])
