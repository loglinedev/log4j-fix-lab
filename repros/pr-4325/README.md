# PR #4325 — Honor `immediateFlush` in `ConsoleAppender`

**Verdict: bug shown on 2.26.1, gone on 2.x at `d631e827ff` (the merge commit) and on 2.x head `4a6005db8f`.** `<Console immediateFlush="false">` gives 100 writes and 100 flushes for 100 events on 2.26.1; from the merge on it gives 1 write, 0 flushes and 1 808 of 10 000 bytes still in the buffer before stop.

- State: merged 2026-09-24, merge commit `d631e827ff0a14ec6c9db49c5e61d00709334dc4` on `2.x` (`git merge-base --is-ancestor d631e827f origin/2.x`: yes).
- First release that carries it: unreleased (`git tag --contains d631e827f` prints nothing; `ConsoleAppender.java` on `origin/2.26.x` and `origin/2.25.x` has no such commit, and 2.26.1 still shows the bug).
- Issue: #4262 ("Addresses", closed), reproduction in `../issue-4262/`. `main` port: #4327, `../pr-4327/`.
- Review file: the maintainer's private review notes.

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
cd log4j-pr-4325-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh target/jars-2x-4325-merge-d631e827ff 2x-4325-merge-d631e827ff
~/apache/log4j-wt/mvn1 ./run.sh target/jars-2x-head-4a6005db8f 2x-head-4a6005db8f
```

- `run.sh <version>` resolves `log4j-core` and what it needs from Maven Central (`pom.xml` for 2.x: `log4j-api` and `log4j-core` of the same version; `pom-3x.xml` for 3.x).
- `run.sh <jar directory> <label>` uses every jar in the directory as the class path. The directories under `target/jars-*` hold jars built in a worktree with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` after `git checkout --detach <sha>`: on 2.x `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT of the same build; on `main` `log4j-core`, `log4j-kit` and `log4j-plugins` 3.0.0-SNAPSHOT plus the released `log4j-api-2.26.1.jar` that `main` declares.
- Output: `output/<label>/result.txt` (all cases) and `output/<label>/classpath.txt` (jars used, exit code).

## Results

In every version the numbers are the same for `SYSTEM_OUT` and `SYSTEM_ERR` and for `follow` true and false (checked over all 90 built cases of each `result.txt`), so the tables show one row per setting. `direct="true"` gives the same byte counts from the file descriptor. `follow="true"` with `direct="true"` builds no appender in any version (6 cases).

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

`bufferSize` and `bufferedIo` are not part of this PR: at `d631e827ff` both are still ignored (buffer 8192 for a configured 256 or 16384, and `bufferedIo="false"` with `immediateFlush="false"` still buffers). That is #4338 / #4341, `../pr-4341/`.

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

## Does the run agree with what later reviews recorded?

- The skill records that the #4325 review checked 2 of 9 appenders and that the miss became #4480 (`MemoryMappedFile`). **The run agrees.** The review file says "No sibling appender has the same hard-code; File and RollingFile already pass `isImmediateFlush()`". Section D shows two siblings that do not honour the attribute on every version run here: `MemoryMappedFile` reports `false` for a configured `true` (#4480), and `OutputStreamAppender` reports `true` and flushes 100 times for `setImmediateFlush(false)`. `Socket` over UDP also reports `true` for `false`; whether that one is intended was not looked at.
- Everything else the review file says about behaviour matches the run: default unchanged, `false` withholds output until about 8 KiB or stop, nothing lost at an orderly stop.
