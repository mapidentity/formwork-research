#!/bin/sh
# Regenerates the tables the report cites, from the stored results. No model is called.
#
#   sh scripts/analyze_all.sh [OUT_DIR]        (default: /workspace/results/analysis)
#
# One text file per analysis; experiments that do not exist (yet) are skipped. Run as root from
# bench/ (the results are readable by root only; splint runs as a sandbox user).
cd "$(dirname "$0")/.." || exit 1
R=/workspace/results
OUT=${1:-$R/analysis}
mkdir -p "$OUT"
have() { [ -f "$R/$1/runs.jsonl" ]; }
run() { name=$1; shift; echo "  $name"; "$@" > "$OUT/$name.txt" 2>&1 || echo "  ($name: exit $?)"; }

# ---- Section 4: baseline (conventional tools), both experiments that ran it
BASE="e02-baseline:conv"
have e08-st && BASE="e02-baseline:conv,e08-st:conv"
run baseline-taxonomy   python3 scripts/taxonomy.py $(echo $BASE | tr ',' ' ')
BEXP=e02-baseline; have e08-st && BEXP=e02-baseline,e08-st
run baseline-phases     bb -m bench.analyze phases --exp $BEXP --config conv
run baseline-episodes   bb -m bench.analyze episodes --exp $BEXP --config conv
run baseline-behaviour  python3 scripts/behaviour.py "$BASE"
run baseline-final-code python3 scripts/final_code.py "$BASE"
run baseline-combined   python3 scripts/combined.py "conv=$BASE"

# ---- Section 7.1: what the REPL was used for
have e08-st && run e08-eval-usage python3 scripts/eval_usage.py e08-st:repl e08-st:full e08b-st-auto:auto-repl

# ---- Section 7.3: precision against prompt size (descriptive)
run reread-after-repair python3 scripts/reread_after_repair.py
run context-effect-st   python3 scripts/context_effect.py e02-baseline e08-st e08b-st-auto
SF=""; have e17-sf-dev && SF="e17-sf-dev"; have e18-sf-heldout && SF="$SF e18-sf-heldout"
[ -n "$SF" ] && run context-effect-sf python3 scripts/context_effect.py $SF

# ---- Section 7.1: the ablation
if have e08-st && have e08b-st-auto; then
  A="e08-st:conv e08-st:check e08-st:repl e08-st:full e08b-st-auto:auto e08b-st-auto:auto-repl"
  run e08-compare       bb -m bench.compare $A
  run e08-compare-vs-check bb -m bench.compare e08-st:check e08-st:repl e08-st:full e08b-st-auto:auto e08b-st-auto:auto-repl
  run e08-combined      python3 scripts/combined.py conv=e08-st:conv check=e08-st:check repl=e08-st:repl full=e08-st:full auto=e08b-st-auto:auto auto-repl=e08b-st-auto:auto-repl
  run e08-combined-md   python3 scripts/combined.py --md conv=e08-st:conv check=e08-st:check repl=e08-st:repl full=e08-st:full auto=e08b-st-auto:auto auto-repl=e08b-st-auto:auto-repl
  run baseline-by-task  python3 scripts/by_task.py "$BASE"
  run e08-by-code-version python3 scripts/combined.py \
        "conv-1=e08-st:conv#d560a53" "conv-2=e08-st:conv#7b04b84" "check-1=e08-st:check#d560a53" "check-2=e08-st:check#7b04b84" \
        "repl-1=e08-st:repl#d560a53" "repl-2=e08-st:repl#7b04b84" "full-1=e08-st:full#d560a53" "full-2=e08-st:full#7b04b84"
  run e08-phases        bb -m bench.analyze phases --exp e08-st
  run e08b-phases       bb -m bench.analyze phases --exp e08b-st-auto
  run e08-episodes      bb -m bench.analyze episodes --exp e08-st
  run e08b-episodes     bb -m bench.analyze episodes --exp e08b-st-auto
  run e08-events        python3 scripts/events.py e08-st --failures
  run e08b-events       python3 scripts/events.py e08b-st-auto --failures --verify-notes
  run e08-taxonomy      sh -c 'for c in "$@"; do echo "== $c"; python3 scripts/taxonomy.py "$c"; echo; done' sh $A
  run e08-behaviour     python3 scripts/behaviour.py $A
  run e08-final-code    python3 scripts/final_code.py $A
  run e08-idiom         bb scripts/idiom.clj e08-st e08b-st-auto
  run e08-lint-findings python3 scripts/lint_findings.py e08-st e08b-st-auto
  run e08-patterns      python3 scripts/patterns.py "conv=$BASE" check=e08-st:check repl=e08-st:repl full=e08-st:full auto=e08b-st-auto:auto auto-repl=e08b-st-auto:auto-repl
  run e08-repair-audit  python3 scripts/repair_audit.py --show none e08-st e08b-st-auto
  run e08-notes-effect  python3 scripts/notes_effect.py e08-st:check,e08-st:repl,e08-st:full,e08b-st-auto:auto,e08b-st-auto:auto-repl "$BASE"
  run e08-reader-where  python3 scripts/reader_where.py "$BASE" $A
fi

# ---- Section 7.3: effort and sampling
have e16-effort && run e16-compare  bb -m bench.compare $(python3 - <<'EOF'
import json
seen = []
for l in open("/workspace/results/e16-effort/runs.jsonl"):
    c = json.loads(l)["config"]
    if c not in seen: seen.append(c)
print(" ".join("e16-effort:" + c for c in sorted(seen)))
EOF
)
have e16-effort && run e16-events python3 scripts/events.py e16-effort --failures
if have e16-effort; then
  E="e16-effort:conv@low e16-effort:check@low e16-effort:conv@none_t07 e16-effort:check@none_t07"
  run e16-combined    python3 scripts/combined.py $E conv@high=e08-st:conv check@high=e08-st:check
  run e16-combined-md python3 scripts/combined.py --md $E conv@high=e08-st:conv check@high=e08-st:check
  run e16-phases      bb -m bench.analyze phases --exp e16-effort
  run e16-behaviour   python3 scripts/behaviour.py $E
  run e16-taxonomy    sh -c 'for c in "$@"; do echo "== $c"; python3 scripts/taxonomy.py "$c"; echo; done' sh $E
  run e16-reader-where python3 scripts/reader_where.py $E
  run e16-compare-low  bb -m bench.compare e16-effort:conv@low e16-effort:check@low
  run e16-compare-none bb -m bench.compare e16-effort:conv@none_t07 e16-effort:check@none_t07
  run e16-compare-conv bb -m bench.compare e08-st:conv e16-effort:conv@low e16-effort:conv@none_t07
  run e16-compare-check bb -m bench.compare e08-st:check e16-effort:check@low e16-effort:check@none_t07
  run e16-final-code  python3 scripts/final_code.py $E
  run e16-compare-pooled bb -m bench.compare conv=e16-effort:conv@low,e16-effort:conv@none_t07 check=e16-effort:check@low,e16-effort:check@none_t07
  for n in low none conv check pooled; do run e16-compare-$n-md python3 scripts/compare_md.py "$OUT/e16-compare-$n.txt"; done
  run e16-task-matrix python3 scripts/task_matrix.py e16-effort conv@low check@low conv@none_t07 check@none_t07
  run e16-failures-md python3 scripts/failures_md.py e16-effort
  run e16-status      python3 scripts/exp_status.py e16-effort 64 --reps 2
fi

# single-shot experiments (sampling, idiom interventions): paired statistics on the 161 problems
oneshot() { exp=$1; shift; [ -d "$R/$exp/humaneval-clj-fixed" ] || return 0
  vs=""; for v in "$@"; do case "$v" in */*) [ -f "$R/${v%%/*}/humaneval-clj-fixed/${v#*/}/items.jsonl" ] && vs="$vs $v";;
                                        *)   [ -f "$R/$exp/humaneval-clj-fixed/$v/items.jsonl" ] && vs="$vs $v";; esac; done
  [ -n "$vs" ] && run "$exp-stats" bb scripts/oneshot_stats.clj "$exp" humaneval-clj-fixed $vs; }
oneshot e19-sampling none none+t07 none+nt low+t06 e01/none e01/low
oneshot e14-idiom low low+skill low+examples low+lint low+review e14-idiom-control/low
if [ -d "$R/e14-idiom/humaneval-clj-fixed" ]; then
  # the reference of the paired style comparison is the control replicate of the plain request,
  # which was run in the same batch as the variants (journal 19:31); `low` is compared with it too
  V=""; [ -f "$R/e14-idiom-control/humaneval-clj-fixed/low/items.jsonl" ] && V="e14-idiom-control/humaneval-clj-fixed/low"
  for v in low low+skill low+examples low+lint low+review; do
    [ -f "$R/e14-idiom/humaneval-clj-fixed/$v/items.jsonl" ] && V="$V e14-idiom/humaneval-clj-fixed/$v"; done
  [ -n "$V" ] && run e14-idiom-metrics bb scripts/idiom_oneshot.clj $V
  [ -f "$R/e14-idiom-control/humaneval-clj-fixed/low/items.jsonl" ] && run e14-plain-replicates python3 scripts/plain_replicates.py
fi

# ---- Section 7.4: edit interfaces (and 7.3: sampling and added context on one-request edits)
for e in e09-edit e09b-edit-oneresponse e09c-edit-sampling e20-ctx-src-before e20-ctx-all-before e20-ctx-all-after; do
  [ -f "$R/$e/trials.jsonl" ] && run "$e-summary" bb -m bench.editbench summary --exp "$e"
done
[ -f "$R/e09c-edit-sampling/trials.jsonl" ] && run e09c-collateral python3 scripts/collateral.py e09c-edit-sampling

# ---- Section 7.6: existing tools
if have e11-cmcp-st; then
  run e11-compare bb -m bench.compare e08-st:conv e08-st:repl e08b-st-auto:auto-repl e11-cmcp-st:cmcp-repl e11-cmcp-st:cmcp-full
  run e11-events  python3 scripts/events.py e11-cmcp-st --failures
  run e11-combined-md python3 scripts/combined.py --md conv=e08-st:conv repl=e08-st:repl auto-repl=e08b-st-auto:auto-repl cmcp-repl=e11-cmcp-st:cmcp-repl cmcp-full=e11-cmcp-st:cmcp-full
  run e11-compare-md  python3 scripts/compare_md.py "$OUT/e11-compare.txt"
  run e11-task-matrix python3 scripts/task_matrix.py e11-cmcp-st cmcp-repl cmcp-full
  run e11-failures-md python3 scripts/failures_md.py e11-cmcp-st
  run e11-status      python3 scripts/exp_status.py e11-cmcp-st 32 --reps 2
  run e11-tool-usage  python3 scripts/tool_usage.py e11-cmcp-st e17-sf-dev:cmcp-repl
  run e11-phases      bb -m bench.analyze phases --exp e11-cmcp-st
  run e11-reader-where python3 scripts/reader_where.py e11-cmcp-st:cmcp-repl e11-cmcp-st:cmcp-full
  run e11-behaviour   python3 scripts/behaviour.py e08-st:conv e11-cmcp-st:cmcp-repl e11-cmcp-st:cmcp-full
  run e11-failures    python3 scripts/failures.py e11-cmcp-st
  run e11-final-code  python3 scripts/final_code.py e11-cmcp-st:cmcp-repl e11-cmcp-st:cmcp-full
fi
if have e13-pi-st; then
  # the design is one run per task and arm: repetition 1 only (three second runs of `pi` and the
  # superseded arm `pi+formwork` are in the data from before the design was reduced)
  run e13-compare bb -m bench.compare pi=e13-pi-st:pi:r1 pi+formwork-next=e13-pi-st:pi+formwork-next:r1
  run e13-events  python3 scripts/events.py e13-pi-st --failures
  # Pi's event stream has no generation time per request: seconds are left out for these arms
  run e13-compare-md  python3 scripts/compare_md.py "$OUT/e13-compare.txt" --measures pass,turns,out-tok,reader-fix-turns,compile-fix-turns,max-ctx,in-tok
  run e13-task-matrix python3 scripts/task_matrix.py e13-pi-st pi pi+formwork-next --reps 1
  run e13-failures-md python3 scripts/failures_md.py e13-pi-st --reps 1 --configs pi,pi+formwork-next
  run e13-status      python3 scripts/exp_status.py e13-pi-st 16 --reps 1 --configs pi,pi+formwork-next
  run e13-tool-usage  python3 scripts/tool_usage.py e13-pi-st:pi:r1 e13-pi-st:pi+formwork-next:r1
fi

# ---- Sections 7.7 and 7.8: storefront
if have e17-sf-dev; then
  S="e17-sf-dev:conv e17-sf-dev:check e17-sf-dev:auto e17-sf-dev:auto-repl e17-sf-dev:auto-repl+map e17-sf-dev:cmcp-repl"
  run e17-compare   bb -m bench.compare $S
  run e17-combined  python3 scripts/combined.py $S
  run e17-combined-md python3 scripts/combined.py --md $(for c in $S; do printf '%s=%s ' "${c#*:}" "$c"; done)
  run e17-phases    bb -m bench.analyze phases --exp e17-sf-dev
  run e17-episodes  bb -m bench.analyze episodes --exp e17-sf-dev
  run e17-final-code python3 scripts/final_code.py $S
  run e17-idiom     bb scripts/idiom.clj e17-sf-dev
  run e17-repair-audit python3 scripts/repair_audit.py --show none e17-sf-dev
  run e17-events    python3 scripts/events.py e17-sf-dev --failures --verify-notes
  run e17-behaviour python3 scripts/behaviour.py $S
  run e17-taxonomy  sh -c 'for c in "$@"; do echo "== $c"; python3 scripts/taxonomy.py "$c"; echo; done' sh $S
  run e17-patterns  python3 scripts/patterns.py $S
  run e17-lint-findings python3 scripts/lint_findings.py e17-sf-dev
  run e17-by-task   sh -c 'for c in "$@"; do echo "== $c"; python3 scripts/by_task.py "$c"; echo; done' sh $S
  run e17-notes-effect python3 scripts/notes_effect.py e17-sf-dev:check e17-sf-dev:auto e17-sf-dev:auto-repl e17-sf-dev:auto-repl+map e17-sf-dev:conv
  run e17-reader-where python3 scripts/reader_where.py $S
  run e17-select    python3 scripts/select_e18.py e17-sf-dev
  run e17-failures  python3 scripts/failures.py e17-sf-dev
  run e17-compare-tooling bb -m bench.compare e17-sf-dev:conv tooling=e17-sf-dev:check,e17-sf-dev:auto,e17-sf-dev:auto-repl,e17-sf-dev:auto-repl+map
  run e17-compare-map bb -m bench.compare e17-sf-dev:auto-repl e17-sf-dev:auto-repl+map
  run e17-compare-cmcp bb -m bench.compare e17-sf-dev:cmcp-repl e17-sf-dev:conv e17-sf-dev:auto-repl
  run e17-compare-cmcp2 bb -m bench.compare e17-sf-dev:auto-repl e17-sf-dev:cmcp-repl
  # Markdown renderings that the report includes as they are (report/build.sh)
  run e17-compare-md         python3 scripts/compare_md.py "$OUT/e17-compare.txt"
  run e17-compare-tooling-md python3 scripts/compare_md.py "$OUT/e17-compare-tooling.txt"
  run e17-compare-map-md     python3 scripts/compare_md.py "$OUT/e17-compare-map.txt"
  run e17-compare-cmcp2-md   python3 scripts/compare_md.py "$OUT/e17-compare-cmcp2.txt"
  run e17-task-matrix        python3 scripts/task_matrix.py e17-sf-dev conv check auto auto-repl auto-repl+map cmcp-repl
  run e17-failures-md        python3 scripts/failures_md.py e17-sf-dev
  run e17-status             python3 scripts/exp_status.py e17-sf-dev 108
fi
if have e18-sf-heldout; then
  H=$(python3 - <<'EOF'
import json
seen = []
for l in open("/workspace/results/e18-sf-heldout/runs.jsonl"):
    c = json.loads(l)["config"]
    if c not in seen: seen.append(c)
print(" ".join("e18-sf-heldout:" + c for c in sorted(seen, key=lambda c: (c != "conv", c))))
EOF
)
  run e18-compare  bb -m bench.compare $H
  run e18-combined python3 scripts/combined.py $H
  run e18-events   python3 scripts/events.py e18-sf-heldout --failures --verify-notes
  run e18-combined-md python3 scripts/combined.py --md $(for c in $H; do printf '%s=%s ' "${c#*:}" "$c"; done)
  run e18-phases   bb -m bench.analyze phases --exp e18-sf-heldout
  run e18-behaviour python3 scripts/behaviour.py $H
  run e18-taxonomy sh -c 'for c in "$@"; do echo "== $c"; python3 scripts/taxonomy.py "$c"; echo; done' sh $H
  run e18-repair-audit python3 scripts/repair_audit.py --show none e18-sf-heldout
  run e18-by-task  sh -c 'for c in "$@"; do echo "== $c"; python3 scripts/by_task.py "$c"; echo; done' sh $H
  run e18-reader-where python3 scripts/reader_where.py $H
  run e18-final-code python3 scripts/final_code.py $H
  run e18-patterns python3 scripts/patterns.py $H
  run e18-failures python3 scripts/failures.py e18-sf-heldout
  run e18-compare-md  python3 scripts/compare_md.py "$OUT/e18-compare.txt"
  run e18-task-matrix python3 scripts/task_matrix.py e18-sf-heldout
  run e18-failures-md python3 scripts/failures_md.py e18-sf-heldout
  run e18-status      python3 scripts/exp_status.py e18-sf-heldout 48
  run e18-verdict     python3 scripts/verdict_e18.py "$OUT/e17-compare.txt" "$OUT/e18-compare.txt"
  run e18-phase-compare sh -c 'python3 scripts/phase_compare.py e18-sf-heldout:conv e18-sf-heldout:check; echo; python3 scripts/phase_compare.py e17-sf-dev:conv e17-sf-dev:check; echo; python3 scripts/phase_compare.py e17-sf-dev+e18-sf-heldout:conv e17-sf-dev+e18-sf-heldout:check'
  run e18-pooled-17   bb -m bench.compare conv=e17-sf-dev:conv,e18-sf-heldout:conv check=e17-sf-dev:check,e18-sf-heldout:check
  run repair-undo     python3 scripts/repair_undo_replay.py e08-st e08b-st-auto e17-sf-dev e18-sf-heldout
  run repair-rule-replay python3 scripts/repair_rule_replay.py
  run check-vs-conv-all bb -m bench.compare conv=e08-st:conv,e17-sf-dev:conv,e18-sf-heldout:conv check=e08-st:check,e17-sf-dev:check,e18-sf-heldout:check
fi
# ---- State of the programme, totals, and the token counts of result formats (if measured)
run status-table python3 scripts/status_table.py
run totals-md    python3 scripts/totals.py --md
[ -s "$R/logs/format-tokens.txt" ] && cp "$R/logs/format-tokens.txt" "$OUT/format-tokens.txt"
echo "tables in $OUT"
