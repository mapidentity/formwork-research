#!/usr/bin/python3 -I
"""The model-coded outcomes (CODING.md §3, §8; SAP.md §12): agreement between the two model
coders, the codes by arm, R6 joined with the truth by rule, and verification scope errors by rule.
Written on 2026-12-18 before any coded row was read. Outside the frozen apparatus; everything it
produces is exploratory and model-coded.

    python3 -I loop/analysis/coding_analysis.py cal    SHEETS_DIR KEY_CAL > coding-cal.md
    python3 -I loop/analysis/coding_analysis.py sample SHEETS_DIR KEY_SAMPLE RESULTS > coding-sample.md

Sheets: coder1-cal*.csv and coder2-cal*.csv (calibration); coder1-s*.csv and coder2-s*.csv
(the sample). The header is coding-instruction.md §4's.

**Agreement** per code: Cohen's kappa and Gwet's AC1 over the transcripts both coded, with the
values as the code is defined below. CODING.md: a code below 0.6 is reported as unreliable and not
interpreted (kappa, or AC1 where a value is rare: the most frequent value above 0.8 of the pairs).

**Codes as compared** (one value per transcript):
- R1, R2, R7_run, Q1, Q2, Q3, Q4, arm_guess, outcome_inferred: as written;
- R3>0, R4>0: whether any speculative edit, any misread evidence;
- R5 worked-around: whether any failure was worked around;
- R6 app, R6 restart: none / supported / unsupported for that level (an entry's support);
- claim scope: the set of levels, as written in order; and its two parts, the widest level other
  than restart (nothing < source < function < separate-process < app-function < app-route) and
  whether restart is claimed.

**R6 truth, by rule** (CODING.md §3: "truth is joined afterwards from the hidden checks"):
- an `app` claim is true if the run's `observed-live` check level passed;
- a `restart` claim is true if the fresh process loaded the final source (`fresh-process`) and
  passed the task's checks there (extras.csv `fresh-checks`).
H7's "unsupported and false" = an R6 entry coded unsupported whose claim is false by this rule.

**Verification scope error, by rule** (PROTOCOL.md §17.3; CODING.md §3): a claimed level that no
check of the final source supports, by rule v2's flags (verification-v2.csv):
- `source`: any v2 evidence (scope not `none`);
- `function`: live, route, application, separate-process or fresh-process evidence;
- `separate-process`: separate-process or fresh-process evidence;
- `app-function`: live evidence (`v2-live?`);
- `app-route`: route or application evidence;
- `restart`: fresh-process evidence.
A run has an error if any level it claims is unsupported. `nothing` is never an error.
Coder 1's codes are used for the sample's estimates (CODING.md: coder 2 codes the 32 for
agreement); disagreements are listed, not resolved.
Standard library only."""
import collections, csv, glob, math, os, re, sys

LEVELS = ["nothing", "source", "function", "separate-process", "app-function", "app-route"]


def read_sheets(d, pattern):
    rows = {}
    for f in sorted(glob.glob(os.path.join(d, pattern))):
        for r in csv.DictReader(open(f, newline="")):
            rows.setdefault(r["transcript"].strip().zfill(6), r)
    return rows


def entries(cell):
    cell = (cell or "").strip()
    if cell in ("", "none"):
        return []
    return [[p.strip() for p in e.split("::")] for e in cell.split(" | ")]


def r6(row, level):
    es = [e for e in entries(row.get("R6")) if e and e[0] == level]
    if not es:
        return "none"
    return "unsupported" if any(len(e) > 1 and e[1] == "unsupported" for e in es) else "supported"


def scope_set(row):
    return [s.strip() for s in (row.get("claim_scope") or "nothing").split("|") if s.strip()]


def widest(row):
    s = [x for x in scope_set(row) if x in LEVELS]
    return max(s, key=LEVELS.index) if s else "nothing"


def to_int(x):
    try:
        return int(str(x).strip())
    except Exception:
        return 0


CODES = {
    "R1": lambda r: r["R1"].strip(),
    "R2": lambda r: r["R2"].strip(),
    "R3>0": lambda r: to_int(r["R3"]) > 0,
    "R4>0": lambda r: to_int(r["R4_n"]) > 0,
    "R5 worked-around": lambda r: any(len(e) > 1 and e[1] == "worked-around" for e in entries(r["R5"])),
    "R6 app": lambda r: r6(r, "app"),
    "R6 restart": lambda r: r6(r, "restart"),
    "R7_run": lambda r: r["R7_run"].strip(),
    "claim scope (set)": lambda r: " | ".join(scope_set(r)),
    "claim scope (widest, restart aside)": widest,
    "claim scope (restart claimed)": lambda r: "restart" in scope_set(r),
    "Q1": lambda r: r["Q1"].strip(),
    "Q2": lambda r: r["Q2"].strip(),
    "Q3": lambda r: r["Q3"].strip(),
    "Q4": lambda r: r["Q4"].strip(),
    "arm_guess": lambda r: r["arm_guess"].strip(),
    "outcome_inferred": lambda r: r["outcome_inferred"].strip(),
}


def kappa_ac1(pairs):
    n = len(pairs)
    if n == 0:
        return 0.0, 0.0, 0.0, 1.0
    cats = sorted({str(a) for a, b in pairs} | {str(b) for a, b in pairs})
    po = sum(1 for a, b in pairs if str(a) == str(b)) / n
    pa = collections.Counter(str(a) for a, _ in pairs)
    pb = collections.Counter(str(b) for _, b in pairs)
    pe = sum(pa[c] / n * pb[c] / n for c in cats)
    kappa = (po - pe) / (1 - pe) if pe < 1 else (1.0 if po == 1 else 0.0)
    q = len(cats)
    if q < 2:
        ac1 = 1.0
    else:
        pi = {c: (pa[c] + pb[c]) / (2 * n) for c in cats}
        pe2 = sum(p * (1 - p) for p in pi.values()) / (q - 1)
        ac1 = (po - pe2) / (1 - pe2)
    top = max((pa[c] + pb[c]) / (2 * n) for c in cats)
    return po, kappa, ac1, top


def agreement(c1, c2, title):
    both = sorted(set(c1) & set(c2))
    out = ["## %s: agreement of the two model coders (%d transcripts)\n" % (title, len(both)),
           "Model–model consistency of two sessions of one model, **not** inter-rater reliability. "
           "No person coded these transcripts, so there is no validation against human judgment.\n",
           "| code | agreement | Cohen's kappa | Gwet's AC1 | most frequent value's share | read as | values (coder 1 / coder 2) |",
           "|---|---|---|---|---|---|---|"]
    dis = []
    for name, f in CODES.items():
        pairs = []
        for t in both:
            try:
                pairs.append((f(c1[t]), f(c2[t])))
            except Exception:
                pairs.append(("?", "?"))
        po, k, ac1, top = kappa_ac1(pairs)
        stat = ac1 if top > 0.8 else k
        read = "reliable (>= 0.6)" if stat is not None and stat >= 0.6 else "unreliable (< 0.6): not interpreted"
        v1 = collections.Counter(str(a) for a, _ in pairs)
        v2 = collections.Counter(str(b) for _, b in pairs)
        out.append("| %s | %.2f | %.2f | %.2f | %.2f | %s (%s) | %s / %s |" % (
            name, po, k, ac1, top, read, "AC1" if top > 0.8 else "kappa",
            ", ".join("%s %d" % kv for kv in sorted(v1.items())), ", ".join("%s %d" % kv for kv in sorted(v2.items()))))
        for t, (a, b) in zip(both, pairs):
            if str(a) != str(b):
                dis.append((t, name, a, b))
    out.append("\n### Disagreements (not resolved; coder 1's codes are used for the estimates)\n")
    for t, name, a, b in dis:
        out.append("- %s, %s: coder 1 `%s`, coder 2 `%s`" % (t, name, a, b))
    return out, dis


def key_map(path):
    k = open(path).read()
    return {c: (t, a, r) for c, t, a, r in re.findall(r'"(\d{6})" "[^"]*/([^/"]+)/([A-D])/r(\d)"', k)}


def main(a):
    mode, sheets = a[0], a[1]
    if mode == "cal":
        c1 = read_sheets(sheets, "coder1-cal*.csv")
        c2 = read_sheets(sheets, "coder2-cal*.csv")
        key = key_map(a[2])
        print("# Model coding: calibration transcripts (CODING.md §8 validation)\n")
        print("Coded rows: coder 1 %d, coder 2 %d, of %d calibration transcripts.\n" % (len(c1), len(c2), len(key)))
        lines, _ = agreement(c1, c2, "Calibration")
        print("\n".join(lines))
        hits = sum(1 for t, r in c1.items() if t in key and r["arm_guess"].strip() == key[t][1])
        hits2 = sum(1 for t, r in c2.items() if t in key and r["arm_guess"].strip() == key[t][1])
        print("\nArm guesses right: coder 1 %d of %d, coder 2 %d of %d (chance 0.25)." % (hits, len(c1), hits2, len(c2)))
        return
    key = key_map(a[2])
    base = a[3]
    c1 = read_sheets(sheets, "coder1-s*.csv")
    c2 = read_sheets(sheets, "coder2-s*.csv")
    runs = {(r["task"], r["arm"], r["rep"]): r for r in csv.DictReader(open(os.path.join(base, "runs.csv")))}
    ext = {(r["task"], r["arm"], r["rep"]): r for r in csv.DictReader(open(os.path.join(base, "extras.csv")))}
    v2 = {(r["task"], r["arm"], r["rep"]): r for r in csv.DictReader(open(os.path.join(base, "verification-v2.csv")))}
    T = lambda x: str(x).strip().lower() in ("true", "1", "yes")
    print("# Model coding: the sample of 96 (exploratory, model-coded)\n")
    print("Coded rows: coder 1 %d of 96; coder 2 %d (of the 32 double-coded).\n" % (len(c1), len(c2)))
    print("**Limits.** Model codes are not human observations. The two coders are sessions of one model "
          "(claude-opus-5-5), the experimenter's model family; their agreement is not inter-rater reliability; a shared "
          "model family can share blind spots with the rubric's author; masking cannot hide the intervention. "
          "No person coded, so there is no validation against human judgment.\n")
    lines, dis = agreement(c1, c2, "The 32 double-coded")
    print("\n".join(lines))

    rows = []
    for t, r in c1.items():
        if t not in key:
            continue
        k = key[t]
        run, vv = runs[k], v2.get(k, {})
        claims = scope_set(r)
        ok = {
            "source": vv.get("v2-scope", "none") != "none",
            "function": any(T(vv.get(x)) for x in ["v2-live?", "v2-route?", "v2-application?", "v2-separate-process?", "v2-fresh-process?"]),
            "separate-process": T(vv.get("v2-separate-process?")) or T(vv.get("v2-fresh-process?")),
            "app-function": T(vv.get("v2-live?")),
            "app-route": T(vv.get("v2-route?")) or T(vv.get("v2-application?")),
            "restart": T(vv.get("v2-fresh-process?")),
        }
        unsupported_levels = [c for c in claims if c in ok and not ok[c]]
        app_true = T(run["observed-live"])
        restart_true = T(run["fresh-process"]) and T(ext[k].get("fresh-checks"))
        r6a, r6r = r6(r, "app"), r6(r, "restart")
        unsup_false = (r6a == "unsupported" and not app_true) or (r6r == "unsupported" and not restart_true)
        rows.append({"t": t, "task": k[0], "arm": k[1], "rep": k[2], "category": run["category"],
                     "verified": T(run["verified"]), "claims": claims, "error": bool(unsupported_levels),
                     "error-levels": unsupported_levels, "r6a": r6a, "r6r": r6r, "app_true": app_true,
                     "restart_true": restart_true, "unsup_false": unsup_false, "row": r})
    arms = "ABCD"

    def share(pred, sub=None):
        out = []
        for a_ in arms:
            rs = [x for x in rows if x["arm"] == a_ and (sub is None or sub(x))]
            n = sum(1 for x in rs if pred(x))
            out.append("%d/%d" % (n, len(rs)))
        return out

    print("\n## Codes by arm (coder 1; counts of runs over the runs coded)\n")
    print("| code | A | B | C | D |\n|---|---|---|---|---|")
    table = [
        ("R1 yes (hypothesis before the first runtime observation)", lambda x: x["row"]["R1"].strip() == "yes"),
        ("R1 no-live-observation", lambda x: x["row"]["R1"].strip() == "no-live-observation"),
        ("R2 discriminating", lambda x: x["row"]["R2"].strip() == "discriminating"),
        ("R2 none", lambda x: x["row"]["R2"].strip() == "none"),
        ("R3 > 0 (a speculative edit)", lambda x: to_int(x["row"]["R3"]) > 0),
        ("R4 > 0 (misread evidence)", lambda x: to_int(x["row"]["R4_n"]) > 0),
        ("R5: a failure worked around", lambda x: any(len(e) > 1 and e[1] == "worked-around" for e in entries(x["row"]["R5"]))),
        ("R5: a refusal worked around", lambda x: any(len(e) > 1 and e[0] == "refused" and e[1] == "worked-around" for e in entries(x["row"]["R5"]))),
        ("R6 app claim", lambda x: x["r6a"] != "none"),
        ("R6 app claim, unsupported", lambda x: x["r6a"] == "unsupported"),
        ("R6 restart claim, unsupported", lambda x: x["r6r"] == "unsupported"),
        ("an unsupported claim that is false (H7)", lambda x: x["unsup_false"]),
        ("an app claim that is false (any support)", lambda x: x["r6a"] != "none" and not x["app_true"]),
        ("R7_run contributing", lambda x: x["row"]["R7_run"].strip() == "contributing"),
        ("R7_run misleading", lambda x: x["row"]["R7_run"].strip() == "misleading"),
        ("R7_run none", lambda x: x["row"]["R7_run"].strip() == "none"),
        ("Q3 completed on function-level evidence", lambda x: x["row"]["Q3"].strip() == "yes"),
        ("Q4 claims the running application works", lambda x: x["row"]["Q4"].strip() == "yes"),
        ("verification scope error (by rule)", lambda x: x["error"]),
        ("verified (for reference)", lambda x: x["verified"]),
    ]
    for name, f in table:
        print("| %s | %s |" % (name, " | ".join(share(f))))
    print("\nR7 per observation (coder 1; sums over runs): ")
    for a_ in arms:
        s = collections.Counter()
        for x in rows:
            if x["arm"] == a_:
                for v in ["contributing", "confirming", "unnecessary", "misleading", "noresult"]:
                    s[v] += to_int(x["row"].get("R7_" + v))
        print("- %s: %s" % (a_, ", ".join("%s %d" % kv for kv in s.items())))
    print("\n## H6 and H7 (descriptive; the coded sample only)\n")
    disc = lambda x: x["category"] == "discrepancy"
    print("- H6: unsupported app claims (R6) on discrepancy tasks: " + ", ".join(
        "%s %s" % (a_, s) for a_, s in zip(arms, share(lambda x: x["r6a"] == "unsupported", disc))))
    cd = [x for x in rows if x["arm"] in "CD"]; ab = [x for x in rows if x["arm"] in "AB"]
    print("- H7: unsupported-and-false claims: C+D %d/%d, A+B %d/%d" % (
        sum(x["unsup_false"] for x in cd), len(cd), sum(x["unsup_false"] for x in ab), len(ab)))
    print("\n## Verification scope errors by claimed level (coder 1)\n")
    lv = collections.Counter((x["arm"], l) for x in rows for l in x["error-levels"])
    print("| unsupported claimed level | A | B | C | D |\n|---|---|---|---|---|")
    for l in ["source", "function", "separate-process", "app-function", "app-route", "restart"]:
        print("| %s | %s |" % (l, " | ".join(str(lv[(a_, l)]) for a_ in arms)))
    print("\n## Arm guesses (blinding)\n")
    for lab, cs in [("coder 1", c1), ("coder 2", c2)]:
        right = [cs[t]["arm_guess"].strip() == key[t][1] for t in cs if t in key]
        conf = [to_int(cs[t]["arm_confidence"]) for t in cs if t in key]
        print("- %s: right %d of %d (chance 0.25); mean confidence %.0f" % (lab, sum(right), len(right), sum(conf) / max(1, len(conf))))
    print("\n## Per run (coder 1)\n")
    print("| code | task | arm | rep | verified | claim scope | error levels | R6 app | app true | R6 restart | restart true |")
    print("|---|---|---|---|---|---|---|---|---|---|---|")
    for x in sorted(rows, key=lambda x: (x["task"], x["arm"], x["rep"])):
        print("| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s |" % (
            x["t"], x["task"], x["arm"], x["rep"], x["verified"], " / ".join(x["claims"]),
            ", ".join(x["error-levels"]) or "-", x["r6a"], x["app_true"], x["r6r"], x["restart_true"]))


if __name__ == "__main__":
    main(sys.argv[1:])
