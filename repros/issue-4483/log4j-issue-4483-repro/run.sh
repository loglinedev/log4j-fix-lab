#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j version | label> [jar dir of a local build, holding log4j-api, log4j-core and CronTriggeringPolicy.java]}"
J="${2:-}"
LINES="${LINES:-70}"
cd "$(dirname "$0")"
OUT="../output/$V"
RUN="$OUT/$(date -u +%Y%m%dT%H%M%SZ)"
W="target/work/$V"
mkdir -p "$RUN" "$W/declaration-only" "$W/all-writes" "$W/src-a" "$W/src-b"
C=org/apache/logging/log4j/core/appender/rolling/CronTriggeringPolicy
if [ -n "$J" ]; then
  mvn -q -Dlog4j.version=2.26.1 package >/dev/null || exit 1
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1); SRC="$J/CronTriggeringPolicy.java"
else
  mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null || exit 1
  mvn -q dependency:copy -Dartifact="org.apache.logging.log4j:log4j-core:$V:jar:sources" -DoutputDirectory="$W" >/dev/null || exit 1
  API=$(tr ':' '\n' < target/cp.txt | grep "log4j-api-$V.jar"); CORE=$(tr ':' '\n' < target/cp.txt | grep "log4j-core-$V.jar")
  unzip -o -q "$W/log4j-core-$V-sources.jar" "$C.java" -d "$W/unzipped"; SRC="$W/unzipped/$C.java"
fi
test -s "$API" && test -s "$CORE" && test -s "$SRC" || exit 1
R="$OUT/result.txt"
{
  echo "version=$V run=$(basename "$RUN") api=$(basename "$API") core=$(basename "$CORE") sha1=$(shasum "$CORE" | cut -c1-12)"
  javap -p -c -cp "$CORE" "${C//\//.}" "${C//\//.}\$CronTrigger" > "$RUN/javap.txt"
  echo "1 bytecode of the jar: declared=$(grep -c 'java.util.Date lastRollDate;' "$RUN/javap.txt") putfield=$(grep -c 'putfield.*lastRollDate' "$RUN/javap.txt") getfield=$(grep -c 'getfield.*lastRollDate' "$RUN/javap.txt")"
  if ! grep -q 'java.util.Date lastRollDate;' "$RUN/javap.txt"; then
    echo "FIELD ABSENT on $V: the class has no lastRollDate, the report no longer applies"
    echo "4 behaviour, stock jar:"
    for S in S1 S2 S3 S4; do
      java -cp "target/classes:$API:$CORE" Repro "$S" "$RUN/stock/$S/logs" "$LINES" 2>&1 | head -c 60000 | tee "$RUN/stock-$S.txt" | grep -E '^SIG|ERROR|Exception' | cut -c1-300
    done
    exit 0
  fi
  echo "2 source with only the declaration removed:"
  python3 -I src/main/python/remove_field.py "$SRC" "$W/src-a/CronTriggeringPolicy.java" declaration-only
  javac -proc:none -nowarn -cp "$CORE:$API" -d "$W/declaration-only" "$W/src-a/CronTriggeringPolicy.java" > "$RUN/javac-declaration-only.txt" 2>&1
  echo "  javac exit=$? errors=$(grep -c 'error: cannot find symbol' "$RUN/javac-declaration-only.txt")"
  echo "3 source with the declaration and every assignment removed:"
  python3 -I src/main/python/remove_field.py "$SRC" "$W/src-b/CronTriggeringPolicy.java" all-writes
  javac -proc:none -nowarn -cp "$CORE:$API" -d "$W/all-writes" "$W/src-b/CronTriggeringPolicy.java" > "$RUN/javac-all-writes.txt" 2>&1
  RC=$?
  echo "  javac exit=$RC errors=$(grep -c 'error:' "$RUN/javac-all-writes.txt")"
  grep -A1 'error:' "$RUN/javac-all-writes.txt" | cut -c1-200 | sed 's/^/  /'
  if [ "$RC" = 0 ]; then echo "CLAIM 'only written, never read': TRUE on $V"; else echo "CLAIM 'only written, never read': FALSE on $V, the field is read"; fi
  echo "4 behaviour, stock jar:"
  for S in S1 S2 S3 S4; do
    java -cp "target/classes:$API:$CORE" Repro "$S" "$RUN/stock/$S/logs" "$LINES" 2>&1 | head -c 60000 | tee "$RUN/stock-$S.txt" | grep -E '^SIG|ERROR|Exception' | cut -c1-300
  done
  if [ "$RC" = 0 ]; then
    echo "5 behaviour, same jar with the field-removed class in front of it:"
    for S in S1 S2 S3 S4; do
      java -cp "target/classes:$W/all-writes:$API:$CORE" Repro "$S" "$RUN/removed/$S/logs" "$LINES" 2>&1 | head -c 60000 | tee "$RUN/removed-$S.txt" | grep -E '^SIG|ERROR|Exception' | cut -c1-300
    done
    A=$(grep -h '^SIG' "$RUN"/stock-S?.txt | sed 's/ |.*//'); B=$(grep -h '^SIG' "$RUN"/removed-S?.txt | sed 's/ |.*//')
    if [ "$A" = "$B" ]; then echo "NAMES: identical with and without the field"; else echo "NAMES: DIFFER with and without the field"; fi
  else
    echo "5 behaviour with the field removed: not possible on $V, the class does not compile without it"
  fi
} 2>&1 | tee "$R"
