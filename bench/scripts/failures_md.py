#!/usr/bin/env python3
"""Markdown list of the failed runs of an experiment: the facts, without a reading of the cause.

    python3 scripts/failures_md.py EXP [--reps N] [--configs A,B]

`--reps N` takes repetitions 1..N only and `--configs` the named configurations only (for an
experiment whose design was reduced after further runs had been made).

One row per failed run: configuration, task, run, how it ended, turns, output tokens, and what the
hidden tests reported (failing assertions and errors out of all assertions, and the names of the
failing tests). The cause of each failure is established by reading the run
(`scripts/failures.py EXP`, then the trace) and is written into the report by hand.
"""
import glob
import json
import os
import re
import sys
import repo


def main():
    exp = sys.argv[1]
    opts = sys.argv[2:]
    max_rep = int(opts[opts.index("--reps") + 1]) if "--reps" in opts else None
    configs = opts[opts.index("--configs") + 1].split(",") if "--configs" in opts else None
    root = f"{repo.ROOT}/results/{exp}"
    latest = {}
    for line in open(f"{root}/runs.jsonl"):
        r = json.loads(line)
        if max_rep is not None and r["rep"] > max_rep:
            continue
        if configs is not None and r["config"] not in configs:
            continue
        latest[(r["config"], r["task"], r["rep"])] = r
    failed = [(k, r) for k, r in sorted(latest.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])) if not r.get("pass")]
    print(f"*{len(failed)} of {len(latest)} runs failed the hidden tests.*")
    if not failed:
        return
    print()
    footnote = False
    print("| Task | Configuration | Run | Ended | Turns | Output tokens | Hidden tests | Failing tests |")
    print("|---|---|---|---|---|---|---|---|")
    for (cfg, task, rep), r in failed:
        t = r["totals"]
        s = (r.get("eval") or {}).get("summary") or {}
        if s:
            hidden = f"{s.get('failures', 0)} failures, {s.get('errors', 0)} errors in {s.get('assertions', '?')} assertions"
        else:
            hidden = "did not run to a summary"
        names = []
        own_only = False
        try:
            ev = open(f"{root}/{cfg}/{task}/r{rep}/eval.txt", errors="replace").read()
            for m in re.finditer(r"^(?:FAIL|ERROR) in \(([^)]+)\)", ev, re.M):
                if m.group(1) not in names:
                    names.append(m.group(1))
            # every failing assertion is in a test file that is not one of the task's hidden
            # files: the hidden tests passed and tests the run itself added did not
            files = set(re.findall(r"^(?:FAIL|ERROR) in \([^)]*\) \(([^:)]+):\d+\)", ev, re.M))
            hidden_files = set()
            for d in glob.glob(f"{repo.ROOT}/bench/tasks/{task}/hidden") + glob.glob(f"{repo.ROOT}/bench/tasks/*/{task}/hidden"):
                for _, _, fs in os.walk(d):
                    hidden_files.update(fs)
            own_only = bool(files) and bool(hidden_files) and all(
                f.endswith("_test.clj") and f not in hidden_files for f in files)
            footnote = footnote or own_only
            if not names and not s:
                tail = [l for l in ev.strip().split("\n") if l.strip()][-1:]
                names = [("last line: " + tail[0][:90]) if tail else ""]
        except OSError:
            pass
        shown = ", ".join(f"`{n}`" if not n.startswith("last line") else n for n in names[:4])
        if len(names) > 4:
            shown += f" and {len(names) - 4} more"
        if own_only:
            shown += " †"
        print(f"| {task} | `{cfg}` | {rep} | {r['outcome']} | {t['turns']} | {t['completion-tokens']:,} | {hidden} | {shown} |")
    if footnote:
        print()
        print("*† Every failing test is in a test file the run itself added; the hidden tests passed. "
              "The run counts as failed because the test run of the evaluation was not green.*")


if __name__ == "__main__":
    main()
