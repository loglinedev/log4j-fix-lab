#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with log4j-api and log4j-core jars> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
  CORE=$(ls "$J"/log4j-core-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "no head jars in $J" >&2; exit 2; }
  mvn -q package >/dev/null
  CP="$HERE/target/classes:$API:$CORE"
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="${COMPILE_VERSION:-$V}" package >/dev/null
  mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="$HERE/target/classes:$(cat target/cp.txt)"
fi
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
echo "classpath: $CP" > "$OUT/result.txt"
for s in ${SCENARIOS:-P1 P2 P3 P4 P5 P6 P7 P8 P9 P10 P11}; do
  WORK=$(mktemp -d "$HERE/target/work-$s-XXXXXX")
  cp src/main/resources/base.xml src/main/resources/overlay.xml "$WORK/"
  cp src/main/resources/overlay.xml "$WORK/overlay.orig"
  echo "== $s" | tee -a "$OUT/result.txt"
  MAIN=Repro; ARG="$s"
  (cd "$WORK" && java -Xmx128m -cp "$CP" $MAIN $ARG 2>&1 | head -c 20000) | tee -a "$OUT/result.txt"
done
