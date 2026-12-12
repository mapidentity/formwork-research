#!/usr/bin/env python3
"""What the model sent to the REPL: a rule-based classification of `clj_eval` calls.

    python3 scripts/eval_usage.py EXP:CONFIG [EXP:CONFIG ...]

Categories overlap (a call can define a helper and probe an exception). The rules are textual
and listed below; they are meant to be read, not trusted blindly.
"""
import collections
import glob
import json
import re
import statistics
import sys
import repo

RULES = [
    ("defines helpers or data", r"\((?:def|defn|defn-|defmacro|defrecord|deftype|defmulti|defmethod|defprotocol|defonce)\s"),
    ("probes an exception", r"\(try\s|\(catch\s|ex-data|ex-message|Throwable|thrown\?"),
    ("concurrency experiment", r"\(future[\s-]|\(promise\)|\bpmap\b|Thread[./]|CountDownLatch|CyclicBarrier|Executors|\(locking\s|\(agent\s|deliver"),
    ("looks up documentation, metadata or source", r"\((?:clojure\.repl/)?(?:doc|source|dir|apropos|find-doc)\s|\(meta\s|ns-publics|ns-interns|\(arglists"),
    ("expands a macro", r"macroexpand"),
    ("reloads explicitly", r":reload|\(load-file\s|\(load\s|tools\.namespace|refresh"),
    ("runs tests inside the REPL", r"run-tests|run-test\s|test-vars|run-all-tests"),
]


def main():
    specs = sys.argv[1:]
    calls = []
    runs = set()
    for spec in specs:
        exp, _, cfg = spec.partition(":")
        for f in sorted(glob.glob(f"{repo.ROOT}/results/{exp}/{cfg}/*/*/trace.jsonl")):
            runs.add(f)
            for line in open(f):
                if not line.strip():
                    continue
                e = json.loads(line)
                if e.get("type") == "tool" and e.get("name") == "clj_eval":
                    code = str((e.get("args") or {}).get("code") or "")
                    calls.append((code, str(e.get("result") or "")))
    n = len(calls)
    print(f"{n} clj_eval calls in {len(runs)} runs ({', '.join(specs)})")
    if not n:
        return
    print(f"code: median {statistics.median(len(c) for c, _ in calls):.0f} characters; result: median {statistics.median(len(r) for _, r in calls):.0f} characters")
    count = collections.Counter()
    none = 0
    for code, _ in calls:
        hit = False
        for name, pat in RULES:
            if re.search(pat, code):
                count[name] += 1
                hit = True
        if not hit:
            none += 1
    for name, _ in RULES:
        print(f"  {name:44s} {count[name]:4d}  {100 * count[name] / n:5.1f}%")
    print(f"  {'none of these (only calls functions on values)':44s} {none:4d}  {100 * none / n:5.1f}%")


if __name__ == "__main__":
    main()
