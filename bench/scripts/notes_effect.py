#!/usr/bin/env python3
"""What happened after an automatic note: did the model act on it?

  python3 scripts/notes_effect.py EXP:CONFIG[,EXP:CONFIG…] …

Per group, for every tool result that carried
  a lint note   (clj-kondo findings that the change introduced; by the worst tier in the note)
  a repair note (unbalanced delimiters fixed automatically)
  a test note   (automatic test run after the changes of a turn: pass / fail / does not load / stopped)
it reports what the model did in its next turn: changed the same file, changed another file,
ran tests or code, looked (read/grep), or answered. For comparison: the same after changes that
carried no note.
"""
import collections, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tracelib as TL


def load(spec):
    exp, cfg = spec.split(":")
    latest = {}
    for line in open(f"{TL.ROOT}/{exp}/runs.jsonl"):
        r = json.loads(line)
        if r["config"] == cfg:
            latest[(r["task"], r["rep"])] = r
    for (task, rep), r in sorted(latest.items()):
        f = f"{TL.ROOT}/{exp}/{cfg}/{task}/r{rep}/trace.jsonl"
        if os.path.exists(f):
            yield r, [json.loads(l) for l in open(f) if l.strip()]


def note_kinds(e):
    """Kinds of note a tool result carries."""
    m = e.get("meta") or {}; res = str(e.get("result")); out = []
    fs = m.get("check-findings") or []
    if fs and "clj-kondo found" in res:
        out.append("lint note: " + ("error" if any(f.get("tier") == "broken" for f in fs) else "warning only"))
    if m.get("check-status") == "repaired" or "fixed automatically" in res:
        out.append("repair note")
    if m.get("check-status") == "unreadable":
        out.append("unreadable, not repaired")
    v = m.get("verify")
    if v and v.get("status"):
        out.append("test note: " + {"pass": "pass", "fail": "fail", "load-error": "does not load"}.get(v["status"], "did not finish"))
    return out


def file_of(e):
    m = e.get("meta") or {}
    return m.get("file") or (e.get("args") or {}).get("path")


def next_turn_action(tools_by_turn, turn, f):
    nxt = tools_by_turn.get(turn + 1)
    if nxt is None:
        return "answered (no further call)"
    changed = [file_of(e) for e in nxt if TL.changes_files(e)]
    if changed:
        short = lambda p: os.path.basename(str(p))
        return "changed the same file" if f and any(short(c) == short(f) for c in changed if c) else "changed another file or through the shell"
    kinds = {TL.call_kind(e) for e in nxt}
    if kinds & {"test", "eval"}:
        return "ran tests or code"
    if "look" in kinds:
        return "looked (read, search)"
    return "other shell command"


for group in sys.argv[1:]:
    T = collections.defaultdict(collections.Counter); n_runs = 0
    for spec in group.split(","):
        for r, ev in load(spec):
            n_runs += 1
            by_turn = collections.defaultdict(list)
            for e in ev:
                if e.get("type") == "tool":
                    by_turn[e.get("turn")].append(e)
            for turn, tools in by_turn.items():
                last_note = {}                       # one note of each kind per turn: the last one
                plain_change = None
                for e in tools:
                    ks = note_kinds(e)
                    for k in ks:
                        last_note[k] = e
                    if TL.changes_files(e) and not ks:
                        plain_change = e
                for k, e in last_note.items():
                    T[k][next_turn_action(by_turn, turn, file_of(e))] += 1
                if plain_change is not None and not last_note:
                    T["(change without any note)"][next_turn_action(by_turn, turn, file_of(plain_change))] += 1
    print(f"\n== {group}: {n_runs} runs")
    cols = ["changed the same file", "changed another file or through the shell", "ran tests or code", "looked (read, search)", "other shell command", "answered (no further call)"]
    print(f"  {'after a turn with':34} {'turns':>6}  " + "  ".join(f"{c[:22]:>22}" for c in cols))
    for k in sorted(T):
        tot = sum(T[k].values())
        print(f"  {k:34} {tot:6d}  " + "  ".join(f"{100 * T[k][c] / tot:21.0f}%" for c in cols))
