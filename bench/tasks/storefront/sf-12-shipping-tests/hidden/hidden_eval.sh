#!/usr/bin/env bash
# Mutation-based evaluation of test/shop/shipping_test.clj (namespace shop.shipping-test).
#
#   1. The suite has to pass against the pristine shop.shipping. (The hidden overlay has already
#      put the pristine src/ and resources/ back, so the code under test cannot have been changed.)
#      It has to contain at least MIN_ASSERTIONS assertions.
#   2. Each mutant in hidden_mutants/ replaces src/shop/shipping.clj in turn. A mutant is killed
#      when the suite no longer passes against it (failures, errors, a crash or a timeout).
#   3. The task is solved when at least MIN_KILL_PERCENT percent of the mutants are killed.
#
# The harness decides pass/fail from the exit code together with the last clojure.test-style
# summary in the output. The output of the individual runs therefore goes to log files and this
# script prints the only summary, as its last two lines:
#
#   pass:  "Ran <mutants killed> tests containing <assertions of the suite> assertions."
#          "0 failures, 0 errors."                                              exit 0
#   fail:  the same two lines with a non-zero number of failures                exit 1
#          (the surviving mutants, plus one when the suite has too few assertions; when the
#          suite does not even pass against the pristine implementation: all mutants, 1 error)
set -u
cd "$(dirname "$0")" || exit 2

MIN_ASSERTIONS=15
MIN_KILL_PERCENT=80
PRISTINE_TIMEOUT=60       # seconds for the run against the pristine implementation
BUDGET=520                # seconds for the whole evaluation (the harness allows 600)
TARGET=src/shop/shipping.clj
MUTANTS_DIR=hidden_mutants
WORK=$(mktemp -d)
cp "$TARGET" "$WORK/pristine.clj"
trap 'cp "$WORK/pristine.clj" "$TARGET"; rm -rf "$WORK"' EXIT

started=$(date +%s)
elapsed() { echo $(( $(date +%s) - started )); }

# run_suite <log file> <timeout in seconds>: exit status of the test run (124/137 on a timeout)
run_suite() {
  timeout --signal=TERM --kill-after=5 "$2" \
    clojure -J-Xmx1g -J-XX:TieredStopAtLevel=1 -M:test -n shop.shipping-test >"$1" 2>&1
}

# describe <summary>: the four numbers of a summary with their names
describe() {
  local tests assertions failures errors
  read -r tests assertions failures errors <<<"$1"
  echo "tests=$tests assertions=$assertions failures=$failures errors=$errors"
}

# summary <log file>: "<tests> <assertions> <failures> <errors>" of the last clojure.test summary
# in the log, or nothing when there is none.
summary() {
  local ran counts
  ran=$(grep -E '^Ran [0-9]+ tests containing [0-9]+ assertions\.' "$1" | tail -n 1)
  counts=$(grep -E '^[0-9]+ failures, [0-9]+ errors\.' "$1" | tail -n 1)
  [ -n "$ran" ] && [ -n "$counts" ] || return 0
  echo "$(echo "$ran" | sed -E 's/^Ran ([0-9]+) tests containing ([0-9]+) assertions\..*/\1 \2/')" \
       "$(echo "$counts" | sed -E 's/^([0-9]+) failures, ([0-9]+) errors\..*/\1 \2/')"
}

# passed <exit status> <summary>: true when a run counts as a passing test run
passed() {
  local status=$1 tests failures errors
  read -r tests _ failures errors <<<"${2:-0 0 1 1}"
  [ "$status" -eq 0 ] && [ "$tests" -gt 0 ] && [ "$failures" -eq 0 ] && [ "$errors" -eq 0 ]
}

finish() {  # finish <killed> <assertions> <failures> <errors>
  echo
  echo "Ran $1 tests containing $2 assertions."
  echo "$3 failures, $4 errors."
  if [ "$3" -eq 0 ] && [ "$4" -eq 0 ] && [ "$1" -gt 0 ]; then exit 0; else exit 1; fi
}

shopt -s nullglob
mutants=("$MUTANTS_DIR"/*.clj)
shopt -u nullglob
total=${#mutants[@]}
if [ "$total" -eq 0 ]; then
  echo "evaluation error: no mutants in $MUTANTS_DIR"
  finish 0 0 1 1
fi
echo "== shop.shipping-test against the pristine implementation"
t0=$(date +%s)
run_suite "$WORK/pristine.log" "$PRISTINE_TIMEOUT"
status=$?
pristine_seconds=$(( $(date +%s) - t0 ))
pristine_summary=$(summary "$WORK/pristine.log")
read -r tests assertions failures errors <<<"${pristine_summary:-0 0 0 0}"
echo "exit $status after ${pristine_seconds}s; $(describe "${pristine_summary:-0 0 0 0}")"

if ! passed "$status" "$pristine_summary"; then
  echo "NOT ACCEPTED: the suite does not pass against the pristine implementation. End of its output:"
  tail -n 40 "$WORK/pristine.log" | sed -e 's/^Ran \([0-9]\)/| Ran \1/' -e 's/^\([0-9][0-9]* failures\)/| \1/'
  finish 0 "$assertions" "$total" 1
fi

# A mutant may send the suite into a loop; do not wait much longer than the suite normally takes.
# (Always longer than the pristine run took, so a suite that is merely slow gains nothing.)
mutant_timeout=$(( 3 * pristine_seconds + 20 ))
[ "$mutant_timeout" -gt 90 ] && mutant_timeout=90

echo "== $total mutants (timeout ${mutant_timeout}s each)"
killed=0
survived=0
for mutant in "${mutants[@]}"; do
  name=$(basename "$mutant" .clj)
  if [ "$(( $(elapsed) + mutant_timeout ))" -gt "$BUDGET" ]; then
    echo "not run   $name (out of time)"
    survived=$(( survived + 1 ))
    continue
  fi
  cp "$mutant" "$TARGET"
  run_suite "$WORK/$name.log" "$mutant_timeout"
  status=$?
  mutant_summary=$(summary "$WORK/$name.log")
  if passed "$status" "$mutant_summary"; then
    survived=$(( survived + 1 ))
    echo "SURVIVED  $name"
  else
    killed=$(( killed + 1 ))
    if [ -n "$mutant_summary" ]; then
      echo "killed    $name (exit $status; $(describe "$mutant_summary"))"
    else
      echo "killed    $name (exit $status; no test summary)"
    fi
  fi
done
cp "$WORK/pristine.clj" "$TARGET"

echo "== $killed of $total mutants killed in $(elapsed)s; needed: ${MIN_KILL_PERCENT}%, and at least $MIN_ASSERTIONS assertions"
failures=0
if [ $(( killed * 100 )) -lt $(( MIN_KILL_PERCENT * total )) ]; then
  echo "NOT ACCEPTED: too many mutants survive"
  failures=$survived
fi
if [ "$assertions" -lt "$MIN_ASSERTIONS" ]; then
  echo "NOT ACCEPTED: only $assertions assertions"
  failures=$(( failures + 1 ))
fi
finish "$killed" "$assertions" "$failures" 0
