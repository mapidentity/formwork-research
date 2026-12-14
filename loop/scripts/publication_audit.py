#!/usr/bin/python3 -I
"""Publication audit of a branch (PUBLICATION.md). Prints counts and categories, never a value.

    python3 -I loop/scripts/publication_audit.py [BASE [BRANCH]]   (as root, from the repository)

Scans every object a push of BRANCH would send beyond BASE: each blob ever added by its commits
(not only the final tree), and each commit's metadata and message. What it looks for:
  - the model credentials (read from the root-only files, compared in memory);
  - private terms (root-only file /root/.config/loopbench/private-terms, one per line);
  - the substrates' licence holder's name (read from the licence files, never printed);
  - the host's mount source for /workspace (read from /proc/self/mountinfo);
  - this machine's hostname, and IPv4 addresses that are not loopback or documentation;
  - rows of `ps` output belonging to users other than the worker, with their command not
    redacted;
  - email addresses (by domain), and paths into root's home or the session scratchpad.
Also reports the repository's unreachable objects (a push does not send them)."""
import json, os, re, subprocess, sys
from collections import Counter

BASE = sys.argv[1] if len(sys.argv) > 1 else "main"
BRANCH = sys.argv[2] if len(sys.argv) > 2 else "loop-research"


def git(*a, input=None):
    return subprocess.run(["git", *a], input=input, capture_output=True, check=True).stdout


def secrets():
    out = {}
    k = open("/workspace/unsloth-full-access.key").read().strip()
    if k: out["model key (file)"] = [k]

    def keyish(o, acc):
        if isinstance(o, dict):
            for kk, v in o.items():
                if isinstance(v, str) and "key" in kk.lower() and len(v) >= 12: acc.append(v)
                keyish(v, acc)
        elif isinstance(o, list):
            for v in o: keyish(v, acc)
        return acc
    out["model key (models.json)"] = keyish(json.load(open("/workspace/models.json")), [])
    terms = [t for t in open("/root/.config/loopbench/private-terms").read().splitlines() if t.strip()]
    for i, t in enumerate(terms):
        out["private term #%d" % (i + 1)] = [t]
    names = set()
    for lic in ["/opt/loopbench/bases/conj-2026/LICENSE", "/opt/loopbench/bases/parens-to-production/LICENSE"]:
        try:
            m = re.search(r"Copyright \(c\) \d{4}(?:-\d{4})? (.+)", open(lic).read())
            if m: names.add(m.group(1).strip())
        except OSError:
            pass
    out["licence holder's name"] = sorted(names)
    for line in open("/proc/self/mountinfo"):
        f = line.split()
        if f[4] == "/workspace" and f[3] != "/":
            out["host mount source"] = [f[3]]
    host = open("/etc/hostname").read().strip()
    if host: out["hostname"] = [host]
    return out


PS_ROW = re.compile(r"(?:^|\\n|\n)(?!agent160\b)([a-z_][a-z0-9_-]{0,31})\s+\d+\s+(?:\d+\.\d\s+\d+\.\d\s+\d+\s+\d+\s+\S+\s+\S+\s+\S+\s+\S+|\d+\s+\d+\s+\d\d:\d\d\s+\S+\s+\S+)\s+(.{0,40})")
IPV4 = re.compile(r"(?<![\d.])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?![\d.])")
EMAIL = re.compile(r"[A-Za-z0-9._%+-]+@([A-Za-z0-9.-]+\.[A-Za-z]{2,})")


def own_addresses():
    """This container's own IPv4 addresses (/proc/net/fib_trie, LOCAL entries); never printed."""
    own, last = set(), None
    try:
        for line in open("/proc/net/fib_trie"):
            m = re.search(r"\|-- (\d+\.\d+\.\d+\.\d+)", line)
            if m: last = m.group(1)
            elif "/32 host LOCAL" in line and last and not last.startswith("127."): own.add(last)
    except OSError:
        pass
    return own


def ip_category(a, own):
    """A category for an IPv4 address; the address itself is never printed."""
    if ".".join(map(str, a)) in own: return "this container's own address"
    if a[0] == 10 or (a[0] == 172 and 16 <= a[1] <= 31) or a[:2] == (192, 168): return "private range"
    if a[:2] == (169, 254): return "link-local"
    if a[:3] in ((198, 51, 100), (203, 0, 113)) or a[0] >= 224 or a == (255, 255, 255, 255): return "documentation, multicast or broadcast"
    if max(a) < 32: return "small numbers (versions, fixtures)"
    return "other (check by hand)"


def domain_category(d):
    """A category for an email domain; the domain itself is never printed."""
    if re.search(r"(^|\.)(example\.(com|org|net)|test|invalid|local|lan|localhost)$", d): return "example or test domain"
    if d in ("anthropic.com",): return "commit trailer (noreply)"
    return "other (check by hand)"


def main():
    sec = secrets()
    own = own_addresses()
    revs = git("rev-list", "--objects", "%s..%s" % (BASE, BRANCH)).decode().splitlines()
    objs = [l.split(" ", 1) for l in revs]
    blobs = []
    for parts in objs:
        t = git("cat-file", "-t", parts[0]).decode().strip()
        if t == "blob": blobs.append((parts[0], parts[1] if len(parts) > 1 else "?"))
    hits, ps_rows, ps_users, ips, domains, paths = Counter(), 0, Counter(), Counter(), Counter(), Counter()
    total = 0
    for sha, path in blobs:
        data = git("cat-file", "blob", sha).decode("utf-8", "replace")
        total += len(data)
        for label, values in sec.items():
            for v in values:
                if v and v in data: hits[label] += data.count(v)
        for m in PS_ROW.finditer(data):
            if "redacted" not in m.group(2):
                ps_rows += 1; ps_users[m.group(1)] += 1
        for m in IPV4.finditer(data):
            a = tuple(int(x) for x in m.groups())
            if max(a) > 255 or a[0] in (0, 127) or a[:3] == (192, 0, 2): continue
            ips[ip_category(a, own)] += 1
        for m in EMAIL.finditer(data):
            domains[domain_category(m.group(1).lower())] += 1
        for p in ["/root/", "/tmp/claude-"]:
            if p in data: paths[p] += data.count(p)
    meta = git("log", "--format=%an <%ae>|%cn <%ce>", "%s..%s" % (BASE, BRANCH)).decode().splitlines()
    msgs = git("log", "--format=%B", "%s..%s" % (BASE, BRANCH)).decode()
    msg_hits = sum(msgs.count(v) for vs in sec.values() for v in vs if v)
    unreach = Counter(l.split()[1] for l in git("fsck", "--unreachable", "--no-reflogs").decode().splitlines() if l.startswith("unreachable"))
    print("branch %s beyond %s: %d commits, %d blobs, %.1f MB" % (BRANCH, BASE, len(meta), len(blobs), total / 1e6))
    print("commit identities:", dict(Counter(meta)))
    print("sensitive values in blobs:", {k: hits.get(k, 0) for k in sec})
    print("sensitive values in commit messages:", msg_hits)
    print("unredacted ps rows of other users:", ps_rows, dict(ps_users))
    print("IPv4 addresses by category (not loopback or 192.0.2.x):", dict(ips))
    print("email addresses by domain category:", dict(domains))
    held = [p for _, p in blobs if p.startswith("loop/heldout/") and p != "loop/heldout/BRIEF.md"]
    print("held-out material (files under loop/heldout/ other than BRIEF.md):", len(held))
    print("paths into root's home / the scratchpad:", dict(paths))
    print("unreachable objects (not pushed):", dict(unreach))


if __name__ == "__main__":
    main()
