#!/usr/bin/env python3
"""Markdown rendering of a `bench.compare` output file, for the report.

    python3 scripts/compare_md.py results/tables/e17-compare.txt [--measures pass,turns,out-tok]

The text output of `bb -m bench.compare BASE ARM...` is read, not recomputed: every number printed
here is a number of that file. One comparison arm gives a table with the two means, the paired
difference with its 95% interval and the permutation p; several arms give one column per arm with
the relative difference and p (bold where p < 0.05, or where there is no permutation test for the
measure and the interval excludes zero).
"""
import re
import sys
from decimal import ROUND_HALF_UP, Decimal

MEASURES = [
    ("pass", "Passed"),
    ("turns", "Turns per run"),
    ("out-tok", "Output tokens per run"),
    ("compute-s", "Compute seconds per run"),
    ("tool-s", "of which in tools"),
    ("reader-fix-turns", "Turns repairing an unreadable file"),
    ("compile-fix-turns", "Turns on compile errors"),
    ("max-ctx", "Largest prompt, tokens"),
    ("in-tok", "Prompt tokens per run, summed over requests"),
]


DIFF = re.compile(r"[+-][\d.]+(?: \([+-]\d+%\))? \[[+-][\d.]+,[+-][\d.]+\](?: \*)?")


def sections(text):
    out, cur = [], []
    for line in text.split("\n"):
        if line.strip():
            cur.append(line)
        elif cur:
            out.append(cur)
            cur = []
    if cur:
        out.append(cur)
    return out


def short(name):
    """e17-sf-dev:auto-repl+map -> auto-repl+map; pooled names (tooling) stay."""
    return name.split(":", 1)[1] if ":" in name else name


def num(x):
    x = float(x)
    if abs(x) >= 1000:
        return f"{x:,.0f}"
    if abs(x) >= 100:
        return f"{x:.0f}"
    if abs(x) >= 10:
        return f"{x:.1f}"
    return f"{x:.2f}"


def signed(x):
    x = float(x)
    return ("-" if x < 0 else "+") + num(abs(x))


def minus(s):
    return s.replace("-", "−")


def pfmt(p):
    d = Decimal(p)  # the text as printed by bench.compare (three decimals), rounded half up
    if d < Decimal("0.001"):
        return "< 0.001"
    if d >= Decimal("0.995"):
        return "1.0"
    if d < Decimal("0.1"):
        return str(d.quantize(Decimal("0.001"), rounding=ROUND_HALF_UP))
    return str(d.quantize(Decimal("0.01"), rounding=ROUND_HALF_UP))


def main():
    global MEASURES
    args = sys.argv[1:]
    if "--measures" in args:  # e.g. --measures pass,turns,out-tok
        i = args.index("--measures")
        keep = args[i + 1].split(",")
        MEASURES = [m for m in MEASURES if m[0] in keep]
        del args[i:i + 2]
    text = open(args[0]).read()
    secs = sections(text)
    head = secs[0][0] if secs and "shared tasks" in secs[0][0] else ""
    means, diffs, ps, arms, base = {}, {}, {}, [], None
    for sec in secs:
        first = sec[0]
        # arm names contain no blanks; cells of the difference table do, and overflow their
        # column width, so they are recognised by their shape instead of by position
        if first.startswith("metric (task-mean)"):
            cols = first[len("metric (task-mean)"):].split()
            for line in sec[1:]:
                c = line.split()
                means[c[0]] = dict(zip(cols, c[1:]))
            base = cols[0]
        elif first.startswith("paired difference vs"):
            arms = sec[1].split()[1:]
            for line in sec[2:]:
                found = DIFF.findall(line)
                if len(found) == len(arms):
                    diffs[line.split()[0]] = dict(zip(arms, found))
        elif first.startswith("permutation p vs"):
            cols = sec[1].split()[1:]
            for line in sec[2:]:
                c = line.split()
                ps[c[0]] = dict(zip(cols, c[1:]))
    if not arms:
        print("(no comparison in this file yet: " + (head or "empty") + ")")
        return

    def diff_parts(m, a):
        """-> (absolute, percent or None, interval, starred)"""
        raw = diffs.get(m, {}).get(a)
        if raw is None:
            return None
        starred = "*" in raw
        raw = raw.replace("*", "").strip()
        mo = re.match(r"([+-][\d.]+)(?: \(([+-]\d+)%\))? \[([+-][\d.]+),([+-][\d.]+)\]", raw)
        if not mo:
            return (raw, None, "", starred)
        return (mo.group(1), mo.group(2), (mo.group(3), mo.group(4)), starred)

    def cell(m, a, with_interval):
        d = diff_parts(m, a)
        if d is None:
            return "", "", False
        absolute, pct, interval, starred = d
        p = ps.get(m, {}).get(a)
        if m == "pass":
            main_part = f"{float(absolute):+.1f} points"
        elif pct is not None:
            main_part = f"{int(pct):+d}%"
        else:
            main_part = f"{float(absolute):+.2f}"
        if with_interval and interval:
            lo, hi = interval
            if m == "pass":
                main_part += f" [{float(lo):+.1f}, {float(hi):+.1f}]"
            else:
                main_part = signed(absolute) + (
                    f" ({int(pct):+d}%)" if pct is not None else "") + f" [{signed(lo)}, {signed(hi)}]"
        strong = (p is not None and float(p) < 0.05) or (p is None and starred)
        txt = minus(main_part)
        return txt, (pfmt(p) if p is not None else ""), strong

    if head:
        print(f"*{head.strip()}*")
        print()
    if len(arms) == 1:
        a = arms[0]
        print(f"| Measure | `{short(base)}` | `{short(a)}` | Paired difference (95% interval over tasks) | p (permutation) |")
        print("|---|---|---|---|---|")
        for m, label in MEASURES:
            if m not in diffs:
                continue
            mb, ma = means.get(m, {}).get(base, ""), means.get(m, {}).get(a, "")
            if not mb.endswith("%"):
                mb, ma = num(mb), num(ma)
            txt, p, strong = cell(m, a, True)
            row = [label, mb, ma, txt, p]
            if strong:
                row = [f"**{x}**" if x else x for x in row]
            print("| " + " | ".join(row) + " |")
    else:
        print("| Difference from `" + short(base) + "` | " + " | ".join(f"`{short(a)}`" for a in arms) + " |")
        print("|---|" + "---|" * len(arms))
        for m, label in MEASURES:
            if m not in diffs:
                continue
            row = []
            for a in arms:
                txt, p, strong = cell(m, a, False)
                s = txt + (f", p = {p}" if p else "")
                row.append(f"**{s}**" if strong else s)
            print(f"| {label} | " + " | ".join(row) + " |")
        print()
        print("| Mean over tasks | `" + short(base) + "` | " + " | ".join(f"`{short(a)}`" for a in arms) + " |")
        print("|---|---|" + "---|" * len(arms))
        for m, label in MEASURES:
            if m not in means:
                continue
            vals = [means[m].get(c, "") for c in [base] + arms]
            vals = [v if v.endswith("%") else num(v) for v in vals]
            print(f"| {label} | " + " | ".join(vals) + " |")


if __name__ == "__main__":
    main()
