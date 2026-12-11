#!/usr/bin/env python3
"""Shapes of agent trajectories: what kinds of turns do runs consist of, per configuration?

  python3 scripts/patterns.py EXP:CONFIG[,EXP:CONFIG…] … [--ngrams N]

Every tool call is given one kind:
  look   read tool; shell commands that only inspect (ls, cat, grep, find, sed -n, head, …)
  edit   edit/write/form tools; shell commands that write files
  test   a test run (test tool, or the project's test command in the shell)
  eval   an evaluation (REPL tool, or clojure/bb -e, a script run through the shell)
  shell  any other shell command
A turn is named after the set of kinds it contains ("edit", "edit+test", …; "answer" = no
tool call). Per group (comma-separated specs are pooled; only finished runs):

  turn kinds          share of all turns, per run
  verification trips  turns that only run tests (or only evaluate) directly after a turn that
                      only edits - the round trip that running the tests automatically removes
  same-turn verify    turns that edit and test/evaluate in one response
  first test          turn of the first test run or evaluation
  sequences           the most frequent sequences of N turn kinds (default 3) in passed runs
"""
import collections, glob, json, os, re, sys

args = sys.argv[1:]
N = 3
if "--ngrams" in args:
    i = args.index("--ngrams"); N = int(args[i + 1]); del args[i:i + 2]
if not args:
    sys.exit(__doc__)

ROOT = "/workspace/results"
TEST_CMD = re.compile(r"(?:^|[\s;&|(])(?:clojure|clj)\s+-[MX]:\S*test|bb\s+test\b")
EVAL_CMD = re.compile(r"(?:^|[\s;&|(])(?:clojure|clj|bb)\s+(?:-M\s+)?-e\b|(?:clojure|clj)\s+-M\s+\S+\.clj|\bbb\s+\S+\.clj")
WRITE_CMD = re.compile(r"(?<![0-9&>])>{1,2}(?![&>])\s*[^\s&]|\bsed\s+(-\w+\s+)*-i|\btee\b|<<\s*['\"]?\w+|\b(mv|cp|rm|mkdir|touch)\s|python3?\s+(-c|-\s)|perl\s+-[\w]*[pi]|git\s+(checkout|stash|apply|restore)")
EDIT_TOOLS = {"edit", "write", "clj_replace_form", "clj_insert_form", "file_edit", "file_write",
              "clojure_edit", "clojure_edit_replace_sexp", "replace_sexp"}
TEST_TOOLS = {"clj_test"}
EVAL_TOOLS = {"clj_eval", "clojure_eval"}
LOOK_TOOLS = {"read", "read_file", "clj_outline", "grep", "glob_files", "LS", "list_nrepl_ports", "clojure_inspect_project"}


def kind(ev):
    name = ev.get("name")
    meta = ev.get("meta") or {}
    if name in EDIT_TOOLS: return "edit"
    if name in TEST_TOOLS or meta.get("test-run"): return "test"
    if name in EVAL_TOOLS: return "eval"
    if name in LOOK_TOOLS: return "look"
    if name == "bash":
        cmd = (ev.get("args") or {}).get("command") or ""
        if TEST_CMD.search(cmd): return "test"
        if WRITE_CMD.search(cmd): return "edit"
        if EVAL_CMD.search(cmd): return "eval"
        if re.match(r"\s*(cd\s+\S+\s*(&&|;)\s*)?(ls|cat|grep|rg|find|head|tail|wc|sed\s+-n|tree|file|stat|pwd|echo|git\s+(status|diff|log|show))\b", cmd):
            return "look"
        return "shell"
    return "shell"


def turns_of(path):
    """[(turn-kind, [call kinds])] for one trace."""
    out, cur = [], None
    for line in open(path):
        if not line.strip(): continue
        e = json.loads(line)
        if e.get("type") == "response":
            if cur is not None: out.append(cur)
            cur = []
        elif e.get("type") == "tool" and cur is not None:
            cur.append(kind(e))
    if cur is not None: out.append(cur)
    named = []
    for calls in out:
        ks = sorted(set(calls))
        named.append("answer" if not ks else "+".join(ks))
    return named


def load(group):
    runs = []
    for spec in group.split(","):
        exp, _, cfg = spec.partition(":")
        latest = {}
        for line in open(f"{ROOT}/{exp}/runs.jsonl"):
            r = json.loads(line)
            if not cfg or r["config"] == cfg:
                latest[(r["config"], r["task"], r["rep"])] = r
        for (c, t, rep), r in latest.items():
            p = f"{ROOT}/{exp}/{c}/{t}/r{rep}/trace.jsonl"
            if os.path.exists(p):
                runs.append((r, turns_of(p)))
    return runs


for group in args:
    name = group
    if "=" in group.split(":")[0]:
        name, group = group.split("=", 1)
    runs = load(group)
    if not runs:
        print(f"== {name}: no runs"); continue
    n = len(runs)
    total = sum(len(t) for _, t in runs)
    kinds = collections.Counter(k for _, t in runs for k in t)
    trips = sum(1 for _, t in runs for a, b in zip(t, t[1:]) if a == "edit" and b in ("test", "eval", "eval+test"))
    same = sum(1 for _, t in runs for k in t if "edit" in k.split("+") and ({"test", "eval"} & set(k.split("+"))))
    firsts = []
    for _, t in runs:
        idx = [i for i, k in enumerate(t) if {"test", "eval"} & set(k.split("+"))]
        if idx: firsts.append(idx[0] + 1)
    firsts.sort()
    print(f"== {name}: {n} runs, {total} turns ({total / n:.1f} per run), {sum(1 for r, _ in runs if r['pass'])} passed")
    print("  turn kinds: " + ", ".join(f"{k} {100 * c / total:.0f}% ({c / n:.1f}/run)" for k, c in kinds.most_common(9)))
    print(f"  verification trips (edit-only turn, then test- or eval-only turn): {trips / n:.2f} per run = {100 * trips / total:.0f}% of turns"
          f"; same-turn edit and verify: {same / n:.2f} per run")
    if firsts:
        print(f"  first test run or evaluation: turn {firsts[len(firsts) // 2]} (median), in {len(firsts)}/{n} runs")
    grams = collections.Counter()
    for r, t in runs:
        if r["pass"]:
            for i in range(len(t) - N + 1):
                grams[" → ".join(t[i:i + N])] += 1
    tot = sum(grams.values()) or 1
    print(f"  most frequent sequences of {N} turns in passed runs: " + "; ".join(f"{g} {100 * c / tot:.0f}%" for g, c in grams.most_common(6)))
