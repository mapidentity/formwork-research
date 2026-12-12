#!/usr/bin/env python3
"""Properties of the code the agent left behind, from the stored diffs (no model calls).

  python3 scripts/final_code.py EXP:CONFIG[,EXP:CONFIG…] …

Per group:
  comments   comment lines (starting with ;) removed and not re-added anywhere in the diff,
             out of the comment lines the changed files had before the run. On the agentic
             tasks that number is close to zero (their repositories hold one comment line), so
             "none lost" says nothing there; scripts/collateral.py measures what full-file
             rewrites do to untouched text instead
  nesting    changed Clojure files, in their final state, that (a) do not read, (b) read but
             have a form whose nesting contradicts its indentation (formwork's nesting note;
             the cases found so far were layout choices, not wrong structure)
The final state is rebuilt in a scratch directory: task base + task repo + stored diff.
"""
import collections, json, os, re, shutil, subprocess, sys, tempfile
import repo

TASKS = f"{repo.ROOT}/bench/tasks"
FORMWORK = f"{repo.ROOT}/formwork/bin/formwork"

def task_edn(task):
    for tier in ("agentic", "storefront"):
        p = f"{TASKS}/{tier}/{task}/task.edn"
        if os.path.exists(p):
            return tier, open(p).read()
    return None, ""

def rebuild(task, diff, dest):
    tier, edn = task_edn(task)
    m = re.search(r':base\s+"([^"]+)"', edn)
    if m:
        shutil.copytree(f"{TASKS}/{m.group(1)}", dest, dirs_exist_ok=True)
    repo = f"{TASKS}/{tier}/{task}/repo"
    if os.path.isdir(repo):
        shutil.copytree(repo, dest, dirs_exist_ok=True)
    if os.path.getsize(diff) == 0:
        return True
    r = subprocess.run(["git", "apply", "--whitespace=nowarn", diff], cwd=dest, capture_output=True, text=True)
    return r.returncode == 0

def comment_lines_before(task, files):
    """Comment lines the given files had before the run (task base + task repo)."""
    tier, edn = task_edn(task)
    m = re.search(r':base\s+"([^"]+)"', edn)
    roots = ([f"{TASKS}/{m.group(1)}"] if m else []) + [f"{TASKS}/{tier}/{task}/repo"]
    n = 0
    for f in files:
        for root in reversed(roots):                 # the task repo overrides the base
            p = os.path.join(root, f)
            if os.path.exists(p):
                n += sum(1 for line in open(p, errors="replace") if line.strip().startswith(";"))
                break
    return n

for group in sys.argv[1:]:
    removed_comments = 0; comments_before = 0; runs = 0; files = 0; unreadable = 0; nesting = 0; apply_failed = 0
    runs_with_nesting = 0; runs_with_unreadable = 0; runs_lost = 0; examples = []; unread = []
    for spec in group.split(","):
        exp, cfg = spec.split(":")
        root = f"{repo.ROOT}/results/{exp}"
        recs = {}
        for line in open(f"{root}/runs.jsonl"):
            r = json.loads(line)
            if r["config"] == cfg: recs[(r["task"], r["rep"])] = r
        for (task, rep), r in sorted(recs.items()):
            diff = f"{root}/{cfg}/{task}/r{rep}/diff.patch"
            if not os.path.exists(diff): continue
            runs += 1
            text = open(diff, errors="replace").read()
            minus = collections.Counter(); plus = collections.Counter()
            for line in text.splitlines():
                if line.startswith("---") or line.startswith("+++"): continue
                if line.startswith("-") and line[1:].strip().startswith(";"): minus[line[1:].strip()] += 1
                if line.startswith("+") and line[1:].strip().startswith(";"): plus[line[1:].strip()] += 1
            lost = sum((minus - plus).values())
            removed_comments += lost
            if lost: runs_lost += 1
            changed = [m.group(1) for m in re.finditer(r"^\+\+\+ b/(.+)$", text, re.M) if re.search(r"\.(clj[cs]?|edn|bb)$", m.group(1))]
            touched = [m.group(1) for m in re.finditer(r"^--- a/(.+)$", text, re.M)]
            comments_before += comment_lines_before(task, touched)
            if not changed: continue
            with tempfile.TemporaryDirectory(dir="/tmp/claude-0/s/745269556350/scratchpad") as d:
                if not rebuild(task, diff, d):
                    apply_failed += 1; continue
                any_n = any_u = False
                for f in changed:
                    p = os.path.join(d, f)
                    if not os.path.exists(p): continue
                    files += 1
                    out = subprocess.run([FORMWORK, "check", p], cwd=d, capture_output=True, text=True, timeout=60)
                    o = out.stdout + out.stderr
                    if re.search(r"does not read|Unbalanced|EOF while reading|Unmatched delimiter", o):
                        unreadable += 1; any_u = True
                        unread.append(f"{task} r{rep} ({'passed' if r.get('pass') else 'failed'}, {r.get('outcome')}) {f}")
                    elif "is indented as part of" in o or "indentation" in o:
                        nesting += 1; any_n = True
                        if len(examples) < 4: examples.append(f"{task} r{rep} {f}: " + o.strip().replace("\n", " ⏎ ")[:260])
                runs_with_nesting += any_n; runs_with_unreadable += any_u
    print(f"\n== {group}: {runs} runs, {files} changed Clojure files rebuilt ({apply_failed} diffs did not apply)")
    print(f"  comment lines removed and not re-added: {removed_comments} in {runs_lost} runs, of {comments_before} comment lines in the files the runs changed")
    print(f"  final files that do not read: {unreadable} in {runs_with_unreadable} runs")
    for u in unread: print("    " + u)
    print(f"  final files that read but whose nesting contradicts the indentation: {nesting} in {runs_with_nesting} runs")
    for e in examples: print("    " + e)
