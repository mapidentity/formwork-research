#!/bin/bash
# patch_from.sh FROM_DIR EDIT_SCRIPT OUT_PATCH
# Copies FROM_DIR to a scratch git repository, runs EDIT_SCRIPT (bash) in it, and writes the
# change as a patch with paths relative to the project root (for `git apply`). Prints the
# scratch directory, so that a later patch can start from the edited state.
set -euo pipefail
from=$1; edit=$2; out=$3
# TMPDIR moves the scratch copy (held-out authors: their private work directory, not /tmp)
scratch=$(mktemp -d "${TMPDIR:-/tmp}/loopbench-patch.XXXXXX")
rsync -a --exclude .git --exclude .cpcache --exclude .nrepl-port "$from/" "$scratch/"
cd "$scratch"
git init -q && git add -A && git -c user.name=x -c user.email=x@localhost commit -q -m base
bash -euo pipefail -c "$edit"
git add -A && git diff --cached > "$out"
[ -s "$out" ] || { echo "no change" >&2; exit 1; }
echo "$scratch"
