#!/usr/bin/env python3
"""Runs in which a sandbox user met another user's file in the shared /tmp.

    python3 scripts/tmp_collisions.py EXP [EXP ...]

Signature: a tool result that contains "Permission denied" (or "Operation not permitted") on a
path under /tmp, /var/tmp or /dev/shm. For each such event: run, turn, the path, and whether a
later command of the same run ran or read that path (then the run may have used a file that was
not its own; before 16:12 on the day of the experiments such files were readable). The harness
gives every worker its own user; the temporary directories are shared (README, Sandbox).
"""
import glob
import json
import re
import sys
import repo

PAT = re.compile(r"((?:/tmp|/var/tmp|/dev/shm)/[^\s:'\"`)]+)[^\n]{0,40}(?:Permission denied|Operation not permitted)|"
                 r"(?:Permission denied|Operation not permitted)[^\n]{0,60}?((?:/tmp|/var/tmp|/dev/shm)/[^\s:'\"`)]+)")


def main():
    total_runs = 0
    hits = []
    for exp in sys.argv[1:]:
        for f in sorted(glob.glob(f"{repo.ROOT}/results/{exp}/*/*/r*/trace.jsonl")):
            total_runs += 1
            parts = f.split("/")
            run = f"{exp} {parts[-4]} {parts[-3]} {parts[-2]}"
            events = [json.loads(l) for l in open(f) if l.strip()]
            tools = [e for e in events if e.get("type") == "tool"]
            seen = set()
            for i, e in enumerate(tools):
                res = str(e.get("result") or "")
                for m in PAT.finditer(res):
                    path = m.group(1) or m.group(2)
                    if path in seen:
                        continue
                    seen.add(path)
                    used_later = sum(1 for t in tools[i + 1:] if path in json.dumps(t.get("args") or {}))
                    hits.append((run, e.get("turn"), path, used_later, e.get("ts") or e.get("time") or ""))
    runs_hit = sorted({h[0] for h in hits})
    print(f"{total_runs} runs scanned; {len(hits)} events in {len(runs_hit)} runs")
    for run, turn, path, later, ts in hits:
        print(f"  {run}  turn {turn}  {path}  later calls naming the path: {later}")


if __name__ == "__main__":
    main()
