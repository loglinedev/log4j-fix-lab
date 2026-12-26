#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version>}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
PROFILE=""; case "$V" in 3.*) PROFILE="-Pline3x";; esac
rm -rf target
mvn -q $PROFILE -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
SMALL="-Dlog4j2.asyncLoggerConfigRingBufferSize=128 -Dlog4j.async.logger.ringBuffer.size=128"
DISCARD="-Dlog4j2.asyncQueueFullPolicy=Discard -Dlog4j2.discardThreshold=INFO -Dlog4j.async.queueFullPolicy.type=Discard -Dlog4j.async.queueFullPolicy.discardThreshold=INFO"
JMX="-Dlog4j2.disableJmx=false"
java $SMALL $(cfg async-file.xml) -Dprobe.file=target/default.log -cp "$CP" probe.Saturate 200000 >"$OUT/queue-full-default.txt" 2>&1
java $SMALL $DISCARD $(cfg async-file.xml) -Dprobe.file=target/discard.log -cp "$CP" probe.Saturate 200000 >"$OUT/queue-full-discard.txt" 2>&1
java $SMALL $DISCARD $JMX $(cfg async-file.xml) -Dprobe.file=target/discard-jmx.log -cp "$CP" probe.Saturate 200000 >"$OUT/queue-full-discard-jmx-on.txt" 2>&1
java $(cfg failing-appender.xml) -cp "$CP" probe.Saturate 1000 >"$OUT/failing-appender.txt" 2>&1
{
  echo "log4j-core $V, $(java -version 2>&1 | head -1)"
  for F in queue-full-default queue-full-discard queue-full-discard-jmx-on failing-appender; do
    echo "== $F"
    grep -E '^(SENT|DELIVERED|LOST|JMX_MBEANS|JMX |MICROMETER|REFLECTION|STATUS)' "$OUT/$F.txt" | cut -c1-260
  done
} | tee "$OUT/summary.txt"
rm -rf target
exit 0
