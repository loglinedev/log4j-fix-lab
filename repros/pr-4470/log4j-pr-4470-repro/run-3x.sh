#!/bin/bash
set -euo pipefail
V="${1:-3.0.0-beta3}"
cd "$(dirname "$0")"
OUT="../output/$V"; mkdir -p "$OUT"
mvn -q -f pom-3x.xml -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/3x/cp.txt >/dev/null
CP="target/3x/classes:$(cat target/3x/cp.txt)"
{ echo "version=$V"; echo "jars=$(tr ':' '\n' <<<"$CP" | grep -oE '(log4j-[a-z-]+|disruptor)-[0-9][^/]*\.jar' | tr '\n' ' ')"; } > "$OUT/result.txt"
java -Xmx256m -Dlog4j.configuration.location=target/3x/classes/log4j2.xml -Dlog4j.statusLogger.level=WARN \
  -Dlog4j.loggerContext.selector=org.apache.logging.log4j.async.logger.AsyncLoggerContextSelector \
  -Dlog4j.async.logger.ringBuffer.size=128 -Dlog4j.async.queueFullPolicy.type=AlwaysSynchronousPolicy \
  -cp "$CP" Repro 2>&1 >"$OUT/stdout.txt" | head -c 20000 >"$OUT/status.txt" || true
{ sed 's/^/  /' "$OUT/stdout.txt"; echo "  status-logger (lines, first):"; echo "    $(wc -l < "$OUT/status.txt" | tr -d ' ') $(head -1 "$OUT/status.txt" | cut -c1-200)"; } >> "$OUT/result.txt"
cat "$OUT/result.txt"
