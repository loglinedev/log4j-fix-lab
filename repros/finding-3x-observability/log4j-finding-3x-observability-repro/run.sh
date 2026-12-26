#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
L="${2:-$V}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
AGENT_VERSION=2.34.0
rm -rf target boot/target
mvn -q -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
mvn -q dependency:copy -Dartifact=io.opentelemetry.javaagent:opentelemetry-javaagent:$AGENT_VERSION -DoutputDirectory=target/agent >>"$OUT/build.txt" 2>&1
(cd boot && mvn -q -Dcore.version="$V" -Dapi.version="$API" package -DskipTests dependency:build-classpath -Dmdep.outputFile=target/cp.txt) >>"$OUT/build.txt" 2>&1 || { echo "boot build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
echo "$CP" | tr ':' '\n' | grep -E 'log4j|opentelemetry-(api|sdk)-[0-9]|micrometer-(core|tracing)-[0-9]|ecs' | xargs -n1 basename | sort > "$OUT/classpath.txt"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
J="java -Duser.timezone=UTC"
$J $(cfg otel-appender.xml) -cp "$CP" probe.OtelAppenderMain >"$OUT/otel-appender.txt" 2>&1
$J -javaagent:target/agent/opentelemetry-javaagent-$AGENT_VERSION.jar -Dotel.logs.exporter=console -Dotel.traces.exporter=none -Dotel.metrics.exporter=none -Dotel.service.name=probe $(cfg plain.xml) -cp "$CP" probe.OtelAgentMain >"$OUT/otel-agent.txt" 2>&1
$J $(cfg elastic-ecs.xml) -cp "$CP" probe.EcsMain >"$OUT/elastic-ecs-layout.txt" 2>&1
$J $(cfg jtl-ecs.xml) -cp "$CP" probe.EcsMain >"$OUT/jtl-ecs-template.txt" 2>&1
$J $(cfg plain.xml) -cp "$CP" probe.MetricsMain >"$OUT/micrometer-metrics.txt" 2>&1
$J $(cfg plain.xml) -cp "$CP" probe.TracingMain >"$OUT/micrometer-tracing.txt" 2>&1
$J -cp "boot/target/classes:$(cat boot/target/cp.txt)" probe.App >"$OUT/spring-boot-structured.txt" 2>&1
verdict() { if eval "$2"; then echo "PASS  $1"; else echo "FAIL  $1"; fi; }
{
  echo "log4j-core $V, $(java -version 2>&1 | head -1)"
  verdict "OTel appender exports 2 records with the trace id" "grep -q '^EXPORTED=2' '$OUT/otel-appender.txt'"
  verdict "OTel Java agent $AGENT_VERSION exports the log record" "grep -q \"ERROR 'boom'\" '$OUT/otel-agent.txt'"
  verdict "OTel Java agent puts trace_id in the MDC" "grep -q 'mdc={.*trace_id=' '$OUT/otel-agent.txt'"
  verdict "Elastic ecs-layout 1.8.0 writes ECS JSON" "grep -q '\"message\":\"boom\"' '$OUT/elastic-ecs-layout.txt'"
  verdict "Built-in EcsLayout.json writes ECS JSON" "grep -q '\"message\":\"boom\"' '$OUT/jtl-ecs-template.txt'"
  verdict "Micrometer Log4j2Metrics counts 2 errors" "grep -q '^COUNTER error=2.0' '$OUT/micrometer-metrics.txt'"
  verdict "Micrometer Tracing puts traceId in the MDC" "grep -q 'mdc={.*traceId=' '$OUT/micrometer-tracing.txt'"
  verdict "Spring Boot 4.2 structured logging (ecs) writes JSON" "grep -q '^{\"@timestamp\".*\"message\":\"boom\"' '$OUT/spring-boot-structured.txt'"
  echo "ecs.version from built-in template: $(grep -o '\"ecs.version\":\"[^\"]*\"' "$OUT/jtl-ecs-template.txt" | head -1)"
  echo "\"message\" keys in one built-in template line with an MDC key named message: $(head -1 "$OUT/jtl-ecs-template.txt" | grep -o '\"message\":' | wc -l | tr -d ' ')"
  echo "first error line per failing check:"
  grep -m1 -H -E 'NoSuchMethodError|NoClassDefFoundError|FAILED' "$OUT"/*.txt | sed "s#$OUT/##" | cut -c1-260 || true
} | tee "$OUT/summary.txt"
exit 0
