#!/bin/bash
set -euo pipefail
L="${1:?usage: run.sh <label> [jar dir with log4j-api and log4j-core of one build]; label 2.26.1 = release from Maven Central}"
J="${2:-}"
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
echo "conf=${CONF:-cron.xml} evaluateOnStartup=${EVAL:-true} label=$L run=$(basename "$RUN") api=$(basename "$API") core=$(basename "$CORE") sha1=$(shasum "$CORE" | cut -c1-12)" | tee "$R"
scenario() {
  local S="$1" A_MS="$2" GAP_MS="$3"
  local D="$RUN/$S/logs"
  mkdir -p "$D"
  java -Xmx128m -Dconf="${CONF:-cron.xml}" -Deval="${EVAL:-true}" -cp "$CP" Repro A "$D" 0 1200 1600 "$A_MS" 2>&1 | head -c 60000 > "$RUN/$S-A.txt"
  local PA; PA=$(grep -o 'period=[0-9]*' "$RUN/$S-A.txt" | cut -d= -f2)
  ls -l "$D" > "$RUN/$S-after-A.txt"
  java -Xmx128m -Dconf="${CONF:-cron.xml}" -Deval="${EVAL:-true}" -cp "$CP" Repro B "$D" $((PA + GAP_MS)) 1200 1600 9000 2>&1 | head -c 60000 > "$RUN/$S-B.txt"
  local W; W=$(( $(grep -o 'logged=[0-9]*' "$RUN/$S-A.txt" | cut -d= -f2) + $(grep -o 'logged=[0-9]*' "$RUN/$S-B.txt" | cut -d= -f2) ))
  java -Xmx64m -cp "$CP" Repro check "$D" "$W" "$PA" 2>&1 | head -c 60000 > "$RUN/$S-check.txt"
  { echo "## $S"; grep -hE '^run=|ERROR' "$RUN/$S-A.txt" "$RUN/$S-B.txt" | cut -c1-200; cat "$RUN/$S-check.txt"; } | tee -a "$R"
}
scenario E1 1000 8000
scenario E2 4300 12000
