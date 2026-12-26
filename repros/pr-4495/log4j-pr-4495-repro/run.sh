#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with the head jars> <label>   env: MAIN, GROUPS_ARG, JAVA_OPTS, RESULT, TZ_ID}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  mvn -q package >/dev/null
  CP="$HERE/target/classes"
  for a in log4j-api log4j-core log4j-layout-template-json log4j-1.2-api; do
    f=$(ls "$J"/$a-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
    [ -n "$f" ] && [ -s "$f" ] || { echo "no $a jar in $J" >&2; exit 2; }
    CP="$CP:$f"
  done
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="$HERE/target/classes:$(cat target/cp.txt)"
fi
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
java -Xmx128m -Duser.timezone="${TZ_ID:-UTC}" ${JAVA_OPTS:-} -cp "$CP" ${MAIN:-Sweep} ${GROUPS_ARG:-} 2>&1 | head -c 200000 | tee "$OUT/${RESULT:-result}.txt"
