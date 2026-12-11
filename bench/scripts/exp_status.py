#!/usr/bin/env python3
"""One sentence on how complete an experiment's data is, for the report.

    python3 scripts/exp_status.py EXP EXPECTED_RUNS
"""
import json
import sys
import time


def main():
    exp, expected = sys.argv[1], int(sys.argv[2])
    latest = {}
    for line in open(f"/workspace/results/{exp}/runs.jsonl"):
        r = json.loads(line)
        latest[(r["config"], r["task"], r["rep"])] = r
    n = len(latest)
    now = time.strftime("%H:%M")
    if n >= expected:
        print(f"*All {expected} runs of the design are recorded (tables generated at {now} from `results/{exp}/`).*")
    else:
        print(f"*INCOMPLETE DATA: {n} of the {expected} runs of the design were recorded when these tables were "
              f"generated ({now}); the numbers below describe those runs only and are not the result of the experiment.*")


if __name__ == "__main__":
    main()
