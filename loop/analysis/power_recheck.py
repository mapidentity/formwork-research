#!/usr/bin/python3 -I
"""Design B's sensitivity for correctness, re-run with the calibration's pooled rate (SAP.md §9).

    python3 -I loop/analysis/power_recheck.py [SIMS]

Uses power_sim.py's model and test unchanged (n = 32 tasks, r = 3, the attached contrast,
Student t over tasks, two-sided 0.0125 and 0.05). It varies only the two assumptions the
calibration informs: the arm-A pass rate p0, and the spread of task difficulty (logit SD). The
calibration's tasks were either verified in both runs or in neither (6 and 2 of 8), which points
to a wide spread. Pooled over arms only; seeded."""
import os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import power_sim as ps  # noqa: E402

SIMS = int(sys.argv[1]) if len(sys.argv) > 1 else 2000


def power(p0, sd_task, pts, n=32, r=3, seed=20261218):
    rnd = random.Random(seed)
    shift = ps.logit_shift_for(pts / 100, p0=p0, sd_task=sd_task) if pts else 0.0
    h1 = h5 = 0
    for _ in range(SIMS):
        (ea, sa, na), _, _ = ps.sim_binary(rnd, n, r, p0, sd_task, shift, 0.5)
        if sa > 0:
            h1 += abs(ea / sa) > ps.tq(na - 1, 1 - 0.0125 / 2)
            h5 += abs(ea / sa) > ps.tq(na - 1, 0.975)
    return h1 / SIMS, h5 / SIMS


def main():
    print("| arm-A pass rate | task spread (logit SD) | power +15 pts (0.0125 / 0.05) | power +20 pts (0.0125 / 0.05) |")
    print("|---|---|---|---|")
    for p0, sd in [(0.6, 1.0), (0.75, 1.0), (0.75, 2.5), (0.6, 2.5), (0.5, 2.5)]:
        a = power(p0, sd, 15)
        b = power(p0, sd, 20)
        print("| %.2f | %.1f | %.2f / %.2f | %.2f / %.2f |" % (p0, sd, a[0], a[1], b[0], b[1]))


if __name__ == "__main__":
    main()
