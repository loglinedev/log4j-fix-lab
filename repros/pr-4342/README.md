# PR #4342 — [main] Honor `bufferSize` and `bufferedIo` in `ConsoleAppender` (#4341 port)

**Verdict: bug shown on main at `00aff59963` (#4327 in, this change not) and on 3.0.0-beta3, gone on main head `f8fe2dedd2`.** `<Console immediateFlush="false" bufferSize="16384">` has an 8 192-byte buffer and writes 8 192 bytes before stop at `00aff59963`; at head the buffer is 16 384 bytes and nothing is written before stop. `bufferedIo="false"` with `immediateFlush="false"` buffers at `00aff59963` and flushes every event at head.

- State: merged 2026-10-06, merge commit `23bfb298cd4cbf5a05d82b9d03a1ef66c35a2ba6` on `main` (`git merge-base --is-ancestor 23bfb298c origin/main`: yes). Port of #4341 (`../pr-4341/`).
- First release that carries it: unreleased (`git tag --contains 23bfb298c` prints nothing; the newest 3.x release is 3.0.0-beta3).
- Issue: #4338 (closed by #4341), reproduction in `../issue-4338/`.
- Review file: the maintainer's private review notes.

On 3.0.0-beta3 the buffer cannot be seen from the stream, because #4327 is not in it and every event is flushed; that is why the column without the change is `00aff59963`, with 3.0.0-beta3 beside it.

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
cd log4j-pr-4342-repro
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3
~/apache/log4j-wt/mvn1 ./run.sh target/jars-main-4327-merge-00aff59963 main-4327-merge-00aff59963
~/apache/log4j-wt/mvn1 ./run.sh target/jars-main-head-f8fe2dedd2 main-head-f8fe2dedd2
```

- `run.sh <version>` resolves `log4j-core` and what it needs from Maven Central (`pom.xml` for 2.x: `log4j-api` and `log4j-core` of the same version; `pom-3x.xml` for 3.x).
- `run.sh <jar directory> <label>` uses every jar in the directory as the class path. The directories under `target/jars-*` hold jars built in a worktree with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` after `git checkout --detach <sha>`: on 2.x `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT of the same build; on `main` `log4j-core`, `log4j-kit` and `log4j-plugins` 3.0.0-SNAPSHOT plus the released `log4j-api-2.26.1.jar` that `main` declares.
- Output: `output/<label>/result.txt` (all cases) and `output/<label>/classpath.txt` (jars used, exit code).

The 3.x rows come from the real configuration only: the URI is handed to `Configurator.initialize`, no configuration property is used, and a row needs the appender `C<n>` of that file.

## Results

In every version the numbers are the same for `SYSTEM_OUT` and `SYSTEM_ERR` and for `follow` true and false (checked over all 90 built cases of each `result.txt`), so the tables show one row per setting. `direct="true"` gives the same byte counts from the file descriptor. `follow="true"` with `direct="true"` builds no appender in any version (6 cases). On the three 3.x runs the status text of those six rows is empty: the `Cannot use both direct and follow` message did not go through the replaced `System.err`.

### `bufferedIo` and `bufferSize` with `immediateFlush="false"` (section B of `result.txt`)

| Version | `bufferedIo` | `bufferSize` | `appender.getImmediateFlush()` | buffer capacity | events logged | writes seen | flushes seen | bytes still unwritten before stop | after stop: writes / flushes / bytes |
|---|---|---|---|---|---|---|---|---|---|
| 3.0.0-beta3 | `true` | 256 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 3.0.0-beta3 | `true` | absent | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 3.0.0-beta3 | `true` | 16384 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 3.0.0-beta3 | `false` | 256 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 3.0.0-beta3 | `false` | absent | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 3.0.0-beta3 | `false` | 16384 | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `true` | 256 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `true` | absent | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `true` | 16384 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `false` | 256 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `false` | absent | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `false` | 16384 | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main head `f8fe2dedd2` | `true` | 256 | `false` | 256 | 100 | 39 (256 bytes each) | 0 | 16 | 40 / 1 / 10 000 |
| main head `f8fe2dedd2` | `true` | absent | `false` | 8192 | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main head `f8fe2dedd2` | `true` | 16384 | `false` | 16384 | 100 | 0 | 0 | 10 000 | 1 / 1 / 10 000 |
| main head `f8fe2dedd2` | `false` | 256 | `true` | 256 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| main head `f8fe2dedd2` | `false` | absent | `true` | 8192 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| main head `f8fe2dedd2` | `false` | 16384 | `true` | 16384 | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |

With `immediateFlush="true"` every version gives 100 writes, 100 flushes and 0 bytes unwritten in all six combinations; only the buffer capacity differs (8192 everywhere on 3.0.0-beta3 and on main at `00aff59963`; 256 / 8192 / 16384 on main head `f8fe2dedd2`).

Section C, two `<Console target="SYSTEM_OUT" immediateFlush="false">` in one configuration with `bufferSize` 8192 and 16384, 100 events to both (20 000 bytes):

| Version | managers | buffer capacities | before stop | after stop |
|---|---|---|---|---|
| 3.0.0-beta3 | one, `SYSTEM_OUT.false.false` | 8192 / 8192 | 200 writes, 200 flushes, 20 000 bytes | 200 writes, 201 flushes, 20 000 bytes |
| main at `00aff59963` (merge commit of #4327, before #4342) | one, `SYSTEM_OUT.false.false` | 8192 / 8192 | 2 writes of 8 192, 0 flushes, 16 384 bytes | 3 writes, 1 flush, 20 000 bytes |
| main head `f8fe2dedd2` | two, `SYSTEM_OUT.false.false.8192` and `SYSTEM_OUT.false.false.16384` | 8192 / 16384 | 1 write of 8 192, 0 flushes, 8 192 bytes | 3 writes, 2 flushes, 20 000 bytes |

### `immediateFlush` (section A of `result.txt`; `bufferedIo` and `bufferSize` absent, buffer 8192)

100 events of 100 bytes each, 10 000 bytes per case.

| Version | `immediateFlush` | `appender.getImmediateFlush()` | events logged | writes seen | flushes seen | bytes still unwritten before stop | after stop: writes / flushes / bytes |
|---|---|---|---|---|---|---|---|
| 3.0.0-beta3 | absent or `true` | `true` | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| 3.0.0-beta3 | `false` | **`true`** | 100 | **100 (100 bytes each)** | **100** | **0** | 100 / 101 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | absent or `true` | `true` | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| main at `00aff59963` (merge commit of #4327, before #4342) | `false` | `false` | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |
| main head `f8fe2dedd2` | absent or `true` | `true` | 100 | 100 (100 bytes each) | 100 | 0 | 100 / 101 / 10 000 |
| main head `f8fe2dedd2` | `false` | `false` | 100 | 1 (8 192 bytes) | 0 | 1 808 | 2 / 1 / 10 000 |

### Sibling appenders (section D of `result.txt`)

`immediateFlush` as configured against `appender.getImmediateFlush()`, same on 3.0.0-beta3, main at `00aff59963` and main head `f8fe2dedd2` except the `Console` row:

| Appender | configured `true` | configured `false` |
|---|---|---|
| Console | `true` | `true` on 3.0.0-beta3, `false` from the #4325 / #4327 merge on |
| File, RollingFile, RandomAccessFile, RollingRandomAccessFile | `true` | `false` |
| MemoryMappedFile | **`false`** | `false` |
| Socket, TCP to a loopback listener | `true` | `false` |
| Socket, UDP | `true` | **`true`** |
| Syslog, UDP | `true` | `false` |
| OutputStream (builder, `setImmediateFlush`) | `true` | **`true`**, and 100 `flush()` calls on the target stream for 100 events |

## Mechanism

Before the change `ConsoleAppender.Builder.build()` never read `getBufferSize()` or `isBufferedIo()`: the manager was named `<target>.<follow>.<direct>` and built with the default 8 192-byte buffer, so every console on one target shared one buffer of that size. With the change the manager name ends in the buffer size, the size goes through `FactoryData` into `OutputStreamManager`, and the appender's flush flag is `!bufferedIo || immediateFlush`. The run shows all three: the capacity follows `bufferSize` (256 gives 39 writes of 256 bytes and 16 bytes held back; 16384 gives no write at all before stop and 10 000 bytes held back), two sizes on one target give two managers, and `bufferedIo="false"` flushes every event even with `immediateFlush="false"`.

## Does the run agree with what later reviews recorded?

- The same `OutputStreamAppender` gap recorded for #4341 is on `main`: on 3.0.0-beta3, at `00aff59963` and at main head `f8fe2dedd2` the built `OutputStreamAppender` reports `true` for `setImmediateFlush(false)` and flushes 100 times for 100 events. **The run agrees.**
- The review file's "code matches #4341 line for line" shows in the output: apart from the version line and the six no-appender rows, `result.txt` of main head equals that of 2.x head. Nothing in the review file is contradicted by the run.
