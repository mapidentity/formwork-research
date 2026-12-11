#!/usr/bin/env python3
"""Where was the code that did not read? Reader-error events by location.

  python3 scripts/reader_where.py EXP:CONFIG[,EXP:CONFIG…] …

A reader error is a tool result that reports unbalanced or unmatched delimiters. The location
says what a repair has to cover: files of the project (edit tools and shell writes), code typed
into a shell command (`clojure -e '…'`), scratch files outside the project, code passed to an
evaluation tool.
"""
import collections, json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tracelib as TL

RX = re.compile(r"EOF while reading|Unmatched delimiter|Unbalanced delimiters? (?!were fixed)|does not read as Clojure")
LOC = re.compile(r"Syntax error reading source at \(([^)]*)\)")


def where(e):
    text = str(e.get("result")); name = e.get("name"); m = LOC.search(text)
    if name in ("clj_eval", "clojure_eval"):
        return "code passed to the evaluation tool"
    if name in TL.EDIT_TOOLS:
        return "project file, left unreadable by an edit (reported, not repairable)"
    if m and re.search(r"REPL:|NO_SOURCE", m.group(1)):
        return "code typed into a shell command (-e)"
    if m and m.group(1).startswith("/") and "/home/" not in m.group(1):
        return "scratch file outside the project"
    if m:
        return "project file, found when it was loaded"
    cmd = TL.command(e) or ""
    if re.search(r"(?:clojure|clj|bb)\b[^|;&]*\s-e\b", cmd):
        return "code typed into a shell command (-e)"
    return "other (shell output without a location)"


for group in sys.argv[1:]:
    C = collections.Counter(); runs = collections.defaultdict(set); n = 0
    for spec in group.split(","):
        exp, cfg = spec.split(":")
        latest = {}
        for line in open(f"{TL.ROOT}/{exp}/runs.jsonl"):
            r = json.loads(line)
            if r["config"] == cfg:
                latest[(r["task"], r["rep"])] = r
        for (task, rep) in latest:
            f = f"{TL.ROOT}/{exp}/{cfg}/{task}/r{rep}/trace.jsonl"
            if not os.path.exists(f):
                continue
            n += 1
            for line in open(f):
                if not line.strip():
                    continue
                e = json.loads(line)
                if e.get("type") == "tool" and RX.search(str(e.get("result"))):
                    k = where(e); C[k] += 1; runs[k].add(f)
    allruns = set().union(*runs.values()) if runs else set()
    print(f"\n== {group}: {n} runs; {sum(C.values())} reader-error events in {len(allruns)} runs")
    for k, v in C.most_common():
        print(f"  {v:4d} in {len(runs[k]):2d} runs  {k}")
