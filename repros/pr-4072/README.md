# PR #4072 — `RollingFile createOnDemand="true"` creates the log directory at startup

https://github.com/apache/logging-log4j2/pull/4072

In `RollingFileManager`'s factory, the `fileName` branch called `FileUtils.makeParentDirs(file)` unconditionally and
only skipped `createNewFile()` for `createOnDemand`, so the directory appeared at configuration time (#2006). The PR
(`878f951809`) moves both calls under `if (!createOnDemand)`, and `createParentDir()`, which used to make the directory
only for direct-write managers, now always calls `makeParentDirs` when the stream is first opened.

## Commands

```bash
cd log4j-pr-4072-repro
./run.sh 2.26.0 2.26.0
./run.sh <scratchpad>/wt/jars-2x 2.x-HEAD-ea28f5a78b
./run.sh 2.26.1 2.26.1
```

Three `RollingFile` appenders write into directories that do not exist yet: `ON_DEMAND` (`fileName`, `createOnDemand="true"`),
`ON_DEMAND_DIRECT` (no `fileName`, `DirectWriteRolloverStrategy`, `createOnDemand="true"`) and `EAGER`
(`createOnDemand="false"`, control). `Repro` checks the file system after the configuration starts and again after one
event per on-demand appender.

## Results

| Version | Case | Expected | Observed | Verdict |
|---|---|---|---|---|
| 2.26.0 | on-demand: parent dir before first event | absent | exists | FAIL |
| 2.26.0 | on-demand: file before first event | absent | absent | PASS |
| 2.26.0 | on-demand: file after first event | written | 21 bytes | PASS |
| 2.26.0 | on-demand direct-write: parent dir before first event | absent | exists | FAIL |
| 2.26.0 | control `createOnDemand=false`: file at startup | exists | exists | PASS |
| 2.x HEAD ea28f5a78b | on-demand: parent dir before first event | absent | absent | PASS |
| 2.x HEAD ea28f5a78b | on-demand: file before first event | absent | absent | PASS |
| 2.x HEAD ea28f5a78b | on-demand: file after first event | written | 21 bytes | PASS |
| 2.x HEAD ea28f5a78b | on-demand direct-write: parent dir before first event | absent | exists | FAIL |
| 2.x HEAD ea28f5a78b | control `createOnDemand=false`: file at startup | exists | exists | PASS |

2.26.1 matches 2.x HEAD on every row, so the fix shipped in 2.26.1.

Notes: the direct-write case still creates its directory at startup on 2.x HEAD. `DirectWriteRolloverStrategy`
scans for existing files through `AbstractRolloverStrategy.getEligibleFiles`, which calls `parent.mkdirs()`; the PR
did not touch that path. `RollingRandomAccessFile` has no `createOnDemand` and was not tested.

## Cases added on 2026-12-29: directory not writable, and the other file appenders

`Repro.java` and `log4j2.xml` also cover:

- `NOT_WRITABLE`: a `RollingFile` with `createOnDemand="true"` whose parent directory is read-only when Log4j starts.
  After startup the program makes it writable and logs one event.
- `PRECREATED`: the same, but the log directory itself exists before startup. Its parent is read-only.
- `FILE`, `ROLLING_RAF`, `RAF`, `MMAP`: `File`, `RollingRandomAccessFile`, `RandomAccessFile` and `MemoryMappedFile`
  with `createOnDemand="true"`. These print `INFO` lines, not a verdict.

```bash
cd log4j-pr-4072-repro
for v in 2.24.3 2.25.4 2.25.5 2.25.6 2.26.0 2.26.1; do ./run.sh $v; done
```

`RollingFile` with `createOnDemand="true"`:

| Version | Directory created at startup | Not writable at startup: appender created | Event after it became writable | Directory created before startup |
|---|---|---|---|---|
| 2.24.3 | yes (FAIL) | no (FAIL) | lost (FAIL) | appender created, event written (PASS) |
| 2.25.4 | yes (FAIL) | no (FAIL) | lost (FAIL) | appender created, event written (PASS) |
| 2.25.5 | no (PASS) | yes (PASS) | written (PASS) | appender created, event written (PASS) |
| 2.25.6 | no (PASS) | yes (PASS) | written (PASS) | appender created, event written (PASS) |
| 2.26.0 | yes (FAIL) | no (FAIL) | lost (FAIL) | appender created, event written (PASS) |
| 2.26.1 | no (PASS) | yes (PASS) | written (PASS) | appender created, event written (PASS) |

The other appenders with `createOnDemand="true"`, the same on all six versions:

| Appender | Directory at startup | File at startup | First event written |
|---|---|---|---|
| `File` | yes | no | yes |
| `RollingFile` with `DirectWriteRolloverStrategy` | yes | no | yes |
| `RollingRandomAccessFile` | yes | yes | yes |
| `RandomAccessFile` | yes | yes | yes |
| `MemoryMappedFile` | yes | yes | yes |

For the last three, `status.txt` has `ERROR <appender> contains an invalid element or attribute "createOnDemand"` on
every version.

On the failing versions `status.txt` has `Unable to create file`, `java.io.IOException: Could not create directory`
and `Unable to locate appender "NOT_WRITABLE" for logger config "notwritable"`.

The first table above still shows the 2.26.0 and 2.26.1 rows from the earlier run; `output/2.26.0` and `output/2.26.1`
were written again on 2026-12-29 with the new cases and the same verdicts for the old ones.

