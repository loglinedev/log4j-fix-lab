#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version>}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
EXCLUDE='none/**'; TEMPLATES="OtlpStock OtlpSyslogSeverity OtlpWithResolvers"
ALLOC="MessageOnly OneLookup EcsLayout GelfLayout LogstashJsonEventLayoutV1 GcpLayout OtlpStock OtlpWithResolvers OtlpWithResolversConstant"
case "$V" in 3.*) EXCLUDE='probe/otlp/**'; TEMPLATES="OtlpStock OtlpSyslogSeverity"; ALLOC="MessageOnly OneLookup EcsLayout GelfLayout LogstashJsonEventLayoutV1 GcpLayout OtlpStock";; esac
rm -rf target
mvn -q -Dcore.version="$V" -Dapi.version="$API" -Dprobe.exclude="$EXCLUDE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
NO_OTEL="$(echo "$CP" | tr ':' '\n' | grep -v 'opentelemetry-log4j-context-data' | tr '\n' ':')"
echo "$CP" | tr ':' '\n' | grep -E 'log4j|opentelemetry-(api|sdk|proto)-[0-9]' | xargs -n1 basename | sort > "$OUT/classpath.txt"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
{
  echo "log4j-core $V, $(java -version 2>&1 | head -1)"
  for T in $TEMPLATES; do
    java -Dprobe.out="$OUT" -Dotel.service.name=orders $(cfg "$T.xml") -cp "$CP" probe.Emit >"$OUT/$T.emit.txt" 2>&1
    java -cp "$CP" probe.Validate "$OUT/$T.jsonl" >"$OUT/$T.validate.txt" 2>&1
    echo "$T: $(tail -1 "$OUT/$T.validate.txt")"
  done
  echo "bytes allocated per event, 200000 events after 100000 warm-up, File appender on /dev/null, no OpenTelemetry provider on the class path:"
  for T in $ALLOC; do
    java -Xmx512m -Dprobe.template="$T" $(cfg alloc.xml) -cp "$NO_OTEL" probe.Alloc "$T" 2>&1 | tail -1
  done
  echo "same, with opentelemetry-log4j-context-data-2.17-autoconfigure on the class path and no span active:"
  for T in MessageOnly EcsLayout; do
    java -Xmx512m -Dprobe.template="$T" $(cfg alloc.xml) -cp "$CP" probe.Alloc "$T" 2>&1 | tail -1
  done
} | tee "$OUT/summary.txt"
rm -rf target
exit 0
