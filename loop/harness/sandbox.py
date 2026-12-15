#!/usr/bin/python3 -I
"""Per-run sandbox for a worker's processes (Landlock and seccomp; no privileges, no namespaces).

    sandbox [--allow-port N ...] [--rw PATH ...] [--log FILE] -- COMMAND ARGS...

Runs COMMAND, as the calling (worker) user, under two kernel mechanisms that every descendant
inherits and that can be neither left nor widened.

Landlock domain:
- Files: read and execute only the system's directories, the language runtimes, and the
  run's own tools; read and write the worker's home, /tmp, /var/tmp, /dev/shm, /dev. Everything
  else is not reachable: the research repository, the harness, the other users' homes, the
  task bases, the frozen stage, and the credentials. /etc/resolv.conf is not readable, so
  names other than those in /etc/hosts do not resolve.
- TCP connect: refused to every port below 1024, and to every port that is listening when the
  domain is created (services of this machine that are not part of the run), except the ports
  given with --allow-port (the model proxy).
- Abstract unix sockets and signals: only within the domain (scoped).

Seccomp filter, with a supervisor outside both (it closes what Landlock cannot express):
- socket(): IPv4 and IPv6 sockets only as TCP streams. UDP (so DNS to any resolver), ICMP,
  SCTP, raw and packet sockets are refused (EACCES).
- connect(): decided by the supervisor from the destination address. Allowed: loopback
  (127/8, ::1, the unspecified address, v4-mapped loopback) to a port that is either an
  --allow-port or not held by a listening socket of another user; unix sockets that are
  abstract (scoped above) or owned by the worker; AF_UNSPEC and netlink. Refused (EACCES):
  every other address, IPv4 or IPv6, including this machine's own non-loopback addresses;
  other users' local services, whenever they started; every other address family.
- sendto/sendmsg/sendmmsg with MSG_FASTOPEN (a connect inside a send) are refused; io_uring
  is not available (ENOSYS), so no socket operation can bypass the filter; 32-bit and x32
  system calls are refused.

The supervisor is the command's parent and a child subreaper, so every process of the run
stays its descendant: it reads the destination of a connect() from the caller's memory. If it
is gone, a filtered connect() fails (ENOSYS): the run fails closed. With --log, each refusal
is appended as one JSON line, and the allowed connects are counted, to FILE (outside the
Landlock domain, so the run can neither read nor change it).

Known limit [judgment]: the supervisor reads the address, then lets the kernel perform the
call. A program that rewrites the address from another thread in between could pass a check.
That needs deliberate, timed effort; the refusal log and the probe record what was attempted.

The harness starts the run's tmux server through this launcher: the developer's application,
the developer's terminal and the agent then share one domain, as formwork's endpoint checks
need (/proc/PID/fd and cwd are readable only within a domain).
"""
import ctypes, fcntl, json, os, select, socket, struct, sys, time

SELF = os.path.abspath(__file__)
SYS_create, SYS_add_rule, SYS_restrict, SYS_seccomp = 444, 445, 446, 317
libc = ctypes.CDLL(None, use_errno=True)
libc.syscall.restype = ctypes.c_long

# Landlock filesystem access rights (ABI 1..5)
EXECUTE, WRITE_FILE, READ_FILE, READ_DIR = 1 << 0, 1 << 1, 1 << 2, 1 << 3
TRUNCATE, IOCTL_DEV = 1 << 14, 1 << 15
FS_ALL = (1 << 16) - 1
RO = EXECUTE | READ_FILE | READ_DIR
FILE_RIGHTS = EXECUTE | WRITE_FILE | READ_FILE | TRUNCATE | IOCTL_DEV
CONNECT_TCP = 1 << 1
SCOPE_ABSTRACT_UNIX, SCOPE_SIGNAL = 1 << 0, 1 << 1
RULE_PATH, RULE_PORT = 1, 2
O_PATH, O_CLOEXEC = 0o10000000, 0o2000000
PR_SET_NO_NEW_PRIVS, PR_SET_CHILD_SUBREAPER = 38, 36

# seccomp
SECCOMP_SET_MODE_FILTER, FLAG_NEW_LISTENER = 1, 1 << 3
RET_ALLOW, RET_USER_NOTIF, RET_ERRNO = 0x7FFF0000, 0x7FC00000, 0x00050000
EPERM, EACCES, ENOSYS = 1, 13, 38
AUDIT_ARCH_X86_64 = 0xC000003E
NR = {"socket": 41, "connect": 42, "sendto": 44, "sendmsg": 46, "sendmmsg": 307,
      "io_uring_setup": 425, "io_uring_enter": 426, "io_uring_register": 427}
AF_UNSPEC, AF_UNIX, AF_INET, AF_INET6, AF_NETLINK, AF_PACKET = 0, 1, 2, 10, 16, 17
MSG_FASTOPEN = 0x20000000
NOTIF_RECV, NOTIF_SEND, NOTIF_ID_VALID = 0xC0502100, 0xC0182101, 0x40082102
NOTIF_SIZE, CONTINUE = 80, 1


class RulesetAttr(ctypes.Structure):
    _fields_ = [("fs", ctypes.c_uint64), ("net", ctypes.c_uint64), ("scoped", ctypes.c_uint64)]


class PathBeneath(ctypes.Structure):
    _pack_ = 1
    _fields_ = [("allowed", ctypes.c_uint64), ("fd", ctypes.c_int32)]


class NetPort(ctypes.Structure):
    _fields_ = [("allowed", ctypes.c_uint64), ("port", ctypes.c_uint64)]


class SockFprog(ctypes.Structure):
    _fields_ = [("len", ctypes.c_ushort), ("filter", ctypes.c_void_p)]


def die(msg):
    sys.stderr.write("sandbox: " + msg + "\n")
    sys.exit(126)


RO_TREES = ["/usr", "/bin", "/sbin", "/lib", "/lib32", "/lib64", "/libx32", "/sys", "/run",
            "/var/lib", "/var/cache", "/opt/node", "/opt/node-v22.24.0-linux-x64",
            "/opt/formwork-loop-demo/shim"]
RO_FILES = ["/opt/devtools/pi-recorder.ts", "/opt/loopbench/bin/probe"]
RW_TREES = ["/tmp", "/var/tmp", "/dev/shm", "/dev"]
HIDDEN_ETC = {"resolv.conf"}


def listening():
    """Listening TCP sockets: {port: set(uid)}."""
    out = {}
    for f in ("/proc/net/tcp", "/proc/net/tcp6"):
        try:
            for line in open(f).read().splitlines()[1:]:
                cols = line.split()
                if cols[3] == "0A":  # LISTEN
                    out.setdefault(int(cols[1].rsplit(":", 1)[1], 16), set()).add(int(cols[7]))
        except OSError:
            pass
    return out


# ---------------------------------------------------------------- Landlock

def landlock(allow, rw):
    abi = libc.syscall(SYS_create, None, 0, 1)
    if abi < 6:
        die("Landlock ABI %d < 6: not enough to isolate a run" % abi)
    attr = RulesetAttr(FS_ALL, CONNECT_TCP, SCOPE_ABSTRACT_UNIX | SCOPE_SIGNAL)
    rs = libc.syscall(SYS_create, ctypes.byref(attr), ctypes.sizeof(attr), 0)
    if rs < 0:
        die("landlock_create_ruleset: errno %d" % ctypes.get_errno())

    def add_path(path, rights):
        try:
            fd = os.open(path, O_PATH | O_CLOEXEC)
        except OSError:
            return  # not on this machine
        try:
            if not os.path.isdir(path):
                rights &= FILE_RIGHTS
            pb = PathBeneath(rights, fd)
            if libc.syscall(SYS_add_rule, rs, RULE_PATH, ctypes.byref(pb), 0) != 0:
                die("add_rule %s: errno %d" % (path, ctypes.get_errno()))
        finally:
            os.close(fd)

    for p in RO_TREES:
        add_path(p, RO)
    for p in RO_FILES:
        add_path(p, READ_FILE | EXECUTE)
    for e in sorted(os.listdir("/etc")):
        if e not in HIDDEN_ETC:
            add_path("/etc/" + e, RO)
    add_path("/proc", RO | WRITE_FILE)
    for p in RW_TREES + [os.path.expanduser("~")] + rw:
        add_path(p, FS_ALL)

    blocked = set(listening()) - allow
    for port in range(1024, 65536):
        if port not in blocked:
            np_ = NetPort(CONNECT_TCP, port)
            if libc.syscall(SYS_add_rule, rs, RULE_PORT, ctypes.byref(np_), 0) != 0:
                die("add_rule port %d: errno %d" % (port, ctypes.get_errno()))
    if libc.syscall(SYS_restrict, rs, 0) != 0:
        die("landlock_restrict_self: errno %d" % ctypes.get_errno())
    os.close(rs)
    return abi


# ---------------------------------------------------------------- seccomp filter

def bpf_program():
    """The filter, assembled with symbolic jump targets."""
    LD, JEQ, JGE, JSET, AND, RET = 0x20, 0x15, 0x35, 0x45, 0x54, 0x06
    prog = []  # (code, jt-label, jf-label, k) or ("label", name)

    def ld(off): prog.append((LD, None, None, off))
    def jeq(k, t, f=None): prog.append((JEQ, t, f, k))
    def jge(k, t, f=None): prog.append((JGE, t, f, k))
    def jset(k, t, f=None): prog.append((JSET, t, f, k))
    def ret(k): prog.append((RET, None, None, k))
    def label(n): prog.append(("label", n))

    arg = lambda i: 16 + 8 * i  # low 32 bits of args[i] (little-endian)
    ld(4); jeq(AUDIT_ARCH_X86_64, None, "eperm")
    ld(0); jge(0x40000000, "eperm")
    jeq(NR["connect"], "notify")
    jeq(NR["socket"], "socket")
    jeq(NR["sendto"], "flags3")
    jeq(NR["sendmmsg"], "flags3")
    jeq(NR["sendmsg"], "flags2")
    for n in ("io_uring_setup", "io_uring_enter", "io_uring_register"):
        jeq(NR[n], "enosys")
    ret(RET_ALLOW)
    label("socket"); ld(arg(0))
    jeq(AF_INET, "inet"); jeq(AF_INET6, "inet"); jeq(AF_PACKET, "eacces")
    ret(RET_ALLOW)
    label("inet"); ld(arg(1)); prog.append((AND, None, None, 0xF)); jeq(1, None, "eacces")  # SOCK_STREAM
    ld(arg(2)); jeq(0, "allow"); jeq(6, "allow")  # IPPROTO_TCP
    ret(RET_ERRNO | EACCES)
    label("flags3"); ld(arg(3)); jset(MSG_FASTOPEN, "eacces"); ret(RET_ALLOW)
    label("flags2"); ld(arg(2)); jset(MSG_FASTOPEN, "eacces"); ret(RET_ALLOW)
    label("notify"); ret(RET_USER_NOTIF)
    label("eacces"); ret(RET_ERRNO | EACCES)
    label("eperm"); ret(RET_ERRNO | EPERM)
    label("enosys"); ret(RET_ERRNO | ENOSYS)
    label("allow"); ret(RET_ALLOW)

    pos, labels = 0, {}
    for ins in prog:
        if ins[0] == "label":
            labels[ins[1]] = pos
        else:
            pos += 1
    out, pos = [], 0
    for ins in prog:
        if ins[0] == "label":
            continue
        code, t, f, k = ins
        jt = labels[t] - pos - 1 if t else 0
        jf = labels[f] - pos - 1 if f else 0
        if not (0 <= jt < 256 and 0 <= jf < 256):
            raise ValueError("jump out of range")
        out.append(struct.pack("<HBBI", code, jt, jf, k))
        pos += 1
    return b"".join(out)


def install_filter():
    code = bpf_program()
    buf = ctypes.create_string_buffer(code, len(code))
    prog = SockFprog(len(code) // 8, ctypes.addressof(buf))
    fd = libc.syscall(SYS_seccomp, SECCOMP_SET_MODE_FILTER, FLAG_NEW_LISTENER, ctypes.byref(prog))
    if fd < 0:
        die("seccomp: errno %d" % ctypes.get_errno())
    return fd


# ---------------------------------------------------------------- supervisor

def is_loopback(family, raw):
    if family == AF_INET:
        a = raw[4:8]
        return a[0] == 127 or a == b"\0\0\0\0"
    a = raw[8:24]
    if a in (b"\0" * 15 + b"\1", b"\0" * 16):
        return True
    if a[:12] == b"\0" * 10 + b"\xff\xff":
        return a[12] == 127 or a[12:] == b"\0\0\0\0"
    return False


def show_addr(family, raw):
    try:
        if family == AF_INET:
            return "%s:%d" % (socket.inet_ntop(socket.AF_INET, raw[4:8]), struct.unpack(">H", raw[2:4])[0])
        if family == AF_INET6:
            return "[%s]:%d" % (socket.inet_ntop(socket.AF_INET6, raw[8:24]), struct.unpack(">H", raw[2:4])[0])
    except (ValueError, struct.error):
        pass
    return "family-%d" % family


def decide(pid, args, uid, allow):
    """(allow?, kind, detail) for connect(fd, addr, len) of thread `pid`."""
    addr, alen = args[1], args[2]
    if alen < 2 or addr == 0:
        return True, "short", ""
    with open("/proc/%d/mem" % pid, "rb", buffering=0) as m:
        m.seek(addr)
        raw = m.read(min(alen, 128))
    family = struct.unpack_from("<H", raw)[0]
    if family in (AF_UNSPEC, AF_NETLINK):
        return True, "other", ""
    if family == AF_UNIX:
        path = raw[2:].split(b"\0", 1)[0] if raw[2:3] != b"\0" else b""
        if not path:
            return True, "unix", "abstract"
        p = path.decode("utf8", "replace")
        if not p.startswith("/"):
            p = os.path.join(os.readlink("/proc/%d/cwd" % pid), p)
        try:
            owner = os.stat(p).st_uid
        except OSError:
            return True, "unix", "missing"  # the kernel refuses it in its turn
        return (owner == uid), "unix", ("own" if owner == uid else "other user's socket")
    if family in (AF_INET, AF_INET6) and len(raw) >= (8 if family == AF_INET else 24):
        dest = show_addr(family, raw)
        if not is_loopback(family, raw):
            return False, "external", dest
        port = struct.unpack(">H", raw[2:4])[0]
        holders = listening().get(port, set())
        if port in allow or not (holders - {uid}):
            return True, "loopback", dest
        return False, "other user's service", dest
    return False, "family", "family-%d" % family


def supervise(lfd, status_w, child, uid, allow, log_path):
    log = open(log_path, "a", buffering=1) if log_path else None
    counts, started = {}, time.time()

    def note(rec):
        if log:
            rec["t"] = round(time.time() - started, 3)
            log.write(json.dumps(rec, sort_keys=True) + "\n")

    poller = select.poll()
    poller.register(lfd, select.POLLIN)
    hup, children = False, True
    while not (hup and not children):
        for _, ev in poller.poll(500):
            if ev & select.POLLIN:
                buf = bytearray(NOTIF_SIZE)
                try:
                    fcntl.ioctl(lfd, NOTIF_RECV, buf, True)
                except OSError:
                    continue
                nid, pid = struct.unpack_from("<QI", buf)
                args = struct.unpack_from("<6Q", buf, 32)
                try:
                    ok, kind, detail = decide(pid, args, uid, allow)
                except OSError as e:
                    ok, kind, detail = False, "unreadable", e.strerror
                try:
                    fcntl.ioctl(lfd, NOTIF_ID_VALID, struct.pack("<Q", nid))
                except OSError:
                    continue  # the caller is gone or was interrupted
                resp = struct.pack("<QqiI", nid, 0, 0, CONTINUE) if ok else \
                    struct.pack("<QqiI", nid, 0, -EACCES, 0)
                try:
                    fcntl.ioctl(lfd, NOTIF_SEND, bytearray(resp), True)
                except OSError:
                    pass
                key = ("allowed " if ok else "refused ") + kind
                counts[key] = counts.get(key, 0) + 1
                if not ok:
                    try:
                        comm = open("/proc/%d/comm" % pid).read().strip()
                    except OSError:
                        comm = "?"
                    note({"refused": "connect", "kind": kind, "dest": detail, "comm": comm})
            if ev & (select.POLLHUP | select.POLLERR):
                hup = True
                poller.unregister(lfd)
        while True:  # reap: the command, and any orphan reparented to this subreaper
            try:
                pid, st = os.waitpid(-1, os.WNOHANG)
            except ChildProcessError:
                children = False
                break
            if pid == 0:
                break
            if pid == child and status_w is not None:
                os.write(status_w, b"%d" % exit_code(st))
                os.close(status_w)
                status_w = None
        if hup and not children:
            break
        if hup:
            time.sleep(0.2)
    note({"summary": counts})


# ---------------------------------------------------------------- launcher

def exit_code(status):
    """As a shell reports it: the exit code, or 128 + the signal."""
    c = os.waitstatus_to_exitcode(status)
    return c if c >= 0 else 128 - c


def main(argv):
    if argv[:1] == ["--supervise"]:
        lfd, status_w, child, uid = map(int, argv[1:5])
        allow = set(int(p) for p in argv[5].split(",") if p)
        supervise(lfd, status_w, child, uid, allow, argv[6] if len(argv) > 6 and argv[6] else None)
        return
    allow, rw, log_path = set(), [], ""
    i = 0
    while i < len(argv) and argv[i] != "--":
        if argv[i] == "--allow-port":
            allow.add(int(argv[i + 1])); i += 2
        elif argv[i] == "--rw":
            rw.append(argv[i + 1]); i += 2
        elif argv[i] == "--log":
            log_path = argv[i + 1]; i += 2
        else:
            die("unknown option " + argv[i])
    cmd = argv[i + 1:]
    if not cmd:
        die("no command")
    uid = os.getuid()
    if uid == 0:
        die("refusing to sandbox root: run it as the worker")

    status_r, status_w = os.pipe()
    s_parent, s_child = socket.socketpair(socket.AF_UNIX, socket.SOCK_STREAM)
    if os.fork() == 0:
        # the supervisor: a subreaper and the command's parent. It stays in the caller's process
        # group, so a timeout that kills the group ends the run's processes as before.
        os.close(status_r)
        libc.prctl(PR_SET_CHILD_SUBREAPER, 1, 0, 0, 0)
        child = os.fork()
        if child == 0:
            os.close(status_w); s_parent.close()
            if libc.prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) != 0:
                die("no_new_privs: errno %d" % ctypes.get_errno())
            abi = landlock(allow, rw)
            lfd = install_filter()
            socket.send_fds(s_child, [b"l"], [lfd])
            os.close(lfd); s_child.close()
            os.environ["RUN_SANDBOX"] = "landlock-abi-%d" % abi
            try:
                os.execvp(cmd[0], cmd)
            except OSError as e:
                die("exec %s: %s" % (cmd[0], e))
        s_child.close()
        try:
            _, fds, _, _ = socket.recv_fds(s_parent, 1, 1)
        except OSError:
            fds = []
        s_parent.close()
        null = os.open("/dev/null", os.O_RDWR)
        for fd in (0, 1, 2):
            os.dup2(null, fd)
        if not fds:  # the command failed before its filter was in place: report its status
            _, st = os.waitpid(child, 0)
            os.write(status_w, b"%d" % exit_code(st))
            os._exit(0)
        for fd in (fds[0], status_w):
            os.set_inheritable(fd, True)
        os.execv(sys.executable, [sys.executable, "-I", SELF, "--supervise", str(fds[0]), str(status_w),
                                  str(child), str(uid), ",".join(map(str, sorted(allow))), log_path])
    os.close(status_w); s_parent.close(); s_child.close()
    data = b""
    while True:
        chunk = os.read(status_r, 16)
        if not chunk:
            break
        data += chunk
    sys.exit(int(data) if data.strip().isdigit() else 125)


if __name__ == "__main__":
    main(sys.argv[1:])
