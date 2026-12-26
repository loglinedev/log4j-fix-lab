# finding-mdc-hot-path: what the thread context (MDC) allocates on the logging path

Status: not filed upstream. Measured 2026-12-03.

## What it checks

Where Log4j itself allocates when the thread context is used: on `ThreadContext.put`, on every log event (with and without a second `ContextDataProvider`, which is how a tracer adds trace ids), in the layouts that print the context, and when the context is read to carry it to another thread. The earlier repro `finding-obs-trace-context-cost` measured the provider route as a whole and only with an empty thread context. This one splits the route into Log4j's share and the provider's share, and varies the number of entries.

| Term | Meaning |
|---|---|
| default map | `DefaultThreadContextMap` (copy-on-write, the default on 2.x and on `main`) |
| garbage-free map | `GarbageFreeSortedArrayThreadContextMap` (`-Dlog4j2.garbagefreeThreadContextMap=true`) |
| provider `none` | only Log4j's own `ThreadContextDataProvider` |
| provider `const` | a second provider that returns the same three-key map every time, so every byte in the row is allocated by Log4j |
| provider `fresh` | a second provider that builds `new HashMap` with `trace_id`, `span_id`, `trace_flags` per event, as `OpenTelemetryContextDataProvider.supplyContextData()` does |
| injector `direct` | `probe.DirectInjector`, a 60-line prototype selected with `-Dlog4j2.contextDataInjector`: it writes the thread context and each provider's entries straight into the event's own `StringMap`. Not a patch: no tests, time not measured |

`File` appender on `/dev/null`, `immediateFlush="false"`, one thread, message `logger.info("hello")`. Thread context values are 16 characters. Async means all loggers async (Disruptor 4.0.0). Bytes are `com.sun.management.ThreadMXBean` allocated bytes of the logging thread divided by the event count, 300,000 events after 300,000 warm-up events, three rounds, shown as one number when the rounds agree. The background thread allocated 0 unless a cell says `+N bg`. Every configuration first writes one event to a real file and the line is checked (`CHECK` lines in `result.txt`).

## Commands

```
cd log4j-finding-mdc-hot-path-repro
./run.sh 2.26.1
./run.sh 2.27.0-SNAPSHOT
ONLY=sync ./run.sh 3.0.0-SNAPSHOT
ONLY=async DRAIN_POLLS=12 MAX_MILLIS=40000 ./run.sh 3.0.0-SNAPSHOT 3.0.0-SNAPSHOT-async
```

JetBrains Runtime 17.0.14, macOS arm64, Maven offline (`-o`) against the local repository. `log4j-api` is the core version on 2.x and 2.26.1 under the 3.x core. Each JVM stops itself after 60 s (`MAX_MILLIS`), and after a timeout the remaining async runs are skipped. Results: `output/<label>/result.txt`. One full pass on 2.x takes about 80 s.

## Results, 2.26.1 (2.27.0-SNAPSHOT is the same within 32 B)

### Bytes per event, pattern `%m%n`, by number of thread context entries

| Loggers | Map | Provider | 0 entries | 5 entries | 20 entries |
|---|---|---|---|---|---|
| sync | default | none | 24 | 80 | 80 |
| sync | default | const | 216 | 688 | 1544 |
| sync | default | fresh | 480 | 928 | 1784 |
| sync | garbage-free | none | 0 | 0 | 0 |
| sync | garbage-free | const | 56 | 56 | 56 |
| sync | garbage-free | fresh | 296 | 296 | 296 |
| async | default | none | 0 | 56 | 56 |
| async | default | const | 216 | 688 | 1544 |
| async | default | fresh | 488 | 960 | 1816 |
| async | garbage-free | none | 0 | 0 | 0 |
| async | garbage-free | const | 56 | 56 | 56 |
| async | garbage-free | fresh | 296 to 302 | 296 | 296 |

### The same with the prototype injector

| Loggers | Map | Provider | 0 entries | 5 entries | 20 entries |
|---|---|---|---|---|---|
| sync | default | const | 0 | 32 | 32 |
| sync | default | fresh | 248 | 280 | 280 |
| sync | garbage-free | const | 24 | 24 | 24 |
| sync | garbage-free | fresh | 224 | 224 | 224 |
| async | default | const | 24 | 32 | 32 |
| async | default | fresh | 224 | 256 | 256 |
| async | garbage-free | const | 0 | 0 | 0 |
| async | garbage-free | fresh | 224 | 224 | 224 |

### Layouts that print the context, provider `none`

| Loggers | Map | Layout | 5 entries | 20 entries |
|---|---|---|---|---|
| sync | default | Pattern `%m%n` | 80 | 80 |
| sync | default | Pattern `%X %m%n` | 200 | 256 |
| sync | default | Pattern `%X{key00} %m%n` | 56 | 56 |
| sync | default | JSON Template, message only | 80 | 80 |
| sync | default | JSON Template, `mdc` resolver | 176 | 232 |
| sync | garbage-free | Pattern `%X %m%n` | 24 | 0 |
| sync | garbage-free | Pattern `%X{key00} %m%n` | 0 | 0 |
| sync | garbage-free | JSON Template, message only | 24 | 0 |
| sync | garbage-free | JSON Template, `mdc` resolver | 0 | 0 |
| async | default | Pattern `%X %m%n` | 80 +120 bg | 80 +176 bg |
| async | default | JSON Template, `mdc` resolver | 56 +120 bg | 56 +176 bg |

### Bytes per operation on the thread context

| Operation | Default map, 5 | Default map, 20 | Garbage-free, 5 | Garbage-free, 20 |
|---|---|---|---|---|
| `ThreadContext.put` of an existing key | 72 to 136 | 192 to 256 | 0 | 0 |
| `put` of a new key, then `remove` | 176 to 272 | 416 to 448 | 0 | 0 |
| `CloseableThreadContext.put(...)` and `close()` | 616 to 769 | 824 to 920 | 248 | 248 |
| `ThreadContext.getImmutableContext()` | 32 | 32 | 288 | 864 |
| `ThreadContext.getContext()` (a copy) | 288 to 328 | 864 to 904 | 256 | 832 |
| `clearMap()` then `putAll(saved)` | 128 to 134 | 248 | 0 | 0 |

The ranges on the default map include two short passes of the same day (`QUICK=1`, 50,000 events). The 2.26.1 short pass gave the upper ends and its output was not kept; `output/3.0.0-SNAPSHOT-quick` runs the same 2.26.1 API jar and shows 136 and 224 for `put`.

## Results, 3.0.0-SNAPSHOT (core built locally 2026-12-02, `log4j-api` 2.26.1)

Synchronous loggers (`output/3.0.0-SNAPSHOT`): every cell is the 2.26.1 cell plus 8 to 32 B. Default map: none 32 / 88 / 88, const 248 / 720 / 1576, fresh 488 / 960 / 1816. Garbage-free map: none 32, const 88, fresh 328 at all three sizes. `%X` 208 / 264 and JSON Template `mdc` resolver 208 / 264 on the default map, 32 on the garbage-free map. `ThreadContext` operations are the 2.26.1 API and give the same figures.

All-async loggers from `log4j-async-logger` (`output/3.0.0-SNAPSHOT-async`), logging thread: the same as 2.26.1. Default map: none 0 / 56 / 56, const 216 / 688 / 1544, fresh 496 / 928 / 1784. Garbage-free map: none 0, const 56, fresh 296. The background thread allocates 32 B per event in every row, where 2.26.1 allocates 0.

| Layout, all-async, default map, provider `none` | 2.26.1, 5 | 2.26.1, 20 | 3.0.0-SNAPSHOT, 5 | 3.0.0-SNAPSHOT, 20 |
|---|---|---|---|---|
| Pattern `%X %m%n`, background thread | 120 | 176 | 272 | 688 |
| JSON Template `mdc` resolver, background thread | 120 | 176 | 152 | 208 |

The `%X` row on 3.0.0-SNAPSHOT is one pass and its cause was not looked into.

Harness note: on 3.0.0-SNAPSHOT with all-async loggers the wait for the background threads to stop allocating never saw two equal readings, so each wait ran to its 10 s limit and the first two tries hit the 60 s stop. With the wait bounded to 0.5 s (`DRAIN_POLLS=12`) the pass finishes in 92 s. This is a limit of the harness, not a measurement of Log4j 3 speed.

## Reading

- **Without a second provider the default map costs a flat 56 to 80 B per event**, whatever its size: one `UnmodifiableArrayBackedMap` view and one `JdkMapAdapterStringMap` wrapper. Nothing is copied per entry, also with async loggers.
- **With a second provider Log4j copies every entry for every event.** `ThreadContextDataInjector.ForDefaultThreadContextMap.injectContextData` (2.x lines 131 to 138) builds `new HashMap` and calls `putAll` for each provider when there is more than one. Log4j's own share (provider `const`) is 216 B with an empty thread context, 688 B with 5 entries and 1,544 B with 20. The provider's own map adds 240 to 272 B (`fresh` minus `const`).
- **The prototype removes Log4j's share without any change in the provider**: 928 to 280 B per event with 5 entries, 1,784 to 280 with 20 (sync), 960 to 256 and 1,816 to 256 (async). What is left is the provider's map plus one 32 B view. The prototype copies the entries into the event's own map on the logging thread; that time is not measured.
- **With the garbage-free map the second provider costs 56 B** in Log4j (`ContextDataProvider.supplyStringMap()` wraps the provider's map in `new JdkMapAdapterStringMap`, lines 46 to 47, and `putAll` sorts its keys) and 296 B with the provider's map. The prototype brings Log4j's share to 0 to 24 B.
- **`put` on the default map allocates a new backing array holding all entries** (`UnmodifiableArrayBackedMap.copyAndPut`, lines 257 to 258): 72 to 136 B with 5 entries, 192 to 256 with 20. The garbage-free map allocates nothing on `put`, and 288 to 864 B when the context is read as a map to hand it to another thread, where the default map allocates 32.
- **Printing the whole map on the default map costs 120 to 176 B per event more** (`%X` and the `mdc` resolver alike, on the background thread with async loggers). The event's context data is a new `JdkMapAdapterStringMap` per event and `forEach` builds its sorted key array each time (`getSortedKeys`, lines 131 to 136). Printing one key costs nothing extra. On the garbage-free map both layouts allocate nothing.
- Cells differ by 24 or 32 B between JVMs running the same code (`none` with 0 entries is 0 in one row and 24 in another). Read a difference under 32 B as noise.
- `OpenTelemetryContextDataProvider.supplyContextData()` (opentelemetry-java-instrumentation `main`, read 2026-12-03) does `new HashMap<>(staticContextData)` and three `put` calls per event when a span is valid. The real module was measured in `finding-obs-trace-context-cost` with an empty thread context at 456 to 520 B per event; provider `fresh` gives 456 to 488 here.

## Not measured

- OpenTelemetry's real module with entries in the thread context (a stand-in provider is used here), Micrometer and Brave bridges.
- Time: no throughput, no latency, no cost of the prototype's copy. Allocation only.
- More than one thread, virtual threads, web applications (`log4j2.isWebapp=true`), mixed sync and async configurations, the `Async` appender.
- Logger configuration properties (`<Property>` under a logger), which take another branch of the injectors.
- The prototype injector on 3.0.0-SNAPSHOT (the property that selects an injector has another name there).
