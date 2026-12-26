# Issue #4480 — `MemoryMappedFileAppender` ignores `immediateFlush`=`true` due to hard-coded false

**Verdict: reproduced on 2.26.1. The head of PR #4504 (`69f42154ac`) fixes it.**
With `<MemoryMappedFile immediateFlush="true">`, `appender.getImmediateFlush()` is `false` on 2.26.1 and `true` on the
PR head; 100 events give 0 `MappedByteBuffer.force()` calls on 2.26.1 and 100 on the PR head.

https://github.com/apache/logging-log4j2/issues/4480 · completed 2026-12-04 during the review of PR #4504

## State of this folder

- On 2026-12-04 the folder held only `log4j-issue-4480-repro/target/` (compiled `Main.class`, `log4j2.xml`, three log
  files of 2026-11-14). The sources, the README and `output/` named in the issue review of 2026-11-14 were not there.
- `src/main/java/org/apache/logging/repro/Main.java` was written again from the compiled class (`javap -p -c`); it
  prints the same table. `src/main/resources/log4j2.xml` is the file that was in `target/classes/`, unchanged.
- The old `target/classes/` is kept as it was in `recovered-2026-11-14-target-classes/`. The three log files of
  2026-11-14 are still in `log4j-issue-4480-repro/target/`; new runs write under `output/files-<label>/target/`.
- Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4480` fails with `scenario source not found`
  (same message as on 2026-11-14 and for `repro 4504` on 2026-12-04).

## Reporter's input

The reporter gives no configuration, only the code reading: `Builder.build()` passes `isImmediateFlush()` to
`MemoryMappedFileManager.getFileManager(...)` and a hard-coded `false` to the `MemoryMappedFileAppender` constructor.
The issue's reproducer line: "configure `<MemoryMappedFile immediateFlush="true">`, read `getImmediateFlush()` from the
appender after startup". `log4j2.xml` does that, with an `immediateFlush="false"` appender and a `RandomAccessFile`
control beside it.

## Commands

```bash
cd log4j-issue-4480-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head ../../pr-4504/log4j-pr-4504-repro/target/head-jars pr-4504-head
```

`log4j-api` and `log4j-core` are always the same version. The head jars are the two built from PR #4504; how to
rebuild them is in `../pr-4504/README.md`. macOS aarch64, JDK 17.0.14.

## Results

1. Reporter's steps (`org.apache.logging.repro.Main`), `output/run-<label>.txt`:

| Version | Appender | Configured | `appender.getImmediateFlush()` | `manager.isImmediateFlush()` |
|---|---|---|---|---|
| 2.26.1 | `MemoryMappedFile` | true | **false** | true |
| 2.26.1 | `MemoryMappedFile` | false | false | false |
| 2.26.1 | `RandomAccessFile` | true | true | n/a |
| PR #4504 head | `MemoryMappedFile` | true | **true** | true |
| PR #4504 head | `MemoryMappedFile` | false | false | false |
| PR #4504 head | `RandomAccessFile` | true | true | n/a |

2. Minimal case (`org.apache.logging.repro.Minimal`): builder only, no configuration file, 100 events that are not
   end-of-batch, `force()` calls counted by `CountingManager` (a `MemoryMappedFileManager` subclass whose `flush()`
   counts and then calls the real one; registered under the file name so the stock builder picks it up):

| Version | Builder call | `getImmediateFlush()` | `force()` calls per 100 events |
|---|---|---|---:|
| 2.26.1 | `setImmediateFlush(true)` | false | **0** |
| 2.26.1 | `setImmediateFlush(false)` | false | 0 |
| 2.26.1 | not set | false | 0 |
| PR #4504 head | `setImmediateFlush(true)` | true | **100** |
| PR #4504 head | `setImmediateFlush(false)` | false | 0 |
| PR #4504 head | not set | true | 100 |

The last row is a change of default that comes with the fix: the builder default is `true`.

## Mechanism

`AbstractOutputStreamAppender.directEncodeEvent` calls `manager.flush()` only when the appender's own `immediateFlush`
is set or the event ends a batch. `MemoryMappedFileManager.flush()` is `mappedBuffer.force()`, and the manager ignores
the flag it is given. The builder gave the appender a literal `false`, so with synchronous loggers Log4j never
forced the buffer: `remap()` and `closeOutputStream()` unmap without a `force()`, and the kernel wrote the pages back
on its own schedule. The bytes were still readable at once, because the mapped buffer is the page cache;
what was missing is the per-event `force()`. The run counts `force()` calls; it does not and cannot show durability
across a power loss. More runs (visibility from another process, a killed JVM, cost): `../pr-4504/README.md`.
