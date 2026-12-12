#!/usr/bin/env python3
"""Does the model look at a file again in the turn after it changed it? With and without a repair.

    python3 scripts/look_after_change.py EXP:CONFIG[,CONFIG…] …

For every tool call that changed a Clojure file (edit, write; shell commands only when the checks
repaired a file after them): did a call of the *next turn* look at that file — the `read` tool on
it, or a shell command that prints from it (sed -n, cat, head, tail, nl, awk, grep, rg, less
with the file among its arguments)?
Split by whether the result carried an automatic delimiter repair. Offline, from traces.
"""
import collections, glob, json, os, re, sys
import repo

VIEW = r"\b(?:sed\s+-n|cat|head|tail|nl|awk|grep|rg|less)\b[^|;&>\n]*"
RUNS = re.compile(r"clojure\s+-[MXT]|\bclj\s+-[MXT]|clj-kondo|\bbb\s+test|\blein\b")


def looks(e, base):
    """read tool / shell (a viewing command with the file among its arguments) / None;
    'shell+run' when the same command also runs tests, code or the linter (no turn of its own)."""
    a = e.get("args") or {}
    if e.get("name") == "read" and os.path.basename(str(a.get("path") or "")) == base:
        return "read tool"
    cmd = str(a.get("command") or "")
    if e.get("name") == "bash" and re.search(VIEW + re.escape(base), cmd):
        return "shell+run" if RUNS.search(cmd) else "shell"
    return None


tot = collections.defaultdict(collections.Counter)
per = collections.defaultdict(lambda: collections.defaultdict(collections.Counter))
for spec in sys.argv[1:]:
    exp, cfgs = spec.split(":")
    for cfg in cfgs.split(","):
        for f in sorted(glob.glob(f"{repo.ROOT}/results/{exp}/{cfg}/*/r*/trace.jsonl")):
            tools = [e for e in (json.loads(l) for l in open(f) if l.strip()) if e.get("type") == "tool"]
            for i, e in enumerate(tools):
                m = e.get("meta") or {}
                st = m.get("check-status"); sts = [str(x) for x in (st if isinstance(st, list) else [st])]
                repaired = "repaired" in sts
                files = []
                if repaired:
                    files = [os.path.basename(str(d.get("file") or d.get("path") or "")) for d in (m.get("check-detail") or []) if d.get("status") == "repaired"]
                    files = [x for x in files if x]
                if not files and e.get("name") in ("edit", "write"):
                    p = str((e.get("args") or {}).get("path") or "")
                    if not p.endswith((".clj", ".cljc", ".edn")) or not str(e.get("result") or "").startswith("Successfully"):
                        continue
                    files = [os.path.basename(p)]
                if not files:
                    continue
                key = "with a repair" if repaired else "without a repair"
                how = None
                for e2 in tools[i + 1:]:
                    if e2.get("turn") == e.get("turn"):
                        continue
                    if e2.get("turn") != e.get("turn") + 1:
                        break
                    for b in files:
                        how = how or looks(e2, b)
                    if how:
                        break
                tot[key][how or "no look"] += 1
                per[exp][key][how or "no look"] += 1


def line(label, c):
    n = sum(c.values()); k = c["read tool"] + c["shell"] + c["shell+run"]
    return (f"  {label:18s} {n:5d} changes; the file was looked at in the next turn after {k:4d} ({100 * k / max(n, 1):.0f}%): "
            f"read tool {c['read tool']}, shell {c['shell'] + c['shell+run']} (of these in one command with a test, code or lint run: {c['shell+run']})")


for exp in per:
    print(f"== {exp}")
    for key in ("with a repair", "without a repair"):
        print(line(key, per[exp][key]))
print("== all")
for key in ("with a repair", "without a repair"):
    print(line(key, tot[key]))
