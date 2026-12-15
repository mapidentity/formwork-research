#!/usr/bin/python3 -I
"""Does a branch's push carry any held-out material? (PUBLICATION.md §7.2). Counts only.

    python3 -I heldout_leak_check.py REPO BASE BRANCH TASKS_DIR BASES_DIR...   (as root)

Every blob a push of BRANCH beyond BASE would send is compared with the held-out tasks' files:
  - by identity: a blob equal to any held-out file;
  - by content: any *distinctive* line of a held-out file appearing in the blob. A distinctive
    line is at least 30 characters long once stripped, comes from a task file (for a patch: an
    added line only), and occurs in none of the substrates' base files (so that a patch's
    context, or code the task copies from the base, is not counted).
Prints counts and repository paths, never a line of content.
"""
import os, subprocess, sys

repo, base, branch, tasks_dir = sys.argv[1:5]
bases = sys.argv[5:]


def git(*a, input=None):
    return subprocess.run(["git", "-C", repo, *a], input=input, capture_output=True, check=True).stdout


def lines_of(path):
    try:
        with open(path, encoding="utf-8", errors="replace") as f:
            return f.read().splitlines()
    except OSError:
        return []


base_lines = set()
for b in bases:
    for root, dirs, files in os.walk(b):
        dirs[:] = [d for d in dirs if d not in (".git", "node_modules", "target", ".cpcache")]
        for f in files:
            for l in lines_of(os.path.join(root, f)):
                s = l.strip()
                if len(s) >= 30:
                    base_lines.add(s)

ids, distinctive, nfiles = set(), set(), 0
for root, dirs, files in os.walk(tasks_dir):
    for f in files:
        p = os.path.join(root, f)
        nfiles += 1
        ids.add(subprocess.run(["git", "hash-object", p], capture_output=True, check=True).stdout.decode().strip())
        for l in lines_of(p):
            if p.endswith(".patch"):
                if not l.startswith("+") or l.startswith("+++"):
                    continue
                l = l[1:]
            s = l.strip()
            if len(s) >= 30 and s not in base_lines:
                distinctive.add(s)

objs = git("rev-list", "--objects", f"{base}..{branch}").decode().splitlines()
blobs = {}
for o in objs:
    sha, _, path = o.partition(" ")
    blobs.setdefault(sha, path)
types = git("cat-file", "--batch-check=%(objectname) %(objecttype)", input="\n".join(blobs).encode()).decode().split("\n")
blob_ids = [t.split()[0] for t in types if t.endswith(" blob")]

same, hit_blobs, hit_lines = [], [], set()
for sha in blob_ids:
    if sha in ids:
        same.append(blobs[sha])
    text = git("cat-file", "blob", sha).decode("utf-8", errors="replace")
    found = {s for s in (l.strip() for l in text.splitlines()) if s in distinctive}
    if found:
        hit_blobs.append(blobs[sha])
        hit_lines |= found

print(f"held-out files: {nfiles}; distinctive lines: {len(distinctive)}; base lines excluded: {len(base_lines)}")
print(f"blobs in the push: {len(blob_ids)}")
print(f"blobs identical to a held-out file: {len(same)}")
print(f"blobs containing a distinctive held-out line: {len(hit_blobs)} ({len(hit_lines)} distinct lines)")
for p in sorted(set(same + hit_blobs)):
    print("  at:", p)
