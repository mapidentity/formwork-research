#!/usr/bin/python3 -I
"""Diagnose inotify availability: limits, visible holders, and live probes per uid
(ISOLATION.md §10.1).

    python3 -I loop/scripts/inotify_diag.py [UID...]      (as root; e.g. the worker's uid)

Prints counts per process (pid, uid, comm) and errno of inotify_init1/inotify_add_watch
as several uids. No settings are changed. No process is signalled."""
import ctypes, os, sys, collections, json

libc = ctypes.CDLL(None, use_errno=True)


def rd(p):
    try:
        return open(p).read().strip()
    except OSError as e:
        return "ERR:%s" % e.strerror


def holders():
    inst = collections.Counter(); watches = collections.Counter(); info = {}
    unreadable = 0
    for pid in os.listdir("/proc"):
        if not pid.isdigit():
            continue
        try:
            fds = os.listdir("/proc/%s/fd" % pid)
        except OSError:
            unreadable += 1
            continue
        for fd in fds:
            try:
                if os.readlink("/proc/%s/fd/%s" % (pid, fd)) != "anon_inode:inotify":
                    continue
                n = sum(1 for l in open("/proc/%s/fdinfo/%s" % (pid, fd)) if l.startswith("inotify wd:"))
            except OSError:
                continue
            inst[pid] += 1; watches[pid] += n
            if pid not in info:
                st = os.stat("/proc/%s" % pid)
                info[pid] = (st.st_uid, rd("/proc/%s/comm" % pid))
    return inst, watches, info, unreadable


def probe():
    """Child: try inotify_init1 and add_watch on /tmp; print errno."""
    fd = libc.inotify_init1(0)
    if fd < 0:
        return {"init": os.strerror(ctypes.get_errno())}
    wd = libc.inotify_add_watch(fd, b"/tmp", 0x100)  # IN_CREATE
    r = {"init": "ok", "add_watch": "ok" if wd >= 0 else os.strerror(ctypes.get_errno())}
    os.close(fd)
    return r


def probe_as(uid):
    r, w = os.pipe()
    pid = os.fork()
    if pid == 0:
        os.close(r)
        try:
            if uid is not None:
                os.setgroups([]); os.setgid(uid); os.setuid(uid)
            out = probe()
        except Exception as e:  # noqa
            out = {"error": str(e)}
        os.write(w, json.dumps(out).encode()); os._exit(0)
    os.close(w)
    data = os.read(r, 4096); os.waitpid(pid, 0)
    return json.loads(data)


if __name__ == "__main__":
    print("limits: init-ns fs.inotify.max_user_watches=%s max_user_instances=%s; this-ns user.max_inotify_watches=%s user.max_inotify_instances=%s"
          % (rd("/proc/sys/fs/inotify/max_user_watches"), rd("/proc/sys/fs/inotify/max_user_instances"),
             rd("/proc/sys/user/max_inotify_watches"), rd("/proc/sys/user/max_inotify_instances")))
    print("uid_map:", " | ".join(rd("/proc/self/uid_map").split("\n")))
    inst, watches, info, unreadable = holders()
    print("visible: processes holding inotify instances=%d, instances=%d, watches=%d, unreadable pids=%d"
          % (len(inst), sum(inst.values()), sum(watches.values()), unreadable))
    for pid, n in watches.most_common(12):
        print("  pid %s uid %s comm %s: instances %d watches %d" % (pid, info[pid][0], info[pid][1], inst[pid], n))
    by_uid = collections.Counter(); by_uid_i = collections.Counter()
    for pid in inst:
        by_uid[info[pid][0]] += watches[pid]; by_uid_i[info[pid][0]] += inst[pid]
    print("by container uid (watches/instances):", {u: (by_uid[u], by_uid_i[u]) for u in by_uid})
    for uid in [None] + [int(a) for a in sys.argv[1:]]:
        print("probe as", "root" if uid is None else uid, probe_as(uid))
