#!/bin/sh
# Unattended continuation of the experimental programme, exactly as journaled (15:05, 15:12, 15:25):
#
#   wait for E17  ->  selection rule (scripts/select_e18.py)  ->  token counts of tool-result
#   formats in the idle moment  ->  E18 (conv vs the selected arm on the eight held-out tasks,
#   3 runs each, once)  ->  E16 and E11 side by side  ->  E13 (both arms side by side)  ->
#   E14  ->  E20.
#
# Rules it enforces: E18 starts only if the selection is final (18 runs per candidate arm);
# at most four workers at a time; no experiment is started after 21:00, and at 21:00 whatever
# still runs is stopped (finished runs are kept, runs in flight are dropped).
# Runners skip runs that are already recorded, so this script can be stopped and started again.
#
#   sh scripts/programme.sh            (as root, from /workspace/bench)
#
# Progress: /workspace/results/logs/programme.log

cd /workspace/bench || exit 1
L=/workspace/results/logs
P=$L/programme.log
STOP_AT=2100

say() { echo "$(date +%H:%M:%S) $*" >> "$P"; }
in_time() { [ "$(date +%H%M)" -lt "$STOP_AT" ]; }
count() { c=$(grep -c "pass=" "$1" 2>/dev/null); echo "${c:-0}"; }

# stop everything at the deadline
(
  while in_time; do sleep 20; done
  say "21:00 reached: stopping what still runs"
  for pat in "bench.run run --exp e16-effort" "bench.run run --exp e11-cmcp-st" "bench.pi run --exp e13-pi-st" \
             "bench.oneshot --exp e14-idiom" "bench.editbench run --exp e20-" "bench.run run --exp e18-sf-heldout"; do
    for pid in $(pgrep -f "$pat"); do kill "$pid" 2>/dev/null; done
  done
  sleep 5
  for n in 21 22 23 24 30 31 40 41 42 43 45 46 101 102 103 104 131 132; do pkill -u "agent$n" 2>/dev/null; done
) &
WATCH=$!

say "programme started (pid $$)"

# --- E17 -> E18 ---------------------------------------------------------------------------
PID=$(pgrep -f "bb -m bench.run run --exp e17-sf-dev" | head -1)
if [ -n "$PID" ]; then say "waiting for E17 (pid $PID)"; tail --pid="$PID" -f /dev/null; fi
say "E17 ended with $(count $L/e17-sf-dev.log) runs recorded in its log"

python3 scripts/select_e18.py > "$L/e17-selection.txt" 2>&1
if grep -q "NOT FINAL" "$L/e17-selection.txt" && in_time; then
  say "E17 is incomplete: running its command once more (recorded runs are skipped)"
  bb -m bench.run run --exp e17-sf-dev --configs conv,check,auto,auto-repl,auto-repl+map,cmcp-repl \
     --tasks 'sf-*' --split dev --reps 2 --workers 4 --worker-offset 20 >> "$L/e17-sf-dev.log" 2>&1
  python3 scripts/select_e18.py > "$L/e17-selection.txt" 2>&1
fi
sed 's/^/    /' "$L/e17-selection.txt" >> "$P"
if grep -q "NOT FINAL" "$L/e17-selection.txt"; then
  say "selection is not final: E18 is NOT started, nothing else is started"
  kill "$WATCH" 2>/dev/null
  exit 1
fi
S=$(sed -n 's/^selected: //p' "$L/e17-selection.txt")
if [ -z "$S" ]; then say "no arm selected: stopping"; kill "$WATCH" 2>/dev/null; exit 1; fi

say "token counts of tool-result formats (slot idle)"
timeout 180 bb scripts/format_tokens.clj > "$L/format-tokens.txt" 2>&1
say "format tokens: exit $?"

if in_time; then
  say "E18 starts: conv against $S"
  bb -m bench.run run --exp e18-sf-heldout --configs "conv,$S" \
     --tasks 'sf-03*,sf-05*,sf-09*,sf-14*,sf-07*,sf-11*,sf-15*,sf-17*' \
     --reps 3 --workers 4 --worker-offset 20 >> "$L/e18-sf-heldout.log" 2>&1
  say "E18 ended with $(count $L/e18-sf-heldout.log) runs recorded in its log"
fi

# --- E16 and E11 side by side (2 + 2 workers) ------------------------------------------------
if in_time; then
  say "E16 and E11 start"
  bb -m bench.run run --exp e16-effort --configs 'conv@low,check@low,conv@none_t07,check@none_t07' \
     --tasks 'st-*' --reps 2 --workers 2 --worker-offset 44 >> "$L/e16-effort.log" 2>&1 &
  A=$!
  bb -m bench.run run --exp e11-cmcp-st --configs cmcp-repl,cmcp-full --tier agentic \
     --tasks 'st-*' --reps 2 --workers 2 --worker-offset 29 >> "$L/e11-cmcp-st.log" 2>&1 &
  B=$!
  wait "$A"; say "E16 ended"
  wait "$B"; say "E11 ended"
fi

# --- E13: Pi without and with the extension (2 + 2 workers) ----------------------------------
if in_time; then
  say "E13 starts (both arms)"
  bb -m bench.pi run --exp e13-pi-st --tasks 'st-*' --reps 1 --workers 2 --worker-offset 39 \
     >> "$L/e13-pi.log" 2>&1 &
  A=$!
  bb -m bench.pi run --exp e13-pi-st --tasks 'st-*' --reps 1 --workers 2 --worker-offset 41 \
     --extension /workspace/formwork/adapters/pi/formwork-next.ts --jvm-guard true \
     >> "$L/e13-pi-formwork-next.log" 2>&1 &
  B=$!
  wait "$A"; wait "$B"; say "E13 ended"
fi

# --- E14: idiom interventions, first 81 problems ----------------------------------------------
if in_time; then
  say "E14 starts"
  bb -m bench.oneshot --exp e14-idiom --dataset humaneval-clj-fixed \
     --variants low,low+skill,low+examples,low+lint,low+review --limit 81 --workers 4 \
     >> "$L/e14-idiom.log" 2>&1
  say "E14 ended"
fi

# --- E20: the whole project in the prompt before a simple edit ---------------------------------
if in_time; then
  say "E20 starts (default effort)"
  bb -m bench.editbench run --exp e20-ctx-all-before --ifaces edit --variants high \
     --items "ed-0*,ed-1*,ed-2*,ed-3*,ed-4*" --context all --context-position before --workers 2 \
     >> "$L/e20-ctx-all-before.log" 2>&1
  say "E20 (default effort) ended"
fi
if in_time; then
  say "E20 starts (thinking off)"
  bb -m bench.editbench run --exp e20-ctx-all-before --ifaces edit --variants none \
     --items "ed-0*,ed-1*,ed-2*,ed-3*,ed-4*" --context all --context-position before --workers 2 \
     >> "$L/e20-ctx-all-before.log" 2>&1
  say "E20 (thinking off) ended"
fi

say "programme finished"
kill "$WATCH" 2>/dev/null
exit 0
