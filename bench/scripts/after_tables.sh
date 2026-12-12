#!/bin/sh
# Companion of after_programme.sh: rebuilds report/REPORT.md whenever the tables have been
# regenerated, so that the report on disk contains the generated tables of the last experiments
# (report/build.sh includes them). No decisions, no model calls. Gives up at 21:40.
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
P=$ROOT/results/logs/programme.log
seen=$(grep -c "tables regenerated" "$P" 2>/dev/null); seen=${seen:-0}
while [ "$(date +%H%M)" -lt 2140 ]; do
  now=$(grep -c "tables regenerated" "$P" 2>/dev/null); now=${now:-0}
  if [ "$now" -gt "$seen" ]; then
    seen=$now
    sh "$ROOT/report/build.sh" > "$ROOT/results/logs/report-build.log" 2>&1
    echo "$(date +%H:%M:%S) report rebuilt ($(head -1 "$ROOT/results/logs/report-build.log"))" >> "$P"
  fi
  sleep 30
done
