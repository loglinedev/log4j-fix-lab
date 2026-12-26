# VERIFY: independent re-run of finding-mdc-hot-path

Re-run on 2026-12-03 by a second pass , same machine, JetBrains Runtime 17.0.14, Maven offline. Not filed upstream. Only 2.26.1 was re-run; the 2.27.0-SNAPSHOT and 3.0.0-SNAPSHOT figures in README.md were read from the saved `result.txt` files and not run again.

## Commands

```
cd log4j-finding-mdc-hot-path-repro
QUICK=1 MAX_MILLIS=30000 ./run.sh 2.26.1 verify-2.26.1                 # 5 s, short pass first
ONLY=sync  MAX_MILLIS=30000 ./run.sh 2.26.1 verify-2.26.1-sync         # 47 s
ONLY=async MAX_MILLIS=30000 ./run.sh 2.26.1 verify-2.26.1-async        # 35 s
JAVA_TOOL_OPTIONS=-Dlog4j2.isWebapp=true ONLY=sync MAX_MILLIS=30000 ./run.sh 2.26.1 verify-2.26.1-webapp-sync   # 46 s, new
```

A label was passed as the second argument because `run.sh` deletes `output/<label>` before it starts; without it the first investigator's `output/2.26.1` would have been removed. Results: `output/verify-2.26.1-quick`, `-sync`, `-async`, `-webapp-sync`. Every `stderr.txt` is empty, no `TIMEOUT` line, all `CHECK` lines printed, no process left running after any pass.

## Result: the README figures hold

No cell differs from README.md by more than 24 B per event, which is the JVM-to-JVM difference README already names. Where the two runs differ I believe the range, not either single number.

### Bytes per event, `%m%n`, 0 / 5 / 20 thread context entries (thread locals on, the non-servlet default)

| Loggers | Map | Provider | Injector | This run | README |
|---|---|---|---|---|---|
| sync | default | none | stock | 24 / 80 / 80 | 24 / 80 / 80 |
| sync | default | const | stock | 240 / 712 / 1568 | 216 / 688 / 1544 |
| sync | default | fresh | stock | 456 / 928 / 1784 | 480 / 928 / 1784 |
| sync | garbage-free | none | stock | 0 / 0 / 0 | 0 / 0 / 0 |
| sync | garbage-free | const | stock | 80 / 80 / 80 | 56 / 56 / 56 |
| sync | garbage-free | fresh | stock | 320 / 320 / 320 | 296 / 296 / 296 |
| sync | default | const | direct (prototype) | 24 / 56 / 56 | 0 / 32 / 32 |
| sync | default | fresh | direct | 248 / 280 / 280 | 248 / 280 / 280 |
| sync | garbage-free | const | direct | 0 / 0 / 0 | 24 / 24 / 24 |
| sync | garbage-free | fresh | direct | 224 / 224 / 224 | 224 / 224 / 224 |
| async | default | none | stock | 24 / 56 / 56 | 0 / 56 / 56 |
| async | default | const | stock | 216 / 688 / 1544 | 216 / 688 / 1544 |
| async | default | fresh | stock | 488 / 960 / 1816 | 488 / 960 / 1816 |
| async | garbage-free | none | stock | 0 / 0 / 0 | 0 / 0 / 0 |
| async | garbage-free | const | stock | 56 / 56 / 56 | 56 / 56 / 56 |
| async | garbage-free | fresh | stock | 296 / 296 / 296 | 296 to 302 / 296 / 296 |
| async | default | const | direct | 0 / 32 / 32 | 24 / 32 / 32 |
| async | default | fresh | direct | 224 / 256 / 256 | 224 / 256 / 256 |
| async | garbage-free | const | direct | 0 / 0 / 0 | 0 / 0 / 0 |
| async | garbage-free | fresh | direct | 224 / 224 / 224 | 224 / 224 / 224 |

Background thread: 0 in every row above, in both runs.

### Layouts, provider `none`, 5 / 20 entries

| Loggers | Map | Layout | This run | README |
|---|---|---|---|---|
| sync | default | `%X %m%n` | 200 / 256 | 200 / 256 |
| sync | default | `%X{key00} %m%n` | 56 / 56 | 56 / 56 |
| sync | default | JSON Template, message only | 80 / 80 | 80 / 80 |
| sync | default | JSON Template, `mdc` resolver | 200 / 256 | 176 / 232 |
| sync | garbage-free | all four | 0 to 24 | 0 to 24 |
| async | default | `%X %m%n` | 56 +120 bg / 56 +176 bg | 80 +120 bg / 80 +176 bg |
| async | default | JSON Template, `mdc` resolver | 80 +120 bg / 80 +176 bg | 56 +120 bg / 56 +176 bg |

### Bytes per operation, 5 / 20 entries

| Operation | Default map, this run (full pass; short pass) | README | Garbage-free, this run |
|---|---|---|---|
| `ThreadContext.put` of an existing key | 136 / 256; 136 / 256 | 72 to 136 / 192 to 256 | 0 / 0 |
| `put` of a new key, then `remove` | 176 to 246 / 416; 272 / 448 | 176 to 272 / 416 to 448 | 0 / 0 |
| `CloseableThreadContext.put(...)` and `close()` | 648 to 660 / 888; 712 to 778 / 920 | 616 to 769 / 824 to 920 | 248 / 248 |
| `ThreadContext.getImmutableContext()` | 32 / 32 | 32 / 32 | 288 / 864 |
| `ThreadContext.getContext()` | 328 / 904; 328 to 448 / 904 | 288 to 328 / 864 to 904 | 256 / 832 |
| `clearMap()` then `putAll(saved)` | 128 / 248 | 128 to 134 / 248 | 0 / 0 |

`put` of an existing key gave 136 / 256 in my full pass, where the first investigator's full pass gave 72 / 192 with the same warm-up. The lower figure appears only when the JIT removes the temporary map object; it is not stable between JVMs. Quote the range, or 136 / 256 as the figure a reader can count on. The lower ends 616 and 824 of the `CloseableThreadContext` row did not appear in my run.

## New: web application mode (`log4j2.isWebapp=true`), synchronous loggers, one pass

README lists this as not measured. It is the mode Log4j selects by itself when a servlet class is on the class path (`Constants.IS_WEB_APP`, log4j-api `Constants.java` lines 44 to 47), and then thread locals are off (line 65 to 66) and log events are not reused.

| Map | Provider | Injector | 0 / 5 / 20 entries |
|---|---|---|---|
| default | none | stock | 136 / 192 / 192 |
| default | const | stock | 408 / 880 / 1736 |
| default | fresh | stock | 616 / 1120 / 1976 |
| default | const | direct (prototype) | 256 / 384 / 832 |
| default | fresh | direct | 480 / 608 / 1056 |
| garbage-free | none | stock | 168 / 328 / 456 |
| garbage-free | const | stock | 312 / 384 / 512 |
| garbage-free | fresh | stock | 552 / 648 / 776 |
| garbage-free | const | direct | 232 / 328 / 776 |
| garbage-free | fresh | direct | 480 / 576 / 1024 |

Reading:

- The extra cost of a second provider on the default map is the same as with thread locals on: `const` minus `none` is 272 / 688 / 1544.
- The prototype does not make the cost flat here. It about halves it on the default map (880 to 384 at 5 entries, 1736 to 832 at 20) and still grows with the number of entries, because every event gets a new map and the prototype fills it entry by entry. On the garbage-free map it is worse than the stock injector at 20 entries (776 against 512).
- So "does not grow with the number of entries" is true for the prototype only where log events are reused. A claim or an acceptance test for servlet containers needs its own figure.
- In this mode the garbage-free map costs more than the default map without a second provider (168 / 328 / 456 against 136 / 192 / 192).

All-async loggers in web application mode: not run.

## Code and sources re-read

- 2.x head `4a6005db8f`: `ThreadContextDataInjector` lines 116 to 166 (new `HashMap` plus `putAll` per provider at 131 to 138 when there is more than one, thin wrapper at 165), 188 to 206, 224 on; `ContextDataInjectorFactory` 81 to 92; `ContextDataProvider.supplyStringMap` 46 to 48; `Log4jProvider` 105 to 134; `DefaultThreadContextMap.put` 76 to 79; `UnmodifiableArrayBackedMap` 180 and 257 to 258; `JdkMapAdapterStringMap.getSortedKeys` 131 to 137. All as README says.
- `main` `f8fe2dedd2`: the same injector code (`new HashMap` at line 121, `supplyStringMap` at 192, 228, 233), no `Recycler` in `ThreadContextDataInjector`.
- The comment in `ForDefaultThreadContextMap` (2.x lines 140 to 143) says returning a thin wrapper "is faster than copying the elements into the LogEvent's reusable StringMap". The prototype copies. Its time is not measured here either.
- `log4j-perf-test` already has `ThreadContextBenchmark` (`putAndRemove`, `injectWithoutProperties`, `injectWithProperties`, `getCopy`; maps Default, NoGcOpenHash, NoGcSortedArray; 5, 50, 500 entries) on both branches, and on 2.x `AsyncTraceContextBenchmark` from #4171 with a simulated provider row. Neither has a row with a second registered provider through the real injector. No workflow file runs a benchmark.
- OpenTelemetry `OpenTelemetryContextDataProvider.supplyContextData()` (main, fetched today): `new HashMap<>(staticContextData)` and three `put` calls when the span is valid. As README says.
- Micrometer `Slf4JEventListener` (OpenTelemetry bridge, main, fetched today): `MDC.put` for the trace id and the span id, `MDC.remove` for both. Through `Log4jMDCAdapter.put` (line 40 to 42) each is a `ThreadContext.put`, so that route pays the `put` row, not the provider row.

## Not done

- 2.27.0-SNAPSHOT and 3.0.0-SNAPSHOT were not re-run (saved outputs read only).
- No time measurement of any kind. Allocation only.
- #4508 was not reproduced; the row set here (0, 5, 20 entries) does not hit the 4-entry case the report describes.
- OpenTelemetry's real module with entries in the thread context: still not measured.
