#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <jar dir> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  mvn -q -o package >/dev/null
  CP="$HERE/target/classes"
  for a in log4j-api log4j-core; do
    f=$(ls "$J"/$a-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
    [ -n "$f" ] && [ -s "$f" ] || { echo "no $a jar in $J" >&2; exit 2; }
    CP="$CP:$f"
  done
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="$HERE/target/classes:$(cat target/cp.txt)"
fi
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
RUNS="${RUNS:-30}"; DEMAND_RUNS="${DEMAND_RUNS:-10}"
: > "$OUT/runs.txt"; : > "$OUT/runs-createOnDemand.txt"
for i in $(seq 1 "$RUNS"); do
  D="$OUT/work-$i"; mkdir -p "$D"
  java -Xmx128m -Dlogdir="$D" -cp "$CP" Repro 2>&1 | head -c 2000 >> "$OUT/runs.txt"
  rm -f "$D"/app*.log; rmdir "$D"
done
for i in $(seq 1 "$DEMAND_RUNS"); do
  D="$OUT/work-demand-$i"; mkdir -p "$D"
  java -Xmx128m -Dlogdir="$D" -DcreateOnDemand=true -cp "$CP" Repro 2>&1 | head -c 2000 >> "$OUT/runs-createOnDemand.txt"
  rm -f "$D"/app*.log; rmdir "$D"
done
java -cp "$CP" Rounding > "$OUT/rounding.txt"
count() { grep -c "$1" "$2" || true; }
{
  echo "label=$L"
  echo "log4j jars: $(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"
  echo "default: runs=$RUNS exposed=$(count 'roundedBelowStart=true' "$OUT/runs.txt") rolled=$(count 'rolled=true' "$OUT/runs.txt")"
  echo "createOnDemand=true: runs=$DEMAND_RUNS rolled=$(count 'rolled=true' "$OUT/runs-createOnDemand.txt")"
} | tee "$OUT/result.txt"
