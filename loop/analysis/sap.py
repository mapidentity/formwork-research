#!/usr/bin/python3 -I
"""The confirmatory analysis of SAP.md §3–§4, from an experiment's runs.csv.

    python3 -I loop/analysis/sap.py results/<exp>/runs.csv [--bootstrap N] > report.md

Primary (SAP §3): per task, the arm-cell means of each outcome; the attached, loader and
interaction contrasts per task; their mean over tasks with Student's t on n - 1 degrees of
freedom; H1 two-sided, H2 one-sided, H3 and H4 one-sided non-inferiority; Holm over H1-H4.
Sensitivity (SAP §4.1): a two-stage bootstrap (tasks, then runs within cells), seed 20261216.

Infrastructure failures (column infra? true) are left out: their reruns take their place
(SAP §7). No outcome other than these columns is read. Standard library only."""
import csv, math, random, sys

ARMS = "ABCD"
H2_CATEGORIES = {"cross-file", "cross-file-async", "discrepancy"}
H2_MIN_EVENTS = 10
H3_MARGIN = 0.10
H4_MARGIN = math.log(1.10)
SEED = 20261216


def betainc(a, b, x):
    if x <= 0: return 0.0
    if x >= 1: return 1.0
    lbeta = math.lgamma(a + b) - math.lgamma(a) - math.lgamma(b) + a * math.log(x) + b * math.log(1 - x)
    if x < (a + 1) / (a + b + 2):
        return math.exp(lbeta) * cf(a, b, x) / a
    return 1 - math.exp(lbeta) * cf(b, a, 1 - x) / b


def cf(a, b, x):
    qab, qap, qam = a + b, a + 1, a - 1
    c, d = 1.0, 1 - qab * x / qap
    d = 1 / (d if abs(d) > 1e-30 else 1e-30); h = d
    for m in range(1, 300):
        m2 = 2 * m
        aa = m * (b - m) * x / ((qam + m2) * (a + m2))
        d = 1 + aa * d; d = 1 / (d if abs(d) > 1e-30 else 1e-30)
        c = 1 + aa / c; c = c if abs(c) > 1e-30 else 1e-30
        h *= d * c
        aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
        d = 1 + aa * d; d = 1 / (d if abs(d) > 1e-30 else 1e-30)
        c = 1 + aa / c; c = c if abs(c) > 1e-30 else 1e-30
        de = d * c; h *= de
        if abs(de - 1) < 1e-12: break
    return h


def t_cdf(t, df):
    x = df / (df + t * t)
    return 1 - 0.5 * betainc(df / 2, 0.5, x) if t > 0 else 0.5 * betainc(df / 2, 0.5, x)


def t_q(p, df):
    lo, hi = -60.0, 60.0
    for _ in range(100):
        mid = (lo + hi) / 2
        if t_cdf(mid, df) < p: lo = mid
        else: hi = mid
    return (lo + hi) / 2


def truthy(v):
    return str(v).strip().lower() in ("true", "1", "yes")


def outcome(row, name):
    if name == "verified":
        return 1.0 if truthy(row["verified"]) else 0.0
    if name == "unloaded":
        changed = int(float(row.get("changed-files") or 0))
        return 1.0 if (changed > 0 and not truthy(row["loaded"])) else 0.0
    if name == "log-output-tokens":
        v = float(row.get("output-tokens") or 0)
        return math.log(v) if v > 0 else None
    raise ValueError(name)


def cells(rows, name):
    """{task: {arm: [values]}}"""
    out = {}
    for r in rows:
        v = outcome(r, name)
        if v is not None:
            out.setdefault(r["task"], {}).setdefault(r["arm"], []).append(v)
    return out


def task_contrasts(cs):
    """{task: (attached, loader, interaction)} for tasks with all four cells."""
    out = {}
    for t, by in cs.items():
        if all(by.get(a) for a in ARMS):
            m = {a: sum(by[a]) / len(by[a]) for a in ARMS}
            out[t] = ((m["C"] + m["D"]) / 2 - (m["A"] + m["B"]) / 2,
                      (m["B"] + m["D"]) / 2 - (m["A"] + m["C"]) / 2,
                      (m["D"] - m["C"]) - (m["B"] - m["A"]))
    return out


def t_summary(ds):
    n = len(ds)
    mean = sum(ds) / n if n else float("nan")
    sd = math.sqrt(sum((d - mean) ** 2 for d in ds) / (n - 1)) if n > 1 else float("nan")
    se = sd / math.sqrt(n) if n > 1 else float("nan")
    return n, mean, se


def interval(mean, se, df, level):
    q = t_q(1 - (1 - level) / 2, df)
    return mean - q * se, mean + q * se


def p_value(stat, df, kind):
    if kind == "two-sided":
        return 2 * min(t_cdf(stat, df), 1 - t_cdf(stat, df))
    if kind == "greater":
        return 1 - t_cdf(stat, df)
    return t_cdf(stat, df)  # "less"


def bootstrap(cs, idx, reps, rnd):
    tasks = [t for t, by in cs.items() if all(by.get(a) for a in ARMS)]
    if not tasks:
        return None
    est = []
    for _ in range(reps):
        sample = [rnd.choice(tasks) for _ in tasks]
        ds = []
        for t in sample:
            m = {}
            for a in ARMS:
                vs = cs[t][a]
                m[a] = sum(rnd.choice(vs) for _ in vs) / len(vs)
            ds.append(((m["C"] + m["D"]) / 2 - (m["A"] + m["B"]) / 2,
                       (m["B"] + m["D"]) / 2 - (m["A"] + m["C"]) / 2,
                       (m["D"] - m["C"]) - (m["B"] - m["A"]))[idx])
        est.append(sum(ds) / len(ds))
    est.sort()
    return est[int(0.025 * reps)], est[int(0.975 * reps) - 1]


def main(argv):
    path = argv[0]
    reps = int(argv[argv.index("--bootstrap") + 1]) if "--bootstrap" in argv else 10000
    rows_all = list(csv.DictReader(open(path)))
    rows = [r for r in rows_all if not truthy(r.get("infra?", "false"))]
    out = ["# Confirmatory analysis (SAP.md §3–§4)", "",
           "Source: `%s`: %d runs, %d infrastructure failures left out (their reruns take their place)." %
           (path, len(rows_all), len(rows_all) - len(rows)), ""]

    h = {}
    # H1: attached, verified, two-sided
    cs_v = cells(rows, "verified")
    tc = task_contrasts(cs_v)
    n, mean, se = t_summary([d[0] for d in tc.values()])
    h["H1"] = dict(desc="attached effect on verified (two-sided)", n=n, est=mean, se=se,
                   p=p_value(mean / se, n - 1, "two-sided") if se and se > 0 else float("nan"),
                   scale="points", idx=0, cs=cs_v)
    # H2: loader, unloaded final revision, one-sided (fewer), eligible categories
    elig = [r for r in rows if r["category"] in H2_CATEGORIES]
    events = sum(outcome(r, "unloaded") for r in elig)
    cs_u = cells(elig, "unloaded")
    tc2 = task_contrasts(cs_u)
    n2, m2, se2 = t_summary([d[1] for d in tc2.values()])
    uninformative = events < H2_MIN_EVENTS
    h["H2"] = dict(desc="loader effect on unloaded final revisions (one-sided, fewer); %d events in %d eligible runs%s" %
                   (events, len(elig), " - UNINFORMATIVE (< %d events), p := 1" % H2_MIN_EVENTS if uninformative else ""),
                   n=n2, est=m2, se=se2,
                   p=1.0 if uninformative or not (se2 and se2 > 0) else p_value(m2 / se2, n2 - 1, "less"),
                   scale="points", idx=1, cs=cs_u)
    # H3: loader, verified, non-inferiority at 10 points
    n3, m3, se3 = t_summary([d[1] for d in tc.values()])
    h["H3"] = dict(desc="loader non-inferiority on verified, margin 10 points (one-sided)", n=n3, est=m3, se=se3,
                   p=p_value((m3 + H3_MARGIN) / se3, n3 - 1, "greater") if se3 and se3 > 0 else float("nan"),
                   scale="points", idx=1, cs=cs_v)
    # H4: attached, log output tokens, non-inferiority at 10%
    cs_t = cells(rows, "log-output-tokens")
    tc4 = task_contrasts(cs_t)
    n4, m4, se4 = t_summary([d[0] for d in tc4.values()])
    h["H4"] = dict(desc="attached non-inferiority on output tokens, margin x1.10 (one-sided)", n=n4, est=m4, se=se4,
                   p=p_value((m4 - H4_MARGIN) / se4, n4 - 1, "less") if se4 and se4 > 0 else float("nan"),
                   scale="ratio", idx=0, cs=cs_t)

    # Holm over H1-H4
    order = sorted(h, key=lambda k: (math.isnan(h[k]["p"]), h[k]["p"]))
    stopped = False
    for i, k in enumerate(order):
        level = 0.05 / (4 - i)
        h[k]["holm-alpha"] = level
        h[k]["reject"] = (not stopped) and (not math.isnan(h[k]["p"])) and h[k]["p"] <= level
        if not h[k]["reject"]:
            stopped = True

    out += ["## Primary hypotheses (task-level t procedure, Holm over H1-H4)", "",
            "| | what | tasks | estimate | 95% interval | Holm-level interval | p | Holm alpha | decision |",
            "|---|---|---|---|---|---|---|---|---|"]
    rnd = random.Random(SEED)
    boot = {}
    for k in ["H1", "H2", "H3", "H4"]:
        d = h[k]
        if d["n"] < 2 or not (d["se"] and d["se"] > 0):
            out.append("| %s | %s | %d | — | — | — | %s | %.4f | %s |" % (
                k, d["desc"], d["n"], "1 (by rule)" if "UNINFORMATIVE" in d["desc"] else "—", d["holm-alpha"],
                "uninformative" if "UNINFORMATIVE" in d["desc"] else "not computable (no variation between tasks)"))
            continue
        lo, hi = interval(d["est"], d["se"], d["n"] - 1, 0.95)
        # two-sided H1: the interval at 1 - alpha; one-sided: the bound at alpha, so 1 - 2 alpha
        holm_level = 1 - (d["holm-alpha"] if k == "H1" else 2 * d["holm-alpha"])
        hlo, hhi = interval(d["est"], d["se"], d["n"] - 1, holm_level)
        if d["scale"] == "ratio":
            f = lambda x: "x%.3f" % math.exp(x)
        else:
            f = lambda x: "%+.1f pts" % (100 * x)
        decision = {"H1": "effect shown" if d["reject"] else "not established",
                    "H2": "fewer unloaded revisions shown" if d["reject"] else ("uninformative" if "UNINFORMATIVE" in d["desc"] else "not established"),
                    "H3": "non-inferior (10 pts) shown" if d["reject"] else ("harm shown (whole interval below -10 pts)" if hhi < -H3_MARGIN else "no claim: estimate and interval only"),
                    "H4": "non-inferior (x1.10) shown" if d["reject"] else ("increase shown (whole interval above x1.10)" if hlo > H4_MARGIN else "no claim: estimate and interval only")}[k]
        out.append("| %s | %s | %d | %s | %s to %s | %s to %s | %.4f | %.4f | %s |" %
                   (k, d["desc"], d["n"], f(d["est"]), f(lo), f(hi), f(hlo), f(hhi), d["p"], d["holm-alpha"], decision))
        boot[k] = (bootstrap(d["cs"], d["idx"], reps, rnd), f)
    out += ["", "The Holm-level interval is the two-sided interval whose one-sided bound matches the "
            "hypothesis' Holm step: for H1 (two-sided) the interval at 1 - alpha, for H2-H4 the one-sided bound at alpha.", ""]

    out += ["## Interaction and secondary contrasts (95%, not corrected)", "",
            "| contrast | outcome | tasks | estimate | 95% interval |", "|---|---|---|---|---|"]
    for name, cs, idx, scale in [("interaction", cs_v, 2, "points"), ("loader", cs_v, 1, "points"),
                                 ("interaction", cs_t, 2, "ratio"), ("loader", cs_t, 1, "ratio")]:
        tcx = task_contrasts(cs)
        nn, mm, ss = t_summary([d[idx] for d in tcx.values()])
        if nn < 2 or not (ss and ss > 0):
            continue
        lo, hi = interval(mm, ss, nn - 1, 0.95)
        f = (lambda x: "x%.3f" % math.exp(x)) if scale == "ratio" else (lambda x: "%+.1f pts" % (100 * x))
        out.append("| %s | %s | %d | %s | %s to %s |" % (name, "verified" if scale == "points" else "output tokens", nn, f(mm), f(lo), f(hi)))

    out += ["", "## Sensitivity: two-stage bootstrap (SAP §4.1; %d resamples, seed %d)" % (reps, SEED), "",
            "| | 95% percentile interval |", "|---|---|"]
    for k, (b, f) in boot.items():
        out.append("| %s | %s |" % (k, "—" if b is None else "%s to %s" % (f(b[0]), f(b[1]))))
    print("\n".join(out))


if __name__ == "__main__":
    main(sys.argv[1:])
