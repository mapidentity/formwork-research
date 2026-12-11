#!/usr/bin/env python3
"""Markdown list of the failed runs of an experiment: the facts, without a reading of the cause.

    python3 scripts/failures_md.py EXP

One row per failed run: configuration, task, run, how it ended, turns, output tokens, and what the
hidden tests reported (failing assertions and errors out of all assertions, and the names of the
failing tests). The cause of each failure is established by reading the run
(`scripts/failures.py EXP`, then the trace) and is written into the report by hand.
"""
import json
import re
import sys


def main():
    exp = sys.argv[1]
    root = f"/workspace/results/{exp}"
    latest = {}
    for line in open(f"{root}/runs.jsonl"):
        r = json.loads(line)
        latest[(r["config"], r["task"], r["rep"])] = r
    failed = [(k, r) for k, r in sorted(latest.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])) if not r.get("pass")]
    print(f"*{len(failed)} of {len(latest)} runs failed the hidden tests.*")
    if not failed:
        return
    print()
    print("| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |")
    print("|---|---|---|---|---|---|---|---|")
    for (cfg, task, rep), r in failed:
        t = r["totals"]
        s = (r.get("eval") or {}).get("summary") or {}
        if s:
            hidden = f"{s.get('failures', 0)} failures, {s.get('errors', 0)} errors in {s.get('assertions', '?')} assertions"
        else:
            hidden = "did not run to a summary"
        names = []
        try:
            ev = open(f"{root}/{cfg}/{task}/r{rep}/eval.txt", errors="replace").read()
            for m in re.finditer(r"^(?:FAIL|ERROR) in \(([^)]+)\)", ev, re.M):
                if m.group(1) not in names:
                    names.append(m.group(1))
            if not names and not s:
                tail = [l for l in ev.strip().split("\n") if l.strip()][-1:]
                names = [("last line: " + tail[0][:90]) if tail else ""]
        except OSError:
            pass
        shown = ", ".join(f"`{n}`" if not n.startswith("last line") else n for n in names[:4])
        if len(names) > 4:
            shown += f" and {len(names) - 4} more"
        print(f"| {task} | `{cfg}` | {rep} | {r['outcome']} | {t['turns']} | {t['completion-tokens']:,} | {hidden} | {shown} |")


if __name__ == "__main__":
    main()
