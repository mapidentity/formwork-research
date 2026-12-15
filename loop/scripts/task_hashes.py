#!/usr/bin/python3 -I
"""Hashes of task directories, as the harness records them (`:task-hash`, loopbench.run/dir-hash).

    python3 -I loop/scripts/task_hashes.py DIR...      prints "<task-id> <hash>" per task, then the set's hash

A task's hash is the SHA-256 of the lines "<relative path> <file SHA-256>" of its regular files,
sorted by path and joined by newlines. The set's hash is the SHA-256 of the lines
"<task-id> <task hash>", sorted, joined by newlines. A record's `:task-hash` equal to the frozen
one shows that the run used the frozen task. It prints hashes only, never a file's content."""
import hashlib, os, sys


def file_sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 16), b""):
            h.update(b)
    return h.hexdigest()


def dir_hash(d):
    files = []
    for root, dirs, names in os.walk(d):
        for n in names:
            p = os.path.join(root, n)
            if os.path.isfile(p) and not os.path.islink(p):
                files.append(p)
    lines = ["%s %s" % (os.path.relpath(p, d), file_sha(p)) for p in sorted(files)]
    return hashlib.sha256("\n".join(lines).encode()).hexdigest()


def main(dirs):
    rows = sorted((os.path.basename(os.path.normpath(d)), dir_hash(d)) for d in dirs)
    for t, h in rows:
        print(t, h)
    print("set", hashlib.sha256("\n".join("%s %s" % r for r in rows).encode()).hexdigest())


if __name__ == "__main__":
    main(sys.argv[1:])
