#!/bin/bash
set -uo pipefail
USAGE="usage: run.sh <log4j version | dir with log4j-api and log4j-core jars> [commons-compress version, default 1.27.1] [zstd-jni version, default 1.5.7-24] [label]"
ARG="${1:?$USAGE}"
CC="${2:-1.27.1}"
ZS="${3:-1.5.7-24}"
L="${4:-$(basename "$ARG")-cc$CC-zstd$ZS}"
STATUS="${STATUS:-WARN}"
BASELINE=2.26.1
cd "$(dirname "$0")"
OUT="$(pwd)/../output/$L"
if [ -e "$OUT" ]; then mkdir -p "$(pwd)/../output/.previous"; mv "$OUT" "$(pwd)/../output/.previous/$L.$$"; fi
mkdir -p "$OUT" target/cp
if [ -d "$ARG" ]; then RESOLVE="$BASELINE"; else RESOLVE="$ARG"; fi
if [ ! -d target/classes ] || [ ! -f target/classes/Repro.class ]; then
  mvn -q -Dlog4j.version="$BASELINE" package >/dev/null || { echo "compile failed"; exit 2; }
fi
CPF="target/cp/$RESOLVE-$CC-$ZS.txt"
if [ ! -s "$CPF" ]; then
  mvn -q -Dlog4j.version="$RESOLVE" -Dcommons-compress.version="$CC" -Dzstd.version="$ZS" \
    dependency:build-classpath -Dmdep.outputFile="$CPF" >/dev/null 2>"$OUT/resolve-error.txt" \
    || { echo "RESOLVE-FAILED log4j=$RESOLVE cc=$CC zstd=$ZS" | tee "$OUT/result.txt"; head -c 2000 "$OUT/resolve-error.txt"; exit 3; }
fi
CP="target/classes"
for e in $(tr ':' ' ' < "$CPF"); do
  b=$(basename "$e")
  if [ -d "$ARG" ] && [[ "$b" == log4j-api-* || "$b" == log4j-core-* ]]; then
    a=${b%%-[0-9]*}
    r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | grep -v -e sources -e tests -e javadoc | head -1)
    [ -n "$r" ] || { echo "no $a jar in $ARG"; exit 4; }
    CP="$CP:$r"
  else
    CP="$CP:$e"
  fi
done
tr ':' '\n' <<<"$CP" | grep -E 'log4j-|commons-|zstd|xz' | xargs -n1 basename > "$OUT/classpath.txt"
mkdir -p "$OUT/reporter"
ABS=""; for e in $(tr ':' ' ' <<<"$CP"); do case "$e" in /*) ABS="$ABS:$e" ;; *) ABS="$ABS:$(pwd)/$e" ;; esac; done
( cd "$OUT/reporter" && java -Dlog4j2.configurationFile=log4j2-reporter.xml -Dlog4j2.StatusLogger.level="$STATUS" \
  -cp "${ABS#:}" ReporterSteps 2> >(head -c 60000 > "$OUT/reporter/status.txt") | head -c 20000 | tee "$OUT/reporter/result.txt" )
if command -v zstd >/dev/null && [ -s "$OUT/reporter/logs/app-1.log.zst" ]; then
  zstd -dc "$OUT/reporter/logs/app-1.log.zst" 2>/dev/null | cmp -s - "$OUT/reporter/expected-app-1.txt" && echo "REPORTER zstd-cli: bytes equal" | tee -a "$OUT/reporter/result.txt"
fi
grep -m2 -E 'NoSuchMethodError|NoClassDefFoundError' "$OUT/reporter/status.txt" | cut -c1-220
java -Dlog4j2.configurationFile=log4j2.xml -Dlogdir="$OUT" -Dlog4j2.StatusLogger.level="$STATUS" \
  -cp "$CP" Repro "$OUT" 2> >(head -c 60000 > "$OUT/status.txt") | head -c 60000 | tee "$OUT/result.txt"
if command -v zstd >/dev/null; then
  for z in "$OUT"/zst*/app-[0-9].log.zst; do
    [ -e "$z" ] || continue
    c=$(basename "$(dirname "$z")"); i=$(basename "$z" | sed -E 's/app-([0-9]).*/\1/')
    if [ -s "$z" ] && zstd -dc "$z" 2>/dev/null | cmp -s - "$OUT/expected/$c-$i.txt"; then v="bytes equal"; else v="NOT EQUAL ($(stat -f %z "$z") B archive)"; fi
    echo "zstd-cli $c app-$i: $v"
  done > "$OUT/zstd-cli.txt"
  echo "zstd-cli $(zstd --version | grep -oE 'v[0-9.]+') bytesEqual=$(grep -c 'bytes equal' "$OUT/zstd-cli.txt")/$(grep -c . "$OUT/zstd-cli.txt")" | tee -a "$OUT/result.txt"
fi
