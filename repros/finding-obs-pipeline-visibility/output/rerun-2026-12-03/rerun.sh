#!/bin/bash
set -uo pipefail
V="${1:?usage: rerun.sh <log4j core version> <events> <project dir> <out dir>}"
N="${2:?events}"
P="${3:?project dir}"
OUT="${4:?out dir}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
PROFILE=""; case "$V" in 3.*) PROFILE="-Pline3x";; esac
mkdir -p "$OUT"
cd "$P" || exit 1
rm -rf target
mvn -q -o $PROFILE -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt 2>&1 | head -c 4000 >"$OUT/build.txt"
[ -s target/cp.txt ] || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
SMALL="-Dlog4j2.asyncLoggerConfigRingBufferSize=128 -Dlog4j.async.logger.ringBuffer.size=128"
DISCARD="-Dlog4j2.asyncQueueFullPolicy=Discard -Dlog4j2.discardThreshold=INFO -Dlog4j.async.queueFullPolicy.type=Discard -Dlog4j.async.queueFullPolicy.discardThreshold=INFO"
run() {
  local name="$1"; shift
  perl -e 'alarm shift; exec @ARGV' 60 java -Xmx256m "$@" 2>&1 | head -c 20000 >"$OUT/$name.txt"
  if ! grep -q '^SENT' "$OUT/$name.txt"; then echo "no SENT line in $name, stopping"; head -c 1500 "$OUT/$name.txt"; exit 1; fi
}
run queue-full-discard $SMALL $DISCARD $(cfg async-file.xml) -Dprobe.file=target/discard.log -cp "$CP" probe.Saturate "$N"
run queue-full-discard-default-status $SMALL $DISCARD $(cfg async-file-default-status.xml) -Dprobe.file=target/discard-ds.log -cp "$CP" probe.Saturate "$N"
run queue-full-default $SMALL $(cfg async-file.xml) -Dprobe.file=target/default.log -cp "$CP" probe.Saturate "$N"
run failing-appender $(cfg failing-appender.xml) -cp "$CP" probe.Saturate 1000
{
  echo "log4j-core $V, log4j-api $API, $(java -version 2>&1 | head -1), events=$N, $(date -u +%Y-%m-%dT%H:%MZ)"
  for F in queue-full-discard queue-full-discard-default-status queue-full-default failing-appender; do
    echo "== $F"
    echo "STDERR_STDOUT_LINES_NOT_FROM_PROBE $(grep -c -v -E '^(SENT|DELIVERED|LOST|JMX_MBEANS|JMX |MICROMETER|REFLECTION|STATUS)' "$OUT/$F.txt")"
    grep -E '^(SENT|DELIVERED|LOST|JMX_MBEANS|MICROMETER|REFLECTION|STATUS)' "$OUT/$F.txt" | grep -v -E '^STATUS DEBUG' | cut -c1-230
  done
} >"$OUT/summary.txt"
rm -rf target
cat "$OUT/summary.txt"
