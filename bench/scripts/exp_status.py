#!/usr/bin/env python3
"""One sentence on how complete an experiment's data is, for the report.

    python3 scripts/exp_status.py EXP EXPECTED_RUNS [--reps N] [--configs A,B]

A run counts towards the design once per (configuration, task) up to N repetitions (default: no
cap), so runs of a repetition that was dropped from a reduced design do not hide a missing cell.
"""
import collections
import json
import sys
import time
import repo


def main():
    args = sys.argv[1:]
    reps, configs = None, None
    if "--reps" in args:
        i = args.index("--reps"); reps = int(args[i + 1]); del args[i:i + 2]
    if "--configs" in args:
        i = args.index("--configs"); configs = set(args[i + 1].split(",")); del args[i:i + 2]
    exp, expected = args[0], int(args[1])
    latest = {}
    for line in open(f"{repo.ROOT}/results/{exp}/runs.jsonl"):
        r = json.loads(line)
        if configs is None or r["config"] in configs:
            latest[(r["config"], r["task"], r["rep"])] = r
    cells = collections.Counter((c, t) for (c, t, _r) in latest)
    n = sum(min(v, reps) if reps else v for v in cells.values())
    now = time.strftime("%H:%M")
    if n >= expected:
        extra = len(latest) - n
        more = (f" ({extra} further runs from before the design was reduced are in the data and are not used in the tables)"
                if extra > 0 else "")
        print(f"*All {expected} runs of the design are recorded{more} (tables generated at {now} from `results/{exp}/`).*")
    else:
        print(f"*INCOMPLETE DATA: {n} of the {expected} runs of the design were recorded when these tables were "
              f"generated ({now}); the numbers below describe those runs only and are not the result of the experiment.*")


if __name__ == "__main__":
    main()
