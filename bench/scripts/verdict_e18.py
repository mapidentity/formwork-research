#!/usr/bin/env python3
"""Applies the reading rule for the held-out evaluation (journal 2026-12-11 16:18) mechanically.

    python3 scripts/verdict_e18.py DEV_COMPARE HELDOUT_COMPARE

DEV_COMPARE      bench.compare output of the development experiment, baseline first
                 (results/tables/e17-compare.txt)
HELDOUT_COMPARE  bench.compare output of the held-out experiment: baseline and the selected arm
                 (results/tables/e18-compare.txt)

For each of the four measures named in advance: the paired difference of the selected arm from
the baseline on the development tasks and on the held-out tasks, and the verdict:
  confirmed                        same direction as on the development tasks, permutation p < 0.05
  same direction, not established  same direction, p >= 0.05
  not confirmed                    opposite direction
The pass rate carries no claim made in advance: its difference and interval are reported.
Every number is read from the two files; nothing is recomputed.
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import compare_md as cm  # noqa: E402

MEASURES = [
    ("reader-fix-turns", "Turns repairing an unreadable file, per run"),
    ("turns", "Turns per run"),
    ("out-tok", "Output tokens per run"),
    ("pass", "Passed"),
]


def load(path):
    """-> (base, arms, means, diffs, ps, head) from a bench.compare text output."""
    text = open(path).read()
    secs = cm.sections(text)
    head = secs[0][0] if secs and "shared tasks" in secs[0][0] else ""
    means, diffs, ps, arms, base = {}, {}, {}, [], None
    for sec in secs:
        first = sec[0]
        if first.startswith("metric (task-mean)"):
            cols = first[len("metric (task-mean)"):].split()
            for line in sec[1:]:
                c = line.split()
                means[c[0]] = dict(zip(cols, c[1:]))
            base = cols[0]
        elif first.startswith("paired difference vs"):
            arms = sec[1].split()[1:]
            for line in sec[2:]:
                found = cm.DIFF.findall(line)
                if len(found) == len(arms):
                    diffs[line.split()[0]] = dict(zip(arms, found))
        elif first.startswith("permutation p vs"):
            cols = sec[1].split()[1:]
            for line in sec[2:]:
                c = line.split()
                ps[c[0]] = dict(zip(cols, c[1:]))
    return base, arms, means, diffs, ps, head


def parts(raw):
    mo = re.match(r"([+-][\d.]+)(?: \(([+-]\d+)%\))? \[([+-][\d.]+),([+-][\d.]+)\]", raw.replace("*", "").strip())
    return float(mo.group(1)), mo.group(2), float(mo.group(3)), float(mo.group(4))


def show(m, raw):
    d, pct, lo, hi = parts(raw)
    if m == "pass":
        return cm.minus(f"{d:+.1f} points [{lo:+.1f}, {hi:+.1f}]")
    body = cm.signed(d) + (f" ({int(pct):+d}%)" if pct is not None else "")
    return cm.minus(f"{body} [{cm.signed(lo)}, {cm.signed(hi)}]")


def main():
    dev_base, dev_arms, _dm, dev_diffs, dev_ps, dev_head = load(sys.argv[1])
    h_base, h_arms, h_means, h_diffs, h_ps, h_head = load(sys.argv[2])
    if len(h_arms) != 1 or not h_diffs:
        print("(the held-out comparison is not available yet: " + (h_head.strip() or "no data") + ")")
        return
    arm = h_arms[0]
    short = cm.short(arm)
    dev_arm = next((a for a in dev_arms if cm.short(a) == short), None)
    if dev_arm is None:
        print(f"(the development comparison has no arm `{short}`)")
        return
    print(f"*Development tasks: {dev_head.strip()}. Held-out tasks: {h_head.strip()}.*")
    print()
    print(f"| Measure (`{short}` against `{cm.short(h_base)}`) | Development tasks | Held-out tasks | p, held-out | Verdict by the rule fixed in advance |")
    print("|---|---|---|---|---|")
    for m, label in MEASURES:
        if m not in h_diffs or m not in dev_diffs:
            continue
        dd = parts(dev_diffs[m][dev_arm])[0]
        hd = parts(h_diffs[m][arm])[0]
        p = h_ps.get(m, {}).get(arm)
        pf = cm.pfmt(p) if p is not None else ""
        if m == "pass":
            verdict = "no claim was made in advance; the interval is the result"
        elif dd == 0:
            verdict = "no direction on the development tasks"
        elif hd == 0:
            verdict = "no difference on the held-out tasks"
        elif (dd < 0) != (hd < 0):
            verdict = f"**not confirmed** ({'lower' if dd < 0 else 'higher'} on the development tasks, {'lower' if hd < 0 else 'higher'} here)"
        elif p is not None and float(p) < 0.05:
            verdict = f"**confirmed** ({'lower' if hd < 0 else 'higher'} with `{short}`)"
        else:
            verdict = f"same direction ({'lower' if hd < 0 else 'higher'} with `{short}`), not established"
        print(f"| {label} | {show(m, dev_diffs[m][dev_arm])} | {show(m, h_diffs[m][arm])} | {pf} | {verdict} |")


if __name__ == "__main__":
    main()
