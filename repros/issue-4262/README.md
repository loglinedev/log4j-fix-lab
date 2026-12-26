# Issue #4262 — `ConsoleAppender` ignores `immediateFlush`, `bufferedIo` and `bufferSize`

**Verdict: reproduced on 2.26.1 and on 3.0.0-beta3**, all three attributes: `immediateFlush="false"` still gives one write and one flush per event, `bufferSize="256"` and `"16384"` still give an 8 192-byte buffer, `bufferedIo` changes nothing.
**real issue: yes.** `immediateFlush` is honoured from #4325 (2.x, `d631e827ff`) and #4327 (main, `00aff59963`); `bufferSize` and `bufferedIo` from #4341 (2.x) and #4342 (main), seen on 2.x head `4a6005db8f` and main head `f8fe2dedd2`. None of the four is in a release yet.

https://github.com/apache/logging-log4j2/issues/4262 · closed · follow-up issue #4338 (`../issue-4338/`) · PR folders `../pr-4325/`, `../pr-4327/`, `../pr-4341/`, `../pr-4342/`

## State of this folder

- Until 2026-12-04 the folder held only `log4j-issue-4262-repro.zip` (the reproduction of 2026-09-07: `Main.java`, `Bench.java`, `log4j2.xml`, `pom.xml`, `run.sh`). It is kept as it was and was not run again.
- `log4j-issue-4262-repro/`, `output/` and this README were added on 2026-12-04 by the workout backfill of #4325, #4327, #4341 and #4342, from the same scenario source as those four folders.

## How it is measured

- `Repro.java` replaces `System.out` and `System.err` with a counting `PrintStream` as the first two statements of `main`, before any Log4j class loads. The stream counts every `write` call, its size, and every `flush()` call, and passes nothing on.
- Each case writes its own XML configuration (`<Console name="C<n>" target follow direct immediateFlush bufferedIo bufferSize>` with `PatternLayout %m%n`), starts it with `Configurator.initialize(name, null, uri)`, logs 100 events of exactly 100 bytes, reads the counters, calls `Configurator.shutdown(context)` and reads them again. A row is printed only if the appender named `C<n>` exists in the started configuration, so no row can come from `DefaultConfiguration`.
- "Before stop" stands for the moment `main` returns and the JVM has not begun shutdown: the context is running and nothing has been stopped. It is read in the same JVM, not from a second process.
- `direct="true"` writes to `FileDescriptor.out`/`err` and never touches `System.out`, so calls cannot be counted there. `run.sh` points fd 1 and fd 2 at two files and the row shows how much the file grew (`fd` in the call columns).
- The matrix: `target` `SYSTEM_OUT` and `SYSTEM_ERR`, `follow` true/false, `direct` true/false, `immediateFlush` absent/true/false (section A, 24 cases), then `immediateFlush` true/false × `bufferedIo` true/false × `bufferSize` 256 / absent / 16384 for the three valid `follow`/`direct` pairs on both targets (section B, 72 cases). Section C is two consoles in one configuration, section D reads `getImmediateFlush()` from the sibling appenders.
- One thread, synchronous loggers, no sleeps, hard cap of 180 s in the JVM and 240 s in `run.sh`. Run on 2026-12-04, macOS, Java 17.0.14.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4325` stops with `scenario source not found: …/apps/core-java/src/main/java/org/apache/logging/bench/scenario/ExceptionScenario.java`. The scenario source is the same file in `pr-4325`, `pr-4327`, `pr-4341`, `pr-4342`, `issue-4262` and `issue-4338`; each folder has its own copy and its own runs.

## Commands

```bash
cd log4j-issue-4262-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh target/jars-2x-4325-merge-d631e827ff 2x-4325-merge-d631e827ff
~/apache/log4j-wt/mvn1 ./run.sh target/jars-2x-head-4a6005db8f 2x-head-4a6005db8f
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3
~/apache/log4j-wt/mvn1 ./run.sh target/jars-main-4327-merge-00aff59963 main-4327-merge-00aff59963
~/apache/log4j-wt/mvn1 ./run.sh target/jars-main-head-f8fe2dedd2 main-head-f8fe2dedd2
```

- `run.sh <version>` resolves `log4j-core` and what it needs from Maven Central (`pom.xml` for 2.x: `log4j-api` and `log4j-core` of the same version; `pom-3x.xml` for 3.x).
- `run.sh <jar directory> <label>` uses every jar in the directory as the class path. The directories under `target/jars-*` hold jars built in a worktree with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` after `git checkout --detach <sha>`: on 2.x `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT of the same build; on `main` `log4j-core`, `log4j-kit` and `log4j-plugins` 3.0.0-SNAPSHOT plus the released `log4j-api-2.26.1.jar` that `main` declares.
- Output: `output/<label>/result.txt` (all cases) and `output/<label>/classpath.txt` (jars used, exit code).

## Results

In every version the numbers are the same for `SYSTEM_OUT` and `SYSTEM_ERR` and for `follow` true and false (checked over all 90 built cases of each `result.txt`), so the tables show one row per setting. `direct="true"` gives the same byte counts from the file descriptor. `follow="true"` with `direct="true"` builds no appender in any version (6 cases). On the three 3.x runs the status text of those six rows is empty: the `Cannot use both direct and follow` message did not go through the replaced `System.err`.

### `immediateFlush` (section A of `result.txt`; `bufferedIo` and `bufferSize` absent, buffer 8192)

100 events of 100 bytes each, 10 000 bytes per case.

| Version | `immediateFlush` | `appender.getImmediateFlush()` | events logged | writes seen | flushes seen | bytes still unwritten before stop | after stop: writes / flushes / bytes |
|---|---|---|---|---|---|---|---|
| 2.26.1 | absent or `true` | `true` | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.26.1 | `false` | **`true`** | 100 | **100 (100 bytes each)** | **100** | **0** | 100 / 101 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | absent or `true` | `true` | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `false` | `false` | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x head `4a6005db8f` | absent or `true` | `true` | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.x head `4a6005db8f` | `false` | `false` | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |

### `bufferedIo` and `bufferSize` with `immediateFlush="false"` (section B of `result.txt`)

| Version | `bufferedIo` | `bufferSize` | `appender.getImmediateFlush()` | buffer capacity | events logged | writes seen | flushes seen | bytes still unwritten before stop | after stop: writes / flushes / bytes |
|---|---|---|---|---|---|---|---|---|---|
| 2.26.1 | `true` | 256 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.26.1 | `true` | absent | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.26.1 | `true` | 16384 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.26.1 | `false` | 256 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.26.1 | `false` | absent | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.26.1 | `false` | 16384 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `true` | 256 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `true` | absent | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `true` | 16384 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `false` | 256 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `false` | absent | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | `false` | 16384 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x head `4a6005db8f` | `true` | 256 | `false` | 256 | 100 | 39 (256 bytes each) | 0 | 16 | 40 / 1 / 10 000 |
| 2.x head `4a6005db8f` | `true` | absent | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| 2.x head `4a6005db8f` | `true` | 16384 | `false` | 16384 | 100 | 0 | 0 | 10 000 | 1 / 1 / 10 000 |
| 2.x head `4a6005db8f` | `false` | 256 | `true` | 256 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.x head `4a6005db8f` | `false` | absent | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 2.x head `4a6005db8f` | `false` | 16384 | `true` | 16384 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |

With `immediateFlush="true"` every version gives 100 writes, 100 flushes and 0 bytes unwritten in all six combinations; only the buffer capacity differs (8192 everywhere on 2.26.1 and on 2.x at `d631e827ff`; 256 / 8192 / 16384 on 2.x head `4a6005db8f`).

Section C, two `<Console target="SYSTEM_OUT" immediateFlush="false">` in one configuration with `bufferSize` 8192 and 16384, 100 events to both (20 000 bytes):

| Version | managers | buffer capacities | before stop | after stop |
|---|---|---|---|---|
| 2.26.1 | one, `SYSTEM_OUT.false.false` | 8192 / 8192 | 200 writes, 200 flushes, 20 000 bytes | 200 writes, 201 flushes, 20 000 bytes |
| 2.x at `d631e827ff` (merge commit of #4325, before #4341) | one, `SYSTEM_OUT.false.false` | 8192 / 8192 | 2 writes of 8 192, 0 flushes, 16 384 bytes | 3 writes, 1 flush, 20 000 bytes |
| 2.x head `4a6005db8f` | two, `SYSTEM_OUT.false.false.8192` and `SYSTEM_OUT.false.false.16384` | 8192 / 16384 | 1 write of 8 192, 0 flushes, 8 192 bytes | 3 writes, 2 flushes, 20 000 bytes |

The three 3.x runs give the same numbers as their 2.x counterparts in every case (3.0.0-beta3 as 2.26.1, `00aff59963` as `d631e827ff`, main head as 2.x head); `output/` has all six.

### Sibling appenders (section D of `result.txt`)

`immediateFlush` as configured against `appender.getImmediateFlush()`, same on 2.26.1, 2.x at `d631e827ff` and 2.x head `4a6005db8f` except the `Console` row:

| Appender | configured `true` | configured `false` |
|---|---|---|
| Console | `true` | `true` on 2.26.1, `false` from the #4325 / #4327 merge on |
| File, RollingFile, RandomAccessFile, RollingRandomAccessFile | `true` | `false` |
| MemoryMappedFile | **`false`** | `false` |
| Socket, TCP to a loopback listener | `true` | `false` |
| Socket, UDP | `true` | **`true`** |
| Syslog, UDP | `true` | `false` |
| OutputStream (builder, `setImmediateFlush`) | `true` | **`true`**, and 100 `flush()` calls on the target stream for 100 events |

## Mechanism

`ConsoleAppender`'s private constructor passed a literal `true` as `immediateFlush` to `AbstractOutputStreamAppender`, so the value bound by the builder never arrived and `OutputStreamManager.flush()` ran after every event: one `write` of the event's bytes and one `flush()` on the stream per event. With the change the builder's value arrives; with `false` the events stay in the manager's 8 192-byte `ByteBuffer`, the stream sees one 8 192-byte `write` when the buffer fills and no `flush()` at all until the context stops, and the stop writes the remaining 1 808 bytes and flushes once. Nothing is lost at an orderly stop; what is still in the buffer when the JVM is killed is.

## Mechanism

Before the change `ConsoleAppender.Builder.build()` never read `getBufferSize()` or `isBufferedIo()`: the manager was named `<target>.<follow>.<direct>` and built with the default 8 192-byte buffer, so every console on one target shared one buffer of that size. With the change the manager name ends in the buffer size, the size goes through `FactoryData` into `OutputStreamManager`, and the appender's flush flag is `!bufferedIo || immediateFlush`. The run shows all three: the capacity follows `bufferSize` (256 gives 39 writes of 256 bytes and 16 bytes held back; 16384 gives no write at all before stop and 10 000 bytes held back), two sizes on one target give two managers, and `bufferedIo="false"` flushes every event even with `immediateFlush="false"`.
