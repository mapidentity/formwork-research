#!/usr/bin/env python3
"""E14: the runs of the identical plain request (low effort, no system prompt) on the first 81
problems, side by side, and the idiom variants against the plain runs of their own batch.

    python3 scripts/plain_replicates.py

Runs of the plain request:
  E01 `low` (09:20), E14 `low` (56 problems at about 14:35, 25 at 19:08), the first answers of
  `low+lint` and `low+review` (the answer before any second request; identical request), and the
  control replicate `e14-idiom-control` (run after the other variants, rule fixed beforehand).
"Early" = the first two, "late" = the last three (all after 19:15); everything on the same day.

Tests: exact McNemar for pairs of runs; for early against late a within-problem permutation of
the five results (20,000 draws, seed 7) on the difference of the mean pass counts.
"""
import json
import math
import random
import repo

R = f"{repo.ROOT}/results"


def load(exp, variant):
    return [json.loads(l) for l in open(f"{R}/{exp}/humaneval-clj-fixed/{variant}/items.jsonl")]


def mcnemar(b, c):
    n = b + c
    if n == 0:
        return 1.0
    k = min(b, c)
    return min(1.0, sum(math.comb(n, i) for i in range(0, k + 1)) / 2 ** n * 2)


def first_answer(r):
    # pass1 is recorded only when the second request changed the code
    return bool(r["pass1"]) if r.get("changed") else bool(r["pass"])


def main():
    low = load("e14-idiom", "low")
    order = [r["name"] for r in low]
    names = set(order)
    plain = [
        ("E01 `low` (09:20)", "early", {r["name"]: bool(r["pass"]) for r in load("e01", "low") if r["name"] in names}),
        ("E14 `low` (56 at about 14:35, 25 at 19:08)", "early", {r["name"]: bool(r["pass"]) for r in low}),
        ("first answers of `low+lint` (19:16–19:19)", "late", {r["name"]: first_answer(r) for r in load("e14-idiom", "low+lint")}),
        ("first answers of `low+review` (19:19–19:32)", "late", {r["name"]: first_answer(r) for r in load("e14-idiom", "low+review")}),
        ("control replicate (19:32–19:38)", "late", {r["name"]: bool(r["pass"]) for r in load("e14-idiom-control", "low")}),
    ]
    print("| Run of the plain request | Batch | Passed of 81 | Problems 0–58 (56) | Problems 59–83 (25) |")
    print("|---|---|---|---|---|")
    for label, batch, d in plain:
        print(f"| {label} | {batch} | {sum(d.values())} | {sum(d[n] for n in order[:56])} | {sum(d[n] for n in order[56:])} |")
    early = [d for _, b, d in plain if b == "early"]
    late = [d for _, b, d in plain if b == "late"]
    obs = sum(sum(d[n] for d in early) / len(early) - sum(d[n] for d in late) / len(late) for n in order)
    random.seed(7)
    draws, hits = 20000, 0
    vals = {n: [d[n] for d in early] + [d[n] for d in late] for n in order}
    for _ in range(draws):
        s = 0.0
        for n in order:
            v = vals[n][:]
            random.shuffle(v)
            s += sum(v[:len(early)]) / len(early) - sum(v[len(early):]) / len(late)
        if abs(s) >= abs(obs) - 1e-9:
            hits += 1
    print()
    print(f"*Early mean {sum(sum(d.values()) for d in early) / len(early):.1f}, late mean "
          f"{sum(sum(d.values()) for d in late) / len(late):.1f} of 81; difference {obs:.1f} problems, "
          f"within-problem permutation p = {hits / draws:.3f}. Problems that passed in both early runs "
          f"and in none of the three late ones: {sum(1 for n in order if all(d[n] for d in early) and not any(d[n] for d in late))}; "
          f"in one of the three: {sum(1 for n in order if all(d[n] for d in early) and sum(d[n] for d in late) == 1)}.*")
    print()
    control = plain[-1][2]
    lint1, rev1 = plain[2][2], plain[3][2]
    print("| Variant | Passed of 81 | against the control: lost / gained, p | against `low` (design): lost / gained, p | second request: made / changed the code / broke / mended |")
    print("|---|---|---|---|---|")
    lowd = plain[1][2]
    for v in ("low+skill", "low+examples", "low+lint", "low+review"):
        rows = load("e14-idiom", v)
        d = {r["name"]: bool(r["pass"]) for r in rows}
        cells = []
        for ref in (control, lowd):
            b = sum(1 for n in order if ref[n] and not d[n])
            c = sum(1 for n in order if d[n] and not ref[n])
            cells.append(f"{b} / {c}, {mcnemar(b, c):.2f}" if mcnemar(b, c) >= 0.095 else f"{b} / {c}, {mcnemar(b, c):.3f}")
        if "revised" in rows[0]:
            ch = [r for r in rows if r.get("changed")]
            broke = sum(1 for r in ch if r["pass1"] and not r["pass"])
            mended = sum(1 for r in ch if r["pass"] and not r["pass1"])
            second = f"{sum(1 for r in rows if r.get('revised'))} / {len(ch)} / {broke} / {mended}"
        else:
            second = "—"
        print(f"| `{v}` | {sum(d.values())} | {cells[0]} | {cells[1]} | {second} |")


if __name__ == "__main__":
    main()
