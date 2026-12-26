# Finding: synchronous logging on virtual threads against the async paths (Disruptor and JDK queue)

Status: not filed upstream. Measured 2026-12-04. Related upstream: #4356 (async loggers discard events when the ring buffer is full with Disruptor 4), #2220, #2401. Earlier runs: `finding-3x-throughput`, `finding-3x-virtual-threads`.

## What it checks

Two questions: how the Disruptor async logger compares with plain synchronous logging from virtual threads and with `AsyncAppender` on a JDK queue, and whether logging is the bottleneck of a small web application at all.

### Part 1: `bench.Main` (no JMH, JDK 21)

One million events per run, the same parameterized `info` call with one `ThreadContext` entry, to a `File` appender with `immediateFlush="false"` and `PatternLayout`. After a warm-up of 200,000 events on 8 platform threads, the threads are started, held on a latch and released together.

- Logging path: `sync` (file appender on `Root`), `async-queue` (`AsyncAppender`, `ArrayBlockingQueue`, `bufferSize="262144"`), `async-disruptor` (`AsyncRoot`, default ring buffer). The buffers are not equal: with thread-locals enabled, which is the default outside a web application, the Disruptor ring defaults to 4,096 slots (`DisruptorUtil.RINGBUFFER_NO_GC_DEFAULT_SIZE`), so the JDK queue had 64 times the room.
- Application threads: 8 platform threads, 1,000 virtual threads, 100,000 virtual threads (10 events each).
- Recorded: events missing from the file, time until every thread has returned from its last call (hand-over), time until `LogManager.shutdown()` returns (drained), bytes allocated per event by all threads (`getTotalThreadAllocatedBytes`), time of each log call seen by the caller, heap in use after four `System.gc()` calls while the threads are still alive.

### Part 2: `boot/` (Spring Boot 3.4.3, Tomcat)

`GET /order/{id}` builds a 20-field map, writes five `info` lines with one `ThreadContext` entry and returns the map as JSON. Load: `ab -k -c 16`, 30,000 warm-up requests, then five runs of 50,000. Logging off, synchronous file, and `AsyncRoot`; each with `spring.threads.virtual.enabled` false and true. Lines in the file are counted after the application has stopped.

## Commands

```bash
cd log4j-finding-async-vs-virtual-threads-repro
./run.sh 2.26.1
CONFIGS=async-disruptor DISRUPTOR=3.4.4 ./run.sh 2.26.1 2.26.1-disruptor-3.4.4
boot/run.sh 2.26.1
TOTAL=5000 ./run-slow.sh 2.26.1
```

`FORKS`, `TOTAL`, `CONFIGS`, `CELLS`, `DISRUPTOR` and `JVM_ARGS` change part 1; `RUNS`, `REQUESTS`, `CLIENTS` and `PORT` change part 2. JDK 21 is found with `/usr/libexec/java_home -v 21` or `JAVA21_HOME`. Output: `output/<label>/result.txt` and `raw.tsv`.

## Results, part 1 (2.26.1, JDK 21.0.12, macOS arm64 laptop with 8 cores and 8 GB, `-Xmx3g`, ranges over 7 JVM runs)

| Path | Threads | Lost events | Hand-over ms | B/event | p99 of a call, µs | Heap held MB |
|---|---|---|---|---|---|---|
| sync | 8 platform | 0 | 401–452 | 72–97 | 96–101 | 13 |
| sync | 1,000 virtual | 0 | 431–479 | 86–111 | 100–104 | 31–32 |
| sync | 100,000 virtual | 0 | 877–1,581 | 1,635–1,671 | 12–25 | 1,753–1,791 |
| async-queue | 8 platform | 0 | 709–1,209 | 323–428 | 77–146 | 13 |
| async-queue | 1,000 virtual | 0 | 1,734–2,269 | 400–425 | 34,889–45,097 | 18–19 |
| async-queue | 100,000 virtual | 0 | 1,052–3,716 | 524–3,014 | 1,707–2,732,127 | 388–438 |
| async-disruptor 4.0.0 | 8 platform | 0–115,754 | 278–333 | 115–173 | 26–56 | 13 |
| async-disruptor 4.0.0 | 1,000 virtual | 0–73,887 | 332–391 | 147–152 | 63–82 | 18 |
| async-disruptor 4.0.0 | 100,000 virtual | 0–29,131 | 662–757 | 327–348 | 4–19 | 363–385 |
| async-disruptor 3.4.4 | 8 platform | 0 | 273–326 | 152–174 | 48–61 | 13 |
| async-disruptor 3.4.4 | 1,000 virtual | 0 | 333–476 | 152–176 | 67–71 | 18 |
| async-disruptor 3.4.4 | 100,000 virtual | 0 | 655–729 | 298–362 | 6–15 | 362–414 |

The median of a call is 0.3–0.5 µs in every row. Drained time is within 3 ms of hand-over for `sync` and `async-disruptor` and 56–110 ms later for `async-queue`.

## Results, part 2 (five runs of 50,000 requests, five log lines per request)

| Logging | Virtual threads | Requests/s | Mean ms | p99 ms | Lines lost |
|---|---|---|---|---|---|
| off | no | 18,153–24,863 | 0.64–0.88 | 1 | – |
| off | yes | 20,507–22,904 | 0.70–0.78 | 1 | – |
| sync file | no | 22,179–23,070 | 0.69–0.72 | 1 | 0 of 1,400,005 |
| sync file | yes | 17,035–22,595 | 0.71–0.94 | 1 | 0 of 1,400,005 |
| `AsyncRoot`, Disruptor 4.0.0 | no | 20,941–25,038 | 0.64–0.76 | 1 | 0 of 1,400,005 |
| `AsyncRoot`, Disruptor 4.0.0 | yes | 22,251–24,614 | 0.65–0.72 | 1 | 0 of 1,400,005 |

## Reading

- With Disruptor 4.0.0 the async logger lost events in every thread shape, up to 115,754 of 1,000,000, with nothing on stderr. With Disruptor 3.4.4 it lost none in 21 runs at the same speed. This matches #4356.
- Synchronous logging from 1,000 virtual threads costs the same as from 8 platform threads: the hand-over ranges overlap and the allocation is 86–111 against 72–97 B per event.
- The Disruptor path hands over one million events in 273–391 ms against 401–479 ms for `sync`. The ranges do not overlap, but this is a laptop and a burst with no pause between calls.
- `AsyncAppender` on the JDK queue is slower than `sync` in every row and allocates 323–428 B per event. From virtual threads its slowest one percent of calls take 35–45 ms. JDK 21 pins a virtual thread that blocks inside `synchronized`; JDK 24 changed that and no JDK 24 or later is installed here, so this row may look different there.
- With 100,000 virtual threads the synchronous path holds 1,753–1,791 MB and allocates 1,635–1,671 B per event, because each thread that formats an event gets its own buffers. Both async paths hold 362–438 MB, because one consumer thread does the formatting.
- In the Spring Boot application the request rate with logging off, synchronous and async overlaps in every pair. Five log lines per request are not measurable against the rest of the request on this machine. `ab` is single-threaded and may itself be the limit.
- Server CPU per request was read from `ps` and moved between 52 and 212 µs inside single cells, so it is in `raw.tsv` but not in the table.

## Results, part 3: slow appender (`run-slow.sh`, 2.26.1, Disruptor 3.4.4, ranges over 5 JVM runs)

`Http` appender to a local server (`bench.SlowHttpSink`) that waits 1 ms before it answers each event. 5,000 events after a warm-up of 1,000. "Arrived" is the time until the server has counted every event.

| Path | Threads | Lost events | Callers returned, ms | All arrived, ms | p99 of a call |
|---|---|---|---|---|---|
| sync | 8 platform | 0 | 1,802–1,854 | 1,803–1,855 | 3.2–3.3 ms |
| sync | 200 virtual | 0 | 179–206 | 180–207 | 13–15 ms |
| sync | 1,000 virtual | 1,289–2,632 | 174–206 | 175–207 | 58–77 ms |
| async-queue | 8 platform | 0 | 18–20 | 18,247–18,337 | 0.26–0.35 ms |
| async-queue | 200 virtual | 0 | 18–21 | 15,856–18,278 | 0.31–3.9 ms |
| async-queue | 1,000 virtual | 0 | 23–25 | 15,826–16,054 | 0.15–0.21 ms |
| async-disruptor | 8 platform | 0 | 4,212–4,220 | 15,218–15,320 | 237–240 ms |
| async-disruptor | 200 virtual | 0 | 4,596–4,691 | 15,075–15,607 | 261–268 ms |
| async-disruptor | 1,000 virtual | 0 | 4,593–4,658 | 15,423–15,780 | 209–260 ms |

- One send costs about 3 ms and 25–31 KB of allocation, and the appender sends one request per event. Both async paths have one consumer thread, so 6,000 events need 15–18 s whatever the application threads are.
- Synchronous logging from 200 virtual threads delivers the same events in about 0.2 s, because 200 sends are in flight at once. Each call then waits 6–15 ms instead of microseconds.
- With 1,000 virtual threads 1,289–2,632 events were lost to `java.net.SocketException: Connection reset`, reported on the status logger. `kern.ipc.somaxconn` is 128 on this machine, so this is the local server refusing a burst of connections; the appender does not retry.
- The Disruptor path blocked its callers for about 4.2 s because its default ring holds 4,096 events and 6,000 were queued; the JDK queue was configured with 262,144 slots and never filled. The 543–654 KB per event allocated in the two virtual-thread Disruptor rows was not investigated.

## Results, part 4: JDK 25 (`JAVA21_HOME=<jdk 25> DISRUPTOR=3.4.4 ./run.sh 2.26.1 2.26.1-jdk25`, JDK 25.0.5, ranges over 7 JVM runs)

| Path | Threads | Lost events | Hand-over ms | B/event | p99 of a call, µs | Heap held MB |
|---|---|---|---|---|---|---|
| sync | 8 platform | 0 | 339–423 | 72–96 | 70–78 | 13 |
| sync | 1,000 virtual | 0 | 418–587 | 109–112 | 44–20,342 | 33–34 |
| sync | 100,000 virtual | 0 | 1,035–1,297 | 1,639–1,675 | 836–114,115 | 1,719–1,787 |
| async-queue | 8 platform | 0 | 828–1,002 | 330–357 | 146–193 | 13 |
| async-queue | 1,000 virtual | 0 | 1,583–1,916 | 403–439 | 29,249–35,793 | 19–21 |
| async-queue | 100,000 virtual | 0 | 703–2,967 | 469–843 | 81–2,165,866 | 327–464 |
| async-disruptor 3.4.4 | 8 platform | 0–1 | 254–265 | 152–176 | 5–14 | 13 |
| async-disruptor 3.4.4 | 1,000 virtual | 0 | 370–464 | 158–180 | 804–1,012 | 19–20 |
| async-disruptor 3.4.4 | 100,000 virtual | 0 | 617–748 | 326–357 | 5–185,145 | 309–347 |

- The order of the three paths is the same as on JDK 21: Disruptor, then sync, then the JDK queue. The JDK queue from virtual threads is still slow (p99 29–36 ms), so JDK 21 pinning was not the cause.
- Allocation and heap held are the same as on JDK 21: about 1.7–1.8 GB for sync logging from 100,000 virtual threads against 0.3–0.5 GB for the async paths.
- The slowest calls from virtual threads got worse on JDK 25: the p99 of a sync call from 1,000 virtual threads reached 20 ms in some runs against 0.1 ms on JDK 21. Not investigated.
- One run of the Disruptor path with 8 platform threads wrote 999,999 of 1,000,000 events. Not investigated.

## Limits

- Laptop: throughput and times are ranges, not rankings between close rows. Allocation, lost events and heap held are the steady numbers.
- JDK 21 and 25 for part 1, JDK 21 only for parts 2 and 3. One layout, one appender, `immediateFlush="false"`, no slow disk or network appender, which is the case async logging is meant for.
- Log4j 2.26.1 only; the 3.x line was not run.
