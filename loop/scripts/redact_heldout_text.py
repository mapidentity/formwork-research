#!/usr/bin/python3 -I
"""Withhold held-out task text quoted in documents, for a publication candidate (PUBLICATION.md §8).

    python3 -I redact_heldout_text.py [--dry-run] TASKS_DIR PUBLIC_REV FILE...   (as root, in the repo)

The documents written during and after the confirmatory batch (WATCH.md, JOURNAL.md) quote parts
of the held-out tasks' definitions: a task's `:permitted` rule, part of its `:summary`, the ids of
its checks. The line-based leak check (heldout_leak_check.py) does not see them, because they are
fragments of lines. This script replaces, in each FILE, in place:
  - every run of 6 or more words that also occurs in a string of a held-out `task.edn` and in no
    text file of PUBLIC_REV's `loop/` tree, by "[held-out task text withheld]";
  - every check id of a held-out task (`:live/...`, `:fresh/...`) that occurs in no text file of
    PUBLIC_REV's `loop/` tree, by "[a held-out check]".
Fragments and ids that the public tree already holds (the held-out authors reused the public
calibration tasks' wording) are left alone. Words are compared without surrounding quotes,
backticks, asterisks and brackets. Prints counts per file, never the text.
"""
import glob, os, re, subprocess, sys

dry = "--dry-run" in sys.argv
args = [a for a in sys.argv[1:] if a != "--dry-run"]
if len(args) < 3:
    sys.exit(__doc__)
tasks_dir, public_rev, files = args[0], args[1], args[2:]
N = 6
STRIP = "\"'`*_()[]{}<>“”‘’"


def norm(w):
    return w.strip(STRIP + ".,;:!?").lower()


def shingles(words):
    ws = [norm(w) for w in words]
    return {" ".join(ws[i:i + N]) for i in range(len(ws) - N + 1)}


held, ids = set(), set()
for te in sorted(glob.glob(os.path.join(tasks_dir, "*", "task.edn"))):
    s = open(te, encoding="utf-8").read()
    for m in re.finditer(r'"((?:[^"\\]|\\.){20,})"', s):
        held |= shingles(m.group(1).replace('\\"', '"').split())
    for cf in glob.glob(os.path.join(os.path.dirname(te), "*")):
        if os.path.isfile(cf):
            ids |= set(re.findall(r":(?:live|fresh)/[\w?!-]+", open(cf, encoding="utf-8", errors="replace").read()))

public, public_text = set(), []
names = subprocess.run(["git", "ls-tree", "-r", "--name-only", public_rev, "--", "loop"], capture_output=True,
                       check=True, text=True).stdout.split()
for n in names:
    if not re.search(r"\.(md|edn|json|clj|cljs|py|sh|txt|csv|patch)$", n):
        continue
    t = subprocess.run(["git", "show", "%s:%s" % (public_rev, n)], capture_output=True).stdout.decode("utf-8", "replace")
    public |= shingles(t.split())
    public_text.append(t)
public_text = "\n".join(public_text)
held_only = held - public
ids_only = {i for i in ids if not re.search(re.escape(i) + r"(?![\w?!-])", public_text)}

total = 0
for f in files:
    text = open(f, encoding="utf-8").read()
    toks = [(m.start(), m.end(), m.group(0)) for m in re.finditer(r"\S+", text)]
    covered = [False] * len(toks)
    for i in range(len(toks) - N + 1):
        if " ".join(norm(t[2]) for t in toks[i:i + N]) in held_only:
            for j in range(i, i + N):
                covered[j] = True
    out, pos, i, runs = [], 0, 0, 0
    while i < len(toks):
        if covered[i]:
            j = i
            while j + 1 < len(toks) and covered[j + 1]:
                j += 1
            out.append(text[pos:toks[i][0]])
            out.append("[held-out task text withheld]")
            pos, runs, i = toks[j][1], runs + 1, j + 1
        else:
            i += 1
    out.append(text[pos:])
    new = "".join(out)
    n_ids = 0
    for cid in sorted(ids_only, key=len, reverse=True):
        new, k = re.subn(re.escape(cid) + r"(?![\w?!-])", "[a held-out check]", new)
        n_ids += k
    print("%s: %d quoted runs, %d check ids" % (f, runs, n_ids))
    total += runs + n_ids
    if not dry and new != text:
        open(f, "w", encoding="utf-8").write(new)
print("held-out fragments: %d (%d also public); held-out check ids: %d (%d also public); replaced: %d%s"
      % (len(held), len(held) - len(held_only), len(ids), len(ids) - len(ids_only), total, " (dry run)" if dry else ""))
