# finding-obs-container-stdout: JSON on standard output, the container path

Status: not filed upstream. Measured 2026-12-02.

## What it checks

In Kubernetes a Java service writes JSON to standard output and a collector reads the pipe. This measures that path with the Console appender's defaults and with the attributes meant to speed it up, on the last release, on the 2.x branch and on `main`.

- Event: `logger.info("order {} for customer {}", "A-42", "alice")`, one thread context key, `JsonTemplateLayout` with `EcsLayout.json` (197 bytes per line).
- Standard output of the JVM is a pipe into `wc -c`, so the bytes are counted on the far side: 256100000 per run (1300000 lines of 197 bytes) in every configuration reported.
- 5 separate JVMs per configuration, each 300000 warm-up events then 1000000 timed; the table gives the median and the range. Bytes per event from `ThreadMXBean.getThreadAllocatedBytes`.
- Not JMH: JMH reads a fork's standard output itself, which would put its reader in the measured path.

## Commands

```
cd log4j-finding-obs-container-stdout-repro
./run.sh 2.26.1
./run.sh 2.27.0-SNAPSHOT
./run.sh 3.0.0-SNAPSHOT
```

Java 17.0.14, macOS arm64, 8 cores. `output/<version>/result.txt` is the table below.

## Results

Events per millisecond, median (min..max):

| Configuration | 2.26.1 | 2.27.0-SNAPSHOT | 3.0.0-SNAPSHOT |
|---|---|---|---|
| `<Console>` defaults | 594 (551..624) | 558 (542..564) | 560 (539..584) |
| `direct="true"` | 567 (560..594) | 580 (550..644) | 559 (559..579) |
| `immediateFlush="false"` | 576 (549..600) | 1235 (1184..1484) | 942 (868..1064) |
| `direct="true" immediateFlush="false"` | 615 (574..636) | 1254 (1085..1407) | 934 (887..975) |
| `<File fileName="/dev/stdout" immediateFlush="false">` | 1063 (1034..1132) | 1056 (1021..1229) | 901 (836..1053) |

Bytes allocated per event: 160 to 184 on 2.26.1 and 2.27.0-SNAPSHOT, 208 to 216 on 3.0.0-SNAPSHOT.

Lines on standard output for one error event with a two-level exception: 5 with a Pattern Layout, 1 with JSON, on all three versions.

## Reading

- The default writes and flushes once per event: about 560 to 590 events per millisecond on every version.
- `direct="true"`, which the manual recommends "for the maximum efficiency" when writing to the console (`soa.adoc:100`; also `manual/appenders.adoc:222` and `:283`), makes no difference through a pipe that is outside the run-to-run range. Measured on macOS and JDK 17 only.
- `immediateFlush="false"` is the lever: 2.2 times on 2.27.0-SNAPSHOT and 1.7 times on 3.0.0-SNAPSHOT in this run. The re-runs in `VERIFY.md` give 1.7 to 1.8 and about 1.6, and the factor moves with line length, thread count and buffer size. On 2.26.1 the attribute is accepted and ignored (576 against 594). The fix is `#4325` on 2.x and `#4327` on `main`, with the buffer size in `#4341` and `#4342`; none of it is in a release yet. A `File` appender on `/dev/stdout` reaches the same figure on 2.26.1 on this macOS pipe; it was not tried in a container and it has the same late, lost and split-line effects as a buffered console.
- With buffering on, 3.0.0-SNAPSHOT was 24 % slower than 2.27.0-SNAPSHOT in this run (942 against 1235). The 1235 did not reproduce: the re-runs give 9 to 13 %, with the same direction in 9 of 9 alternating pairs. It allocates about 30 to 50 bytes more per event.
- Caveat, measured in `VERIFY.md` (a line arrived 2 s late, at shutdown; after SIGKILL the buffered lines never arrived; one `System.out.println` split a JSON event, because the buffer is cut every 8192 bytes and not at line ends): with a synchronous logger and `immediateFlush="false"` nothing is flushed until the buffer fills or the context stops, so a quiet service shows its lines late. `AbstractOutputStreamAppender` flushes when `immediateFlush` is set or the event is the end of a batch, and only the async components (async loggers, the `Async` appender) mark the end of a batch.
- Not measured: more than one thread, async loggers, a real container runtime, Logback on the same pipe.
