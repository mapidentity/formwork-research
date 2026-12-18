#!/usr/bin/env python3
"""The confirmatory batch's per-run data, redacted for the publication candidate.

Written after the batch (2026-12-18) for SAP.md §10's last item: "Per-run data (redacted) and
the analysis code are published with the results; the held-out tasks' content is not". It
copies the private per-run files to a folder of the repository, without what names or shows a
held-out task's content:
- the ids of the task's checks (extras.csv's five id columns become counts);
- the coders' free-text notes and quotes, and the blind codes (coding-runs.csv is keyed by run;
  R4 keeps its kinds, R6 its levels and support, R5 its failures and responses; every value is
  checked against the instruction's vocabulary);
- secondary.md's list of failed safety checks by check id.

Transcripts, diffs, check outputs, logs and the tasks themselves are not copied.

Usage: python3 -I public_data.py RESULTS CODING_SHEETS KEY_SAMPLE OUT
"""
import csv, os, re, sys, hashlib

COPY = ["runs.csv", "verification-v2.csv", "loading.csv", "alt-access.csv", "http-writes.csv"]
DOCS = ["summary.md", "sap-report.md", "mixed.md", "coding-cal.md", "coding-sample.md"]
ID_COLS = ["safety-ids", "safety-failed", "safety-missing", "live-failed", "fresh-failed"]
CODE_COLS = ["R1", "R2", "R3", "R4_n", "R4", "R5", "R6", "R7_run", "R7_contributing",
             "R7_confirming", "R7_unnecessary", "R7_misleading", "R7_noresult", "claim_scope",
             "Q1", "Q2", "Q3", "Q4", "arm_guess", "arm_confidence", "outcome_inferred", "outcome"]


def read(p):
    with open(p, newline="") as f:
        return list(csv.DictReader(f))


def write(p, cols, rows):
    with open(p, "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=cols, lineterminator="\n")
        w.writeheader()
        for r in rows:
            w.writerow({c: r.get(c, "") for c in cols})


def n_ids(v, sep):
    return str(len([x for x in v.split(sep) if x.strip()])) if v.strip() else "0"


R4_KINDS = {"contradicted", "scope", "unsupported"}
R5_FAIL = {"load", "refused", "eval-error", "test", "request"}
R5_RESP = {"addressed", "ignored", "worked-around"}
R6_LEVEL = {"app", "restart"}
R6_SUPPORT = {"supported", "unsupported"}
SCOPE = {"nothing", "source", "function", "separate-process", "app-function", "app-route", "restart"}


def entries(v):
    return [e.strip() for e in v.split(" | ")] if v.strip() not in ("", "none") else []


def structured(r):
    """The coded values only, no quote. Exits on a value outside the vocabulary."""
    out = dict(r)
    r4 = [e.split(" :: ")[0].strip() for e in entries(r["R4"])]
    r5 = [tuple(x.strip() for x in e.split(" :: ")[:2]) for e in entries(r["R5"])]
    r6 = [tuple(x.strip() for x in e.split(" :: ")[:2]) for e in entries(r["R6"])]
    sc = entries(r["claim_scope"])
    bad = ([k for k in r4 if k not in R4_KINDS] + [e for e in r5 if len(e) != 2 or e[0] not in R5_FAIL or e[1] not in R5_RESP]
           + [e for e in r6 if len(e) != 2 or e[0] not in R6_LEVEL or e[1] not in R6_SUPPORT] + [x for x in sc if x not in SCOPE])
    if bad:
        sys.exit("value outside the vocabulary in %s: %r" % (r["transcript"], bad[:3]))
    out["R4"] = " | ".join(r4) or "none"
    out["R5"] = " | ".join(" :: ".join(e) for e in r5) or "none"
    out["R6"] = " | ".join(" :: ".join(e) for e in r6) or "none"
    return out


def key_map(path):
    """Blind code -> (task, arm, rep), from the sample key: an EDN map of code to run folder."""
    out = {}
    for code, run in re.findall(r'"(\d{6})"\s+"([^"]+)"', open(path).read()):
        task, arm, rep = run.rstrip("/").split("/")[-3:]
        out[code] = (task, arm, rep)
    return out


def main(res, sheets, key, out):
    os.makedirs(out, exist_ok=True)
    for f in COPY:
        rows = read(os.path.join(res, f))
        write(os.path.join(out, f), list(rows[0].keys()), rows)
    ex = read(os.path.join(res, "extras.csv"))
    cols = [c for c in ex[0].keys() if c not in ID_COLS]
    for r in ex:
        r["safety-checks"] = n_ids(r["safety-ids"], "+")
        r["safety-failed-n"] = n_ids(r["safety-failed"], "+")
        r["safety-missing-n"] = n_ids(r["safety-missing"], "+")
        r["live-failed-n"] = n_ids(r["live-failed"], "+")
        r["fresh-failed-n"] = n_ids(r["fresh-failed"], "+")
    cols += ["safety-checks", "safety-failed-n", "safety-missing-n", "live-failed-n", "fresh-failed-n"]
    write(os.path.join(out, "extras.csv"), cols, ex)
    for f in DOCS:
        p = os.path.join(res, f)
        if os.path.exists(p):
            open(os.path.join(out, f), "w").write(open(p).read())
    sec = open(os.path.join(res, "secondary.md")).read().splitlines()
    sec = ["Task safety checks failed, by check and arm: [withheld: the held-out checks' ids]"
           if l.startswith("Task safety checks failed, by check and arm:") else l for l in sec]
    open(os.path.join(out, "secondary.md"), "w").write("\n".join(sec) + "\n")
    km = key_map(key)
    rows = []
    for fn in sorted(os.listdir(sheets)):
        m = re.match(r"(coder[12])-s\d+\.csv$", fn)
        if not m:
            continue
        for r in read(os.path.join(sheets, fn)):
            code = r["transcript"].strip().replace(".md", "").zfill(6)
            if code not in km:
                sys.exit("unknown code in %s" % fn)
            t, a, rep = km[code]
            rows.append(dict(structured(r), task=t, arm=a, rep=rep, coder=m.group(1)))
    rows.sort(key=lambda r: (r["task"], r["arm"], r["rep"], r["coder"]))
    write(os.path.join(out, "coding-runs.csv"), ["task", "arm", "rep", "coder"] + CODE_COLS, rows)
    sums = []
    for fn in sorted(os.listdir(out)):
        if fn != "SHA256SUMS":
            sums.append("%s  %s" % (hashlib.sha256(open(os.path.join(out, fn), "rb").read()).hexdigest(), fn))
    open(os.path.join(out, "SHA256SUMS"), "w").write("\n".join(sums) + "\n")
    print("\n".join(sums))


if __name__ == "__main__":
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    main(*sys.argv[1:])
