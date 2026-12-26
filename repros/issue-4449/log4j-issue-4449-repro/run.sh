#!/bin/bash
set -euo pipefail
L="${1:?usage: run.sh <version | label> [jar dir with log4j-api and log4j-core of one build]; 2.26.1 = release from Maven Central}"
J="${2:-}"
cd "$(dirname "$0")"
OUT="../output/$L"
RUN="$OUT/$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$RUN/logs"
mvn -q -Dlog4j.version=2.26.1 package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
if [ -n "$J" ]; then
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
else
  API=$(tr ':' '\n' < target/cp.txt | grep 'log4j-api-2.26.1.jar'); CORE=$(tr ':' '\n' < target/cp.txt | grep 'log4j-core-2.26.1.jar')
fi
test -s "$API" && test -s "$CORE"
CP="target/classes:$API:$CORE"
R="$OUT/result.txt"
echo "label=$L run=$(basename "$RUN") api=$(basename "$API") core=$(basename "$CORE") sha1=$(shasum "$CORE" | cut -c1-12)" | tee "$R"
D="$RUN/logs"
java -Xmx128m -cp "$CP" Repro A "$D" 0 26000 30000 20000 2>&1 | head -c 60000 > "$RUN/A.txt"
PA=$(grep -o 'period=[0-9]*' "$RUN/A.txt" | cut -d= -f2)
ls -l "$D" > "$RUN/after-A.txt"
java -Xmx128m -cp "$CP" Repro B "$D" $((PA + 120000)) 49000 53000 25000 2>&1 | head -c 60000 > "$RUN/B.txt"
W=$(( $(grep -o 'logged=[0-9]*' "$RUN/A.txt" | cut -d= -f2) + $(grep -o 'logged=[0-9]*' "$RUN/B.txt" | cut -d= -f2) ))
java -Xmx64m -cp "$CP" Repro check "$D" "$W" "$PA" 2>&1 | head -c 60000 > "$RUN/check.txt"
{ grep -hE '^run=|ERROR' "$RUN/A.txt" "$RUN/B.txt" | cut -c1-200; cat "$RUN/check.txt"; } | tee -a "$R"
