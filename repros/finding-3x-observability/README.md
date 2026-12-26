# Finding: observability integrations, Log4j 3.x against 2.x

Status: not filed upstream. Measured 2026-12-02. Related upstream issues: #1990 (2.x plugins on 3.x), #2033 (OpenTelemetry logging).

## What it checks

One classpath with `log4j-core`, `log4j-layout-template-json`, `log4j-slf4j2-impl` 2.26.1 and the integrations people use to ship logs:

- OpenTelemetry Log4j appender 2.34.0-alpha (`OtelAppenderMain`, in-memory exporter)
- OpenTelemetry Java agent 2.34.0 with the console log exporter (`OtelAgentMain`)
- Elastic `log4j2-ecs-layout` 1.8.0 (`EcsMain`, `cfg/elastic-ecs.xml`)
- the built-in `EcsLayout.json` template (`EcsMain`, `cfg/jtl-ecs.xml`)
- Micrometer `Log4j2Metrics` 1.18.0 (`MetricsMain`)
- Micrometer Tracing 1.8.0 with the OTel bridge (`TracingMain`)
- Spring Boot 4.2.0 with `logging.structured.format.console=ecs` (`boot/`)

Log4j API stays at 2.26.1 on both lines, as on `main`. Nothing leaves the machine: exporters are in-memory or console.

## Commands

```bash
cd log4j-finding-3x-observability-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

`3.0.0-SNAPSHOT` is `main` at `f8fe2dedd2`, installed locally with `./mvnw install -DskipTests`. Outputs: `output/<version>/summary.txt` and one file per check.

## Results (JDK 17.0.14, 2026-12-02)

| Check | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| OTel appender exports 2 records with the trace id | pass | pass |
| OTel Java agent exports the log record | pass | **fail**: nothing exported, no error |
| OTel Java agent puts `trace_id` in the MDC | pass | pass |
| Elastic `ecs-layout` writes ECS JSON | pass | **fail**: `NoSuchMethodError: EcsLayout.getStringBuilder()` |
| Built-in `EcsLayout.json` writes ECS JSON | pass | pass |
| Micrometer `Log4j2Metrics` counts events | pass | pass |
| Micrometer Tracing puts `traceId` in the MDC | pass | pass |
| Spring Boot structured logging (`ecs`) writes JSON | pass | **fail**: `NoSuchMethodError: AbstractStringLayout.<init>(Charset)`, output falls back to plain text |

Same on both lines: the built-in template reports `ecs.version` 1.2.0 (Spring Boot's own layout reports 8.11), and an MDC key named `message` produces a second `"message"` key in the JSON object.

## OpenTelemetry appender with async loggers on 2.26.1 (added 2026-12-02)

Question: when OpenTelemetry has its own Log4j appender, does trace context still travel through the thread context map?

```bash
cd log4j-finding-3x-observability-repro
mvn -q -Dcore.version=2.26.1 -Dapi.version=2.26.1 compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
CP="target/classes:$(cat target/cp.txt)"
java -cp "$CP" -Dlog4j2.configurationFile=cfg/otel-appender.xml probe.OtelAppenderMain
java -Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector -cp "$CP" -Dlog4j2.configurationFile=cfg/otel-appender.xml probe.OtelAppenderMain
```

| | Synchronous loggers | Async loggers |
|---|---|---|
| Records exported with the right trace id | 2 of 2 | 2 of 2 |
| Thread context map of the event | `{span_id=…, trace_flags=03, trace_id=…, user=alice}` | the same |
| Exported attributes | `user` plus `span_id`, `trace_flags`, `trace_id` a second time | the same |
| Same run without OpenTelemetry's context-data jar | 2 of 2, map is `{user=alice}` | 0 exported, `NoClassDefFoundError: …/contextdata/v2_17/internal/ContextDataKeys` |

The appender brings OpenTelemetry's `ContextDataProvider` as a dependency. It copies the three ids into the context map of every event, in both modes, and with `captureContextDataAttributes="*"` they are exported twice. With synchronous loggers the appender could do without it, because it reads the current span on the calling thread (last row). With async loggers it cannot: the appender runs on the background thread and the context map is the only carrier Log4j 2.26 offers. Output: `output/2.26.1-otel-async/`.

## Re-run 2026-12-03

Same three failures on `3.0.0-SNAPSHOT` (`main` at `f8fe2dedd2`, still its head): Spring Boot 4.2.0 structured logging, Elastic `ecs-layout` 1.8.0, OpenTelemetry Java agent 2.34.0 log export. Output: `output/recheck-2026-12-03/`. Spring Boot 4.2.0 is the newest release, and `StructuredLogLayout` on Spring Boot's main branch (`e2aab6f3be`) still calls `super(charset)`.
