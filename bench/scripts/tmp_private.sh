#!/bin/sh
# Keeps what a sandbox user puts into the shared temporary directories unreadable for the other
# sandbox users. Why: the workers of an experiment run side by side as different users but share
# /tmp (no mount namespaces in this container); agents like the same scratch names
# (/tmp/check.clj, /tmp/dbg.clj), and when the name is taken the next command runs or copies the
# OTHER run's file (found 2026-12-11 16:10: ten runs had hit such a collision, journal). The
# harness removes a worker's files between runs; this loop closes the window in between, within
# about a second of a file's creation. The owner's access is not touched; only top-level entries
# are changed (a directory closed at the top is closed below); symbolic links are not followed.
#
#   sh scripts/tmp_private.sh &        (as root; ends by itself at 21:50)
while [ "$(date +%H%M)" -lt 2150 ]; do
  find /tmp /var/tmp /dev/shm -xdev -mindepth 1 -maxdepth 1 -uid +1000 -uid -1100 \
       \( -type f -o -type d \) -perm /o+rwx -exec chmod o-rwx {} + 2>/dev/null
  sleep 1
done
