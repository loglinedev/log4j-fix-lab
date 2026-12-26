#!/bin/bash
# usage: run.sh <log4j version> [label]
#        run.sh head <dir with log4j-api and log4j-core jars of a build> <label>
# Writes ../output/run-<label>.txt. The log files land in ../output/files-<label>/target/.
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <jar dir> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  mvn -q -o package >/dev/null
  CP="$HERE/target/classes"
  for a in log4j-api log4j-core; do
    f=$(ls "$J"/$a-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
    [ -n "$f" ] && [ -s "$f" ] || { echo "no $a jar in $J" >&2; exit 2; }
    CP="$CP:$f"
  done
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="$HERE/target/classes:$(cat target/cp.txt)"
fi
WORK="$HERE/../output/files-$L"; mkdir -p "$WORK/target"
cd "$WORK"
{
  echo "label=$L"
  echo "log4j jars: $(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"
  echo
  echo "== 1. reporter's steps: <MemoryMappedFile immediateFlush=\"true\">, read getImmediateFlush()"
  java -Xmx128m -Dlog4j2.StatusLogger.level=WARN -cp "$CP" org.apache.logging.repro.Main 2>&1 | head -c 8000
  echo
  echo "== 2. minimal case: builder only, 100 events, count MemoryMappedFileManager.flush() = MappedByteBuffer.force()"
  java -Xmx128m -Dlog4j2.StatusLogger.level=WARN -cp "$CP" org.apache.logging.repro.Minimal 2>&1 | head -c 8000
} | tee "$HERE/../output/run-$L.txt"
