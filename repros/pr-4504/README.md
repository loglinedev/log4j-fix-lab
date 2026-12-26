# PR #4504 — Honor `immediateFlush` in the `MemoryMappedFile` appender

https://github.com/apache/logging-log4j2/pull/4504 · fixes #4480 · head `69f42154ac` · run 2026-12-04

**Verdict.** The head fixes #4480: `immediateFlush="true"` now gives one `MappedByteBuffer.force()` per event
(1000 of 1000; 0 of 1000 on 2.26.1). It also changes the default: with the attribute absent the head forces on every
event too (1000 of 1000; 0 on 2.26.1), because the builder default is `true`.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4504` stopped with
`scenario source not found: …/apps/core-java/src/main/java/org/apache/logging/bench/scenario/ExceptionScenario.java`.

## What "flushed" means here, and how the run tells the two meanings apart

- *Visible*: the bytes are in the mapped buffer, so in the kernel's page cache. Another process reads them at once.
- *Forced*: `MappedByteBuffer.force()` (`msync`) asked the kernel to write the dirty pages to the device.

`MemoryMappedFileManager.flush()` is the only caller of `force()` on the write path (its body is
`if (mappedBuffer != null) mappedBuffer.force();`). `repro.CountingManager` extends `MemoryMappedFileManager`, counts
and times `flush()`, then calls the real method; it also counts `drain()`, the remap on the encoder path. It is put in
the manager registry under the file name before the configuration starts, so the stock
`MemoryMappedFileAppender.Builder.build()` finds it and the appender under test is the unmodified one
(column "counting manager in use" is `true` in every row). No agent, JFR or `strace`.

Visibility is checked from outside the JVM: `/usr/bin/grep -a -c` on the file before the appender is stopped, and a
child JVM that logs 1 000 events with `immediateFlush="false"` and ends with `Runtime.halt(137)`.

**What this cannot prove.** Durability. Nothing here cuts power or crashes the kernel, so the run shows that `force()`
was called, not that the bytes reached the medium. On macOS `msync` does not make the drive empty its own write cache
(`F_FULLFSYNC` does), so the promise of `force()` itself is weaker here than on Linux. Linux and Windows were not run.

## Commands

```bash
cd log4j-pr-4504-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars pr-4504-head
SKIP_BENCH=1 ~/apache/log4j-wt/mvn1 ./run.sh head target/alt-default-false-jars alt-default-false
```

- `log4j-api` and `log4j-core` always come from the same build (2.26.1 from Maven Central, or both jars of the head).
- `target/head-jars/`: `log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core-2.27.0-SNAPSHOT.jar` built from the PR head.
  Rebuild: in a checkout of `pull/4504/head`,
  `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true`, then copy
  `log4j-api/target/log4j-api-*.jar` and `log4j-core/target/log4j-core-*.jar` here.
- `target/alt-default-false-jars/`: the head plus four lines in `MemoryMappedFileAppender.Builder`
  (`public Builder() { setImmediateFlush(false); }`), the alternative weighed in the review.
- macOS (aarch64, APFS), JDK 17.0.14, `-Xmx128m -XX:+UseSerialGC`.

## Results: `force()` calls (`output/<label>/count.txt`)

1 000 events per appender, pattern `%m%n`, 60-byte message, region 1 MiB unless noted.

| `immediateFlush` in XML | 2.26.1 `getImmediateFlush()` / forces | PR head | head + default `false` |
|---|---|---|---|
| absent | `false` / 0 | `true` / **1000** | `false` / 0 |
| `true` | `false` / **0** (the bug) | `true` / 1000 | `true` / 1000 |
| `false` | `false` / 0 | `false` / 0 | `false` / 0 |
| `false`, behind `<Async>` | `false` / 11 | `false` / 19 | `false` / 32 |
| absent, behind `<Async>` | `false` / 1 | `true` / **1000** | `false` / 2 |
| `true`, region 4 096 bytes | `false` / 0, 14 remaps | `true` / 1000, 14 remaps | `true` / 1000, 14 remaps |

- In every row another process read 1 000 of 1 000 lines before the appender was stopped, with or without a force.
- Mean time inside one `force()`: 0.027–0.032 ms on the head with the 1 MiB region.
- The async rows vary from run to run (11–32): the force happens at the end of each batch, and batch sizes vary.
- Remaps stay at 14 (61 000 bytes through a 4 096-byte region): forcing does not remap. LOG4J2-1343 hard-coded the
  `false` in 2016 because a flush then caused a remap.

Flags by the way the appender is built (`count.txt`, table B):

| How it is built | 2.26.1 | PR head | head + default `false` |
|---|---|---|---|
| `newBuilder()`, `setImmediateFlush` not called | `false` | `true` | `false` |
| `newBuilder().setImmediateFlush(true)` | `false` | `true` | `true` |
| `newBuilder().setImmediateFlush(false)` | `false` | `false` | `false` |
| deprecated `createAppender(...)`, `immediateFlush` null | `false` | `false` | `false` |
| `RandomAccessFile` `setImmediateFlush(false)` (control) | `false` | `false` | `false` |
| `OutputStream` `setImmediateFlush(false)` (sibling) | `true` | `true` | `true` |

`OutputStreamAppender` drops `false` on every build: its private constructor passes a literal `true`.

## Results: killed JVM (`output/<label>/crash.txt`)

`immediateFlush="false"`, 1 000 events, then `Runtime.halt(137)`: no stop, no close, no `force()`.
On all three builds the shell read 1 000 of 1 000 lines afterwards; the file kept its full 33 554 432-byte region
because nothing cut it back. A process crash does not lose unforced events. An operating-system crash was not tested.

## Results: cost (`output/<label>/bench.txt`, `bench-summary.txt`)

7 forks per row, each a fresh JVM: 100 000 warm-up events, then 50 000 measured; default 32 MiB region; synchronous
root logger. Not JMH. This laptop moves 10–25 % between identical runs, so ranges only.

| Build | `immediateFlush` in XML | `force()` per event | ns/event min–max | events/s min–max | B/event min–max |
|---|---|---:|---:|---:|---:|
| 2.26.1 | absent | 0 | 178–418 | 2 393 552–5 618 477 | 0.00–24.02 |
| 2.26.1 | `true` | 0 | 223–337 | 2 969 489–4 487 089 | 0.00–24.02 |
| 2.26.1 | `false` | 0 | 203–365 | 2 743 190–4 936 241 | 0.00–24.00 |
| PR head | absent | 1 | 46 544–50 938 | 19 632–21 485 | 0.07–24.07 |
| PR head | `true` | 1 | 46 999–53 578 | 18 664–21 277 | 0.07–0.07 |
| PR head | `false` | 0 | 297–527 | 1 897 929–3 371 061 | 0.00–24.00 |

- Forcing adds no allocation. The 24 B/event in some forks shows up with and without forcing and on both builds.
- The slowest unforced fork (527 ns) and the fastest forced fork (46 544 ns) are two orders of magnitude apart.
- Not measured: the async path under load with the head's default, Linux, Windows, spinning disks, network file systems.

## Mechanism

`AbstractOutputStreamAppender.directEncodeEvent` calls `manager.flush()` when `this.immediateFlush ||
event.isEndOfBatch()`. `MemoryMappedFileAppender.Builder.build()` passed the configured value to the manager, which
never reads it, and a literal `false` to the appender. The PR passes `isImmediateFlush()`, whose default in
`AbstractOutputStreamAppender.Builder` is `true`.
