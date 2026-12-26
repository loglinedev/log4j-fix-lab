#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j version with TraceContextProvider, 2.27.0-SNAPSHOT or later>   (JMH_ARGS overrides the run settings)}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
rm -rf target
mvn -q -Dcore.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
NO_OTEL="$(echo "$CP" | tr ':' '\n' | grep -v 'opentelemetry-log4j-context-data' | tr '\n' ':')"
ASYNC="-Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector"
ARGS="${JMH_ARGS:--f 2 -wi 3 -w 2s -i 5 -r 2s}"
mkdir -p target/check
for MODE in sync async; do
  J=""; [ "$MODE" = async ] && J="$ASYNC"
  for ROUTE in none mdc provider; do
    rm -f target/check/out.log
    java $J -Dprobe.file=target/check/out.log -cp "$NO_OTEL" probe.Check $ROUTE 2>&1 | grep CHECK >>"$OUT/check.txt"
  done
  rm -f target/check/out.log
  java $J -Dprobe.file=target/check/out.log -cp "$CP" probe.Check otelMap 2>&1 | grep CHECK >>"$OUT/check.txt"
  rm -f target/check/out.log
  java $J -Dprobe.file=target/check/out.log -cp "$NO_OTEL" probe.LateCheck 2>&1 | grep LATE >>"$OUT/check.txt"
  java -cp "$NO_OTEL" org.openjdk.jmh.Main probe.TraceBench $ARGS -t 1 -prof gc -jvmArgs "-Xmx1g $J" -rf json -rff "$OUT/jmh-$MODE.json" >"$OUT/jmh-$MODE.txt" 2>&1
  java -cp "$CP" org.openjdk.jmh.Main probe.TraceBench $ARGS -t 1 -p route=otelMap -prof gc -jvmArgs "-Xmx1g $J" -rf json -rff "$OUT/jmh-$MODE-otelMap.json" >"$OUT/jmh-$MODE-otelMap.txt" 2>&1
done
{
  echo "log4j $V, $(java -version 2>&1 | head -1), JMH $ARGS, 1 thread"
  cut -c1-150 "$OUT/check.txt"
  for MODE in sync async; do
    echo "mode=$MODE"
    grep -h -E '^TraceBench\.log(:gc\.alloc\.rate\.norm)? +(none|mdc|provider|otelMap) ' "$OUT/jmh-$MODE.txt" "$OUT/jmh-$MODE-otelMap.txt" | awk '{printf "  %-34s %-10s %12s %s %s %s\n", $1, $2, $5, $6, $7, $8}'
  done
} | tee "$OUT/result.txt"
rm -rf target
exit 0
