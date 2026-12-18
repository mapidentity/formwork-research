#!/usr/bin/python3 -I
"""SAP.md section 4 item 2: the mixed models, a sensitivity analysis (reported, never used for
decisions).

    python3 -I loop/analysis/mixed.py RESULTS/loop-confirmatory/runs.csv > mixed.md
    python3 -I loop/analysis/mixed.py --check CBPP.csv SLEEPSTUDY.csv   # validation against lme4

The models:
- verified ~ attached x loader + category + (1 | task): logistic, maximum likelihood by adaptive
  Gauss-Hermite quadrature (25 nodes; lme4's glmer with nAGQ = 25 computes the same likelihood).
- log(output tokens) ~ attached x loader + category + (1 | task): linear, REML.

Both factors are coded -1/2 and +1/2, so each main effect is averaged over the other factor, as
the plan's factorial contrasts are. The interaction is then the difference of differences
(D - C) - (B - A) on the model's scale. Category is coded against `source`.

Intervals are Wald intervals (estimate +- 1.96 SE). SEs are from the observed information (the
logistic model, by numerical differentiation) or from the REML GLS covariance (the linear model).
They are not small-sample corrected, so they are narrower than the plan's t procedure on 32
tasks would give.

The logistic model's coefficients are log odds ratios, conditional on the task. They are not the
plan's risk differences, and the two cannot be compared number for number; only the direction and
the strength of evidence can be.

Written after the confirmatory batch (2026-12-18), outside the frozen apparatus; the plan names
the models, not the software. Standard library only, like sap.py.

`--check` fits two public datasets with published lme4 results: cbpp (glmer, binomial, Laplace and
AGQ) and sleepstudy (lmer, REML, random intercept)."""
import csv, math, sys

# ------------------------------------------------------------------ small dense linear algebra

def solve(A, b):
    n = len(A)
    M = [row[:] + [b[i]] for i, row in enumerate(A)]
    for c in range(n):
        p = max(range(c, n), key=lambda r: abs(M[r][c]))
        M[c], M[p] = M[p], M[c]
        if abs(M[c][c]) < 1e-300:
            raise ZeroDivisionError("singular")
        for r in range(n):
            if r != c:
                f = M[r][c] / M[c][c]
                if f:
                    for k in range(c, n + 1):
                        M[r][k] -= f * M[c][k]
    return [M[i][n] / M[i][i] for i in range(n)]


def inverse(A):
    n = len(A)
    cols = [solve(A, [1.0 if i == j else 0.0 for i in range(n)]) for j in range(n)]
    return [[cols[j][i] for j in range(n)] for i in range(n)]


def logdet(A):
    n = len(A)
    M = [row[:] for row in A]
    s = 0.0
    for c in range(n):
        p = max(range(c, n), key=lambda r: abs(M[r][c]))
        M[c], M[p] = M[p], M[c]
        if M[c][c] <= 0 and abs(M[c][c]) < 1e-300:
            return float("-inf")
        s += math.log(abs(M[c][c]))
        for r in range(c + 1, n):
            f = M[r][c] / M[c][c]
            for k in range(c, n):
                M[r][k] -= f * M[c][k]
    return s


# ------------------------------------------------------------------ linear mixed model, REML

def lmm_reml(y, X, g):
    """Random intercept by group. Returns beta, se, sigma (residual), tau (group SD)."""
    groups = {}
    for i, k in enumerate(g):
        groups.setdefault(k, []).append(i)
    N, p = len(y), len(X[0])

    def parts(gam):
        A = [[0.0] * p for _ in range(p)]
        b = [0.0] * p
        ld = 0.0
        for idx in groups.values():
            nj = len(idx)
            c = gam / (1 + nj * gam)
            ld += math.log(1 + nj * gam)
            s = [sum(X[i][a] for i in idx) for a in range(p)]
            sy = sum(y[i] for i in idx)
            for a in range(p):
                b[a] += sum(X[i][a] * y[i] for i in idx) - c * s[a] * sy
                for bb in range(p):
                    A[a][bb] += sum(X[i][a] * X[i][bb] for i in idx) - c * s[a] * s[bb]
        beta = solve(A, b)
        Q = 0.0
        for idx in groups.values():
            nj = len(idx)
            c = gam / (1 + nj * gam)
            r = [y[i] - sum(X[i][a] * beta[a] for a in range(p)) for i in idx]
            Q += sum(v * v for v in r) - c * sum(r) ** 2
        return A, beta, Q, ld

    def prof(t):
        gam = math.exp(t)
        A, beta, Q, ld = parts(gam)
        return -0.5 * ((N - p) * math.log(Q / (N - p)) + ld + logdet(A))

    lo, hi = -25.0, 10.0
    gr = (math.sqrt(5) - 1) / 2
    a, b = lo, hi
    c, d = b - gr * (b - a), a + gr * (b - a)
    fc, fd = prof(c), prof(d)
    for _ in range(200):
        if fc > fd:
            b, d, fd = d, c, fc
            c = b - gr * (b - a)
            fc = prof(c)
        else:
            a, c, fc = c, d, fd
            d = a + gr * (b - a)
            fd = prof(d)
    t = (a + b) / 2
    gam = math.exp(t)
    A, beta, Q, ld = parts(gam)
    s2 = Q / (N - p)
    Ai = inverse(A)
    se = [math.sqrt(s2 * Ai[i][i]) for i in range(p)]
    return beta, se, math.sqrt(s2), math.sqrt(gam * s2)


# ------------------------------------------------------------------ logistic GLMM, adaptive Gauss-Hermite

def gauss_hermite(n):
    """Nodes and weights for the weight exp(-x^2) (Numerical Recipes' gauher)."""
    EPS, PIM4 = 3e-14, 0.7511255444649425
    x, w = [0.0] * n, [0.0] * n
    m = (n + 1) // 2
    z = 0.0
    pp = 1.0
    for i in range(m):
        if i == 0:
            z = math.sqrt(2 * n + 1) - 1.85575 * (2 * n + 1) ** (-0.16667)
        elif i == 1:
            z -= 1.14 * n ** 0.426 / z
        elif i == 2:
            z = 1.86 * z - 0.86 * x[0]
        elif i == 3:
            z = 1.91 * z - 0.91 * x[1]
        else:
            z = 2.0 * z - x[i - 2]
        for _ in range(100):
            p1, p2 = PIM4, 0.0
            for j in range(1, n + 1):
                p3, p2 = p2, p1
                p1 = z * math.sqrt(2.0 / j) * p2 - math.sqrt((j - 1.0) / j) * p3
            pp = math.sqrt(2.0 * n) * p2
            z1 = z
            z = z1 - p1 / pp
            if abs(z - z1) <= EPS:
                break
        x[i], x[n - 1 - i] = z, -z
        w[i] = w[n - 1 - i] = 2.0 / (pp * pp)
    return x, w


def log1pexp(t):
    return t + math.log1p(math.exp(-t)) if t > 0 else math.log1p(math.exp(t))


def glmm_loglik(theta, data, nodes, laplace=False):
    """data: list of groups, each a list of (eta_x, y, m) with eta_x the row of X."""
    p = len(theta) - 1
    beta, sig = theta[:p], math.exp(theta[p])
    xs, ws = nodes
    total = 0.0
    for grp in data:
        etas = [sum(b * x for b, x in zip(beta, row)) for row, _, _ in grp]
        ys = [(y, m) for _, y, m in grp]

        def g(u):
            s = -0.5 * u * u
            for e, (y, m) in zip(etas, ys):
                t = e + sig * u
                s += y * t - m * log1pexp(t)
            return s
        def derivs(u):
            d1, d2 = -u, -1.0
            for e, (y, m) in zip(etas, ys):
                t = e + sig * u
                mu = 1 / (1 + math.exp(-t)) if t > -700 else 0.0
                d1 += sig * (y - m * mu)
                d2 -= sig * sig * m * mu * (1 - mu)
            return d1, d2
        # g is strictly concave in u: a Newton step with halving until g increases finds the mode
        u, gu = 0.0, g(0.0)
        for _ in range(200):
            d1, d2 = derivs(u)
            step = -d1 / d2
            lam = 1.0
            while lam > 1e-12:
                un = u + lam * step
                gn = g(un)
                if gn >= gu:
                    break
                lam /= 2
            u, gu = un, gn
            if abs(lam * step) < 1e-11:
                break
        sh = 1 / math.sqrt(-derivs(u)[1])
        if laplace:
            total += math.log(sh) + gu
        else:
            terms = [math.log(w) + x * x + g(u + math.sqrt(2) * sh * x) for x, w in zip(xs, ws)]
            top = max(terms)
            lse = top + math.log(sum(math.exp(t - top) for t in terms))
            total += lse + math.log(math.sqrt(2) * sh / math.sqrt(2 * math.pi))
    return total  # the binomial coefficients are added by the caller


def numgrad_hess(f, th, h=1e-4):
    n = len(th)
    f0 = f(th)
    g = [0.0] * n
    H = [[0.0] * n for _ in range(n)]
    for i in range(n):
        tp, tm = th[:], th[:]
        tp[i] += h
        tm[i] -= h
        fp, fm = f(tp), f(tm)
        g[i] = (fp - fm) / (2 * h)
        H[i][i] = (fp - 2 * f0 + fm) / (h * h)
    for i in range(n):
        for j in range(i + 1, n):
            tpp, tpm, tmp, tmm = th[:], th[:], th[:], th[:]
            tpp[i] += h; tpp[j] += h
            tpm[i] += h; tpm[j] -= h
            tmp[i] -= h; tmp[j] += h
            tmm[i] -= h; tmm[j] -= h
            H[i][j] = H[j][i] = (f(tpp) - f(tpm) - f(tmp) + f(tmm)) / (4 * h * h)
    return f0, g, H


def glmm_fit(X, y, m, g, nagq=25):
    groups = {}
    for i, k in enumerate(g):
        groups.setdefault(k, []).append((X[i], y[i], m[i]))
    data = list(groups.values())
    laplace = nagq == 1
    nodes = gauss_hermite(nagq) if not laplace else ([0.0], [math.sqrt(math.pi)])
    f = lambda th: glmm_loglik(th, data, nodes, laplace)
    p = len(X[0])
    th = [0.0] * p + [math.log(0.5)]
    # Levenberg-Marquardt-damped Newton ascent: a step is taken only if the likelihood rises
    mu_ = 1e-3
    for _ in range(300):
        f0, gr, H = numgrad_hess(f, th)
        moved = False
        while mu_ < 1e12:
            A = [[-H[i][j] + (mu_ * max(1.0, abs(H[i][i])) if i == j else 0.0) for j in range(len(th))] for i in range(len(th))]
            try:
                step = solve(A, gr)
            except ZeroDivisionError:
                mu_ *= 10
                continue
            cand = [a + s for a, s in zip(th, step)]
            cand[p] = max(cand[p], -10.0)
            fc = f(cand)
            if fc > f0:
                th, moved = cand, True
                mu_ = max(mu_ / 10, 1e-9)
                break
            mu_ *= 10
        if not moved or max(abs(s) for s in step) < 1e-7 or max(abs(v) for v in gr) < 1e-6:
            break
    f0, gr, H = numgrad_hess(f, th)
    cov = inverse([[-v for v in row] for row in H])
    lbin = sum(math.lgamma(mm + 1) - math.lgamma(yy + 1) - math.lgamma(mm - yy + 1) for yy, mm in zip(y, m))
    return th[:p], [math.sqrt(max(cov[i][i], 0.0)) for i in range(p)], math.exp(th[p]), f0 + lbin


# ------------------------------------------------------------------ the confirmatory models

def norm_p(z):
    return math.erfc(abs(z) / math.sqrt(2))


def design(rows):
    cats = sorted({r["category"] for r in rows} - {"source"})
    names = ["intercept", "attached", "loader", "attached x loader"] + ["category: " + c for c in cats]
    X = []
    for r in rows:
        a = 0.5 if r["arm"] in "CD" else -0.5
        l = 0.5 if r["arm"] in "BD" else -0.5
        # a * l is +-1/4; its coefficient is (D - C) - (B - A) on the model's scale
        X.append([1.0, a, l, a * l] + [1.0 if r["category"] == c else 0.0 for c in cats])
    return names, X


def report(path):
    rows = [r for r in csv.DictReader(open(path)) if r.get("infra?", "false").strip().lower() not in ("true", "1")]
    names, X = design(rows)
    g = [r["task"] for r in rows]
    out = ["# Mixed models (SAP.md §4 item 2; sensitivity, not used for decisions)", "",
           "Source: `%s`, %d runs, %d tasks. Factors coded ±1/2, so the main effects are averaged over the other factor. "
           "The interaction term is the product of the two codes (±1/4), so its coefficient is (D − C) − (B − A) on the "
           "model's scale. Category is coded against `source`. Wald 95%% intervals, without small-sample correction." %
           (path.split("/")[-1], len(rows), len(set(g))), ""]
    y = [1.0 if r["verified"].strip().lower() == "true" else 0.0 for r in rows]
    beta, se, sig, ll = glmm_fit(X, y, [1.0] * len(y), g, 25)
    out += ["## verified ~ attached × loader + category + (1 | task): logistic, ML, adaptive Gauss–Hermite (25 nodes)", "",
            "| term | log odds ratio | SE | 95% interval | odds ratio | p |", "|---|---|---|---|---|---|"]
    for n, b, s in zip(names, beta, se):
        out.append("| %s | %+.3f | %.3f | %+.3f to %+.3f | %.2f | %.4f |" % (n, b, s, b - 1.96 * s, b + 1.96 * s, math.exp(b), norm_p(b / s) if s else float("nan")))
    out += ["", "Task SD (logit scale): %.3f. Log-likelihood: %.3f." % (sig, ll), ""]
    lt = [math.log(float(r["output-tokens"])) for r in rows]
    beta, se, s_res, tau = lmm_reml(lt, X, g)
    out += ["## log(output tokens) ~ attached × loader + category + (1 | task): linear, REML", "",
            "| term | estimate (log) | SE | 95% interval | ratio | p |", "|---|---|---|---|---|---|"]
    for n, b, s in zip(names, beta, se):
        out.append("| %s | %+.4f | %.4f | %+.4f to %+.4f | x%.3f [x%.3f, x%.3f] | %.4f |" % (n, b, s, b - 1.96 * s, b + 1.96 * s, math.exp(b), math.exp(b - 1.96 * s), math.exp(b + 1.96 * s), norm_p(b / s)))
    out += ["", "Task SD: %.4f; residual SD: %.4f (log scale)." % (tau, s_res), ""]
    print("\n".join(out))


def check(cbpp_path, sleep_path):
    rows = list(csv.DictReader(open(cbpp_path)))
    periods = ["2", "3", "4"]
    X = [[1.0] + [1.0 if r["period"] == p_ else 0.0 for p_ in periods] for r in rows]
    y = [float(r["incidence"]) for r in rows]
    m = [float(r["size"]) for r in rows]
    g = [r["herd"] for r in rows]
    print("cbpp, glmer(cbind(incidence, size - incidence) ~ period + (1 | herd), binomial)")
    print("  published lme4 (Laplace): -1.3983 (0.2312), -0.9919 (0.3032), -1.1282 (0.3228), -1.5797 (0.4220); herd SD 0.6421")
    for q in (1, 25):
        b, s, sig, ll = glmm_fit(X, y, m, g, q)
        print("  this code, nAGQ=%2d: %s; herd SD %.4f; logLik %.3f" % (q, ", ".join("%.4f (%.4f)" % (bb, ss) for bb, ss in zip(b, s)), sig, ll))
    rows = list(csv.DictReader(open(sleep_path)))
    X = [[1.0, float(r["Days"])] for r in rows]
    y = [float(r["Reaction"]) for r in rows]
    g = [r["Subject"] for r in rows]
    b, s, sr, tau = lmm_reml(y, X, g)
    print("sleepstudy, lmer(Reaction ~ Days + (1 | Subject)), REML")
    print("  published lme4: 251.4051 (9.7467), 10.4673 (0.8042); Subject SD 37.12, residual SD 30.99")
    print("  this code:      %.4f (%.4f), %.4f (%.4f); Subject SD %.2f, residual SD %.2f" % (b[0], s[0], b[1], s[1], tau, sr))


if __name__ == "__main__":
    if sys.argv[1] == "--check":
        check(sys.argv[2], sys.argv[3])
    else:
        report(sys.argv[1])
