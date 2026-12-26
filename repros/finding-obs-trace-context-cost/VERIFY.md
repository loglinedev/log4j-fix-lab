# VERIFY: finding-obs-trace-context-cost

Independent re-run and attack of the benchmark, 2026-12-02 23:18 to 23:43 (verifier for section 2 of the observability draft).

## What was run

1. `./run.sh 2.27.0-SNAPSHOT` once, unchanged. New output is in `output/2.27.0-SNAPSHOT/`. The earlier recorded output was copied first to
   `/tmp/work/obs-verify-trace-context-cost/recorded/2.27.0-SNAPSHOT/`.
2. A copy of the project under `.../scratchpad/obs-verify-trace-context-cost/extra/` with extra probes (nothing in this folder was edited):
   three interleaved single-fork rounds per route (`interleaved.sh`), two more routes (`providerConst`, `mdcPerEvent`), a micro benchmark of the SPI calls (`SpiCostBench`), async with `log4j2.AsyncQueueFullPolicy=Discard`, sync with `log4j2.isWebapp=true` (`followup.sh`), and six one-shot functional checks.

Machine state: JetBrains Runtime 17.0.14 (`jbr-17.0.14`, the JVM `java` resolves to), macOS arm64, on battery (48 %), load average 1.4 to 3.1 with IntelliJ and other sessions open.
"2.27.0-SNAPSHOT" in the local repository is `log4j-core` built locally on 2026-11-17 plus `log4j-api` from the Apache snapshot repository of 2026-11-30.

## Re-run against the recorded result (events/ms, 2 forks x 5 x 2 s)

| Route | Recorded sync | Re-run sync | Recorded async | Re-run async |
|---|---|---|---|---|
| `none` | 6064 ± 660 | 6067 ± 127 | 4829 ± 224 | 4889 ± 230 |
| `mdc` | 5041 ± 224 | 4954 ± 557 | 4743 ± 84 | 4780 ± 97 |
| `otelMap` | 3120 ± 108 | **2329 ± 372** | 2968 ± 391 | 3067 ± 30 |
| `provider` | 4528 ± 175 | **5037 ± 58** | 4187 ± 375 | 4449 ± 63 |

- 6 of 8 cells are inside the recorded error. Sync `otelMap` (-25 %) and sync `provider` (+11 %) are not.
- Provider against the OpenTelemetry map: recorded +45 % sync, +41 % async. Re-run: +116 % sync, +45 % async.
- Provider against static thread context: recorded -10 % sync, -12 % async. Re-run: +1.7 % sync, -6.9 % async.
- B/event, re-run: `none` 12 ± 19 / 0, `mdc` 68 ± 19 / 56, `otelMap` 468 ± 19 / 456, `provider` 12 ± 19 / 0 (sync / async). A fork-dependent 24 B shows up in `none`, `provider` and `providerConst` alike.
- `check.txt`: all ids found, late registration `before=false after=true`, sync and async, same as recorded.

## Fork-level picture (recorded 2 + re-run 2 + interleaved 3 = 7 forks per cell)

| Route | Sync fork means | Async fork means |
|---|---|---|
| `none` | 6440 5687 5989 6145 6464 6252 5749 | 4944 4713 5033 4746 4894 5144 5120 |
| `mdc` | 4901 5181 4604 5303 5231 5525 5278 | 4694 4792 4777 4784 4780 4609 4792 |
| `otelMap` | 3180 3059 2206 2451 2461 3213 3233 | 3193 2743 3076 3058 3313 3316 3366 |
| `provider` | 4635 4420 5055 5020 4461 5199 4481 | 4331 4043 4418 4481 4637 4522 4390 |

- Sync `otelMap` and sync `provider` are bimodal across forks (about 2200-2450 or 3060-3230; about 4450 or 5050-5200). Two forks cannot show that, so the JMH error of a 2-fork run is too small.
- Pooled: provider is +68 % over the map route sync (fork extremes +37 % to +136 %, 143 ns/event) and +40 % async (+20 % to +69 %, 90 ns/event).
- Pooled: provider is 7.6 % slower than static thread context sync (extremes -20 % to +13 %, not resolvable) and 7.2 % slower async (-16 % to +1 %).
- Allocation: map route 456 to 520 B/event, provider 0 or 24, static thread context 56 or 80.

## Extra measurements (single machine, 3 interleaved forks unless noted)

| Probe | Result |
|---|---|
| Span current on the JMH worker thread, every warmup and measurement iteration, every route | yes (`ITERCHECK ... spanValid=true`, 36 runs, 0 false) |
| `mdcPerEvent`: put 3 keys, log, remove 3 keys (one event per span scope) | 2171 sync / 2104 async events/ms, 488 to 512 B/event. Slower than the map route. Break-even with `provider` is roughly 11 (sync) to 27 (async) events per scope, from small noisy differences |
| `providerConst`: provider returning constants | 5421 sync / 5021 async, 22 to 28 ns/event faster than `provider` (noisy; the micro benchmark below puts the three `Span.current()` lookups at 8.6 ns) |
| `TraceContextProviderService`, three calls, no provider (paid by every 2.27 event) | 6.6 ns, 0 B |
| same, with the span provider | 15.2 ns, 0 B |
| one `Span.current()` and three reads (a single-call design) | 3.8 ns |
| `System.getProperties().get(key)` | 2.1 to 2.8 ns |
| Async with `Discard` policy (2 forks) | `none` 4805, `mdc` 4512, `otelMap` 3260, `provider` 4545: same picture, so the async numbers are application-thread cost |
| Sync with `log4j2.isWebapp=true` (1 fork) | `none` 5784 / 272 B, `mdc` 5610 / 328 B, `otelMap` 3330 / 736 B, `provider` 5015 / 248 B: "0 B" only holds in garbage-free mode |

## Functional checks (2.27.0-SNAPSHOT)

| Check | Result |
|---|---|
| All-async loggers after `AsyncLoggerContext.setUseThreadLocals(false)` (what `log4j-web` and `log4j-jakarta-web` do) with a provider registered | `ids_in_output=false line=[  hello]`: the typed fields are empty. `AsyncLogger.translateTo(..., Object...)` calls the `setValues` overload that passes `null` for the three fields |
| `System.getProperties().store(...)`, `.list(...)`, `storeToXML` after `setActiveProvider(provider)` | `ClassCastException`: the provider object is stored in the system properties under `log4j2.activeTraceContextProvider` |
| Jackson `JsonLayout` with a provider | prints `"traceId"`, `"spanId"`, `"traceFlags"`. So Pattern Layout is not the only layout that prints the fields; nothing is printed without a provider |
| `ContextDataProvider` added to `ThreadContextDataInjector.contextDataProviders` after the first event, sync and async, also after `reconfigure()`, on 2.26.1 and 2.27.0-SNAPSHOT | never picked up: late registration of a `ContextDataProvider` does not work |
| Sync with thread locals disabled, and async with `log4j2.enableThreadlocals=false` | ids present |
| Mixed configuration (`AsyncLogger` element, `AsyncRoot`) and `Async` appender with a provider, also with `log4j2.isWebapp=true` | ids present on all three paths |

## Reading

- Direction holds in every fork: the typed-field route beats OpenTelemetry's map route and allocates about 460 to 520 B less per event.
- "45 %" and "41 %" are single draws. A defensible statement is "about 40 to 70 % at `/dev/null` speed, 90 to 145 ns and about 470 B per event".
- "10 to 12 % slower than a static thread context" did not reproduce in sync (+1.7 %) and is 7 % async. A static thread context is the best case for a bridge; with put and remove per scope the bridge is the slowest route measured.
- Three calls and three property reads cost 15 ns per event; a single-call design would save about 9 ns.
- `File` on `/dev/null` with `immediateFlush="false"` is the cheapest sink there is, so the percentages are an upper bound. 100 ns is about 4 % of a default synchronous file append (390 ± 35 events/ms, 2562 ns, in `finding-3x-throughput/README.md`; not re-measured here).
