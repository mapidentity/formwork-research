#!/usr/bin/python3 -I
"""Apparatus criteria of SAP.md §7.1 that are decided after a run, from its records only.

    python3 -I loop/scripts/infra_check.py RESULTS/EXP [FROZEN.json] [--mark]

For every trial in RESULTS/EXP/runs.jsonl it reports:
- criterion 4, the model server failed: a provider response with HTTP status >= 500, or a gap of
  more than 300 s between a provider request and the next event of the run (from events.jsonl);
- the apparatus differs from the frozen one: any key of FROZEN.json (for example "apparatus",
  "harness-src", "recorder", "sandbox", "probe", "formwork", "pi", "model") whose value in the
  run's :versions differs, or "harness-dirty" true;
  - "frozen-commit": the run's harness commit differs from it in an apparatus path (APPARATUS
    below; documents may differ);
  - "task-hashes" ({task id: hash}): the run's task is not in it, or its :task-hash differs;
  - keys that start with "_" are notes and are not compared.
It never reads an outcome (verified, checks, tokens). It prints one line per flagged run and a
summary. With --mark it appends each flagged run that the harness did not already record as an
infrastructure failure to RESULTS/EXP/infra-marks.jsonl, which the harness's next-run and the
analysis read (SAP.md §7.2): the run is then rerun once, after the schedule."""
import glob, json, os, re, subprocess, sys

REPO = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
APPARATUS = ["loop/src", "loop/harness", "loop/tasks", "loop/substrates", "loop/substrates.edn",
             "loop/bb.edn", "loop/scripts"]
SPECIAL = ("frozen-commit", "task-hashes")


def events(path):
    try:
        with open(path) as f:
            for line in f:
                try:
                    yield json.loads(line)
                except ValueError:
                    pass
    except OSError:
        return


def model_failure(run_dir):
    last_req, reasons = None, []
    for e in events(os.path.join(run_dir, "events.jsonl")):
        t = e.get("t", 0)
        if last_req is not None and t - last_req > 300_000:
            reasons.append("no event for %d s after a model request" % ((t - last_req) // 1000))
        last_req = t if e.get("type") == "provider_request" else None
        if e.get("type") == "provider_response" and int(e.get("status") or 0) >= 500:
            reasons.append("model server status %s" % e.get("status"))
    return reasons


def same_apparatus(frozen_commit, commit, cache):
    """Whether `commit` has the frozen commit's apparatus paths (git diff, cached per commit)."""
    if commit not in cache:
        r = subprocess.run(["git", "-C", REPO, "diff", "--quiet", frozen_commit, str(commit), "--", *APPARATUS],
                           capture_output=True)
        cache[commit] = r.returncode == 0
    return cache[commit]


def apparatus_reasons(frozen, r, cache):
    v = r.get("versions") or {}
    reasons = ["apparatus: %s is %r, frozen %r" % (k, v.get(k), want)
               for k, want in frozen.items()
               if not k.startswith("_") and k not in SPECIAL and v.get(k) != want]
    if v.get("harness-dirty"):
        reasons.append("apparatus: harness source was dirty")
    if "frozen-commit" in frozen and not same_apparatus(frozen["frozen-commit"], v.get("harness"), cache):
        reasons.append("apparatus: harness commit %s differs from the frozen commit in an apparatus path"
                       % v.get("harness"))
    hashes = frozen.get("task-hashes")
    if hashes is not None:
        if r["task"] not in hashes:
            reasons.append("task: %s is not in the frozen set" % r["task"])
        elif r.get("task-hash") != hashes[r["task"]]:
            reasons.append("task: hash %s, frozen %s" % (r.get("task-hash"), hashes[r["task"]]))
    return reasons


def run_dir_of(exp_dir, r):
    """The directory of this record: the run's place, or a superseded copy beside it."""
    label = r["arm"] + (("-" + r["pointing"]) if r.get("pointing", "none") != "none" else "")
    base = os.path.join(exp_dir, r["task"], label, "r%s" % r["rep"])
    for d in [base] + sorted(glob.glob(base + "-superseded-*")):
        try:
            m = re.search(r':started-at "([^"]+)"', open(os.path.join(d, "record.edn")).read())
        except OSError:
            continue
        if m and m.group(1) == r.get("started-at"):
            return d
    return base


def main(args):
    mark = "--mark" in args
    args = [a for a in args if a != "--mark"]
    exp_dir = args[0]
    frozen = json.load(open(args[1])) if len(args) > 1 else {}
    flagged, n, marks, cache = 0, 0, [], {}
    for line in open(os.path.join(exp_dir, "runs.jsonl")):
        r = json.loads(line)
        if not r.get("arm") or r.get("scripted"):
            continue
        n += 1
        reasons, criterion = model_failure(run_dir_of(exp_dir, r)), 4
        app = apparatus_reasons(frozen, r, cache)
        if app:
            reasons += app; criterion = 5
        if reasons:
            flagged += 1
            print("%s %s r%s (%s): %s" % (r["task"], r["arm"], r["rep"], r.get("started-at"), "; ".join(reasons)))
            if r.get("end") != "infra-error":
                marks.append({"task": r["task"], "arm": r["arm"], "rep": r["rep"],
                              "pointing": r.get("pointing", "none"), "started-at": r.get("started-at"),
                              "criterion": criterion, "reason": "; ".join(reasons)})
    print("%d of %d trials meet an apparatus criterion" % (flagged, n))
    if mark and marks:
        path = os.path.join(exp_dir, "infra-marks.jsonl")
        have = set()
        if os.path.exists(path):
            for l in open(path):
                if l.strip():
                    m = json.loads(l)
                    have.add((m["task"], m["arm"], m["rep"], m.get("pointing", "none"), m["started-at"]))
        new = [m for m in marks if (m["task"], m["arm"], m["rep"], m["pointing"], m["started-at"]) not in have]
        with open(path, "a") as f:
            for m in new:
                f.write(json.dumps(m) + "\n")
        print("marked %d run(s) in %s" % (len(new), path))


if __name__ == "__main__":
    main(sys.argv[1:])
