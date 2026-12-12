#!/bin/bash
# Synthetic hook events, second set: failed tool calls, unreadable file at Stop, time budget.
F=$(cd "$(dirname "$0")/../.." && pwd)/bin/formwork
cd "$1" || exit 1
P=$(pwd)
export XDG_CACHE_HOME=$P/../hooktest2-cache
rm -rf "$XDG_CACHE_HOME"
ev() { python3 -c "
import json,sys
print(json.dumps(dict(hook_event_name=sys.argv[1], cwd=sys.argv[3], session_id='s1', **json.loads(sys.argv[2]))))" "$1" "$2" "$P"; }
show() { python3 -c "
import json,sys
t=sys.stdin.read()
if not t.strip(): print('(no output)'); sys.exit()
d=json.loads(t)
h=d.get('hookSpecificOutput')
print((h['hookEventName']+' context: '+h['additionalContext'][:520]) if h else ('decision '+d['decision']+' | '+d['reason'][:420]))"; }
echo "[1] SessionStart:"; ev SessionStart '{}' | $F hook | show
echo "[2] PostToolUseFailure: a shell command changed a file (lost a paren) and exited 1:"
python3 - <<'PY'
p='src/sales/aggregate.clj'
s=open(p).read()
s=s.replace('(sort-by :revenue)\n       (take n)))','(sort-by (juxt (comp - :revenue) :product))\n       (take n))',1)
open(p,'w').write(s)
PY
ev PostToolUseFailure '{"tool_name":"run_shell_command","tool_input":{"command":"sed -i s/a/b/ src/sales/aggregate.clj && grep -c nomatch src/sales/aggregate.clj"},"error":"Output: 0\nExit Code: 1","is_interrupt":false}' | $F hook | show
echo "[3] PostToolUseFailure: the agent's own failing test run, then the batch ends (expected: no second report):"
OUT=$(timeout 100 clojure -M:test 2>&1 < /dev/null | tail -6)
ev PostToolUseFailure "$(python3 -c "import json,sys; print(json.dumps({'tool_name':'run_shell_command','tool_input':{'command':'clojure -M:test 2>&1 | tail -6'},'error':'Output: '+sys.argv[1]+'\nExit Code: 1'}))" "$OUT")" | $F hook | show
ev PostToolBatch '{}' | $F hook | show
echo "[4] Stop while a changed file does not read and cannot be repaired (nobody reported it):"
printf '(ns sales.broken)\n(defn f [x]\n  (let [y (inc x)\n  y))\n(def z "unterminated)\n' > src/sales/broken.clj
ev Stop '{"stop_hook_active":false}' | $F hook | show
rm src/sales/broken.clj
echo "[5] time budget: a suite that takes ~8 s, budget 3 s. Batch hook:"
mkdir -p test/sales && printf '(ns sales.slow-test (:require [clojure.test :refer [deftest is]]))\n(deftest slow-test (Thread/sleep 8000) (is true))\n' > test/sales/slow_test.clj
T0=$(date +%s.%N); ev PostToolBatch '{}' | $F hook --batch-budget 3 | show; T1=$(date +%s.%N); echo "   took $(python3 -c "print(round($T1-$T0,1))") s"
echo "[6] next batch (expected: silent and fast):"
touch src/sales/core.clj
T0=$(date +%s.%N); ev PostToolBatch '{}' | $F hook --batch-budget 3 | show; T1=$(date +%s.%N); echo "   took $(python3 -c "print(round($T1-$T0,1))") s"
echo "[7] Stop (expected: the full run, with the failures):"
T0=$(date +%s.%N); ev Stop '{"stop_hook_active":false}' | $F hook --batch-budget 3 | show; T1=$(date +%s.%N); echo "   took $(python3 -c "print(round($T1-$T0,1))") s"
echo "[8] orphan test JVMs left behind?"; pgrep -f "hooktest2" -a | grep -c java
