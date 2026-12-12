#!/bin/bash
# Synthetic hook events against a copy of st-05 (arg: project dir)
F=$(cd "$(dirname "$0")/../.." && pwd)/bin/formwork
cd "$1" || exit 1
P=$(pwd)
ev() { python3 -c "
import json,sys
print(json.dumps(dict(hook_event_name=sys.argv[1], cwd=sys.argv[3], session_id='s1', **json.loads(sys.argv[2]))))" "$1" "$2" "$P"; }
show() { python3 -c "
import json,sys
t=sys.stdin.read()
if not t.strip(): print('(no output)'); sys.exit()
d=json.loads(t)
h=d.get('hookSpecificOutput')
print((h['hookEventName']+' context: '+h['additionalContext'][:420]) if h else ('decision '+d['decision']+' | '+d['reason'][:260]))"; }
echo "[1] SessionStart:"; ev SessionStart '{}' | $F hook | show
python3 - <<'EOF'
p='src/sales/aggregate.clj'
s=open(p).read()
s=s.replace('(sort-by :revenue)\n       (take n)))','(sort-by (juxt (comp - :revenue) :product))\n       (take n))',1)
open(p,'w').write(s)
EOF
echo "[2] PostToolUse Edit (file lost a paren):"
ev PostToolUse "{\"tool_name\":\"Edit\",\"tool_input\":{\"file_path\":\"$P/src/sales/aggregate.clj\",\"old_string\":\"a\",\"new_string\":\"b\"},\"tool_response\":{\"filePath\":\"x\"}}" | $F hook | show
echo "[3] PostToolBatch:"; ev PostToolBatch '{}' | $F hook | show
sed -i 's/(get regions country :other))/(get regions (keyword country) :other)/' src/sales/transform.clj
echo "[4] PostToolUse Bash (sed broke a file):"
ev PostToolUse '{"tool_name":"Bash","tool_input":{"command":"sed -i s/a/b/ src/sales/transform.clj"},"tool_response":{"stdout":"","stderr":""}}' | $F hook | show
echo "[5] Stop (tests fail):"; ev Stop '{"stop_hook_active":false}' | $F hook | show
echo "[6] Stop again while already continuing:"; ev Stop '{"stop_hook_active":true}' | $F hook | show
echo "[7] the agent runs the suite itself, then the batch ends:"
touch src/sales/core.clj
OUT=$(timeout 100 clojure -M:test 2>&1 < /dev/null | tail -4)
ev PostToolUse "$(python3 -c "import json,sys; print(json.dumps({'tool_name':'Bash','tool_input':{'command':'clojure -M:test 2>&1 | tail -4'},'tool_response':{'stdout':sys.argv[1],'stderr':''}}))" "$OUT")" | $F hook | show
ev PostToolBatch '{}' | $F hook | show
echo "[8] --verify each, after an edit through a tool without a path:"
sed -i 's/RoundingMode\/HALF_UP))$/RoundingMode\/HALF_UP)))/' src/sales/aggregate.clj
sed -i 's/(.setScale (\/ (total-revenue sales) (count sales)) 2/(when (seq sales) (.setScale (\/ (total-revenue sales) (count sales)) 2/' src/sales/aggregate.clj
ev PostToolUse '{"tool_name":"apply_patch","tool_input":{"command":"*** Begin Patch"},"tool_response":"ok"}' | $F hook --verify each | show
echo "[9] garbage input:"; echo 'not json' | $F hook; echo "exit $?"
