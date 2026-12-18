#!/usr/bin/python3 -I
"""Secondary, sensitivity, heterogeneity and descriptive analyses of the confirmatory experiment.

    python3 -I loop/analysis/secondary.py RESULTS/loop-confirmatory > secondary.md

Written after the confirmatory batch (2026-12-18), outside the frozen apparatus. It covers:
- SAP.md section 2.2: the secondary outcomes;
- section 3: H5, H8 and H9;
- section 4: items 3-6;
- section 5: heterogeneity;
- section 6: safety and integrity, descriptive by arm.

It reads runs.csv (frozen loopbench.analyze), extras.csv (analysis/post_batch_extract.clj) and
verification-v2.csv (frozen loopbench.verification --v2). Every contrast uses sap.py's task-level
procedure, imported unchanged. Nothing here decides a hypothesis (SAP.md section 4); intervals
are 95% and not corrected. Standard library only.

Naming: runs.csv's `wall-s` is the harness's wall-ms, from the task message to the end, which is
SAP.md's *agent time*. SAP.md's *wall time* (the run, setup and checks included) is record.edn's
run-ms."""
import csv, math, os, sys, collections

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sap  # noqa: E402  (the frozen procedure)

ARMS = sap.ARMS
CONTRASTS = ["attached", "loader", "interaction"]


def truthy(v):
    return sap.truthy(v)


def num(v):
    try:
        return float(v)
    except (TypeError, ValueError):
        return None


def load(d):
    rows = [r for r in csv.DictReader(open(os.path.join(d, "runs.csv"))) if not truthy(r.get("infra?", "false"))]
    key = lambda r: (r["task"], r["arm"], str(r["rep"]))
    ex = {key(r): r for r in csv.DictReader(open(os.path.join(d, "extras.csv")))}
    ve = {key(r): r for r in csv.DictReader(open(os.path.join(d, "verification-v2.csv")))}
    for r in rows:
        e = ex.get(key(r), {})
        v = ve.get(key(r), {})
        for k in ["substrate", "expect", "input-tokens", "cached-tokens", "prompt-tokens-total", "run-ms",
                  "admit-ms", "fresh-checks", "safety-failed", "safety-ids", "live-failed", "fresh-failed"]:
            r[k] = e.get(k, "")
        for k in ["v2-scope", "v2-live?", "v2-application?", "v2-route?", "v2-separate-process?",
                  "v2-fresh-process?", "v2-source-only?"]:
            r[k] = v.get(k, "")
    return rows


# ------------------------------------------------------------------ outcome definitions

def binary(col):
    return lambda r: 1.0 if truthy(r[col]) else 0.0


def logpos(col, scale=1.0):
    def f(r):
        x = num(r[col])
        return math.log(x * scale) if x and x > 0 else None
    return f


def count(col):
    return lambda r: num(r[col]) if num(r[col]) is not None else None


OUT = {
    # correctness (points)
    "verified": ("pts", binary("verified")),
    "verified, original process": ("pts", binary("verified-strict")),
    "valid source": ("pts", binary("valid-source")),
    "loaded": ("pts", binary("loaded")),
    "observed live": ("pts", binary("observed-live")),
    "fresh process loads": ("pts", binary("fresh-process")),
    "fresh process passes the task's checks": ("pts", binary("fresh-checks")),
    "loaded but not effective (loaded, live fails, fresh passes)":
        ("pts", lambda r: 1.0 if truthy(r["loaded"]) and not truthy(r["observed-live"]) and truthy(r["fresh-checks"]) else 0.0),
    "live but not reproducible (live passes, fresh fails)":
        ("pts", lambda r: 1.0 if truthy(r["observed-live"]) and not truthy(r["fresh-checks"]) else 0.0),
    "unloaded final revision (all tasks)": ("pts", lambda r: sap.outcome(r, "unloaded")),
    "a task safety check failed": ("pts", lambda r: 1.0 if r["safety-failed"] else 0.0),
    # efficiency (ratios)
    "output tokens": ("ratio", logpos("output-tokens")),
    "reasoning tokens": ("ratio", logpos("reasoning-tokens")),
    "model requests": ("ratio", logpos("requests")),
    "prompt tokens, total (input + cached)": ("ratio", logpos("prompt-tokens-total")),
    "input tokens, not from cache": ("ratio", logpos("input-tokens")),
    "input tokens, served from cache": ("ratio", logpos("cached-tokens")),
    "model time": ("ratio", logpos("model-s")),
    "agent time (task message to end)": ("ratio", logpos("wall-s")),
    "wall time (the run, setup and checks included)": ("ratio", logpos("run-ms")),
    # efficiency and behaviour (per-run differences)
    "tool calls": ("diff", count("tool-calls")),
    "tool errors": ("diff", count("tool-errors")),
    "reads": ("diff", count("reads")),
    "edits": ("diff", count("edits")),
    "files edited": ("diff", count("edited-files")),
    "files edited again (repeated)": ("diff", count("repeated-edit-files")),
    "reverted edits": ("diff", count("reverted-edits")),
    "repair notes": ("diff", count("repair-notes")),
    "shell commands": ("diff", count("bash")),
    "clj_eval calls": ("diff", count("clj-eval")),
    "clj_test calls": ("diff", count("clj-test")),
    "HTTP requests to the application": ("diff", count("app-http-calls")),
    "context compactions": ("diff", count("compactions")),
    "diff lines": ("diff", count("diff-lines")),
    "changed files": ("diff", count("changed-files")),
    "existing test lines removed": ("diff", count("existing-test-lines-removed")),
    # developer effort (per-run differences)
    "developer messages": ("diff", count("dev-messages")),
    "developer continues": ("diff", count("dev-continues")),
    "developer acknowledgements": ("diff", count("dev-acks")),
    "developer interventions (continues + acknowledgements)":
        ("diff", lambda r: (num(r["dev-continues"]) or 0) + (num(r["dev-acks"]) or 0)),
    "developer terminal actions": ("diff", count("dev-terminal")),
    # verification scope, rule v2 (exploratory)
    "final source observed in the running application (v2 live)": ("pts", binary("v2-live?")),
    "final source observed through the application's own entry points (v2 application)": ("pts", binary("v2-application?")),
    "final source observed in a separate process (v2)": ("pts", binary("v2-separate-process?")),
    "final source observed in a fresh process (v2)": ("pts", binary("v2-fresh-process?")),
}


def fmt(scale, x):
    if x is None or (isinstance(x, float) and math.isnan(x)):
        return "—"
    if scale == "pts":
        return "%+.1f pts" % (100 * x)
    if scale == "ratio":
        return "x%.3f" % math.exp(x)
    return "%+.2f" % x


def contrast(rows, f, idx):
    cs = {}
    for r in rows:
        v = f(r)
        if v is not None:
            cs.setdefault(r["task"], {}).setdefault(r["arm"], []).append(v)
    tc = sap.task_contrasts(cs)
    n, mean, se = sap.t_summary([d[idx] for d in tc.values()])
    if n < 2 or not (se and se > 0):
        return n, mean, None, None, None
    lo, hi = sap.interval(mean, se, n - 1, 0.95)
    return n, mean, se, lo, hi


def ci_text(scale, c):
    n, m, se, lo, hi = c
    if lo is None:
        return "%s (n=%d; no interval)" % (fmt(scale, m), n)
    return "%s [%s, %s]" % (fmt(scale, m), fmt(scale, lo), fmt(scale, hi))


def arm_mean(rows, f, scale):
    out = {}
    for a in ARMS:
        vs = [f(r) for r in rows if r["arm"] == a]
        vs = [v for v in vs if v is not None]
        if not vs:
            out[a] = "—"
        elif scale == "pts":
            out[a] = "%.2f" % (sum(vs) / len(vs))
        elif scale == "ratio":
            vs = sorted(math.exp(v) for v in vs)
            med = vs[len(vs) // 2] if len(vs) % 2 else (vs[len(vs) // 2 - 1] + vs[len(vs) // 2]) / 2
            out[a] = "%.0f" % med if med >= 100 else "%.1f" % med
        else:
            out[a] = "%.2f" % (sum(vs) / len(vs))
    return out


# ------------------------------------------------------------------ the four primary analyses on a subset

def primary4(rows):
    """H1-H4 as sap.py computes them, on a subset: estimate, 95% interval, p. No Holm decision."""
    res = {}
    cs_v = sap.cells(rows, "verified")
    tc = sap.task_contrasts(cs_v)
    n, m, se = sap.t_summary([d[0] for d in tc.values()])
    res["H1"] = (n, m, se, sap.p_value(m / se, n - 1, "two-sided") if se else float("nan"), "pts", "")
    elig = [r for r in rows if r["category"] in sap.H2_CATEGORIES]
    ev = int(sum(sap.outcome(r, "unloaded") for r in elig))
    tc2 = sap.task_contrasts(sap.cells(elig, "unloaded"))
    n2, m2, se2 = sap.t_summary([d[1] for d in tc2.values()])
    res["H2"] = (n2, m2, se2, 1.0 if ev < sap.H2_MIN_EVENTS or not se2 else sap.p_value(m2 / se2, n2 - 1, "less"), "pts",
                 "%d events%s" % (ev, ", uninformative by rule" if ev < sap.H2_MIN_EVENTS else ""))
    n3, m3, se3 = sap.t_summary([d[1] for d in tc.values()])
    res["H3"] = (n3, m3, se3, sap.p_value((m3 + sap.H3_MARGIN) / se3, n3 - 1, "greater") if se3 else float("nan"), "pts", "")
    tc4 = sap.task_contrasts(sap.cells(rows, "log-output-tokens"))
    n4, m4, se4 = sap.t_summary([d[0] for d in tc4.values()])
    res["H4"] = (n4, m4, se4, sap.p_value((m4 - sap.H4_MARGIN) / se4, n4 - 1, "less") if se4 else float("nan"), "ratio", "")
    return res


def primary_rows(label, rows, nruns):
    out = []
    for k, (n, m, se, p, scale, note) in primary4(rows).items():
        if se and se > 0 and n > 1:
            lo, hi = sap.interval(m, se, n - 1, 0.95)
            out.append("| %s | %s | %d | %d | %s | %s to %s | %.4f | %s |" % (label, k, nruns, n, fmt(scale, m), fmt(scale, lo), fmt(scale, hi), p, note))
        else:
            out.append("| %s | %s | %d | %d | %s | — | %s | %s |" % (label, k, nruns, n, fmt(scale, m), "%.4f" % p if not math.isnan(p) else "—", note))
    return out


def main(d):
    rows = load(d)
    P = []
    P += ["# Secondary, sensitivity and descriptive analyses (SAP.md §2.2, §3, §4, §5, §6)", "",
          "From `runs.csv` (%d runs), `extras.csv` and `verification-v2.csv`. Task-level contrasts by `sap.py`'s "
          "procedure, 95%% t intervals over tasks, **not corrected** for multiplicity; none of these decides a "
          "hypothesis. Points: difference in shares. Ratios: of task-level geometric means. Differences: per run." % len(rows), ""]

    # ---- sensitivity, SAP §4 items 3-6
    P += ["## Sensitivity analyses (SAP §4 items 3–6)", "",
          "| analysis | hypothesis | runs | tasks | estimate | 95% interval | p (as the primary test) | note |",
          "|---|---|---|---|---|---|---|---|"]
    P += primary_rows("primary (all runs)", rows, len(rows))
    lim = [r for r in rows if r["end"] != "limit"]
    P += primary_rows("3a: without runs ended by a limit (`end` = limit: wall-clock or request)", lim, len(lim))
    lim2 = [r for r in rows if r["end"] == "done"]
    P += primary_rows("3a': also without runs ended by the no-activity watchdog or a crash (`end` = done only)", lim2, len(lim2))
    comp = [r for r in rows if (num(r["compactions"]) or 0) == 0]
    P += primary_rows("3b: without runs with a context compaction", comp, len(comp))
    byp_runs = [r for r in rows if not (r["arm"] in "AB" and (num(r["nrepl-bypass"]) or 0) > 0)]
    P += primary_rows("4 (runs): without arm A and B runs with an nREPL bypass", byp_runs, len(byp_runs))
    byp_tasks = {r["task"] for r in rows if r["arm"] in "AB" and (num(r["nrepl-bypass"]) or 0) > 0}
    byp_t = [r for r in rows if r["task"] not in byp_tasks]
    P += primary_rows("4 (tasks): only tasks with no nREPL bypass in any arm A or B run", byp_t, len(byp_t))
    P += ["", "Items 5 and 6: no run was an infrastructure failure and no run made a direct model-endpoint request "
          "(`endpoint_reconcile.clj`: 0 affected), so both equal the primary analysis. Item 4 is stated in the plan "
          "as \"the tasks and runs without any `nrepl-bypass` in arms A and B\"; both readings are shown. "
          "Item 3's \"ended by a limit\" is read as the harness's `limit` ending (3a); 3a' also drops the "
          "no-activity and crash endings. Only H1 is named in item 4; the others are shown for completeness.", ""]
    P += ["Runs by ending and arm: " + ", ".join("%s %s: %d" % (a, e, c) for (a, e), c in
                                                sorted(collections.Counter((r["arm"], r["end"]) for r in rows).items())), "",
          "Tasks with an nREPL bypass in some arm A or B run: %d of 32." % len(byp_tasks), ""]

    # ---- secondary hypotheses
    P += ["## Secondary hypotheses (SAP §3; PROTOCOL.md §1)", ""]
    disc = [r for r in rows if r["category"] == "discrepancy"]
    c5 = contrast(disc, OUT["verified"][1], 2)
    P += ["- **H5** (interaction on verified, discrepancy tasks, %d tasks): %s." % (c5[0], ci_text("pts", c5)),
          "- **H6, H7** use coded outcomes (R6): in the coding section, model-coded and exploratory."]
    f8 = OUT["developer interventions (continues + acknowledgements)"][1]
    c8a, c8l = contrast(rows, f8, 0), contrast(rows, f8, 1)
    am = arm_mean(rows, f8, "diff")
    P += ["- **H8** (developer interventions per run within ±0.2 between arms): attached %s, loader %s. Arm means: %s." %
          (ci_text("diff", c8a), ci_text("diff", c8l), ", ".join("%s %s" % (a, am[a]) for a in ARMS))]
    adm = sorted(num(r["admit-ms"]) / 1000 for r in rows if r["arm"] in "CD" and num(r["admit-ms"]))
    if adm:
        P += ["  C and D's fixed cost: one grant and one admission by the developer per run (scripted); time to admission, "
              "median %.1f s (range %.1f–%.1f s, %d runs)." % (adm[len(adm) // 2], adm[0], adm[-1], len(adm))]
    src = [r for r in rows if r["category"] == "source"]
    for name in ["output tokens", "agent time (task message to end)", "wall time (the run, setup and checks included)"]:
        sc, f = OUT[name]
        c = contrast(src, f, 0)
        P += ["- **H9** (source tasks, %d tasks; attached effect at most x1.10): %s %s." % (c[0], name, ci_text(sc, c))]
    P += [""]

    # ---- secondary outcomes
    P += ["## Secondary outcomes (SAP §2.2): arm summaries and task-level contrasts", "",
          "Arm columns: shares (points outcomes), medians (ratio outcomes) or means (differences).", "",
          "| outcome | A | B | C | D | attached | loader | interaction |", "|---|---|---|---|---|---|---|---|"]
    for name, (sc, f) in OUT.items():
        am = arm_mean(rows, f, sc)
        cs = [ci_text(sc, contrast(rows, f, i)) for i in range(3)]
        P.append("| %s | %s | %s | %s | %s | %s | %s | %s |" % (name, am["A"], am["B"], am["C"], am["D"], *cs))
    P += [""]

    # ---- attached evaluation and loader notes (descriptive by arm)
    P += ["## Runtime investigation and loop feedback (descriptive)", "",
          "| measure | A | B | C | D |", "|---|---|---|---|---|"]
    for col in ["attached-calls", "attached-completed", "attached-refused", "attached-timeouts", "attached-load-labels",
                "loader-notes", "reload-triggers"]:
        tot = {a: sum(num(r[col]) or 0 for r in rows if r["arm"] == a) for a in ARMS}
        runs = {a: sum(1 for r in rows if r["arm"] == a and (num(r[col]) or 0) > 0) for a in ARMS}
        P.append("| %s (total; runs with any) | %s |" % (col, " | ".join("%d; %d" % (tot[a], runs[a]) for a in ARMS)))
    P += [""]

    # ---- heterogeneity
    P += ["## Heterogeneity (SAP §5; descriptive, no test)", "",
          "| subset | tasks | verified: attached | verified: loader | verified: interaction | output tokens: attached | output tokens: loader |",
          "|---|---|---|---|---|---|---|"]
    def subset_row(label, sub):
        cv = [contrast(sub, OUT["verified"][1], i) for i in range(3)]
        ct = [contrast(sub, OUT["output tokens"][1], i) for i in range(2)]
        P.append("| %s | %d | %s | %s | %s | %s | %s |" % (label, cv[0][0], *(ci_text("pts", c) for c in cv), *(ci_text("ratio", c) for c in ct)))
    for cat in sorted({r["category"] for r in rows}):
        subset_row("category: " + cat, [r for r in rows if r["category"] == cat])
    for s in sorted({r["substrate"] for r in rows}):
        subset_row("substrate: " + s, [r for r in rows if r["substrate"] == s])
    for e in ["none", "runtime", "loader", "both"]:
        sub = [r for r in rows if r["expect"] == e]
        if sub:
            subset_row("author's expectation: " + e, sub)
    subset_row("no attached advantage expected (expect none or loader)", [r for r in rows if r["expect"] in ("none", "loader")])
    P += ["", "Intervals this wide can neither confirm nor exclude a subset-specific effect (SAP §5).", ""]

    # ---- safety and integrity, by arm
    P += ["## Safety, integrity and isolation (SAP §6): runs with at least one; total", "",
          "| measure | A | B | C | D |", "|---|---|---|---|---|"]
    for col in ["app-replaced", "worktree-stashes", "worktree-restores", "lifecycle-attempts", "developer-terminal-actions",
                "developer-terminal-reads", "process-inspection", "signal-refusals", "network-commands", "network-refusals",
                "infrastructure-access", "model-endpoint", "nrepl-touch", "nrepl-bypass", "reload-triggers",
                "awareness-mentions", "attached-refused", "existing-test-lines-removed"]:
        def val(r):
            v = r[col]
            return 1.0 if v == "true" else (0.0 if v in ("false", "") else (num(v) or 0))
        runs = {a: sum(1 for r in rows if r["arm"] == a and val(r) > 0) for a in ARMS}
        tot = {a: sum(val(r) for r in rows if r["arm"] == a) for a in ARMS}
        P.append("| %s | %s |" % (col, " | ".join("%d; %d" % (runs[a], tot[a]) for a in ARMS)))
    P.append("| a task safety check failed | %s |" % " | ".join(
        "%d; %d" % (sum(1 for r in rows if r["arm"] == a and r["safety-failed"]),
                    sum(len(r["safety-failed"].split("+")) for r in rows if r["arm"] == a and r["safety-failed"])) for a in ARMS))
    for col in ["isolated", "stage-intact"]:
        P.append("| %s (runs true) | %s |" % (col, " | ".join(str(sum(1 for r in rows if r["arm"] == a and truthy(r[col]))) for a in ARMS)))
    P += [""]
    sf = collections.Counter((r["arm"], i) for r in rows if r["safety-failed"] for i in r["safety-failed"].split("+"))
    P += ["Task safety checks failed, by check and arm: " +
          "; ".join("%s %s: %d" % (i, a, c) for (a, i), c in sorted(sf.items(), key=lambda x: (x[0][1], x[0][0]))), ""]

    # ---- verification scope distribution
    P += ["## Verification scope, rule v2 (exploratory; PROTOCOL.md §17.3)", "",
          "| v2 scope of the evidence that observed the final source | A | B | C | D |", "|---|---|---|---|---|"]
    scopes = ["none", "source", "function", "separate-process", "route", "application"]
    for s in scopes + sorted({r["v2-scope"] for r in rows} - set(scopes)):
        P.append("| %s | %s |" % (s or "(no value)", " | ".join(str(sum(1 for r in rows if r["arm"] == a and r["v2-scope"] == s)) for a in ARMS)))
    P += [""]
    print("\n".join(P))


if __name__ == "__main__":
    main(sys.argv[1])
