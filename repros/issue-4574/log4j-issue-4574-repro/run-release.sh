#!/usr/bin/env bash
set -euo pipefail
usage="usage: run-release.sh <version> | run-release.sh <dir with log4j-api-*.jar and log4j-core-*.jar> <label>"
A="${1:?$usage}"
cd "$(dirname "$0")"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
if [ -d "$A" ]; then
  L="${2:?$usage}"; API="$(ls "$A"/log4j-api-*.jar | head -1)"; CORE="$(ls "$A"/log4j-core-*.jar | head -1)"
else
  L="$A"; API="$M2/log4j-api/$A/log4j-api-$A.jar"; CORE="$M2/log4j-core/$A/log4j-core-$A.jar"
fi
[ -s "$API" ] && [ -s "$CORE" ] || { echo "missing jar: $API $CORE" >&2; exit 1; }
OUT="../output/$L"; C="target/classes-$L"
mkdir -p "$OUT" "$C"
{
  echo "#### $L · $(date '+%Y-%m-%d %H:%M:%S %Z') · $(uname -srm) · $("$JH/bin/java" -version 2>&1 | head -1)"
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  "$JH/bin/javac" -nowarn --release 11 -cp "$API:$CORE" -d "$C" src/main/java/Issue4574Repro.java
  for s in R1-RollingFile-control R1-RollingFile-failure R2-RollingRandomAccessFile-control R2-RollingRandomAccessFile-failure; do
    echo "== $s"
    "$JH/bin/java" -cp "$C:$API:$CORE" Issue4574Repro "$s" 2>&1 | grep -vE "^\s+at |^\s+\.\.\. [0-9]+ more|^$" | awk '/^(STEP|RESULT)/{print; next} n<10{print; n++}' || true
  done
} | tee "$OUT/result.txt"
