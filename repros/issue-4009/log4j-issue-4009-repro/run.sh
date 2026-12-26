#!/bin/bash
set -euo pipefail
USAGE="usage: run.sh <log4j version> [label] | run.sh head <dir with log4j-api and log4j-core jars> <label>; env: DISRUPTOR (3.4.4), SECONDS_PER_PART (90), THREADS (64), JAVA8_HOME"
V="${1:?$USAGE}"
cd "$(dirname "$0")"
HERE="$PWD"
DV="${DISRUPTOR:-3.4.4}"
SECS="${SECONDS_PER_PART:-90}"
THREADS="${THREADS:-64}"
J8="${JAVA8_HOME:-$(/usr/libexec/java_home -v 1.8)}"
R="$HOME/.m2/repository"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | grep -v -e sources -e javadoc -e tests | head -1)
  CORE=$(ls "$J"/log4j-core-*.jar | grep -v -e sources -e javadoc -e tests | head -1)
else
  L="${2:-$V}"
  API="$R/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar"
  CORE="$R/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar"
fi
DIS="$R/com/lmax/disruptor/$DV/disruptor-$DV.jar"
if [ ! -s "$API" ] || [ ! -s "$CORE" ] || [ ! -s "$DIS" ]; then
  [ "$V" = head ] || mvn -q -Dlog4j.version="$V" -Ddisruptor.version="$DV" dependency:resolve >/dev/null
fi
[ -s "$API" ] && [ -s "$CORE" ] && [ -s "$DIS" ] || { echo "missing jars for $V / disruptor $DV" >&2; exit 2; }
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
mkdir -p "$HERE/target"; WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
cp src/main/resources/log4j2.component.properties src/main/resources/log4j2-repro.xml "$WORK/"
CP="$API:$CORE:$DIS"
{
  echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "machine: $(uname -sm) $(sysctl -n machdep.cpu.brand_string 2>/dev/null || true) cpus=$(getconf _NPROCESSORS_ONLN)"
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "disruptor: $DIS"
  echo "java: $("$J8/bin/java" -version 2>&1 | head -1)"
  echo "params: seconds_per_part=$SECS threads=$THREADS"
  echo "== log4j2.component.properties"
  cat "$WORK/log4j2.component.properties"
  cd "$WORK"
  mkdir -p classes
  "$J8/bin/javac" -nowarn -d classes -cp "$CP" "$HERE/src/main/java/org/apache/logging/log4j/core/async/Repro4009.java"
  echo "== P1 TimeoutBlockingWaitStrategy alone, P2 real AsyncLogger with the reporter's properties; deadlock check every 1 s, stall = 5 s without progress"
  set +e
  "$J8/bin/java" -Xmx256m -cp "classes:.:$CP" org.apache.logging.log4j.core.async.Repro4009 "$SECS" "$THREADS" 2>&1 | head -c 20000
  echo "exit: ${PIPESTATUS[0]} (0 = no deadlock, 2 = deadlock, 3 = stall)"
} 2>&1 | tee "$OUT/result.txt"
