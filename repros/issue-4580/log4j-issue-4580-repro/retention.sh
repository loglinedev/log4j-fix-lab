#!/bin/bash
set -euo pipefail
USAGE="usage: retention.sh <dir with log4j-api and log4j-core jars> <label> [events] [runs]"
D="${1:?$USAGE}"; L="${2:?$USAGE}"; N="${3:-5000}"; RUNS="${4:-5}"
cd "$(dirname "$0")"
HERE="$PWD"
API="$(ls "$D"/log4j-api-*.jar | head -1)"; CORE="$(ls "$D"/log4j-core-*.jar | head -1)"
OUT="$HERE/../output/retention-$L"; mkdir -p "$OUT" "$HERE/target"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
cp src/main/java/RetentionRepro.java "$WORK/"
cd "$WORK"
javac -cp "$API:$CORE" RetentionRepro.java
{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "jars: $(basename "$API") $(basename "$CORE")"
  echo "java: $(java -version 2>&1 | head -1)"
  for rule in name-only age count; do
    for run in $(seq 1 "$RUNS"); do
      java -Xmx128m -Dlog4j2.StatusLogger.level=ERROR -cp "$API:$CORE:." RetentionRepro "$rule" "$N" 2>&1 | head -c 4000 || true
    done
  done
} 2>&1 | tee "$OUT/result.txt"
