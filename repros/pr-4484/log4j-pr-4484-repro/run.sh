#!/bin/bash
set -euo pipefail
L="${1:?usage: run.sh <label> [jar dir with log4j-api and log4j-core of one build]; label 2.26.1 = release from Maven Central}"
J="${2:-}"
LINES="${LINES:-70}"
cd "$(dirname "$0")"
OUT="../output/$L"
RUN="$OUT/$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$RUN"
mvn -q -Dlog4j.version=2.26.1 package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
if [ -n "$J" ]; then
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
else
  API=$(tr ':' '\n' < target/cp.txt | grep 'log4j-api-2.26.1.jar'); CORE=$(tr ':' '\n' < target/cp.txt | grep 'log4j-core-2.26.1.jar')
fi
test -s "$API" && test -s "$CORE"
CP="target/classes:$API:$CORE"
R="$OUT/result.txt"
{
  echo "label=$L run=$(basename "$RUN") lines=$LINES"
  echo "api=$(basename "$API") core=$(basename "$CORE") sha1=$(shasum "$CORE" | cut -c1-12)"
  javap -p -c -cp "$CORE" org.apache.logging.log4j.core.appender.rolling.CronTriggeringPolicy 'org.apache.logging.log4j.core.appender.rolling.CronTriggeringPolicy$CronTrigger' > "$RUN/javap.txt"
  echo "bytecode: field declared=$(grep -c 'java.util.Date lastRollDate;' "$RUN/javap.txt" || true) putfield=$(grep -c 'putfield.*lastRollDate' "$RUN/javap.txt" || true) getfield=$(grep -c 'getfield.*lastRollDate' "$RUN/javap.txt" || true)"
} | tee "$R"
for S in S1 S2 S3 S4; do
  java -cp "$CP" Repro "$S" "$RUN/$S/logs" "$LINES" 2>&1 | head -c 60000 | tee "$RUN/$S.txt" | grep -E '^SIG|old file|ERROR|WARN|Exception' | cut -c1-300 | tee -a "$R"
done
