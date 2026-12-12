#!/usr/bin/env python3
"""Audit of the automatic delimiter repairs that happened in real runs (no model calls).

  python3 scripts/repair_audit.py [--show all|open|none] EXP[:CONFIG] …

For every repair logged in a trace it reports what was changed and what became of it:

  kept        the repaired line is in the final state of the file, verbatim
  rewritten   it is not: the agent changed that line again later (because the repair was not
              what it meant, or because it went on developing - needs reading)
  n/a         the line could not be recovered from the note

together with the outcome of the run. `--show open` (default) prints the context of every
repair that is not "kept in a passing run", `--show all` of every repair.
"""
import collections, json, os, re, shutil, subprocess, sys, tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import repo
import tracelib as TL

TASKS = f"{repo.ROOT}/bench/tasks"
RESULTS = f"{repo.ROOT}/results"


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
    if not os.path.exists(diff) or os.path.getsize(diff) == 0:
        return True
    r = subprocess.run(["git", "apply", "--whitespace=nowarn", diff], cwd=dest, capture_output=True, text=True)
    return r.returncode == 0


NOTE_LINE = re.compile(r"^\s*(\d+)\| ?(.*)$")
SUMMARY = re.compile(r"line (\d+): ((?:added|removed) `[^`]+`(?:, (?:added|removed) `[^`]+`)*)")


def repaired_lines(result):
    """[(line-number, text)] shown in a repair note ('That line now reads: N| …')."""
    out = []
    grab = False
    for line in (result or "").splitlines():
        if "now read" in line:
            grab = True
            continue
        if grab:
            m = NOTE_LINE.match(line)
            if m:
                out.append((int(m.group(1)), m.group(2)))
            elif line.strip():
                grab = False
    return out


def is_test_run(ev):
    if ev["name"] in ("clj_test", "run_tests"):
        return True
    cmd = (ev.get("args") or {}).get("command") if isinstance(ev.get("args"), dict) else None
    return bool(cmd and TL.is_test_command(cmd))


def test_status(ev):
    res = str(ev.get("result") or "")
    outcome = TL.test_outcome(res)
    if outcome == "fail":
        m = re.search(r"(\d+) failures?, (\d+) errors?", res)
        return f"fail ({m.group(1)}F {m.group(2)}E)" if m else "fail (did not finish or did not load)"
    return outcome or "no summary"


show = "open"
specs = []
args = sys.argv[1:]
while args:
    a = args.pop(0)
    if a == "--show":
        show = args.pop(0)
    else:
        specs.append(a)

totals = collections.Counter()
follow = collections.Counter()
by_kind = collections.Counter()
for spec in specs:
    exp, _, only = spec.partition(":")
    root = f"{RESULTS}/{exp}"
    latest = {}
    for l in open(f"{root}/runs.jsonl"):
        rec = json.loads(l)
        latest[(rec["config"], rec["task"], rec["rep"])] = rec       # a re-run replaces the earlier record
    recs = list(latest.values())
    for r in recs:
        cfg, task, rep = r["config"], r["task"], r["rep"]
        if only and cfg != only:
            continue
        d = f"{root}/{cfg}/{task}/r{rep}"
        tr = f"{d}/trace.jsonl"
        if not os.path.exists(tr):
            continue
        events = [json.loads(l) for l in open(tr)]
        tools = [e for e in events if e.get("type") == "tool"]
        repairs = []
        for i, ev in enumerate(tools):
            meta = ev.get("meta") or {}
            for det in meta.get("check-detail") or []:
                if det.get("status") == "repaired":
                    repairs.append((i, ev, det.get("path"), det.get("summary") or "", det.get("pre-text"), None))
            if meta.get("code-repaired"):
                a = ev.get("args") if isinstance(ev.get("args"), dict) else {}
                m = re.search(r"\((line \d+: .*?), counted from", ev.get("result") or "")
                repairs.append((i, ev, meta.get("file") or a.get("path"), (m.group(1) if m else "new code repaired"), None, a.get("code")))
        if not repairs:
            continue
        tmp = tempfile.mkdtemp(prefix="audit-")
        ok = rebuild(task, f"{d}/diff.patch", tmp)
        for (i, ev, path, summary, pre, code) in repairs:
            shown = repaired_lines(ev.get("result"))
            lines = []          # texts of the repaired lines, as they were after the repair
            if shown:
                lines = [t for _, t in shown]
            elif code is not None:
                # structural tools repair the new code before inserting it; the note gives the
                # line number inside that code, and the text there is the model's (unrepaired)
                for m in SUMMARY.finditer(summary):
                    n = int(m.group(1))
                    cl = code.splitlines()
                    if 0 < n <= len(cl):
                        lines.append(cl[n - 1])
            final = None
            fp = os.path.join(tmp, path) if path else None
            if ok and fp and os.path.exists(fp):
                final = open(fp, errors="replace").read()
            if not lines or final is None:
                status = "n/a"
            elif code is not None and not shown:
                # compare without trailing closers: the repair changed exactly those
                core = [re.sub(r"[)\]}\s]+$", "", t).strip() for t in lines]
                status = "kept" if all(c and c in final for c in core) else "rewritten"
            else:
                status = "kept" if all(t.strip() and t.strip() in final for t in lines) else "rewritten"
            later = [e for e in tools[i + 1:]]
            nxt = next((test_status(e) for e in later if is_test_run(e)), None)
            verify = None
            for e in tools[i:]:
                v = (e.get("meta") or {}).get("verify")
                if isinstance(v, dict) and v.get("status"):
                    verify = v.get("status")
                    break
            passed = bool(r.get("pass"))
            key = (status, "run passed" if passed else "run FAILED")
            totals[key] += 1
            # did the agent's next exact-text edit of that file miss (its copy of the text is stale)?
            nxt_action = "file not touched again"
            for e in later:
                a2 = e.get("args") if isinstance(e.get("args"), dict) else {}
                m3 = e.get("meta") or {}
                mine = path and (str(a2.get("path", "")).endswith(path) or m3.get("file") == path)
                if not mine:
                    continue
                if e["name"] == "edit":
                    missed = bool(e.get("error?")) and "Could not find" in (e.get("result") or "")
                    nxt_action = "next: exact-text edit that MISSED (stale copy of the text)" if missed else "next: exact-text edit that applied"
                elif e["name"] == "read":
                    nxt_action = "next: read the file again"
                elif e["name"] == "write":
                    nxt_action = "next: rewrote the whole file"
                else:
                    nxt_action = f"next: {e['name']}"
                break
            follow[nxt_action] += 1
            kind = "; ".join(sorted(f"{a} {b}" for a, b in re.findall(r"(added|removed) `([^`]+)`", summary)))
            by_kind[kind or "?"] += 1
            want = show == "all" or (show == "open" and not (status == "kept" and passed))
            print(f"{exp}:{cfg} {task} r{rep} turn {ev.get('turn')} {ev['name']:<16} {path}  [{summary}]  -> {status}, "
                  f"{'run passed' if passed else 'run FAILED'}; next tests: {nxt or verify or '-'}")
            if want:
                if pre:
                    pl = pre.splitlines()
                    for m in SUMMARY.finditer(summary):
                        n = int(m.group(1))
                        lo, hi = max(0, n - 9), min(len(pl), n + 3)
                        print("      before the repair (the model's text):")
                        for k in range(lo, hi):
                            print(f"      {'>' if k == n - 1 else ' '} {k + 1:4d}| {pl[k]}")
                elif code is not None:
                    cl = code.splitlines()
                    for m in SUMMARY.finditer(summary):
                        n = int(m.group(1))
                        lo, hi = max(0, n - 9), min(len(cl), n + 3)
                        print("      new code as the model sent it:")
                        for k in range(lo, hi):
                            print(f"      {'>' if k == n - 1 else ' '} {k + 1:4d}| {cl[k]}")
                for n, t in shown:
                    print(f"      repaired {n:4d}| {t}")
                # what the agent did to that file next
                seen = 0
                for e in later:
                    a = e.get("args") if isinstance(e.get("args"), dict) else {}
                    m2 = e.get("meta") or {}
                    if (m2.get("file") == path or a.get("path", "").endswith(path or "\0")) and m2.get("edit"):
                        old = a.get("oldText") or a.get("old_text") or ""
                        new = a.get("newText") or a.get("new_text") or a.get("content") or a.get("code") or ""
                        hit = any(t.strip() and t.strip() in old for t in lines)
                        print(f"      then turn {e.get('turn')} {e['name']}{' (covers the repaired line)' if hit else ''}: "
                              f"{old[:160]!r} -> {new[:160]!r}")
                        seen += 1
                        if seen >= 3:
                            break
        shutil.rmtree(tmp, ignore_errors=True)

print()
print("repairs by what became of them:")
for k, v in sorted(totals.items()):
    print(f"  {k[0]:<10} {k[1]:<11} {v}")
print("after a repair:")
for k, v in follow.most_common():
    print(f"  {v:3d}  {k}")
print("repairs by change:")
for k, v in by_kind.most_common():
    print(f"  {v:3d}  {k}")
