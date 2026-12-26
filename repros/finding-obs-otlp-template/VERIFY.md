# VERIFY: finding-obs-otlp-template, independent re-run (2026-12-02, )

Java 17.0.14, macOS arm64. Other verification runs were using the machine at the same time, so only counts and bytes per event are compared, not ns per event.

## What was run

```
cd log4j-finding-obs-otlp-template-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

`output/<version>/` now holds this re-run. The output recorded by the first run was copied before the re-run to the session scratchpad, `obs-verify-otlp-template/recorded/`.

## Result against the recorded output

Valid records: identical. `*.validate.txt` differ only in the random trace and span ids.

| Template | 2.26.1 recorded | 2.26.1 re-run | 3.0.0-SNAPSHOT recorded | 3.0.0-SNAPSHOT re-run |
|---|---|---|---|---|
| `OtlpStock` | 0 of 5 | 0 of 5 | 0 of 5 | 0 of 5 |
| `OtlpSyslogSeverity` | 0 of 5 | 0 of 5 | 0 of 5 | 0 of 5 |
| `OtlpWithResolvers` | 5 of 5 | 5 of 5 | not built | not built |

Bytes allocated per event:

| Template | 2.26.1 recorded | 2.26.1 re-run | 3.0.0-SNAPSHOT recorded | 3.0.0-SNAPSHOT re-run |
|---|---|---|---|---|
| `MessageOnly` | 69 | 80 | 88 | 88 |
| `OneLookup` | 1192 | 1168 | 5672 | 5672 |
| `EcsLayout` | 187 | 195 | 255 | 215 |
| `GelfLayout` | 816 | 792 | 808 | 808 |
| `LogstashJsonEventLayoutV1` | 798 | 826 | 822 | 808 |
| `GcpLayout` | 4568 | 4568 | 4640 | 4592 |
| `OtlpStock` | 1296 | 1272 | 5792 | 5792 |
| `OtlpWithResolvers` | 1320 | 1320 | not built | not built |
| `OtlpWithResolversConstant` | 185 | 184 | not built | not built |
| `MessageOnly`, context-data jar present | 224 | 210 | 321 | 320 |
| `EcsLayout`, context-data jar present | 319 | 321 | 378 | 379 |

Run-to-run spread is up to about 40 bytes per event (a third run gave 208 for `OtlpWithResolversConstant` and 195 for `EcsLayout`). "185 against 187" is "the same within noise", not a 2-byte measurement.

## Extra probes (scratchpad copy of this project, nothing here was edited)

Same `probe.Emit`, `probe.Validate` and `probe.Alloc`, plus `probe.Decode`, which only parses each line with the same protobuf `JsonFormat` parser and prints what it decoded.

### "0 of 5 with stock resolvers" does not hold as worded

| Stock-only variant | `probe.Validate` 2.26.1 | `probe.Validate` 3.0.0-SNAPSHOT | Parses, severity decoded 1/9/13/17/21 | B/event 2.26.1 | B/event 3.0.0-SNAPSHOT |
|---|---|---|---|---|---|
| The recorded `OtlpStock.json` | 0 of 5 | 0 of 5 | 3 of 5 parse, severity unspecified | 1272 | 5792 |
| One template, `severityNumber` from `{"$resolver":"pattern","pattern":"%level{TRACE=1, DEBUG=5, INFO=9, WARN=13, ERROR=17, FATAL=21}","stackTraceEnabled":false}`, thread context and exception through `%X` and `%ex` | 0 of 5 (only problem: "severityNumber is not an integer") | 0 of 5 (same) | 5 of 5 | 184 | 240 |
| Same, with enum names (`INFO=SEVERITY_NUMBER_INFO`, ...) | 0 of 5 (same single problem) | 0 of 5 | 5 of 5 | 184 | 240 |
| Six templates that differ only in a constant `"severityNumber": <n>`, one `File` appender each on the same file, `LevelMatchFilter` on each `AppenderRef` | **5 of 5** | **5 of 5** | 5 of 5 | 161 | 240 |

- The six-template variant is the "very ugly hack" Volkan described in discussion #2482 (2024-04-18). It passes the unchanged validator with shipped resolvers only.
- The shipped `GcpLayout.json` already maps levels with the same `%level{...}` pattern resolver.
- What stays true: one template cannot write an integer OpenTelemetry severity number, cannot leave out an array item whose value is absent (`ArrayResolver` writes every item), and cannot turn the thread context into one attribute per key.
- `logs.proto` marks `severity_number` `[Optional]` and `common.proto` says an `AnyValue` with nothing set is valid and "empty". The validator's "no severityNumber" and "attributes with no value" are quality rules, not OTLP validity rules.
- The parser is protobuf's generic JSON parser, not an OTLP one: it read the 32 hex character `traceId` as base64 (24 bytes), and it accepts `"9"` and enum names where OTLP JSON requires an integer.

### Lookup cost, by lookup

| Template body | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| `{"s":"constant"}` | 80 | 88 |
| `{"s":"${hostName}"}` | 712 | 704 |
| `{"s":"${env:HOME}"}` | 735 | 4704 |
| `{"s":"${sys:otel.service.name}"}`, property unset / set | 792 / 824 | 5272 / 5320 |
| `{"s":"${java:version}"}` | 895 | 8720 |
| `OneLookup.json` (`${sys:...:-unknown_service}`), property unset / set | 1168 / 1096 | 5704 / 5584 |
| `GelfLayout.json` | 816 | 808 |
| `GelfLayout.json` with `"host"` a constant | 184 | 240 |
| `GelfLayout.json` plus `<EventTemplateAdditionalField key="host" value="..."/>` (the manual's tip) | 160 | 240 |
| `LogstashJsonEventLayoutV1.json` | 803 | 832 |
| `LogstashJsonEventLayoutV1.json` with `"source_host"` a constant | 200 | 197 |

The host name lookup is about 570 to 630 of the roughly 800 bytes. The manual already says so for GELF and gives the fix (`json-template-layout.adoc`, the TIP under `GelfLayout.json`, in the text since 2020). On 3.0.0-SNAPSHOT only prefixed lookups cost 5 KB and more. A possible cause, read from source and not proven: `Interpolator.lookup` on `main` calls `lookupSupplier.get()` on every evaluation.

### OpenTelemetry's own route, run here

`opentelemetry-log4j-appender-2.17` 2.34.0-alpha, SDK 1.68.0, `OtlpStdoutLogRecordExporter` (package `...logging.otlp.internal.logs`, exporter name `experimental-otlp/stdout`), `SimpleLogRecordProcessor`, Log4j 2.26.1, artifacts already in the local Maven repository.

- `probe.Validate`: 5 of 5. It writes `timeUnixNano` as a string, adds `observedTimeUnixNano`, an integer `severityNumber`, and one attribute per thread context key.
- Bytes per event on the logging thread, same loop as `probe.Alloc`: 9744 and 9752 (two runs) with the context-data jar also on the class path, 2824 without it. One configuration, not a JMH run.

## Not done

- No collector was run. What `otlp_json_file` does with these lines is read from the collector's `pdata` JSON code only: it accepts `timeUnixNano` as a number, an integer or an enum name for `severityNumber`, and rejects `"9"`.
- `OtlpWithResolvers` was not ported to 3.x, so "5 of 5" with the two custom resolvers is still a 2.26.1 result only.
