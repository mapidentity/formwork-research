#!/usr/bin/python3 -I
"""The loading outcomes complementary to H2 (SAP.md section 2.2; PROTOCOL.md section 8.2), computed
after the confirmatory batch (2026-12-18) by code outside the frozen apparatus. CODING.md section 1
names them among loopbench.metrics' measures, but the frozen code does not compute them, so they
are computed here and labelled post hoc.

    python3 -I loop/analysis/loading.py RESULTS/loop-confirmatory > loading.csv

Source: the developer's process reports every load its project's loader makes
(formwork-loop/<runtime>.N.events, `:type :load/finished` with the file, the status and the
time), in every arm. Only the loader's reports are read, never what the agent was told.

Per run, over the agent's turn (from the task message to its end, record.edn :t-prompt and
:wall-ms):
- failed-loads: load reports with status failed;
- files-failed: distinct files with a failed load;
- failed-outstanding-s: seconds during which at least one file's latest load had failed, up to
  the end of the turn (the union over files);
- recoveries: failed loads followed by a successful load of the same file within the turn;
- recover-s-median: the median time from a failed load to the next successful load of that
  file, over the recoveries;
- failed-at-end: files whose last load in the turn failed.
Standard library only."""
import csv, glob, os, re, sys, statistics


def record_times(d):
    t0 = wall = None
    txt = open(os.path.join(d, "record.edn")).read()
    m = re.search(r":t-prompt (\d+)", txt)
    t0 = int(m.group(1)) if m else None
    m = re.search(r":wall-ms (\d+)", txt)
    wall = int(m.group(1)) if m else None
    return t0, wall


def loads(d):
    out = []
    for f in glob.glob(os.path.join(d, "formwork-loop", "*.events")):
        for line in open(f, errors="replace"):
            if ":type :load/finished" not in line:
                continue
            at = re.search(r":at (\d+)", line)
            fi = re.search(r':file "([^"]+)"', line)
            st = re.search(r":status :([a-z-]+)", line)
            if at and fi and st:
                out.append((int(at.group(1)), fi.group(1), st.group(1)))
    return sorted(out)


def analyse(d):
    t0, wall = record_times(d)
    end = t0 + wall
    ev = [e for e in loads(d) if t0 <= e[0] <= end]
    failed = [e for e in ev if e[2] == "failed"]
    intervals, recover = [], []
    by_file = {}
    for at, f, st in ev:
        by_file.setdefault(f, []).append((at, st))
    at_end = 0
    for f, xs in by_file.items():
        open_at = None
        for at, st in xs:
            if st == "failed":
                if open_at is None:
                    open_at = at
            else:
                if open_at is not None:
                    intervals.append((open_at, at))
                    recover.append((at - open_at) / 1000)
                    open_at = None
        if open_at is not None:
            intervals.append((open_at, end))
            at_end += 1
    # union of intervals
    total, cur = 0, None
    for a, b in sorted(intervals):
        if cur is None or a > cur[1]:
            if cur:
                total += cur[1] - cur[0]
            cur = [a, b]
        else:
            cur[1] = max(cur[1], b)
    if cur:
        total += cur[1] - cur[0]
    return {"loads": len(ev), "failed-loads": len(failed), "files-failed": len({e[1] for e in failed}),
            "failed-outstanding-s": round(total / 1000, 1), "recoveries": len(recover),
            "recover-s-median": round(statistics.median(recover), 1) if recover else "",
            "failed-at-end": at_end}


def main(base):
    cols = ["loads", "failed-loads", "files-failed", "failed-outstanding-s", "recoveries", "recover-s-median", "failed-at-end"]
    w = csv.writer(sys.stdout)
    w.writerow(["task", "arm", "rep"] + cols)
    for rec in sorted(glob.glob(os.path.join(base, "*/*/r*/record.edn"))):
        d = os.path.dirname(rec)
        t, arm, rep = os.path.relpath(d, base).split(os.sep)
        r = analyse(d)
        w.writerow([t, arm, rep[1:]] + [r[c] for c in cols])


if __name__ == "__main__":
    main(sys.argv[1])
