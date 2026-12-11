#!/usr/bin/env python3
"""Failure-mode taxonomy from traces: which kinds of error did the agent run into, how often,
and how many turns and output tokens did it spend until the next clean verification?

  python3 scripts/taxonomy.py EXP:CONFIG [EXP:CONFIG ...]

Every tool result is assigned at most one error class (first match in CLASSES). A turn is
attributed to the class of the most recent error that has not been followed by a clean
verification (passing tests, or a JVM command or evaluation without an error signature).
Classification is by message patterns - it counts symptoms as the agent saw them, not causes.
"""
import collections, json, os, re, sys

CLASSES = [
    ("delimiters (file does not read)", r"EOF while reading|Unmatched delimiter|Unbalanced delimiters? (?!were fixed)|does not read as Clojure"),
    ("other reader error", r"Invalid token|Unsupported character|Invalid number:|Map literal must contain an even number|Unsupported escape character|Syntax error reading source"),
    ("unresolved symbol", r"Unable to resolve symbol|Unable to resolve var|Unresolved symbol"),
    ("namespace / require", r"No such namespace|Could not locate \S+ on classpath|No such var|namespace '[^']+' not found|Unresolved namespace"),
    ("wrong arity", r"Wrong number of args|ArityException|wrong number of args"),
    ("macro / special-form syntax", r"did not conform to spec|Syntax error macroexpanding|requires an even number of forms|Can only recur from tail|Unsupported binding form"),
    ("other compile error", r"Syntax error (?:\([^)]*\) )?compiling|CompilerException"),
    ("type or shape of a value", r"ClassCastException|cannot be cast to|Don't know how to create ISeq|No implementation of method|nth not supported|Key must be integer|IllegalArgumentException"),
    ("nil where a value was expected", r"NullPointerException|because \"?[^\"\n]*\"? is null"),
    ("resource exhaustion (infinite or huge data)", r"OutOfMemoryError|StackOverflowError|GC overhead"),
    ("hang / timeout", r"Command timed out|TEST STALLED|TEST TIMED OUT|Evaluation (?:timed out|stalled)|did not finish"),
    ("other runtime exception", r"Execution error|Exception in thread|Uncaught exception|ERROR in \("),
    ("failing assertion", r"FAIL in \(|[1-9]\d* failures, \d+ errors"),
    ("shell problem", r"(?m)^(?:bash|sh): .*(?:command not found|No such file or directory|syntax error|unexpected EOF)|unexpected EOF while looking for matching"),
]
CLASSES = [(n, re.compile(p)) for n, p in CLASSES]
CLEAN = re.compile(r"0 failures, 0 errors|assertions: all passed\.|: all \d+ pass \(")
JVM = re.compile(r"(?:^|[\s;&|(])(?:clojure|clj|bb|java|lein)\s")
EVAL_TOOLS = {"clj_eval", "clj_test", "clojure_eval"}

def classify(e):
    text = str(e.get("result"))
    meta = e.get("meta") or {}
    if meta.get("edit-failed") in ("no-match", "ambiguous"):
        return "edit did not apply (old text)"
    for name, rx in CLASSES:
        if rx.search(text):
            return name
    return None

def clean(e):
    text = str(e.get("result"))
    if CLEAN.search(text):
        return True
    name = e.get("name")
    cmd = str((e.get("args") or {}).get("command", ""))
    return (name in EVAL_TOOLS) or (name == "bash" and bool(JVM.search(cmd)))

events = collections.Counter(); runs_with = collections.Counter()
turns = collections.Counter(); tokens = collections.Counter()
total_turns = total_tokens = n_runs = 0
for spec in sys.argv[1:]:
    exp, cfg = spec.split(":")
    root = f"/workspace/results/{exp}"
    runs = {}
    for line in open(f"{root}/runs.jsonl"):
        r = json.loads(line)
        if r["config"] == cfg:
            runs[(r["task"], r["rep"])] = r
    for (task, rep), r in runs.items():
        f = f"{root}/{cfg}/{task}/r{rep}/trace.jsonl"
        if not os.path.exists(f):
            continue
        n_runs += 1
        by_turn = collections.defaultdict(list)
        for line in open(f):
            if line.strip():
                e = json.loads(line); by_turn[e.get("turn")].append(e)
        state = None; seen = set()
        for t in sorted(k for k in by_turn if k is not None):
            evs = by_turn[t]
            resp = next((e for e in evs if e.get("type") == "response"), None)
            out = ((resp or {}).get("usage") or {}).get("completion") or 0
            total_turns += 1; total_tokens += out
            if state:
                turns[state] += 1; tokens[state] += out
            found = []; any_clean = False; edit_ok = False
            for e in evs:
                if e.get("type") != "tool":
                    continue
                c = classify(e)
                if c:
                    found.append(c); events[c] += 1; seen.add(c)
                elif clean(e):
                    any_clean = True
                elif e.get("name") in ("edit", "write", "clj_replace_form", "clj_insert_form", "file_edit", "file_write", "clojure_edit") and not e.get("error?"):
                    edit_ok = True
            # a failed edit is over as soon as an edit succeeds; it needs no verification
            if state == "edit did not apply (old text)" and edit_ok and not found:
                state = None
            if found:
                # the class listed first in CLASSES is the one that blocks everything else
                order = ["edit did not apply (old text)"] + [n for n, _ in CLASSES]
                state = min(found, key=order.index) if all(x in order for x in found) else found[0]
                if state == "edit did not apply (old text)" and len(set(found)) > 1:
                    state = min((x for x in found if x != state), key=order.index)
            elif any_clean:
                state = None
        for c in seen:
            runs_with[c] += 1

print(f"{n_runs} runs, {total_turns} turns, {total_tokens} output tokens")
print(f"{'error class (symptom)':46s} {'events':>6s} {'runs':>9s} {'turns after it':>15s} {'share':>6s} {'out tokens':>11s} {'share':>6s}")
for c in sorted(events, key=lambda c: -turns[c]):
    print(f"{c:46s} {events[c]:6d} {runs_with[c]:4d}/{n_runs:<4d} {turns[c]:15d} {100 * turns[c] / max(1, total_turns):5.1f}% {tokens[c]:11d} {100 * tokens[c] / max(1, total_tokens):5.1f}%")
rest = total_turns - sum(turns.values())
print(f"{'(no unresolved error: exploring, writing)':46s} {'':6s} {'':9s} {rest:15d} {100 * rest / max(1, total_turns):5.1f}% {total_tokens - sum(tokens.values()):11d} {100 * (total_tokens - sum(tokens.values())) / max(1, total_tokens):5.1f}%")
