#!/usr/bin/env python3
"""Failure-mode taxonomy from traces: which kinds of error did the agent run into, how often,
and how many turns and output tokens did it spend until the error was cleared?

  python3 scripts/taxonomy.py EXP:CONFIG [EXP:CONFIG ...]

Every tool result is assigned at most one error class (first match in CLASSES; a failed edit
is its own class). A turn is attributed to the error that was unresolved when the model
produced it:

  * an error stays unresolved until a test run passes, or - for anything but failing tests -
    until project code runs without an error (an evaluation tool, or `clojure -e/-M/-X …`
    through the shell with exit status 0); commands that run no code (`java -version`,
    `clojure -Spath`) and outputs cut down to the pointer "Full report at: …" clear nothing;
  * failing tests seen before the agent has changed any file are the task's starting point,
    not an error of the agent: test failures from then until the tests first pass are listed
    separately (a file that does not load is the agent's own error in that phase too);
  * a failed edit sits on top of whatever was unresolved before it and ends with the next
    edit that applies; the earlier error then counts again.

Classification is by message patterns: it counts symptoms as the agent saw them, not causes.
(Revised 2026-12-11 after an independent check of the first version; see the journal.)
"""
import collections, json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tracelib as T

EDIT_FAIL = "edit did not apply (old text)"
START_FAIL = "tests failing at the start (the task itself)"
TEST_FAIL = "failing test"
CLASSES = [
    ("delimiters (file does not read)", r"EOF while reading|Unmatched delimiter|Unbalanced delimiters? (?!were fixed)|does not read as Clojure"),
    ("other reader error", r"Invalid token|Unsupported character|Invalid number:|Map literal must contain an even number|Unsupported escape character|Syntax error reading source"),
    ("unresolved symbol", r"Unable to resolve symbol|Unable to resolve var|Unresolved symbol|Unresolved var"),
    ("namespace / require", r"No such namespace|Could not locate \S+ on classpath|No such var|namespace '[^']+' not found|Unresolved namespace"),
    ("recur target or argument count", r"recur argument count mismatch|Mismatched argument count to recur|Can only recur from tail"),
    ("wrong arity", r"Wrong number of args|ArityException|wrong number of args|is called with \d+ args? but expects"),
    ("macro / special-form syntax", r"did not conform to spec|Syntax error macroexpanding|requires an even number of forms|[Uu]nsupported binding form"),
    ("other compile error", r"Syntax error (?:\([^)]*\) )?compiling|CompilerException"),
    ("type or shape of a value", r"ClassCastException|cannot be cast to|Don't know how to create ISeq|No implementation of method|nth not supported|Key must be integer|IllegalArgumentException"),
    ("nil where a value was expected", r"NullPointerException|because \"?[^\"\n]*\"? is null"),
    ("resource exhaustion (infinite or huge data)", r"OutOfMemoryError|StackOverflowError|GC overhead"),
    ("hang / timeout", r"Command timed out|TEST STALLED|TEST TIMED OUT|Evaluation (?:timed out|stalled)|did not finish"),
    ("other runtime exception", r"Execution error|Exception in thread|Uncaught exception|ERROR in \("),
    (TEST_FAIL, r"FAIL in \(|[1-9]\d* failures?, \d+ errors?|\d+ failures?, [1-9]\d* errors?"),
    ("error, message cut off (output piped through head/tail)", r"Full report at:"),
    ("shell problem", r"(?m)^(?:bash|sh): .*(?:command not found|No such file or directory|syntax error|unexpected EOF)|unexpected EOF while looking for matching"),
]
ORDER = [EDIT_FAIL] + [n for n, _ in CLASSES] + [START_FAIL]
# what a test that runs and fails can be classified as (the code loaded)
RUNTIME_CLASSES = {TEST_FAIL, "other runtime exception", "type or shape of a value", "nil where a value was expected"}
TEST_REPORT = re.compile(r"(?:FAIL|ERROR) in \(|\d+ failures?, \d+ errors?")
CLASSES = [(n, re.compile(p)) for n, p in CLASSES]


def classify(e):
    meta = e.get("meta") or {}
    if meta.get("edit-failed") in ("no-match", "ambiguous"):
        return EDIT_FAIL
    text = str(e.get("result"))
    for name, rx in CLASSES:
        if rx.search(text):
            return name
    return None


def clears(e, pending):
    """Does this (error-free) tool result show that the pending error is gone?"""
    text = str(e.get("result"))
    if T.test_outcome(text) == "pass":
        return True
    if pending in (TEST_FAIL, START_FAIL):
        return False
    if e.get("error?"):
        return False
    name = e.get("name")
    if name in T.EVAL_TOOLS:
        return True
    if name == "bash" and T.runs_code(T.command(e)):
        meta = e.get("meta") or {}
        return meta.get("exit") == 0 and not meta.get("timed-out")
    return False


def main(specs):
    events = collections.Counter(); runs_with = collections.Counter()
    turns = collections.Counter(); tokens = collections.Counter()
    total_turns = total_tokens = n_runs = 0
    for spec in specs:
        exp, cfg = spec.split(":")
        root = f"{T.ROOT}/{exp}"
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
            pending = None          # the unresolved error
            edit_fail = False       # a failed edit on top of it
            changed = False         # has the agent changed a file yet?
            start_phase = False     # the task's own failing tests have not passed yet
            seen = set()
            for t in sorted(k for k in by_turn if k is not None):
                evs = by_turn[t]
                resp = next((e for e in evs if e.get("type") == "response"), None)
                out = ((resp or {}).get("usage") or {}).get("completion") or 0
                total_turns += 1; total_tokens += out
                state = EDIT_FAIL if edit_fail else pending
                if state:
                    turns[state] += 1; tokens[state] += out
                found = []; cleared = False
                changed_before = changed
                for e in evs:
                    if e.get("type") != "tool":
                        continue
                    c = classify(e)
                    if c == EDIT_FAIL:
                        events[c] += 1; seen.add(c); edit_fail = True
                        continue
                    if T.changes_files(e):
                        changed = True; edit_fail = False
                    if c:
                        if c in RUNTIME_CLASSES and TEST_REPORT.search(str(e.get("result"))):
                            if not changed_before and not changed:
                                start_phase = True
                            if start_phase:
                                c = START_FAIL
                        found.append(c); events[c] += 1; seen.add(c)
                    else:
                        if T.test_outcome(e.get("result")) == "pass":
                            start_phase = False
                        if clears(e, pending):
                            cleared = True
                if found:
                    # the class listed first is the one that blocks everything else
                    pending = min(found, key=lambda x: ORDER.index(x) if x in ORDER else len(ORDER))
                elif cleared:
                    pending = None
            for c in seen:
                runs_with[c] += 1

    print(f"{n_runs} runs, {total_turns} turns, {total_tokens} output tokens")
    print(f"{'error class (symptom)':58s} {'events':>6s} {'runs':>9s} {'turns after it':>15s} {'share':>6s} {'out tokens':>11s} {'share':>6s}")
    for c in sorted(events, key=lambda c: (-turns[c], -events[c])):
        print(f"{c:58s} {events[c]:6d} {runs_with[c]:4d}/{n_runs:<4d} {turns[c]:15d} {100 * turns[c] / max(1, total_turns):5.1f}% {tokens[c]:11d} {100 * tokens[c] / max(1, total_tokens):5.1f}%")
    rest = total_turns - sum(turns.values())
    rest_tok = total_tokens - sum(tokens.values())
    print(f"{'(no unresolved error: exploring, writing)':58s} {'':6s} {'':9s} {rest:15d} {100 * rest / max(1, total_turns):5.1f}% {rest_tok:11d} {100 * rest_tok / max(1, total_tokens):5.1f}%")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
