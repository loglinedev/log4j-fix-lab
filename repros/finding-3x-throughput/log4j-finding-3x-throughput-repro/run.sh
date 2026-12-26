#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]   (JMH_ARGS overrides the run settings)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
L="${2:-$V}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
PROFILE=(); [[ "$V" == 3.* ]] && PROFILE=(-Pline3x)
rm -rf target
mvn -q -Dcore.version="$V" -Dapi.version="$API" "${PROFILE[@]+"${PROFILE[@]}"}" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
ARGS="${JMH_ARGS:--f 2 -wi 3 -w 2s -i 5 -r 2s}"
for T in 1 8; do
  java -cp "$CP" org.openjdk.jmh.Main bench.LogBench $ARGS -t $T -prof gc -jvmArgs "-Xmx1g -Dbench.out=target" -rf json -rff "$OUT/jmh-t$T.json" >"$OUT/jmh-t$T.txt" 2>&1
  rm -f target/*.log
done
{
  echo "log4j-core $V, $(java -version 2>&1 | head -1), JMH $ARGS"
  for T in 1 8; do
    echo "threads=$T"
    grep -E '^LogBench\.[a-zA-Z]+ +(file|async)|gc\.alloc\.rate\.norm' "$OUT/jmh-t$T.txt" | awk '{printf "  %-44s %-20s %12s %s %s\n", $1, $2, $5, $6, $7}'
  done
} | tee "$OUT/result.txt"
exit 0
