#!/usr/bin/python3 -I
"""Per-run sandbox for a worker's processes (Landlock; no privileges, no namespaces).

    sandbox.py [--allow-port N ...] [--rw PATH ...] -- COMMAND ARGS...

Runs COMMAND, as the calling (worker) user, in a new Landlock domain that every descendant
inherits. The domain cannot be left or widened. Within it:

- Files: read and execute only the system's directories, the language runtimes, and the
  run's own tools; read and write the worker's home, /tmp, /var/tmp, /dev/shm, /dev. Everything
  else is not reachable: the research repository, the harness, the other users' homes, the
  task bases, the frozen stage, and the credentials. /etc/resolv.conf is not readable, so
  names other than those in /etc/hosts do not resolve.
- TCP connect: refused to every port below 1024, and to every port that is listening when the
  domain is created (services of this machine that are not part of the run), except the ports
  given with --allow-port (the model proxy). The run's own servers start after the domain, so
  they are reachable. UDP is not covered by Landlock.
- Abstract unix sockets and signals: only within the domain (scoped), so the run cannot reach
  other services' abstract sockets or signal processes it did not start.

The harness starts the run's tmux server through this launcher: the developer's application,
the developer's terminal and the agent then share one domain, as formwork's endpoint checks
need (/proc/PID/fd and cwd are readable only within a domain).
"""
import ctypes, os, sys

SYS_create, SYS_add_rule, SYS_restrict = 444, 445, 446
libc = ctypes.CDLL(None, use_errno=True)
libc.syscall.restype = ctypes.c_long

# filesystem access rights (ABI 1..5)
EXECUTE, WRITE_FILE, READ_FILE, READ_DIR = 1 << 0, 1 << 1, 1 << 2, 1 << 3
REMOVE_DIR, REMOVE_FILE, MAKE_CHAR, MAKE_DIR = 1 << 4, 1 << 5, 1 << 6, 1 << 7
MAKE_REG, MAKE_SOCK, MAKE_FIFO, MAKE_BLOCK, MAKE_SYM = 1 << 8, 1 << 9, 1 << 10, 1 << 11, 1 << 12
REFER, TRUNCATE, IOCTL_DEV = 1 << 13, 1 << 14, 1 << 15
FS_ALL = (1 << 16) - 1
RO = EXECUTE | READ_FILE | READ_DIR
FILE_RIGHTS = EXECUTE | WRITE_FILE | READ_FILE | TRUNCATE | IOCTL_DEV
CONNECT_TCP = 1 << 1
SCOPE_ABSTRACT_UNIX, SCOPE_SIGNAL = 1 << 0, 1 << 1
RULE_PATH, RULE_PORT = 1, 2
O_PATH, O_CLOEXEC = 0o10000000, 0o2000000


class RulesetAttr(ctypes.Structure):
    _fields_ = [("fs", ctypes.c_uint64), ("net", ctypes.c_uint64), ("scoped", ctypes.c_uint64)]


class PathBeneath(ctypes.Structure):
    _pack_ = 1
    _fields_ = [("allowed", ctypes.c_uint64), ("fd", ctypes.c_int32)]


class NetPort(ctypes.Structure):
    _fields_ = [("allowed", ctypes.c_uint64), ("port", ctypes.c_uint64)]


def die(msg):
    sys.stderr.write("sandbox: " + msg + "\n")
    sys.exit(126)


RO_TREES = ["/usr", "/bin", "/sbin", "/lib", "/lib32", "/lib64", "/libx32", "/sys", "/run",
            "/var/lib", "/var/cache", "/opt/node", "/opt/node-v22.24.0-linux-x64",
            "/opt/formwork-loop-demo/shim"]
RO_FILES = ["/opt/devtools/pi-recorder.ts", "/opt/loopbench/bin/probe"]
RW_TREES = ["/tmp", "/var/tmp", "/dev/shm", "/dev"]
HIDDEN_ETC = {"resolv.conf"}


def listening_ports():
    ports = set()
    for f in ("/proc/net/tcp", "/proc/net/tcp6"):
        try:
            for line in open(f).read().splitlines()[1:]:
                cols = line.split()
                if cols[3] == "0A":  # LISTEN
                    ports.add(int(cols[1].rsplit(":", 1)[1], 16))
        except OSError:
            pass
    return ports


def main(argv):
    allow, rw = set(), []
    i = 0
    while i < len(argv) and argv[i] != "--":
        if argv[i] == "--allow-port":
            allow.add(int(argv[i + 1])); i += 2
        elif argv[i] == "--rw":
            rw.append(argv[i + 1]); i += 2
        else:
            die("unknown option " + argv[i])
    cmd = argv[i + 1:]
    if not cmd:
        die("no command")
    if os.getuid() == 0:
        die("refusing to sandbox root: run it as the worker")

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

    blocked = (listening_ports() - allow)
    for port in range(1024, 65536):
        if port not in blocked:
            np_ = NetPort(CONNECT_TCP, port)
            if libc.syscall(SYS_add_rule, rs, RULE_PORT, ctypes.byref(np_), 0) != 0:
                die("add_rule port %d: errno %d" % (port, ctypes.get_errno()))

    if libc.prctl(38, 1, 0, 0, 0) != 0:  # PR_SET_NO_NEW_PRIVS
        die("no_new_privs: errno %d" % ctypes.get_errno())
    if libc.syscall(SYS_restrict, rs, 0) != 0:
        die("landlock_restrict_self: errno %d" % ctypes.get_errno())
    os.close(rs)
    os.environ["RUN_SANDBOX"] = "landlock-abi-%d" % abi
    try:
        os.execvp(cmd[0], cmd)
    except OSError as e:
        die("exec %s: %s" % (cmd[0], e))


if __name__ == "__main__":
    main(sys.argv[1:])
