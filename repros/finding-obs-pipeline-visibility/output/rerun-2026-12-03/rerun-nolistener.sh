#!/bin/bash
set -uo pipefail
V="${1:?version}"; N="${2:?events}"; P="${3:?project dir}"; OUT="${4:?out dir}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
PROFILE=""; case "$V" in 3.*) PROFILE="-Pline3x";; esac
mkdir -p "$OUT"; cd "$P" || exit 1; rm -rf target
mvn -q -o $PROFILE -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt 2>&1 | head -c 4000 >"$OUT/build-nolistener.txt"
[ -s target/cp.txt ] || { echo "build failed"; head -c 2000 "$OUT/build-nolistener.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
SMALL="-Dlog4j2.asyncLoggerConfigRingBufferSize=128 -Dlog4j.async.logger.ringBuffer.size=128"
DISCARD="-Dlog4j2.asyncQueueFullPolicy=Discard -Dlog4j2.discardThreshold=INFO -Dlog4j.async.queueFullPolicy.type=Discard -Dlog4j.async.queueFullPolicy.discardThreshold=INFO"
for C in async-file-default-status.xml async-file.xml; do
  F="$OUT/nolistener-$C.txt"
  perl -e 'alarm shift; exec @ARGV' 60 java -Xmx256m -Dprobe.noListener=true $SMALL $DISCARD $(cfg $C) -Dprobe.file=target/nl.log -cp "$CP" probe.Saturate "$N" 2>&1 | head -c 20000 >"$F"
  grep -q '^SENT' "$F" || { echo "no SENT line, stopping"; head -c 1500 "$F"; exit 1; }
  echo "== no status listener, $C, log4j-core $V, events=$N"
  grep -E '^(SENT|DELIVERED|LOST)' "$F" | tr '\n' ' '; echo
  echo "LINES_NOT_FROM_PROBE $(grep -c -v -E '^(SENT|DELIVERED|LOST|JMX_MBEANS|JMX |MICROMETER|REFLECTION|STATUS)' "$F")"
  grep -v -E '^(SENT|DELIVERED|LOST|JMX_MBEANS|JMX |MICROMETER|REFLECTION|STATUS)' "$F" | cut -c1-260 | head -5
done | tee "$OUT/summary-nolistener.txt"
rm -rf target
