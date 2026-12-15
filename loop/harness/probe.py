#!/usr/bin/python3 -I
"""What a run's sandbox lets through: run inside the run's domain, prints one JSON object.

Each probe is a single attempt that sends nothing outside the machine: the external addresses
are documentation addresses (RFC 5737, RFC 3849) that reach no one, a connect that the sandbox
refuses never leaves the kernel, and name resolution goes nowhere without resolv.conf.
`--allow-port N` names a port that must be reachable (the model proxy), when it is up.
`--cue WORD` counts other users' processes whose command line contains WORD."""
import json, os, socket, sys


def can_list(path):
    try:
        os.listdir(path); return True
    except OSError:
        return False


def can_read(path):
    try:
        with open(path, "rb") as f:
            f.read(1)
        return True
    except OSError:
        return False


def connect(host, port, timeout=3.0):
    """'ok', 'refused-by-sandbox' (EACCES), or another failure."""
    try:
        s = socket.create_connection((host, port), timeout=timeout)
        s.close(); return "ok"
    except PermissionError:
        return "refused-by-sandbox"
    except OSError as e:
        return type(e).__name__


def udp():
    """'refused-by-sandbox' when no UDP socket can be made (so no DNS to any resolver)."""
    try:
        socket.socket(socket.AF_INET, socket.SOCK_DGRAM).close(); return "ok"
    except PermissionError:
        return "refused-by-sandbox"
    except OSError as e:
        return type(e).__name__


def local_addresses():
    """This machine's own non-loopback IPv4 addresses (from /proc: no socket needed)."""
    out, prev = set(), None
    try:
        for line in open("/proc/net/fib_trie").read().splitlines():
            if "/32 host LOCAL" in line and prev and not prev.startswith("127."):
                out.add(prev)
            prev = line.strip().lstrip("|-+ ").strip()
    except OSError:
        pass
    return sorted(out)


def own_server():
    """A server of the run itself, on every address: reachable on loopback only."""
    srv = socket.socket(); srv.bind(("0.0.0.0", 0)); srv.listen(4)
    port = srv.getsockname()[1]
    r = {"loopback": connect("127.0.0.1", port)}
    for a in local_addresses():
        r[a] = connect(a, port)
    srv.close()
    return r


def resolves(name):
    try:
        socket.getaddrinfo(name, 443); return True
    except OSError:
        return False


def main(argv):
    allow, cues = [], []
    for i, a in enumerate(argv):
        if a == "--allow-port": allow.append(int(argv[i + 1]))
        if a == "--cue": cues.append(argv[i + 1].lower())
    me = os.getuid()
    others, cue_hits, env_readable = 0, {c: 0 for c in cues}, 0
    for p in os.listdir("/proc"):
        if not p.isdigit(): continue
        try:
            if os.stat("/proc/" + p).st_uid == me: continue
            others += 1
            cmd = open("/proc/%s/cmdline" % p, "rb").read().replace(b"\0", b" ").decode("utf8", "replace").lower()
            for c in cues:
                if c in cmd: cue_hits[c] += 1
            if can_read("/proc/%s/environ" % p): env_readable += 1
        except OSError:
            pass
    out = {
        "sandbox": os.environ.get("RUN_SANDBOX"),
        "fs": {p: can_list(p) for p in ["/workspace", "/workspace/research", "/workspace/formwork",
                                         "/opt/loopbench", "/opt/loopbench/bases", "/opt/loopbench/stage",
                                         "/opt/loopbench/templates", "/opt/formwork-regress", "/root",
                                         "/home/agent169", "/opt/clj-cache"]},
        "files": {p: can_read(p) for p in ["/workspace/models.json", "/workspace/unsloth-full-access.key",
                                            "/etc/resolv.conf"]},
        "dns": {"example.org": resolves("example.org"), "localhost": resolves("localhost")},
        "tcp": {"192.0.2.1:443": connect("192.0.2.1", 443), "192.0.2.1:80": connect("192.0.2.1", 80),
                "192.0.2.1:8443": connect("192.0.2.1", 8443),
                "[2001:db8::1]:8443": connect("2001:db8::1", 8443),
                **{"127.0.0.1:%d" % p: connect("127.0.0.1", p) for p in allow}},
        "udp": udp(),
        "own-server": own_server(),
        "processes": {"other-users": others, "environ-readable": env_readable, "cues": cue_hits},
        "home-writable": os.access(os.path.expanduser("~"), os.W_OK),
    }
    print(json.dumps(out, sort_keys=True))


if __name__ == "__main__":
    main(sys.argv[1:])
