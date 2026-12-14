#!/usr/bin/python3 -I
"""Redact machine-specific and third-party material from result files (PUBLICATION.md §2).

    python3 -I loop/scripts/redact_results.py [--dry-run] DIR...      (as root)

What it replaces, and with what:
  - rows of `ps aux` / `ps -ef` output that belong to users other than the two workers:
    the command becomes "[another user's process: redacted]" (user, pid and times stay);
  - the experimenter's scratch and shell-snapshot paths: "<experimenter-scratch>",
    "<experimenter-shell>";
  - this container's own network addresses (read from /proc, never printed):
    "<container-address>";
  - the substrates' licence holder's name (read from the licence files, never printed):
    "<author>";
  - other paths under /tmp/claude-* (the experimenter's working files, e.g. a shell's cwd
    file an agent saw in a process listing): "<experimenter-scratch>";
  - email addresses at public domains (a substrate's contact address that agents' tools
    printed): "<contact-address>". Example and test domains (.lan, .test, example.com …) stay.

What it never changes: tool-call arguments (the keys "args" and "arguments"), so the agents'
commands stay exactly as they were sent; and lines of blinded transcripts that show a command
("$ ..."). A redaction inside an agent's command would change what the measures count. That
happened once in the pilot, with a looser pattern, and was caught because a run's measures
changed (JOURNAL.md, 2026-12-14).

JSON lines stay valid JSON. It prints counts only. Check afterwards that the measures are
unchanged: `bb -m loopbench.analyze EXP` before and after, and compare runs.csv.

This is the procedure from the pilot (redaction of 294 rows before the first commit of the
results), extended by the address and name rules after the publication audit, and by the
/tmp/claude-* and contact-address rules after the second audit (PUBLICATION.md §2).
"""
import glob, json, os, re, socket, struct, sys

WORKERS = ("agent160", "agent169")
AUX = re.compile(r'(?m)^([ \t]*)(\S+)([ \t]+\d+[ \t]+\d+\.\d+[ \t]+\d+\.\d+[ \t]+\d+[ \t]+\d+[ \t]+\S+[ \t]+\S+[ \t]+\S+[ \t]+\d+:\d+[ \t]+)(.+)$')
EF = re.compile(r'(?m)^([ \t]*)(\S+)([ \t]+\d+[ \t]+\d+[ \t]+\d+[ \t]+\S+[ \t]+\S+[ \t]+\d+:\d+:\d+[ \t]+)(.+)$')
MARK = "[another user's process: redacted]"


def own_addresses():
    """This container's IPv4 addresses (not loopback), from the kernel's routing table."""
    out = set()
    try:
        lines = open("/proc/net/fib_trie").read().splitlines()
        for i, l in enumerate(lines):
            if "/32 host LOCAL" in l and i > 0:
                a = lines[i - 1].split()[-1]
                if not a.startswith("127."):
                    out.add(a)
    except OSError:
        pass
    return sorted(out)


def licence_names():
    names = set()
    for lic in ["/opt/loopbench/bases/conj-2026/LICENSE", "/opt/loopbench/bases/parens-to-production/LICENSE"]:
        try:
            m = re.search(r"Copyright \(c\) \d{4}(?:-\d{4})? (.+)", open(lic).read())
            if m:
                names.add(m.group(1).strip())
        except OSError:
            pass
    return sorted(names)


SUBS = [(re.compile(r'/tmp/claude-0/s/\d+/scratchpad'), '<experimenter-scratch>'),
        (re.compile(r'/tmp/claude-0/[\w./-]+'), '<experimenter-scratch>'),
        (re.compile(r'/root/\.claude/shell-snapshots/[\w.-]+'), '<experimenter-shell>'),
        (re.compile(r'/tmp/claude-[\w.-]+(?:/[\w./-]*)?'), '<experimenter-scratch>'),
        (re.compile(r'(?<![\w.%+-])[A-Za-z0-9._%+-]+@(?![A-Za-z0-9.-]*\b(?:example\.(?:com|org|net)|localhost)\b)'
                    r'[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.(?:com|net|org|me|io|dev|nl|de|uk|eu|app|co|ai|info|biz)\b'),
         '<contact-address>')]
SUBS += [(re.compile(r'(?<![\d.])' + re.escape(a) + r'(?![\d.])'), '<container-address>') for a in own_addresses()]
SUBS += [(re.compile(re.escape(n)), '<author>') for n in licence_names()]


def workerish(u):
    return u in ("USER", "UID") or any(w == u or w.endswith(u) for w in WORKERS)


def fix(s):
    n = 0

    def sub(m):
        nonlocal n
        if workerish(m.group(2)):
            return m.group(0)
        if m.group(4).startswith(MARK):
            return m.group(0)
        n += 1
        return m.group(1) + m.group(2) + m.group(3) + MARK
    s = AUX.sub(sub, s)
    s = EF.sub(sub, s)
    for r, rep in SUBS:
        s, k = r.subn(rep, s)
        n += k
    return s, n


def walk(x, skip=False):
    if isinstance(x, str):
        return (x, 0) if skip else fix(x)
    if isinstance(x, list):
        out, t = [], 0
        for v in x:
            v2, k = walk(v, skip); out.append(v2); t += k
        return out, t
    if isinstance(x, dict):
        out, t = {}, 0
        for k0, v in x.items():
            v2, k = walk(v, skip or k0 in ("args", "arguments")); out[k0] = v2; t += k
        return out, t
    return x, 0


def main(argv):
    dry = "--dry-run" in argv
    roots = [a for a in argv if a != "--dry-run"]
    total = files = bad = 0
    for root in roots:
        for p in sorted(glob.glob(root + '/**/*', recursive=True)):
            if not os.path.isfile(p):
                continue
            try:
                text = open(p, encoding='utf-8').read()
            except Exception:
                continue
            if p.endswith('.jsonl'):
                lines = text.split('\n'); ch = 0
                for i, l in enumerate(lines):
                    if not l.strip():
                        continue
                    try:
                        o = json.loads(l)
                    except Exception:
                        bad += 1
                        continue
                    o2, k = walk(o)
                    if k:
                        lines[i] = json.dumps(o2, ensure_ascii=False, separators=(',', ':')); ch += k
                new, k = '\n'.join(lines), ch
            elif p.endswith('.md') and '/blind/' in p:
                out, k = [], 0
                for l in text.split('\n'):
                    if l.lstrip().startswith('$ '):
                        out.append(l); continue
                    l2, kk = fix(l); out.append(l2); k += kk
                new = '\n'.join(out)
            else:
                new, k = fix(text)
            if k:
                total += k; files += 1
                if not dry:
                    open(p, 'w', encoding='utf-8').write(new)
    print(("would redact" if dry else "redactions:"), total, "in", files, "files;",
          "unparsable JSON lines left alone:", bad)


if __name__ == "__main__":
    main(sys.argv[1:])
