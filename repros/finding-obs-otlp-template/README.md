# finding-obs-otlp-template: can Log4j write OpenTelemetry (OTLP) JSON with no extra dependency?

Status: not filed upstream. Measured 2026-12-02.

## What it checks

`apache/logging-log4j2#2033` (open; its 6 thumbs up are on the 2023 issue body, which asks for a `log4j-otel` bridge) carries a request from 2026-09-16 for "a JSON layout template similar to EcsLayout.json aligning with the OTEL log model". Log4j ships JSON Template Layout templates for ECS, GELF, Logstash and Google Cloud, none for OpenTelemetry.

1. Whether a template built only from the stock resolvers can emit one OTLP `LogsData` JSON object per line, the format of the OpenTelemetry file exporter and of the collector's `otlp_json_file` receiver.
2. What is missing, shown by adding the two smallest resolvers that close the gap.
3. Bytes allocated per event for every built-in template and for the OTLP ones.

Each line is checked by `probe.Validate`: it must parse with the official `opentelemetry-proto` `LogsData` JSON parser, carry an integer `severityNumber` equal to the OpenTelemetry value for its level, have no attribute without a value, and have a 32/16 hex `traceId`/`spanId` when one is present.

The collector itself was not run (the binary download was not permitted in this session). The parser is a generic protobuf JSON parser, so it shows that a line maps onto `LogsData`; it does not show that an OTLP receiver accepts it. The other rules are my own reading of the specification.

## Commands

```
cd log4j-finding-obs-otlp-template-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

Java 17.0.14, macOS arm64. Output lands in `output/<version>/`; `summary.txt` is the table below.

## Results

Valid OTLP records out of 5 events (trace, info with parameters, warn with thread context and a newline, error with exception inside a real OpenTelemetry span, fatal):

| Template | 2.26.1 | 3.0.0-SNAPSHOT | Why it fails |
|---|---|---|---|
| `OtlpStock.json` (stock resolvers only) | 0 of 5 | 0 of 5 | no `severityNumber`; an attribute entry cannot be dropped when its value is absent, so `{"key":"exception.type"}` is written with no value; the thread context map cannot be written as a key/value list, and `stringified` on the `mdc` resolver stringifies the values, not the map, so a JSON object lands where OTLP wants a string |
| `OtlpSyslogSeverity.json` (adds the `level` resolver's severity code) | 0 of 5 | 0 of 5 | the only number the `level` resolver knows is the Syslog code: INFO is 6, OpenTelemetry wants 9; FATAL is 1, OpenTelemetry wants 21 |
| `OtlpWithResolvers.json` (adds `otlpSeverity` and `otlpAttributes`: two resolvers with their factories, 4 classes, 168 lines) | 5 of 5 | not built (the plugin annotations differ on 3.x) | |

What works with stock resolvers: the `resourceLogs` / `scopeLogs` / `logRecords` wrapper, `timeUnixNano` (`timestamp` resolver with `epoch.unit=nanos`, written as a number), `severityText`, `body.stringValue`, and `traceId` / `spanId` read from the thread context keys `trace_id` / `span_id` that OpenTelemetry's context-data provider writes. Those keys are omitted when absent, because object members with no value are dropped. Array items are not.

Bytes allocated per event (200000 events after 100000 warm-up, `File` appender on `/dev/null`, `immediateFlush="false"`, thread context holds 2 keys, no OpenTelemetry provider on the class path):

| Template | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| `MessageOnly.json` | 69 | 88 |
| `OneLookup.json` (one `${sys:...}` and nothing else) | 1192 | 5672 |
| `EcsLayout.json` | 187 | 255 |
| `GelfLayout.json` (contains `${hostName}`) | 816 | 808 |
| `LogstashJsonEventLayoutV1.json` (contains `${hostName}`) | 798 | 822 |
| `GcpLayout.json` (which resolver costs this was not isolated) | 4568 | 4640 |
| `OtlpStock.json` (service name through `${sys:otel.service.name}`) | 1296 | 5792 |
| `OtlpWithResolvers.json` (same lookup) | 1320 | not built |
| `OtlpWithResolversConstant.json` (service name as a constant) | 185 | not built |

With `opentelemetry-log4j-context-data-2.17-autoconfigure` 2.34.0 on the class path and no span active: `MessageOnly.json` 224 (2.26.1) and 321 (3.0.0-SNAPSHOT); `EcsLayout.json` 319 and 378. The provider costs about 140 to 230 bytes per event before any trace exists.

## Reading

- A correct OTLP line is not reachable with one stock template. It is reachable with six, one per level with a constant `severityNumber`, routed by `LevelMatchFilter` (5 of 5 valid, `VERIFY.md`). For a single template two things are missing: an OpenTelemetry severity number, and a way to write a map (thread context, exception fields) as a list of `{"key", "value"}` objects that skips absent entries.
- With those two resolvers the OTLP template costs the same as the ECS one (185 against 187 bytes per event) when the service name is a constant. A shipped template would need a lookup or a parameter for the service name, and a lookup costs about 1.1 KB per event on 2.26.1.
- A property lookup inside an event template is evaluated again for every event (`EventResolverStringSubstitutor.isStable()` returns `false`). One lookup costs about 1.1 KB per event on 2.26.1 and about 5.6 KB on 3.0.0-SNAPSHOT. Two shipped templates, GELF and Logstash, pay it for a constant host name. The manual warns against lookups in templates ("you should always prefer [resolvers] whenever possible over lookups") and the shipped templates use one. The cost and its workaround are documented (`json-template-layout.adoc:441`), and it depends on the form: `${hostName}` is about 0.6 KB on both branches, a prefixed lookup 0.65 to 0.8 KB on 2.26.1 and 4.6 to 8.6 KB on 3.0.0-SNAPSHOT (`VERIFY.md`).
- OpenTelemetry already offers a route to OTLP JSON on standard output: its Log4j appender plus the SDK plus the OTLP stdout exporter. A Log4j template is for the application that does not carry the OpenTelemetry SDK.
- The `otlp_json_file` receiver is alpha for logs and the file exporter specification has status Development.
