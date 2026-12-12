#!/usr/bin/env python3
"""Digest of the failed runs of an experiment, for reading them one by one.

  python3 scripts/failures.py EXP [CONFIG]

Per failed run: outcome, turns, tokens, the hidden tests that failed with the first lines of
each report (values cut), tool calls longer than 30 s, and the model's last message.
"""
import json, os, re, sys
import repo

def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    exp = sys.argv[1]
    only = sys.argv[2] if len(sys.argv) > 2 else None
    root = f"{repo.ROOT}/results/{exp}"
    latest = {}
    for line in open(f"{root}/runs.jsonl"):
        r = json.loads(line)
        latest[(r["config"], r["task"], r["rep"])] = r
    n = 0
    for (cfg, task, rep), r in sorted(latest.items()):
        if r.get("pass") or (only and cfg != only):
            continue
        n += 1
        d = f"{root}/{cfg}/{task}/r{rep}"
        t = r["totals"]
        print(f"=== {cfg} {task} r{rep}: {r['outcome']}, {t['turns']} turns, {t['completion-tokens']} output tokens, "
              f"tool time {t.get('tool-ms', 0) / 1000:.0f} s; hidden tests: {(r.get('eval') or {}).get('summary')}")
        try:
            ev = open(f"{d}/eval.txt", errors="replace").read()
        except OSError:
            ev = ""
        blocks = re.split(r"\n(?=(?:FAIL|ERROR) in \()", ev)
        shown = 0
        for b in blocks[1:]:
            if shown >= 6:
                print(f"    … and {len(blocks) - 1 - shown} more failing assertions")
                break
            lines = [l[:230] for l in b.strip().split("\n")[:5]]
            print("    " + "\n      ".join(lines))
            shown += 1
        if not blocks[1:] and ev.strip():
            tail = ev.strip().split("\n")[-6:]
            print("    (no FAIL/ERROR block) " + " | ".join(l[:160] for l in tail))
        last = ""
        try:
            for line in open(f"{d}/trace.jsonl"):
                if not line.strip():
                    continue
                e = json.loads(line)
                if e.get("type") == "tool" and (e.get("ms") or 0) > 30000:
                    a = e.get("args") or {}
                    cmd = (a.get("command") or a.get("code") or a.get("path") or "")[:140].replace("\n", " ")
                    print(f"    long call: turn {e.get('turn')} {e.get('name')} {e['ms'] / 1000:.0f} s: {cmd}")
                elif e.get("type") == "response" and e.get("content"):
                    last = e["content"]
        except OSError:
            pass
        print("    last message: " + last[:500].replace("\n", " "))
        print()
    print(f"{n} failed runs")

if __name__ == "__main__":
    main()
