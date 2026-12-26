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
OUT="$HERE/../output/$L"; mkdir -p "$OUT/work"
RUNS="${RUNS:-40}"
: > "$OUT/runs.txt"
cd "$OUT/work"
for i in $(seq 1 "$RUNS"); do
  rm -f app.log app.log.1 app.log.2 app.log.3 app.log.4 app.log.5 app.log.6 app.log.7
  java -Xmx128m -Dlog.file=app.log -Dlog4j.configurationFile="$HERE/src/main/resources/log4j2.properties" -cp "$CP" Log4jRepro 2>&1 | head -c 2000 >> "$OUT/runs.txt"
done
{
  echo "label=$L"
  echo "log4j jars: $(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"
  echo "runs=$RUNS exposed(third column true)=$(awk -F'\t' '$3 == "true"' "$OUT/runs.txt" | wc -l | tr -d ' ') rolled(fourth column true)=$(awk -F'\t' '$4 == "true"' "$OUT/runs.txt" | wc -l | tr -d ' ')"
} | tee "$OUT/result.txt"
