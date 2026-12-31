#!/bin/bash
set -euo pipefail
USAGE="usage: reach.sh <log4j version> [runs] [scenario ...]"
V="${1:?$USAGE}"; RUNS="${2:-5}"
shift; [ $# -gt 0 ] && shift
cd "$(dirname "$0")"
HERE="$PWD"
R="$HOME/.m2/repository/org/apache/logging/log4j"
CP=""
JARS=()
for a in log4j-api log4j-core log4j-plugins; do
  J="$R/$a/$V/$a-$V.jar"
  if [ -s "$J" ]; then JARS+=("$J"); CP="$CP$J:"; fi
done
[ "${#JARS[@]}" -ge 2 ] || { echo "missing log4j-api or log4j-core $V in the local Maven repository" >&2; exit 2; }
OUT="$HERE/../output/reach-$V"; mkdir -p "$OUT" "$HERE/target"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
cp src/main/java/ReachRepro.java "$WORK/"
cp src/main/resources/*.xml "$WORK/"
cd "$WORK"
javac -proc:none -cp "$CP" ReachRepro.java 2>&1 | head -c 4000
if [ $# -gt 0 ]; then
  CELLS=("$@")
else
  CELLS=(
    "double-stop file" "double-stop rolling"
    "single-stop file" "single-stop rolling"
    "shutdown-only file" "shutdown-only rolling"
    "reconfigure file" "reconfigure rolling"
    "two-contexts-shutdown-twice file" "two-contexts-shutdown-twice rolling"
    "routing-idle-purge file"
    "guarded-double-stop file" "guarded-double-stop rolling"
    "remove-appender-twice file" "remove-appender-twice rolling"
  )
fi
{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "java: $(java -version 2>&1 | head -1)"
  for J in "${JARS[@]}"; do
    echo "jar: $(basename "$J") sha256 $(shasum -a 256 "$J" | cut -d' ' -f1)"
  done
  for cell in "${CELLS[@]}"; do
    set -- $cell
    for run in $(seq 1 "$RUNS"); do
      echo "== $1 $2 run $run"
      java -Xmx256m -cp "$CP." ReachRepro "$1" "$2" "$WORK" "$WORK" 2>&1 | head -c 60000 > "$WORK/run.txt" || true
      grep -E ' ERROR |^Caused by' "$WORK/run.txt" | sed "s|$HOME|~|g" | cut -c1-300 | head -3 || true
      if [ "$1" = routing-idle-purge ]; then
        grep -E 'Deleting route|Stopping appender' "$WORK/run.txt" | sed "s|$HOME|~|g" | cut -c1-200 | head -4 || true
      fi
      echo "statusErrorLines=$(grep -c ' ERROR ' "$WORK/run.txt" || true)"
      grep -E '^RESULT|^Exception in thread' "$WORK/run.txt" | sed "s|$HOME|~|g" | cut -c1-300 || true
    done
  done
} > "$OUT/result.txt" 2>&1
grep -E '^(date|java|jar):' "$OUT/result.txt"
grep -E '^RESULT' "$OUT/result.txt" | sort | uniq -c
