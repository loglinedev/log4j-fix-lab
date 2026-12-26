# Finding: logging throughput and allocation, Log4j 3.x against 2.x (JMH)

Status: not filed upstream. Measured 2026-12-02. Related upstream: #4356 (async loggers discard events when the ring buffer is full with Disruptor 4), LOG4J2-3459.

## What it measures

`LogBench` (JMH 1.37, throughput): one parameterized `info` call and one `error` call with an exception, to a `File` appender with `immediateFlush="false"`, in three configurations: `PatternLayout`, `JsonTemplateLayout` with `EcsLayout.json`, and `AsyncRoot` with `PatternLayout` (LMAX Disruptor 4.0.0). 1 and 8 threads, 2 forks, 3 warm-up and 5 measurement iterations of 2 s, with the `gc` profiler.

## Commands

```bash
cd log4j-finding-3x-throughput-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

About 7 minutes per version. Raw results: `output/<version>/jmh-t1.json`, `jmh-t8.json` and the text logs.

## Results (JDK 17.0.14, macOS arm64 laptop, 2026-12-02)

Throughput in events per millisecond (± is the JMH 99.9% error); B/op is `gc.alloc.rate.norm` at 1 thread.

| Threads | Call | Configuration | 2.26.1 | 3.0.0-SNAPSHOT | 3.x / 2.x |
|---|---|---|---|---|---|
| 1 | parameterized | file, pattern | 2213 ± 914 | 2198 ± 98 | 0.99 |
| 1 | parameterized | file, JSON | 968 ± 101 | 881 ± 57 | 0.91 |
| 1 | parameterized | async, pattern | 2428 ± 1378 | 2469 ± 217 | 1.02 |
| 1 | exception | file, JSON | 80 ± 2 | 73 ± 2 | 0.92 |
| 8 | parameterized | file, pattern | 3200 ± 1408 | 2050 ± 85 | 0.64 |
| 8 | parameterized | file, JSON | 1211 ± 112 | 1077 ± 44 | 0.89 |
| 8 | parameterized | async, pattern | 6105 ± 830 | 4230 ± 1058 | 0.69 |

| Allocation per event, 1 thread | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| parameterized, file, pattern | 80 B | 88 B |
| parameterized, file, JSON | 180 B | 224 B |
| parameterized, async, pattern | 164 B | 248 B |

## Reading

- In no row is 3.x measurably faster. Single-threaded it is level with 2.x; the JSON rows, where the error is small, show it 8–9% slower.
- 3.x allocates more per event in every configuration: 10% more with the pattern layout, 24% with JSON, 51% with the async logger. These numbers have almost no error.
- The 8-thread pattern and async rows suggest 3.x is 30–35% slower, but the 2.x error bars are wide; a laptop cannot settle it.
- The 8-thread async rows with an exception (9031 and 6981 events per ms, 40 times the synchronous rate) are not credible as written events and are left out of the table; #4356 describes async loggers discarding events with Disruptor 4.
- The 80 B on 2.x is the caller's boxing and varargs array, so 2.x adds nothing itself on that path and 3.x adds 8 B.

## Where the time goes on 2.26.1 (added 2026-12-02)

Question: would faster file I/O (io_uring, FFM, memory mapping) make logging faster, or is the time spent elsewhere?

```bash
cd log4j-finding-3x-throughput-repro
mvn -q -Dcore.version=2.26.1 package dependency:build-classpath -Dmdep.outputFile=target/cp.txt
java -cp "target/classes:$(cat target/cp.txt)" org.openjdk.jmh.Main bench.LogBench.parameterized \
  -p config=null-appender,devnull-pattern,file-pattern,file-pattern-flush \
  -f 2 -wi 3 -w 2s -i 5 -r 2s -t 1 -jvmArgs "-Xmx1g -Dbench.out=target"
```

| Configuration | Events per ms | ns per event | What it adds |
|---|---|---|---|
| `Null` appender | 8527 ± 55 | 117 | logger call and event only |
| Pattern layout to `/dev/null`, buffered | 3710 ± 384 | 270 | formatting, about 150 ns |
| Pattern layout to a file, `immediateFlush="false"` | 2605 ± 605 | 384 | writing through the page cache, about 115 ns |
| Pattern layout to a file, `immediateFlush="true"` (the default) | 390 ± 35 | 2562 | one write call per event, about 2,180 ns |

Reading: with buffering, file I/O is under a third of the cost, so a faster I/O interface has little left to win. The default configuration flushes after every event and is 6.7 times slower than the buffered one. The lever is how often the appender flushes, not which system call it uses. A laptop on macOS; a flush here is a write to the page cache, not an `fsync`. Output: `output/2.26.1-io-breakdown/result.txt`.
