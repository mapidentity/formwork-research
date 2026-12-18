#!/usr/bin/python3 -I
"""Redact machine-specific identifiers in the files a publication candidate adds (PUBLICATION.md §8.7).

    python3 -I redact_machine_ids.py [--dry-run] [--host NAME] FILE...   (in the clone, before `git add`)

Replaces in place, in each FILE that is text and not code:
  - the container's host name in a shell prompt (`user@NAME:`), by `<host>`. NAME defaults to
    this machine's host name;
  - the experimenter's working directory, a one-letter directory in root's home, by
    `<experimenter-dir>/`;
  - the private terms list in root's configuration directory, by `<private-terms-file>`;
  - any other path into root's home, by `<root-home>/...`;
  - the model key's paths: the secret (`/run/secrets/<name>`), by `<model-key-secret>`, and the
    key file under `/workspace/` (`/workspace/<name>.key`), by `<model-key-file>`;
  - the experimenter's scratch directory (`/tmp/claude-<n>/s/<id>/scratchpad`), by
    `<experimenter-scratch>`.
A bare `/root`, the workspace layout and the sandbox users' homes are not identifiers of this
machine, and are left alone. Code files (.py, .clj, .cljs, .cljc, .bb, .sh, .ts, .js) are left
alone too: their paths are what the code runs. The replacements hold no quote, backslash or
newline, so JSON, JSON-lines and EDN files stay valid. A changed JSON file, and each changed
JSON line that parsed before, is parsed again to check.
Prints counts per file and per kind, never a value.
"""
import collections, json, re, socket, sys

dry = "--dry-run" in sys.argv
args = [a for a in sys.argv[1:] if a != "--dry-run"]
host = socket.gethostname()
if args[:1] == ["--host"]:
    host, args = args[1], args[2:]
if not args:
    sys.exit(__doc__)
CODE = (".py", ".clj", ".cljs", ".cljc", ".bb", ".sh", ".ts", ".js")

RULES = [  # (kind, pattern, replacement), applied in this order
    ("host", re.compile(r"(?<=@)%s(?=:)" % re.escape(host)), "<host>"),
    ("experimenter-dir", re.compile(r"/root/[a-z]/"), "<experimenter-dir>/"),
    ("private-terms-file", re.compile(r"/root/\.config/\w+/private-terms\b"), "<private-terms-file>"),
    ("root-home", re.compile(r"/root/(?=[\w.])"), "<root-home>/"),
    ("model-key-secret", re.compile(r"/run/secrets/[\w.-]+"), "<model-key-secret>"),
    ("model-key-file", re.compile(r"/workspace/[\w.-]+\.key\b"), "<model-key-file>"),
    ("experimenter-scratch", re.compile(r"/tmp/claude-\d+/s/\d+/scratchpad"), "<experimenter-scratch>"),
]

total = collections.Counter()
changed = 0
for f in args:
    if f.endswith(CODE):
        print("%s: code, left alone" % f)
        continue
    try:
        s = orig = open(f, encoding="utf-8").read()
    except UnicodeDecodeError:
        print("%s: not text, left alone" % f)
        continue
    c = collections.Counter()
    for kind, pat, rep in RULES:
        s, n = pat.subn(rep, s)
        c[kind] += n
    n = sum(c.values())
    if n:
        if f.endswith(".json"):
            json.loads(s)
        elif f.endswith(".jsonl"):  # every changed line that parsed before parses after
            for a, b in zip(orig.splitlines(), s.splitlines()):
                if a != b:
                    try:
                        json.loads(a)
                    except ValueError:
                        continue
                    json.loads(b)
        if not dry:
            with open(f, "w", encoding="utf-8") as out:
                out.write(s)
        changed += 1
        total.update(c)
    print("%s: %d identifiers%s" % (f, n, (" (" + ", ".join("%s %d" % kv for kv in sorted(c.items()) if kv[1]) + ")") if n else ""))
print("machine identifiers: %d in %d files%s%s" % (sum(total.values()), changed,
      (": " + ", ".join("%s %d" % kv for kv in sorted(total.items()))) if total else "", " (dry run)" if dry else ""))
