#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with log4j-api and log4j-core jars> <label>}"
cd "$(dirname "$0")"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  API=$(ls "$J"/log4j-api-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
  CORE=$(ls "$J"/log4j-core-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "no head jars in $J" >&2; exit 2; }
  mvn -q package >/dev/null
  CP="target/classes:$API:$CORE"
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="${COMPILE_VERSION:-$V}" package >/dev/null
  mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="target/classes:$(cat target/cp.txt)"
fi
OUT="../output/$L"; mkdir -p "$OUT" target/work
echo "classpath: $CP" > "$OUT/result.txt"
for s in ${SCENARIOS:-S1 S2 S3 S4 S5 S6 S7 S8}; do
  echo "== $s" | tee -a "$OUT/result.txt"
  java -Xmx128m -cp "$CP" Repro "$s" "$PWD/target/work" 2>&1 | head -c 20000 | tee -a "$OUT/result.txt"
done
