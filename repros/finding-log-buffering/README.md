# Finding: request log buffering (write DEBUG and INFO only when the request fails)

Status: prototype, not filed upstream. Measured 2026-12-04.

## Prior requests

- No issue or discussion in apache/logging-log4j2 asks for it (searched 2026-12-04).
- LOGBACK-216 (Aaron Digulla, 2009-08-21, open, 2 votes) and LOGBACK-515 (Tomasz Nurkiewicz, 2011-04-06, open, 6 votes, 8 watchers, no comments, reporter had an implementation in his fork). Both pages opened 2026-12-04.
- Apache Bugzilla 54078 ("FlashbackAppender") is known from a search result only; Bugzilla needs a login, so it was not read.
- logback-user threads from 2010, 2011 and 2017 ("Delaying debug logs until an error occurs"), from search results only.
- .NET 9 ships it as "log buffering", global and per request (June 2025): https://devblogs.microsoft.com/dotnet/emit-logs-on-demand-with-log-buffering/

## What it checks

`probe.RequestBufferAppender` is an appender plugin of about 130 lines. It keeps each thread's events below `flushLevel` (default `WARN`) in a per-thread ring of at most `capacity` reusable `MutableLogEvent`s (`initFrom`, no copy per event). An event at `flushLevel` or above writes the ring and itself to the wrapped appender. `RequestBufferAppender.endRequest()` empties the ring.

Three configurations, all to a `File` appender with `immediateFlush="false"`:

- `all-debug`: logger at DEBUG, everything is written.
- `info-only`: logger at INFO, the usual production setting.
- `buffered`: logger at DEBUG through `RequestBuffer`, with `includeLocation="false"`.

Each request writes 2 INFO and 8 DEBUG lines with one `ThreadContext` entry; 1 request in 100 ends with an ERROR instead of the last INFO. Counted from the file: lines and bytes written, and for how many failed requests all 10 of their lines are present.

## Commands

```bash
cd log4j-finding-log-buffering-repro
./run.sh 2.26.1
boot/run.sh 2.26.1
```

`FORKS`, `REQUESTS`, `FAIL_EVERY` change part 1; `RUNS`, `REQUESTS`, `CLIENTS`, `PORT` change part 2.

## Results, part 1: plain Java (2.26.1, JDK 21.0.12, macOS arm64 laptop, 200,000 requests, ranges over 7 JVM runs)

Requests run on 8 platform threads, or each on its own virtual thread with 8 at a time.

| mode | runs | failed requests | with full trail | lines written | MB written | elapsed ms | B/request |
|---|---|---|---|---|---|---|---|
| all-debug | 7 | 2000 | 2000 | 2000000 | 137.5 | 685-845 | 1009-1053 |
| info-only | 7 | 2000 | 0 | 400000 | 22.8 | 207-238 | 290-589 |
| buffered | 7 | 2000 | 2000 | 20000 | 1.4 | 376-546 | 1407-2125 |
| all-debug (virtual thread per request) | 7 | 2000 | 2000 | 2000000 | 137.5 | 1090-1225 | 17072-17097 |
| info-only (virtual thread per request) | 7 | 2000 | 0 | 400000 | 22.8 | 644-878 | 16308-16653 |
| buffered (virtual thread per request) | 7 | 2000 | 2000 | 20000 | 1.4 | 646-924 | 8004-8421 |

## Results, part 2: Spring Boot 3.4.3 on Tomcat

The appender is tied to the request by a nine-line servlet `Filter` bean that calls `endRequest()` in `finally`. Load is `ab -k -c 16`.

| mode | requests | failed requests | with full trail | lines written | MB written | requests/s |
|---|---|---|---|---|---|---|
| all-debug | 160001 | 1600 | 1600 | 1600010 | 120.7 | 17080-25339 |
| info-only | 160001 | 1600 | 0 | 320002 | 20.4 | 16775-25028 |
| buffered | 160000 | 1600 | 1600 | 16000 | 1.2 | 14222-25817 |

## Results, part 3: Log4j 3.0.0-SNAPSHOT (`./run.sh 3.0.0-SNAPSHOT`, API 2.26.1, main at f8fe2dedd2, ranges over 7 JVM runs)

The 3.x appender is `src-3x/probe/RequestBufferAppender.java`. Against the 2.x file it differs in three places: `@Configurable` plus `@Plugin("RequestBuffer")` from `org.apache.logging.log4j.plugins` instead of the core `@Plugin`, no `@PluginConfiguration` on the `Configuration` parameter, and `MutableLogEvent.moveValuesFrom` instead of `initFrom`. The build uses `log4j-plugin-processor` as annotation processor and the test sets `log4j.configuration.location`.

| mode | runs | failed requests | with full trail | lines written | MB written | elapsed ms | B/request |
|---|---|---|---|---|---|---|---|
| all-debug | 7 | 2000 | 2000 | 2000000 | 137.5 | 745-1025 | 1328-1358 |
| info-only | 7 | 2000 | 0 | 400000 | 22.8 | 235-299 | 365-647 |
| buffered | 7 | 2000 | 2000 | 20000 | 1.4 | 386-555 | 1741-2253 |
| all-debug (virtual thread per request) | 7 | 2000 | 2000 | 2000000 | 137.5 | 1135-1308 | 18250-18749 |
| info-only (virtual thread per request) | 7 | 2000 | 0 | 400000 | 22.8 | 745-861 | 16980-17199 |
| buffered (virtual thread per request) | 7 | 2000 | 2000 | 20000 | 1.4 | 759-1012 | 8912-9215 |

## Results, part 4: behind `AsyncAppender` (`LABEL=2.26.1-async FORKS=3 CELLS="buffered-async:platform" ./run.sh 2.26.1`)

| mode | runs | failed requests | with full trail | lines written | MB written | elapsed ms | B/request |
|---|---|---|---|---|---|---|---|
| buffered-async | 3 | 2000 | 1860-1900 | 486052-488283 | 33.5-33.6 | 1573-1678 | 4269-4312 |

The prototype does not work behind an async appender: it runs on the one consumer thread, so all requests share one ring. It wrote 486,052 to 488,283 lines instead of 20,000 and 100 to 140 of 2,000 failed requests lost part of their trail.

## Order and timestamps

In a 20,000 request run every flushed request had its lines in time order, with the original timestamps, ending with the ERROR (0 of 200 out of order).

## Reading

- `buffered` writes the full DEBUG trail of every failed request and nothing for the others: 1 % of the lines of `all-debug`, and 16 to 17 times less than `info-only`, which has no DEBUG line for any failure.
- On platform threads the prototype allocates 1.4 to 2.1 KB per request against 1.0 KB for `all-debug` and 0.3 to 0.6 KB for `info-only`.
- With a virtual thread per request it allocates half of what `all-debug` and `info-only` do (8.0 to 8.4 KB against 16.3 to 17.1 KB), because events that are never written are never formatted.
- In Spring Boot the request rate ranges of the three setups overlap.
- The first version copied every held event and allocated 3.4 to 4.5 KB per request; with caller location on, 45 KB.

## Limits

- One ring per thread, so it fits one request per thread (platform or virtual). It does not follow a request across threads, and behind `AsyncRoot` or `AsyncAppender` it would see the consumer thread, not the request thread.
- The application or a filter has to call `endRequest()`.
- A long-lived thread keeps its ring (up to `capacity` events) between requests.
- Laptop: elapsed time and request rate are ranges, not rankings.
