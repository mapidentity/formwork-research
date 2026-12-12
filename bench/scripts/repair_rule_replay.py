#!/usr/bin/env python3
"""Replay of a candidate rule on the repairs that were read one by one (offline; no model).

    python3 scripts/repair_rule_replay.py

Question: the delimiter repair was wrong mostly after edits that had *deleted a line that opens a
form* (report, Section 7.2). Would a rule that refuses to repair after such an edit have refused
the wrong repairs without refusing the right ones?

Input: the three verdict tables in results/repair-audit/ (standalone-67-repairs.md,
storefront-80-repairs.md and heldout-26-repairs.md: one row per repair with experiment,
configuration, task, run, turn, tool and the verdict RIGHT/WRONG of the reading) and the traces. Only repairs made after calls of
the exact-text `edit` tool can be judged this way (they have an old and a new text).

For every `edit` call of the repair's turn on the repaired file (the checks run once, after the
last change of a turn), with old = text replaced and new = text written:
  net(x)      opening minus closing delimiters in x, outside strings, comments and character literals
  V1  net(new) < net(old)                      the edit took away more openers than closers
  V2  V1 and a line of old with net > 0 has no identical line in new
  V3  V2 and no line of new starts with the first token of that line   ("the line is gone, not rewritten")
A rule "fires" for a repair if it fires for any edit of that turn on that file.
Output: for each rule, how many RIGHT and how many WRONG repairs it would have refused.
"""
import collections
import glob
import json
import re
import repo

R = f"{repo.ROOT}/results"
OPEN, CLOSE = "([{", ")]}"


def net(text):
    n, i, s = 0, 0, text
    while i < len(s):
        c = s[i]
        if c == ";":
            j = s.find("\n", i)
            i = len(s) if j < 0 else j
            continue
        if c == '"':
            i += 1
            while i < len(s) and s[i] != '"':
                i += 2 if s[i] == "\\" else 1
            i += 1
            continue
        if c == "\\":
            i += 2
            continue
        if c in OPEN:
            n += 1
        elif c in CLOSE:
            n -= 1
        i += 1
    return n


def first_token(line):
    m = re.match(r"\s*(\S{1,24})", line)
    return m.group(1) if m else ""


def rules(old, new):
    v1 = net(new) < net(old)
    newlines = [l.strip() for l in new.split("\n")]
    gone = [l for l in old.split("\n") if net(l) > 0 and l.strip() not in newlines]
    v2 = v1 and bool(gone)
    v3 = v1 and any(not any(nl.startswith(first_token(l)) for nl in newlines) for l in gone)
    return v1, v2, v3


def table_rows(path, default_exp=None, default_cfg=None):
    rows = []
    for line in open(path):
        if not re.match(r"\|\s*\d+\s*\|", line):
            continue
        c = [x.strip() for x in line.strip().strip("|").split("|")]
        if default_cfg:      # | # | task | run | turn | tool | file | change | kind | verdict | evidence |
            v = c[8].strip("*") if len(c) > 8 else ""
            if v not in ("RIGHT", "WRONG", "UNCLEAR"):
                continue
            rows.append(dict(i=c[0], exp=default_exp, cfg=default_cfg, task=c[1] + "*", run=c[2], turn=int(c[3]), tool=c[4], file=c[5], verdict=v))
        elif default_exp:    # | # | config | task | run | turn | tool | file | change | verdict | evidence |
            if len(c) < 9 or c[8] not in ("RIGHT", "WRONG", "UNCLEAR"):
                continue
            rows.append(dict(i=c[0], exp=default_exp, cfg=c[1], task=c[2], run=c[3], turn=int(c[4]), tool=c[5], file=c[6], verdict=c[8]))
        else:                # | # | experiment | config | task | run | turn | tool | file | change | verdict | evidence |
            if len(c) < 10 or c[9] not in ("RIGHT", "WRONG", "UNCLEAR"):
                continue
            rows.append(dict(i=c[0], exp=c[1], cfg=c[2], task=c[3], run=c[4], turn=int(c[5]), tool=c[6], file=c[7], verdict=c[9]))
    return rows


def main():
    rows = table_rows(f"{R}/repair-audit/standalone-67-repairs.md") + \
           table_rows(f"{R}/repair-audit/storefront-80-repairs.md", "e17-sf-dev") + \
           table_rows(f"{R}/repair-audit/heldout-26-repairs.md", "e18-sf-heldout", "check")
    print(f"{len(rows)} repairs with a verdict; by tool: {dict(collections.Counter(r['tool'] for r in rows))}")
    res = collections.Counter()
    detail = []
    judged = 0
    for r in rows:
        if r["tool"] != "edit":
            continue
        fs = glob.glob(f"{R}/{r['exp']}/{r['cfg']}/{r['task']}/{r['run']}/trace.jsonl")
        if not fs:
            print("  no trace:", r); continue
        edits = []
        for line in open(fs[0]):
            if not line.strip():
                continue
            e = json.loads(line)
            if e.get("type") == "tool" and e.get("name") == "edit" and e.get("turn") == r["turn"]:
                a = e.get("args") or {}
                path = str(a.get("path") or "")
                if path.endswith(r["file"]) or r["file"].endswith(path):
                    old, new = a.get("oldText") or a.get("old_string") or "", a.get("newText") or a.get("new_string") or ""
                    edits.append(rules(old, new))
        if not edits:
            print("  no edit call found:", r); continue
        judged += 1
        fired = tuple(any(x[k] for x in edits) for k in range(3))
        for k, name in enumerate(("V1", "V2", "V3")):
            res[(name, r["verdict"], fired[k])] += 1
        detail.append((r["exp"], r["i"], r["verdict"], fired))
    print(f"{judged} repairs after `edit` judged")
    for name, what in (("V1", "edit took away more openers than closers"),
                       ("V2", "… and a line that opens a form has no identical line in the new text"),
                       ("V3", "… and no line of the new text starts like it")):
        rw = res[(name, "WRONG", True)]; rwn = res[(name, "WRONG", False)]
        rr = res[(name, "RIGHT", True)]; rrn = res[(name, "RIGHT", False)]
        print(f"  {name} ({what}): would refuse {rw} of {rw + rwn} WRONG and {rr} of {rr + rrn} RIGHT repairs")
    print("  WRONG repairs after `edit`:", ", ".join(f"{e.split('-')[0]}#{i}:{''.join('x' if f else '-' for f in fired)}" for e, i, v, fired in detail if v == "WRONG"))


if __name__ == "__main__":
    main()
