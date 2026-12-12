#!/usr/bin/env python3
"""Which tools the model called, per configuration.

    python3 scripts/tool_usage.py EXP[:CONFIG] …

For every configuration: runs, and per tool the calls per run, the number of runs with at least one
call and the share of calls whose result the harness marked as an error. Shell calls are split into
test runs, other executions of Clojure code and everything else (the rules of tracelib.py), so that
"how are tests run" can be read off for configurations that have no test tool. The latest record of
each (configuration, task, repetition) is used, as everywhere.
"""
import collections
import glob
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import repo
import tracelib as TL

RESULTS = f"{repo.ROOT}/results"


def latest_runs(exp):
    runs = {}
    path = f"{RESULTS}/{exp}/runs.jsonl"
    if not os.path.exists(path):
        return {}
    for line in open(path):
        if line.strip():
            r = json.loads(line)
            runs[(r["config"], r["task"], r["rep"])] = r
    return runs


def label(e):
    name = e.get("name")
    if name == "bash":
        cmd = str((e.get("args") or {}).get("command") or "")
        if TL.is_test_command(cmd):
            return "bash: test run"
        if TL.runs_code(cmd):
            return "bash: other Clojure code"
        return "bash: other"
    return name


def main():
    for spec in sys.argv[1:]:
        exp, _, only = spec.partition(":")
        # EXP:CONFIG:rN takes repetitions 1..N only
        only, _, reps = only.partition(":")
        max_rep = int(reps[1:]) if reps else None
        by_cfg = collections.defaultdict(list)
        for (cfg, task, rep), r in sorted(latest_runs(exp).items()):
            if only and cfg != only:
                continue
            if max_rep is not None and rep > max_rep:
                continue
            f = f"{RESULTS}/{exp}/{cfg}/{task}/r{rep}/trace.jsonl"
            if not os.path.exists(f):
                continue
            calls = collections.Counter()
            errors = collections.Counter()
            for line in open(f):
                if not line.strip():
                    continue
                e = json.loads(line)
                if e.get("type") != "tool":
                    continue
                k = label(e)
                calls[k] += 1
                if e.get("error?"):
                    errors[k] += 1
            by_cfg[cfg].append((r, calls, errors))
        for cfg, rows in by_cfg.items():
            n = len(rows)
            print(f"== {exp}:{cfg}: {n} runs, {sum(1 for r, _, _ in rows if r.get('pass'))} passed, "
                  f"{sum(sum(c.values()) for _, c, _ in rows) / n:.1f} tool calls per run")
            names = collections.Counter()
            for _, c, _ in rows:
                names.update(c)
            print(f"   {'tool':28s} {'calls/run':>9s} {'runs with a call':>17s} {'marked as error':>16s}")
            for name, total in names.most_common():
                used = sum(1 for _, c, _ in rows if c[name])
                err = sum(e[name] for _, _, e in rows)
                print(f"   {name:28s} {total / n:9.2f} {used:>10d} of {n:<3d} {err / total:15.0%}")
            print()


if __name__ == "__main__":
    main()
