#!/bin/sh
# Companion of programme.sh: regenerates all analysis tables (no model calls) when E17, E18 and the
# whole programme have ended, so that the tables under results/tables/ exist even if nobody is
# there to ask for them. Gives up at 21:30.
cd /workspace/bench || exit 1
P=/workspace/results/logs/programme.log
for mark in "E17 ended" "E18 ended" "programme finished"; do
  until grep -q "$mark" "$P" 2>/dev/null; do
    sleep 30
    [ "$(date +%H%M)" -ge 2130 ] && break
  done
  sh scripts/analyze_all.sh /workspace/results/tables > /workspace/results/logs/analyze-auto.log 2>&1
  echo "$(date +%H:%M:%S) tables regenerated (after: $mark)" >> "$P"
done
