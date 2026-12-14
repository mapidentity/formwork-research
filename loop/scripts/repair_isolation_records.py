#!/usr/bin/python3 -I
"""Repair the :isolation block of run records written before the fix (JOURNAL.md, 2026-12-14).

    python3 -I loop/scripts/repair_isolation_records.py [--check] RECORD.edn...

The harness parsed the probe's JSON with every key turned into a keyword. Paths ("/etc/hosts"),
addresses ("192.0.2.1:443") and cue words ("results/") then printed as keywords that an EDN
reader cannot read back (`#:{:etc/resolv.conf …}`, `:192.0.2.1:443`, `:results/`). The values
were recorded correctly; only their printed keys are unreadable.

This rewrites the block into the fixed harness's form: the probe's top-level keys stay keywords
(:sandbox, :fs, :files, :dns, :tcp, :processes, :home-writable), every key below them becomes the
string the probe wrote. Values are not touched. A key printed inside `#:{…}` had lost its leading
"/" (Clojure read "/etc/x" as namespace "" and name "etc/x"), so it gets it back.

--check: change nothing, report what would change. The script leaves files whose block is
already readable alone."""
import re, sys


def block_span(s):
    i = s.find(":isolation")
    if i < 0:
        return None
    j = s.find("{", i)
    if j < 0 or s[i + len(":isolation"):j].strip() not in ("",):
        return None
    depth, k, instr = 0, j, False
    while k < len(s):
        c = s[k]
        if instr:
            if c == "\\":
                k += 2; continue
            if c == '"':
                instr = False
        elif c == '"':
            instr = True
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return j, k + 1
        k += 1
    return None


TOKEN_END = set(" \t\r\n,{}[]()\"")


def rewrite(block):
    out, depth, k, instr = [], 0, 0, False
    empty_ns = []          # per open map: was it printed as #:{ }
    while k < len(block):
        c = block[k]
        if instr:
            out.append(c)
            if c == "\\":
                out.append(block[k + 1]); k += 2; continue
            if c == '"':
                instr = False
            k += 1; continue
        if c == '"':
            instr = True; out.append(c); k += 1; continue
        if block.startswith("#:{", k):
            depth += 1; empty_ns.append(True); out.append("{"); k += 3; continue
        if c == "{":
            depth += 1; empty_ns.append(False); out.append(c); k += 1; continue
        if c == "}":
            depth -= 1; empty_ns.pop(); out.append(c); k += 1; continue
        if c == ":" and depth >= 2:
            e = k + 1
            while e < len(block) and block[e] not in TOKEN_END:
                e += 1
            name = block[k + 1:e]
            if empty_ns and empty_ns[-1]:
                name = "/" + name
            out.append('"' + name.replace("\\", "\\\\").replace('"', '\\"') + '"')
            k = e; continue
        out.append(c); k += 1
    return "".join(out)


def main(argv):
    check = "--check" in argv
    files = [a for a in argv if a != "--check"]
    changed = 0
    for f in files:
        s = open(f, encoding="utf-8").read()
        span = block_span(s)
        if not span:
            continue
        a, b = span
        old = s[a:b]
        if "#:{" not in old and not re.search(r":\d|:[^\s,{}\"]*/[\s,}]", old):
            continue
        new = rewrite(old)
        changed += 1
        if not check:
            open(f, "w", encoding="utf-8").write(s[:a] + new + s[b:])
    print(("would repair" if check else "repaired"), changed, "of", len(files), "records")


if __name__ == "__main__":
    main(sys.argv[1:])
