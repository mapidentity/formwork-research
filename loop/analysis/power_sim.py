#!/usr/bin/python3 -I
"""Pilot-informed simulation of candidate confirmatory designs (PROPOSAL.md).

    python3 -I loop/analysis/power_sim.py [SIMS] > results/loop-review/design-sim.md

For each design (distinct tasks n, runs per task and arm r), it simulates whole factorial
experiments and analyses each the way the protocol does: per task, cell means of the four arms;
per contrast, the task-level difference; across tasks, the mean with a t-interval (the two-stage
bootstrap's large-sample equivalent, which is too slow to nest in a simulation). It reports the
median 95% interval half-width (what the design can estimate) and the share of experiments in
which a test reaches its level (power), for effects of stated sizes. Seeded: reruns give the same
table.

Assumptions, all from the pilot (results/loop-pilot-1/planning.md) unless stated:
- Continuous outcomes on the log scale: a task level, the task's own deviations from each main
  effect and from the interaction (between-task SD sb), and a run residual (SD sw). Output tokens
  sw 0.70, requests 0.35, wall time 0.60. sb 0.10 (the pilot's floor) and 0.25 (a held-out set
  more varied than eight development tasks).
- Correctness: a logistic model. Task difficulty varies: logit pass rate ~ N(logit 0.6, 1.0),
  an assumption for a held-out set aimed at 0.5-0.7 in arm A (the pilot is at its ceiling and
  cannot inform it). Each task's effect varies with SD 0.5 on the logit scale.
- Category heterogeneity: one scenario puts the whole effect in two of five categories (+25
  points there, none elsewhere: about +10 on average). Per-category intervals use a fifth of the
  tasks (five categories, heldout/BRIEF.md).
- Infrastructure failures: 5% of runs lost at random (the protocol reruns them; here they are
  lost, which is conservative).
- Pairing: every task has all four arms, and every contrast is taken within a task first; tasks
  are the unit of the interval, never runs.
- H4's non-inferiority: the one-sided upper bound (0.0125) of the ratio below 1.10.
- Levels: the protocol's primary family of four is Holm-adjusted; the table uses its first step
  (two-sided 0.0125), the strictest, and also reports 0.05.
"""
import math, random, statistics, sys

SIMS = int(sys.argv[1]) if len(sys.argv) > 1 else 2000
DESIGNS = [(16, 2), (16, 4), (32, 2), (24, 4), (32, 3), (48, 2), (32, 4)]
ARMS = {"A": (0, 0), "B": (0, 1), "C": (1, 0), "D": (1, 1)}  # (attached, loader)
T975 = {}


def tq(df, p):
    """Student t quantile, by bisection on the regularized incomplete beta (no scipy here)."""
    key = (df, p)
    if key in T975: return T975[key]

    def cdf(t):
        x = df / (df + t * t)
        return 1 - 0.5 * betainc(df / 2, 0.5, x) if t > 0 else 0.5 * betainc(df / 2, 0.5, x)
    lo, hi = 0.0, 50.0
    for _ in range(80):
        mid = (lo + hi) / 2
        if cdf(mid) < p: lo = mid
        else: hi = mid
    T975[key] = (lo + hi) / 2
    return T975[key]


def betainc(a, b, x):
    if x <= 0: return 0.0
    if x >= 1: return 1.0
    lbeta = math.lgamma(a + b) - math.lgamma(a) - math.lgamma(b) + a * math.log(x) + b * math.log(1 - x)
    if x < (a + 1) / (a + b + 2):
        return math.exp(lbeta) * cf(a, b, x) / a
    return 1 - math.exp(lbeta) * cf(b, a, 1 - x) / b


def cf(a, b, x):
    m, qab, qap, qam = 1, a + b, a + 1, a - 1
    c, d = 1.0, 1 - qab * x / qap
    d = 1 / (d if abs(d) > 1e-30 else 1e-30); h = d
    for m in range(1, 200):
        m2 = 2 * m
        aa = m * (b - m) * x / ((qam + m2) * (a + m2))
        d = 1 + aa * d; d = 1 / (d if abs(d) > 1e-30 else 1e-30)
        c = 1 + aa / c if abs(1 + aa / c) > 1e-30 else 1e-30
        h *= d * c
        aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
        d = 1 + aa * d; d = 1 / (d if abs(d) > 1e-30 else 1e-30)
        c = 1 + aa / c if abs(1 + aa / c) > 1e-30 else 1e-30
        de = d * c; h *= de
        if abs(de - 1) < 1e-12: break
    return h


def contrasts(cells):
    """cells: {arm: [values]} for one task -> (attached, loader, interaction) or None."""
    if any(not cells[a] for a in "ABCD"): return None
    m = {a: statistics.fmean(cells[a]) for a in "ABCD"}
    return ((m["C"] + m["D"] - m["A"] - m["B"]) / 2,
            (m["B"] + m["D"] - m["A"] - m["C"]) / 2,
            (m["D"] - m["C"]) - (m["B"] - m["A"]))


def summarize(ds):
    n = len(ds)
    est = statistics.fmean(ds)
    se = statistics.stdev(ds) / math.sqrt(n)
    return est, se, n


def sim_continuous(rnd, n, r, sw, sb, eff_att, eff_ld=0.0, eff_int=0.0, loss=0.05):
    per = []
    for _ in range(n):
        base = rnd.gauss(0, 1)
        ua, ul, ui = rnd.gauss(0, sb), rnd.gauss(0, sb), rnd.gauss(0, sb)
        cells = {}
        for a, (xa, xl) in ARMS.items():
            mu = base + (eff_att + ua) * (xa - .5) + (eff_ld + ul) * (xl - .5) + (eff_int + ui) * (xa - .5) * (xl - .5)
            cells[a] = [mu + rnd.gauss(0, sw) for _ in range(r) if rnd.random() > loss]
        c = contrasts(cells)
        if c: per.append(c)
    return [summarize([c[k] for c in per]) for k in range(3)]


def sim_binary(rnd, n, r, p0, sd_task, eff_logit_att, sd_eff, eff_logit_ld=0.0, loss=0.05):
    """eff_logit_att: a number, or a function of the task's index (category heterogeneity)."""
    per = []
    for i in range(n):
        a0 = math.log(p0 / (1 - p0)) + rnd.gauss(0, sd_task)
        ua, ul = rnd.gauss(0, sd_eff), rnd.gauss(0, sd_eff)
        ea = eff_logit_att(i) if callable(eff_logit_att) else eff_logit_att
        cells = {}
        for a, (xa, xl) in ARMS.items():
            lp = a0 + (ea + ua) * (xa - .5) + (eff_logit_ld + ul) * (xl - .5)
            p = 1 / (1 + math.exp(-lp))
            cells[a] = [1.0 if rnd.random() < p else 0.0 for _ in range(r) if rnd.random() > loss]
        c = contrasts(cells)
        if c: per.append(c)
    return [summarize([c[k] for c in per]) for k in range(3)]


def logit_shift_for(points, p0=0.6, sd_task=1.0, rnd=None):
    """The logit effect whose average effect on the pass rate (over task difficulty) is `points`."""
    rnd = rnd or random.Random(7)
    draws = [rnd.gauss(math.log(p0 / (1 - p0)), sd_task) for _ in range(4000)]
    def avg(d):
        return statistics.fmean(1 / (1 + math.exp(-(x + d / 2))) - 1 / (1 + math.exp(-(x - d / 2))) for x in draws)
    lo, hi = -6.0, 6.0
    for _ in range(50):
        mid = (lo + hi) / 2
        if avg(mid) < points: lo = mid
        else: hi = mid
    return (lo + hi) / 2


def run():
    rnd = random.Random(20261215)
    out = []
    out.append("# Candidate confirmatory designs: simulated sensitivity\n")
    out.append("Generated by `python3 -I loop/analysis/power_sim.py %d` (seed 20261215, %d simulated experiments per cell). "
               "Assumptions in the script's header. Half-width: the median half-width of the 95%% interval. Power: the "
               "share of experiments whose interval excludes no effect, at two-sided 0.0125 (Holm's first step) and 0.05.\n" % (SIMS, SIMS))
    # correctness
    shifts = {pts: logit_shift_for(pts / 100) for pts in (0, 10, 15, 20)}
    out.append("## Correctness (verified), attached-evaluation main effect\n")
    # heterogeneity: the effect only in 2 of 5 categories, +25 points there (about +10 on average)
    het = logit_shift_for(0.25)
    out.append("| design | runs | half-width | power +10 pts (0.0125 / 0.05) | power +15 pts | power +20 pts | power, +25 pts in 2 of 5 categories only | H3: non-inferiority at 10 pts shown, true effect 0 | interaction half-width | per-category half-width (n/5 tasks) |")
    out.append("|---|---|---|---|---|---|---|---|---|---|")
    for n, r in DESIGNS:
        res = {}
        for pts in (0, 10, 15, 20):
            hits1 = hits5 = 0; hws = []; ni = 0; ihw = []
            for _ in range(SIMS):
                (ea, sa, na), (el, sl, nl), (ei, si, nii) = sim_binary(rnd, n, r, 0.6, 1.0, shifts[pts], 0.5)
                t1, t5 = tq(na - 1, 1 - 0.0125 / 2), tq(na - 1, 0.975)
                hits1 += abs(ea / sa) > t1 if sa > 0 else 0
                hits5 += abs(ea / sa) > t5 if sa > 0 else 0
                hws.append(t5 * sa)
                if pts == 0:
                    # H3: loader non-inferiority, one-sided 0.0125: lower bound above -0.10
                    ni += (el - tq(nl - 1, 1 - 0.0125) * sl) > -0.10
                    ihw.append(tq(nii - 1, 0.975) * si)
            res[pts] = (hits1 / SIMS, hits5 / SIMS, statistics.median(hws), ni / SIMS, statistics.median(ihw) if ihw else None)
        # heterogeneity: tasks i with i % 5 in {0, 1} carry the effect
        h1 = h5 = 0
        for _ in range(SIMS):
            (ea, sa, na), _, _ = sim_binary(rnd, n, r, 0.6, 1.0, lambda i: het if i % 5 < 2 else 0.0, 0.5)
            h1 += abs(ea / sa) > tq(na - 1, 1 - 0.0125 / 2) if sa > 0 else 0
            h5 += abs(ea / sa) > tq(na - 1, 0.975) if sa > 0 else 0
        # per category: a fifth of the tasks (five categories)
        cat_hw = []
        for _ in range(max(200, SIMS // 4)):
            (ea, sa, na), _, _ = sim_binary(rnd, max(3, n // 5), r, 0.6, 1.0, shifts[10], 0.5)
            cat_hw.append(tq(na - 1, 0.975) * sa)
        out.append("| n%d r%d | %d | ±%.0f pts | %.2f / %.2f | %.2f / %.2f | %.2f / %.2f | %.2f / %.2f | %.2f | ±%.0f pts | ±%.0f pts |" % (
            n, r, n * r * 4, 100 * res[0][2], res[10][0], res[10][1], res[15][0], res[15][1], res[20][0], res[20][1],
            h1 / SIMS, h5 / SIMS, res[0][3], 100 * res[0][4], 100 * statistics.median(cat_hw)))
    # efficiency
    for label, sw in [("output tokens", 0.70), ("model requests", 0.35), ("wall time", 0.60)]:
        out.append("\n## %s, attached-evaluation main effect (ratio C,D : A,B)\n" % label.capitalize())
        out.append("| design | runs | half-width, sb 0.10 | power ratio 0.90 (0.0125 / 0.05), sb 0.10 | power ratio 0.80, sb 0.10 | half-width, sb 0.25 | power ratio 0.80, sb 0.25 | interaction half-width, sb 0.10 | non-inferiority at 10% shown (one-sided 0.0125), true ratio 1.0 / 0.9, sb 0.10 |")
        out.append("|---|---|---|---|---|---|---|---|---|")
        for n, r in DESIGNS:
            row = []
            for sb in (0.10, 0.25):
                for ratio in (1.0, 0.9, 0.8):
                    if sb == 0.25 and ratio == 0.9: continue
                    h1 = h5 = 0; hws = []; ihw = []; ni = 0
                    for _ in range(SIMS // 2):
                        (ea, sa, na), _, (ei, si, ni_) = sim_continuous(rnd, n, r, sw, sb, math.log(ratio))
                        t1, t5 = tq(na - 1, 1 - 0.0125 / 2), tq(na - 1, 0.975)
                        h1 += abs(ea / sa) > t1; h5 += abs(ea / sa) > t5
                        hws.append(t5 * sa); ihw.append(tq(ni_ - 1, 0.975) * si)
                        ni += (ea + tq(na - 1, 1 - 0.0125) * sa) < math.log(1.10)
                    row.append((sb, ratio, h1 / (SIMS // 2), h5 / (SIMS // 2), statistics.median(hws), statistics.median(ihw), ni / (SIMS // 2)))
            g = {(x[0], x[1]): x for x in row}
            out.append("| n%d r%d | %d | ×÷%.2f | %.2f / %.2f | %.2f / %.2f | ×÷%.2f | %.2f / %.2f | ×÷%.2f | %.2f / %.2f |" % (
                n, r, n * r * 4, math.exp(g[(0.10, 1.0)][4]), g[(0.10, 0.9)][2], g[(0.10, 0.9)][3], g[(0.10, 0.8)][2], g[(0.10, 0.8)][3],
                math.exp(g[(0.25, 1.0)][4]), g[(0.25, 0.8)][2], g[(0.25, 0.8)][3], math.exp(g[(0.10, 1.0)][5]),
                g[(0.10, 1.0)][6], g[(0.10, 0.9)][6]))
    out.append("\n×÷h: the 95% interval for the ratio is the estimate multiplied and divided by h.")
    out.append("\nMonte Carlo error: a share p from S simulated experiments has a standard error of sqrt(p(1-p)/S); "
               "at S = %d it is at most %.3f for the correctness columns and %.3f for the efficiency columns." % (
                   SIMS, 0.5 / math.sqrt(SIMS), 0.5 / math.sqrt(SIMS // 2)))
    print("\n".join(out))


if __name__ == "__main__":
    run()
