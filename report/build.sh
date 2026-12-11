#!/bin/sh
# Assemble REPORT.md from sections/ in file-name order.
#   sh build.sh          writes REPORT.md, lists open placeholders (⟨…⟩) if any
#   sh build.sh --strict exits 1 when a placeholder is left
cd "$(dirname "$0")" || exit 1
out=REPORT.md
: > "$out"
for f in sections/*.md; do
  cat "$f" >> "$out"
  printf '\n\n' >> "$out"
done
n=$(grep -c '⟨' "$out")
echo "REPORT.md: $(wc -l < "$out") lines from $(ls sections/*.md | wc -l) sections; lines with open placeholders: $n"
if [ "$n" != 0 ]; then
  grep -n '⟨' sections/*.md | cut -c1-160
  [ "$1" = "--strict" ] && exit 1
fi
exit 0
