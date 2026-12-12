#!/bin/bash
# Budget flag must survive the agent's own test run; Stop text carries a position.
F=$(cd "$(dirname "$0")/../.." && pwd)/bin/formwork
cd "$1" || exit 1
P=$(pwd)
export XDG_CACHE_HOME=$P/../hooktest3-cache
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
print((h['hookEventName']+' context: '+h['additionalContext'][:300]) if h else ('decision '+d['decision']+' | '+d['reason'][:300]))"; }
state() { find "$XDG_CACHE_HOME" -name verify.edn -exec grep -o ":budget-exceeded [0-9]*" {} \; ; }
ev SessionStart '{}' | $F hook | show
mkdir -p test/sales && printf '(ns sales.slow-test (:require [clojure.test :refer [deftest is]]))\n(deftest slow-test (Thread/sleep 6000) (is true))\n' > test/sales/slow_test.clj
echo "[1] batch with budget 3:"; ev PostToolBatch '{}' | $F hook --batch-budget 3 | show; echo "   state: $(state)"
echo "[2] the agent runs the suite itself (PostToolUse with the output):"
OUT=$(timeout 100 clojure -M:test 2>&1 < /dev/null | tail -6)
ev PostToolUse "$(python3 -c "import json,sys; print(json.dumps({'tool_name':'run_shell_command','tool_input':{'command':'clojure -M:test 2>&1 | tail -6'},'tool_response':{'llmContent':sys.argv[1]}}))" "$OUT")" | $F hook --batch-budget 3 | show; echo "   state: $(state)"
echo "[3] next change, batch (expected: silent, fast):"
touch src/sales/core.clj; echo ';; x' >> src/sales/core.clj
T0=$(date +%s.%N); ev PostToolBatch '{}' | $F hook --batch-budget 3 | show; T1=$(date +%s.%N); echo "   took $(python3 -c "print(round($T1-$T0,1))") s; state: $(state)"
echo "[4] Stop with a file that has an odd map literal:"
printf '(ns sales.bad)\n(def m\n  {:a 1\n   :b})\n' > src/sales/bad.clj
ev Stop '{"stop_hook_active":false}' | $F hook | show
