#!/usr/bin/env bash
set -euo pipefail
usage="usage: run.sh <version> | run.sh head|base|s1|s1b|s2|alt4576 | run.sh perf <rounds>"
MODE="${1:?$usage}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
jars() {
  local d
  case "$1" in
    head) d="$HERE/target/jars-head-3caa7e8f63" ;;
    base) d="$HERE/target/jars-base-ea152e344e" ;;
    s1) d="$HERE/target/jars-s1-head-plus-rraf-null" ;;
    s1b) d="$HERE/target/jars-s1b-head-plus-rraf-null-and-size" ;;
    s2) d="$HERE/target/jars-s2-clear-in-createFileAfterRollover" ;;
    alt4576) d="$HERE/target/jars-alt-pr4576-e1a25b66fc" ;;
    *) d= ;;
  esac
  if [ -n "$d" ]; then
    API=$(ls "$d"/log4j-api-*.jar); CORE=$(ls "$d"/log4j-core-*.jar)
  else
    API="$M2/log4j-api/$1/log4j-api-$1.jar"; CORE="$M2/log4j-core/$1/log4j-core-$1.jar"
  fi
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "missing jar for $1: $API $CORE" >&2; exit 1; }
  C="$HERE/target/classes-$1"
  mkdir -p "$C"
  "$JH/bin/javac" -nowarn --release 8 -cp "$API:$CORE" -d "$C" src/main/java/Repro.java
  CP="$C:$API:$CORE"
}

scenario() {
  local cfg=$1 mode=$2; shift 2
  local d; d=$(mktemp -d "${TMPDIR:-/tmp}/pr4579.XXXXXX")
  echo "== $mode with $cfg"
  "$JH/bin/java" -Drepro.dir="$d" -Dlog4j2.configurationFile="$HERE/src/main/resources/$cfg" ${SIZE:+-Drepro.size="$SIZE"} \
    -cp "$CP" Repro "$mode" "$@" 2>&1 | grep -vE "^\s+at |^\s+\.\.\. [0-9]+ more" | cut -c1-200 | head -40
  chmod -R u+w "$d"
  find "$d" -type f -delete
  rmdir "$d"
}

case "$MODE" in
  perf)
    ROUNDS="${2:-7}"
    mkdir -p "$OUT/perf"
    {
      echo "#### perf · $(date '+%Y-%m-%d %H:%M:%S %Z') · $(uname -srm) · $("$JH/bin/java" -version 2>&1 | head -1)"
      echo "#### RollingFile, PatternLayout %m%n, immediateFlush=true (default), bufferedIO=true (default), 1 thread, 60-byte lines, 200000 warm-up + 1000000 measured events per JVM"
      for r in $(seq 1 "$ROUNDS"); do
        for L in ${ORDER:-base head}; do
          jars "$L"
          printf 'round %s %s ' "$r" "$L"
          SIZE="10 GB" scenario rf.xml perf 200000 1000000 | grep '^RESULT'
        done
      done
    } | tee "$OUT/perf/result.txt"
    ;;
  *)
    jars "$MODE"
    mkdir -p "$OUT/$MODE"
    {
      echo "#### $MODE · $(date '+%Y-%m-%d %H:%M:%S %Z') · $(uname -srm) · $("$JH/bin/java" -version 2>&1 | head -1)"
      echo "log4j-api: $API"
      echo "log4j-core: $CORE"
      scenario rf.xml lock
      scenario rraf.xml lock
      scenario rf.xml lockroll
      scenario rraf.xml lockroll
      scenario rf.xml sizefail
    } | tee "$OUT/$MODE/result.txt"
    ;;
esac
