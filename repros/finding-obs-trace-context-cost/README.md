# finding-obs-trace-context-cost: what it costs to carry trace ids into a log event

Status: not filed upstream. Measured 2026-12-02.

## What it checks

Log4j 2.27.0-SNAPSHOT adds `org.apache.logging.log4j.spi.TraceContextProvider` and trace fields on `LogEvent` (`apache/logging-log4j2#4171`, merged 2026-07-06). OpenTelemetry carries trace ids through a `ContextDataProvider` that builds a map for every event. The benchmark in `log4j-perf-test` (`AsyncTraceContextBenchmark`) passes string literals for the native case and never goes through a provider, so it cannot be quoted.

Here every route reads the ids of a real, current OpenTelemetry SDK span, and a route is measured only after `probe.Check` has found the span's trace id and span id in the written line.

| Route | Where the ids come from | Pattern |
|---|---|---|
| `none` | nowhere (baseline) | `%m%n` |
| `mdc` | `ThreadContext.put` once when the span is entered, as a tracing bridge does | `%X{trace_id} %X{span_id} %m%n` |
| `otelMap` | `opentelemetry-log4j-context-data-2.17-autoconfigure` 2.34.0 on the class path | `%X{trace_id} %X{span_id} %m%n` |
| `provider` | a 25-line `TraceContextProvider` that reads `Span.current().getSpanContext()` | `%traceId %spanId %m%n` |

`File` appender on `/dev/null`, `immediateFlush="false"`, one thread. Async means all loggers async (`AsyncLoggerContextSelector`, Disruptor 4.0.0).

## Commands

```
cd log4j-finding-obs-trace-context-cost-repro
./run.sh 2.27.0-SNAPSHOT
```

Java 17.0.14, macOS arm64, 8 cores, JMH 1.37 with `-f 2 -wi 3 -w 2s -i 5 -r 2s -prof gc`. `output/2.27.0-SNAPSHOT/result.txt` is the table below; `check.txt` holds the id checks.

## Results

| Route | Sync, events/ms | Sync, B/event | Async, events/ms | Async, B/event |
|---|---|---|---|---|
| `none` | 6064 ± 660 | 12 ± 19 | 4829 ± 224 | 0 |
| `mdc` | 5041 ± 224 | 68 ± 19 | 4743 ± 84 | 56 |
| `otelMap` | 3120 ± 108 | 480 | 2968 ± 391 | 488 ± 51 |
| `provider` | 4528 ± 175 | 0 | 4187 ± 375 | 0 |

All four routes print the span's ids, sync and async (`ids_in_output=true`; `none` prints none, as intended).

Late registration: with Log4j already started and one event logged, `TraceContextProviderService.setActiveProvider(...)` takes effect on the next event, sync and async (`LATE ... before=false after=true`).

## Reading

- Against OpenTelemetry's map route the provider route was 45 % faster synchronous (4528 against 3120) and 41 % faster async (4187 against 2968) in this run. Do not quote those percentages: an unchanged re-run moved two synchronous cells outside the reported error. Over seven forks (`VERIFY.md`) the gap is 40 to 70 %, which is 90 to 145 ns per event with a sink on `/dev/null`. The allocation gap is stable: 0 to 24 bytes per event against 456 to 520.
- Against ids kept in the thread context by the application, the provider route was 10 to 12 % slower in this run (sync 4528 against 5041; async 4187 against 4743, which is inside the async error); pooled over seven forks it is about 7 % slower. It saves 56 to 68 bytes per event. The provider is asked three times per event (trace id, span id, flags), each call reads `System.getProperties()` first and each `Span.current()` is a context lookup.
- On 2.27.0-SNAPSHOT the explicit readers of the new fields are the pattern converters (`%traceId`, `%spanId`). `JsonLayout` prints them too, because Jackson picks up the new getters. JSON Template Layout cannot until `#4175` (open since 2026-07-06, no review) lands, and OpenTelemetry's appender reads the ids from its own context, not from the event.
- A provider can be registered after Log4j has started. That does not answer OpenTelemetry's reports. `open-telemetry/opentelemetry-java-instrumentation#21184` (open, 2026-11-03; narrow trigger: `log4j-jpl` plus the Prometheus exporter) has its own open fix, pull request `#21259`, which needs no Log4j API. `#13739` (opened 2025-04-18, closed 2025-05-05 as not planned) has a different cause. Both want the ids in the context data, which a typed field does not give.
- `open-telemetry/opentelemetry-java-instrumentation#21248` (open, 2026-11-07, by a maintainer): ids that travel in the context map are picked up again as log attributes. Typed fields on the event do not have that problem. The issue calls itself source-identified and not yet reproduced, and its plan keeps the ids in the context data.
- Two defects found by the re-run (`VERIFY.md`), both in unreleased code: the fields stay empty with all-async loggers when `AsyncLoggerContext.setUseThreadLocals(false)` is in effect, which `log4j-web` and `log4j-jakarta-web` set; and `setActiveProvider` stores the provider object in the system properties, after which `System.getProperties().store(...)` and `.list(...)` throw `ClassCastException`.
- Not measured: more than one thread, JSON output, Micrometer and Brave bridges, an OpenTelemetry-side implementation of the provider.
