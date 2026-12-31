#!/bin/bash
set -uo pipefail
USAGE="usage: reach.sh <log4j release> <commons-compress version> <zstd-jni version> <runs> \"<settings>\""
V="${1:?$USAGE}"; CC="${2:?$USAGE}"; ZS="${3:?$USAGE}"; RUNS="${4:?$USAGE}"; CELLS="${5:?$USAGE}"
export MAVEN_OPTS="-Xmx256m"
cd "$(dirname "$0")"
HERE="$(pwd)"
BASE="$HERE/../output/reach-$V"
mkdir -p "$BASE" target/cp
if [ ! -f target/classes/Reach.class ]; then
  mvn -q -Dlog4j.version=2.26.1 package 2>&1 | head -c 4000
  [ -f target/classes/Reach.class ] || { echo "compile failed"; exit 2; }
fi
CPF="target/cp/$V-$CC-$ZS.txt"
if [ ! -s "$CPF" ]; then
  mvn -q -Dlog4j.version="$V" -Dcommons-compress.version="$CC" -Dzstd.version="$ZS" \
    dependency:build-classpath -Dmdep.outputFile="$CPF" 2>&1 | head -c 4000
  [ -s "$CPF" ] || { echo "RESOLVE-FAILED log4j=$V cc=$CC zstd=$ZS"; exit 3; }
fi
CP="$HERE/target/classes:$(cat "$CPF")"
J="$BASE/jars-cc$CC-zstd$ZS.txt"
: > "$J"
for e in $(tr ':' ' ' < "$CPF"); do
  case "$(basename "$e")" in
    log4j-*|commons-compress-*|zstd-jni-*) echo "$(shasum -a 256 "$e" | cut -d' ' -f1)  $(basename "$e")" >> "$J" ;;
  esac
done
for cell in $CELLS; do
  OUT="$BASE/$cell-cc$CC-zstd$ZS"
  rm -rf "$OUT"; mkdir -p "$OUT"
  pass=0
  for run in $(seq 1 "$RUNS"); do
    W="$OUT/work"; rm -rf "$W"; mkdir -p "$W"
    R="$OUT/run-$run.txt"
    j() { ( cd "$W" && java -Xmx256m -Dlog4j2.configurationFile="$HERE/src/main/resources/reach/$cell.xml" \
        -Dlog4j2.StatusLogger.level=WARN -cp "$CP" Reach logs "$@" 2> >(head -c 20000 | sed "s|$HOME|~|g" > "$OUT/status-$run.txt") | head -c 20000 ); }
    case "$cell" in
      reporter)       j 1 2100000 0 true > "$R" ;;
      time-based|cron) j 1 0 1500 true > "$R" ;;
      on-startup)     { j 1 500 0 false; j 501 500 0 true; } > "$R" ;;
      *)              j 1 3500 0 true > "$R" ;;
    esac
    rm -rf "$W"
    grep -q '^REACH PASS' "$R" && pass=$((pass+1))
    [ -s "$OUT/status-$run.txt" ] || rm -f "$OUT/status-$run.txt"
  done
  echo "CELL $cell log4j=$V cc=$CC zstd=$ZS pass=$pass/$RUNS statusFiles=$(ls "$OUT" | grep -c '^status-')" | tee -a "$BASE/summary.txt"
done
