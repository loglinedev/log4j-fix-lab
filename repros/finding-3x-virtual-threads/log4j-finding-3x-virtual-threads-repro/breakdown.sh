#!/bin/bash
set -uo pipefail
V="${1:?usage: breakdown.sh <log4j core version> [extra jvm flag]}"
FLAG="${2:-}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
THREADS="${THREADS:-100000}"
HIST="${HIST:-}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/breakdown-$V${FLAG:+-flag}"; rm -rf "$OUT"; mkdir -p "$OUT"
J21="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
rm -rf target
JAVA_HOME="$J21" mvn -q -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
{
  echo "log4j-core $V $FLAG, $("$J21/bin/java" -version 2>&1 | head -1), $THREADS virtual threads alive"
  for m in nolog plain ctx log both; do
    "$J21/bin/java" -Xmx4g $FLAG -Dout="$OUT" -Dlog4j2.configurationFile=cfg/file.xml -Dlog4j.configuration.location=cfg/file.xml -cp "$CP" Breakdown "$THREADS" "$m" $HIST 2>&1 | grep -E 'MODE|Exception|ERROR|^ +[0-9]+:' | head -30
  done
} | tee "$OUT/result.txt"
rm -f "$OUT/file.log" "$OUT/plain.log"
