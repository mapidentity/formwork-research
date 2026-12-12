#!/usr/bin/env python3
"""What the linter reported about the model's changes, by finding type.

  python3 scripts/lint_findings.py EXP[:CONFIG] ... [--messages N] [--type T]

Counts the clj-kondo findings that the automatic checks attached to tool results (trace
events of type `tool`, `meta.check-findings`). Only configurations with checks have them;
runs of other configurations are counted as "without checks" and otherwise ignored.

Per finding type: findings, runs with at least one, tasks, and for arity/unresolved findings
whether the name belongs to Clojure itself or to the project. A finding is counted every time
it was reported (a finding that stays in the file is reported once: the checks report only
what a change introduced).

--messages N   show the N most frequent messages per type (default 4)
--type T       only this finding type, all messages
"""
import collections, glob, json, os, sys
import repo

args = sys.argv[1:]
n_msgs = 4
only = None
if "--messages" in args:
    i = args.index("--messages"); n_msgs = int(args[i + 1]); del args[i:i + 2]
if "--type" in args:
    i = args.index("--type"); only = args[i + 1]; del args[i:i + 2]; n_msgs = 10 ** 6
if not args:
    sys.exit(__doc__)

ROOT = f"{repo.ROOT}/results"
runs_total = 0
runs_checked = 0
count = collections.Counter()
runs_with = collections.defaultdict(set)
tasks_with = collections.defaultdict(set)
msgs = collections.defaultdict(collections.Counter)
msg_runs = collections.defaultdict(lambda: collections.defaultdict(set))
tiers = collections.defaultdict(collections.Counter)

for spec in args:
    exp, _, cfg = spec.partition(":")
    for f in sorted(glob.glob(f"{ROOT}/{exp}/{cfg or '*'}/*/*/trace.jsonl")):
        if not os.path.exists(f.replace("trace.jsonl", "metrics.edn")):
            continue                                  # run still in progress
        _, config, task, rep, _ = f[len(ROOT) + 1:].split("/")
        runs_total += 1
        checked = False
        for line in open(f):
            if not line.strip():
                continue
            e = json.loads(line)
            if e.get("type") != "tool":
                continue
            meta = e.get("meta") or {}
            if "check-findings" in meta or "check-status" in meta or "check-detail" in meta:
                checked = True
            for fd in meta.get("check-findings") or []:
                t = fd.get("type") or "?"
                m = fd.get("message") or ""
                run = (exp, config, task, rep)
                count[t] += 1
                runs_with[t].add(run)
                tasks_with[t].add(task[:5])
                msgs[t][m] += 1
                msg_runs[t][m].add(run)
                tiers[t][fd.get("tier") or "?"] += 1
        runs_checked += checked

print(f"{runs_total} finished runs, {runs_checked} with at least one automatic check")
print(f"{'type':28s} {'tier':10s} {'findings':>8s} {'runs':>5s}  tasks")
for t, n in count.most_common():
    if only and t != only:
        continue
    tier = tiers[t].most_common(1)[0][0]
    print(f"{t:28s} {tier:10s} {n:8d} {len(runs_with[t]):5d}  {','.join(sorted(tasks_with[t]))}")
    if t in ("invalid-arity", "unresolved-var", "unresolved-symbol", "unresolved-namespace"):
        core = sum(c for m, c in msgs[t].items() if "clojure." in m)
        recur = sum(c for m, c in msgs[t].items() if m.startswith("recur argument count"))
        extra = f", `recur` argument count {recur}" if recur else ""
        print(f"{'':28s} names in clojure.*: {core}{extra}, other (project or local names): {n - core - recur}")
    for m, c in msgs[t].most_common(n_msgs):
        print(f"{'':6s}{c:4d}× in {len(msg_runs[t][m]):2d} runs: {m[:120]}")
