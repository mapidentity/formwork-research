#!/usr/bin/python3 -I
"""Can a user add N inotify watches now? (ISOLATION.md §10.2's acceptance criterion.)

    python3 -I loop/scripts/watch_check.py USER [N]     # as root; default N = 2000

Forks, drops to USER, makes N empty directories in a private temporary directory, adds one
watch to each, and reports how many succeeded and the first error. Everything it made is
removed, and the watches end with the process. It changes no setting."""
import ctypes, os, pwd, shutil, sys, tempfile

IN_CREATE = 0x100


def probe(n):
    libc = ctypes.CDLL(None, use_errno=True)
    fd = libc.inotify_init1(0)
    if fd < 0:
        return 0, "inotify_init1: " + os.strerror(ctypes.get_errno())
    base = tempfile.mkdtemp(prefix="watch-check-")
    ok, err = 0, ""
    try:
        for i in range(n):
            d = os.path.join(base, str(i))
            os.mkdir(d)
            if libc.inotify_add_watch(fd, d.encode(), IN_CREATE) < 0:
                err = "inotify_add_watch: " + os.strerror(ctypes.get_errno())
                break
            ok += 1
    finally:
        os.close(fd)
        shutil.rmtree(base, ignore_errors=True)
    return ok, err


def main(user, n=2000):
    n = int(n)
    pw = pwd.getpwnam(user)
    r, w = os.pipe()
    pid = os.fork()
    if pid == 0:
        os.close(r)
        os.setgroups([]); os.setgid(pw.pw_gid); os.setuid(pw.pw_uid)
        ok, err = probe(n)
        os.write(w, ("%d\t%s" % (ok, err)).encode())
        os._exit(0)
    os.close(w)
    ok, err = os.read(r, 4096).decode().split("\t", 1)
    os.waitpid(pid, 0)
    print("%s: %s of %d watches added%s" % (user, ok, n, (" (" + err + ")") if err else ""))
    sys.exit(0 if int(ok) == n else 1)


if __name__ == "__main__":
    main(*sys.argv[1:])
