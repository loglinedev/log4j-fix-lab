# Issue #3648 — `RollingFile` with `.gz` archives: "lost log files under high load"

**Result of the runs: with the reporter's configuration the events that are missing are the archives beyond `max` (default `7`) of each one-second `%d` stamp. With `max="1000"` or `fileIndex="nomax"` no event is missing, on 2.24.3 and on 2.26.1.** A second, different loss was measured with `DirectWriteRolloverStrategy`, which the reporter's configuration does not use.

Issue: https://github.com/apache/logging-log4j2/issues/3648
Issue description: #3648 · last edited never
Reporter's test: https://github.com/dasvex/log4j-lost-files-on-gz at `06c258fbad`
Run on 2026-12-29, macOS 27.0.1, Darwin arm64 Apple M2, `openjdk version "21.0.13.1" 2026-11-17`.

## The reporter's input

- Version 2.24.3, JDK 21, Oracle Linux Server 8.4 and Windows 10 (the runs here are on macOS only)
- `log4j-core` and `log4j-slf4j-impl` 2.24.3, logging through SLF4J
- `src/main/resources/settings/reporter.xml` is the reporter's `log4j2.xml`, unchanged: `RollingFile`, `fileName="log/app.log"`, `filePattern="log/app.%d{MM-dd-yyyy-HH-mm-ss}.%i.log.gz"`, `SizeBasedTriggeringPolicy size="1 MB"` with `TimeBasedTriggeringPolicy interval="1"`, `DefaultRolloverStrategy` with only `tempCompressedFilePattern`
- The reporter's test logs `"{}  -  {}"` with a counter and a 16 KB string for 10 seconds, then counts the lines of every `.log` and `.gz` file under `log` in the same JVM, right after the last event
- The production configuration is not in the issue

## Layout

- `log4j-issue-3648-repro/src/main/java/Writer.java`: the reporter's loop as a `main` (same message, same string, SLF4J logger). It prints the number of events written and the reporter's in-process count
- `log4j-issue-3648-repro/src/main/java/Counter.java`: run in a second JVM after the writer has exited. It reads every `.log`, `.gz` and `.zip` file and reports which event numbers are in no file
- `log4j-issue-3648-repro/src/main/resources/settings/*.xml`: the reporter's configuration and one file per other setting. Each differs from the reporter's file only in what its row of the table names
- `log4j-issue-3648-repro/run.sh <version> [runs] [seconds] [setting ...]`: fetches the released jars (from `~/.m2/repository`, else Maven Central), checks each jar's SHA-1 against Maven Central, runs every setting
- `log4j-issue-3648-repro/inspect.sh <version> <setting> [seconds]` with `inspect.py`: one run whose directory is read before it is removed, to print the archives per `%d` stamp and the event ranges that are in no file
- `output/reach-<version>/`: `setup.txt` (date, JDK, jars, hashes), one `<setting>.txt` per setting with one line per run, `inspect.txt`

Written by hand: `oss run repro` scaffolds a scenario matrix against jars, and this case needs a writer JVM followed by a counter JVM.

## Real configuration, settings (2026-12-29)

No test hook, no sleep, no call into an internal class: a configuration file, the `RollingFile` appender and `Logger.info`.

```bash
cd log4j-issue-3648-repro
bash -n run.sh
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 1 10 reporter
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 5 10 reporter
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 5 3 no-temp max-1000 nomax nomax-delete-30d index-min level-9 no-compress zip size-only time-only direct direct-max-1000
~/apache/log4j-wt/mvn1 ./inspect.sh 2.26.1 reporter 3
~/apache/log4j-wt/mvn1 ./inspect.sh 2.26.1 direct 3
~/apache/log4j-wt/mvn1 ./inspect.sh 2.26.1 direct-max-1000 3
~/apache/log4j-wt/mvn1 ./run.sh 2.24.3 5 10 reporter
~/apache/log4j-wt/mvn1 ./run.sh 2.24.3 5 3 no-temp max-1000 nomax nomax-delete-30d index-min level-9 no-compress zip size-only time-only direct direct-max-1000
~/apache/log4j-wt/mvn1 ./inspect.sh 2.24.3 reporter 3
```

Every JVM runs with `-Xmx256m`. The reporter's setting writes for 10 seconds as in the reporter's test. Every other setting writes for 3 seconds.

Jars, each with a SHA-1 equal to the one Maven Central serves:

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-slf4j-impl-2.26.1.jar` | `1afc7b00db35d6bdc309b35cee01dd114b292c2d903975f2987da870b24cea6e` |
| `log4j-api-2.24.3.jar` | `5b4a0a0cd0e751ded431c162442bdbdd53328d1f8bb2bae5fc1bbeee0f66d80f` |
| `log4j-core-2.24.3.jar` | `7eb4084596ae25bd3c61698e48e8d0ab65a9260758884ed5cbb9c6e55c44a56a` |
| `log4j-slf4j-impl-2.24.3.jar` | `40dec251164d1576e000968cd02e56a1125f46b91fb694a06dfa168f1335da48` |
| `slf4j-api-1.7.36.jar` | `d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0` |

Each cell: runs with at least one event in no file after the writer JVM has exited, then the range of events in no file over the range of events written. Five runs a cell.

| Setting (difference from the reporter's file) | 2.24.3 (the reporter's version) | 2.26.1 |
|---|---|---|
| `reporter`: unchanged, `max` default `7` | 5 of 5 lose · 129,728 to 137,344 of 134,116 to 141,823 | 5 of 5 lose · 125,760 to 131,520 of 130,109 to 135,972 |
| `no-temp`: no `tempCompressedFilePattern` | 5 of 5 lose · 35,584 to 39,104 of 37,188 to 40,737 | 5 of 5 lose · 35,072 to 37,888 of 36,676 to 39,430 |
| `max-1000`: `max="1000"` | 0 of 5 lose · 0 of 40,068 to 41,440 | 0 of 5 lose · 0 of 38,468 to 39,865 |
| `nomax`: `fileIndex="nomax"` | 0 of 5 lose · 0 of 38,352 to 39,929 | 0 of 5 lose · 0 of 38,255 to 40,098 |
| `nomax-delete-30d`: `fileIndex="nomax"` and `Delete` with `IfFileName` and `IfLastModified age="P30D"` | 0 of 5 lose · 0 of 32,772 to 33,948 | 0 of 5 lose · 0 of 30,955 to 33,220 |
| `index-min`: `fileIndex="min"` | 5 of 5 lose · 33,344 to 38,592 of 34,948 to 40,215 | 5 of 5 lose · 29,440 to 37,568 of 31,096 to 38,787 |
| `level-9`: `compressionLevel="9"` | 5 of 5 lose · 33,344 to 37,248 of 35,002 to 38,865 | 5 of 5 lose · 35,136 to 36,928 of 36,827 to 38,189 |
| `no-compress`: `filePattern` ends in `.log`, no `tempCompressedFilePattern` | 5 of 5 lose · 65,408 to 74,240 of 66,645 to 75,929 | 5 of 5 lose · 58,368 to 85,824 of 60,084 to 87,481 |
| `zip`: `.log.zip` in both patterns | 5 of 5 lose · 23,040 to 33,472 of 24,260 to 35,091 | 5 of 5 lose · 34,432 to 35,776 of 36,076 to 37,380 |
| `size-only`: no `TimeBasedTriggeringPolicy` | 5 of 5 lose · 26,752 to 36,672 of 28,126 to 38,480 | 5 of 5 lose · 37,760 to 38,720 of 39,553 to 40,321 |
| `time-only`: no `SizeBasedTriggeringPolicy` | 0 of 5 lose · 0 of 46,828 to 75,104 | 0 of 5 lose · 0 of 77,926 to 87,623 |
| `direct`: no `fileName`, `DirectWriteRolloverStrategy` | 5 of 5 lose · 1 to 2 of 38,276 to 41,078 | 5 of 5 lose · 2 to 66 of 39,491 to 43,336 |
| `direct-max-1000`: no `fileName`, `DirectWriteRolloverStrategy maxFiles="1000"` | 5 of 5 lose · 1 to 65 of 39,255 to 40,643 | 5 of 5 lose · 1 to 3 of 40,006 to 43,167 |
| `.bz2`, `.deflate`, `.pack200`, `.xz`, `.zst` | not run: these need `commons-compress`, which the reporter's `pom.xml` does not have | not run: same reason |
| `OnStartupTriggeringPolicy`, `CronTriggeringPolicy` | not run: the reporter's configuration has neither | not run: same reason |
| `RollingRandomAccessFile` | not run: the reporter's configuration uses `RollingFile` | not run: same reason |

No file was unreadable and no event was duplicated in any run.

## What the kept runs show

`output/reach-<version>/inspect.txt`, one 3-second run each:

- `reporter`, 2.26.1 and 2.24.3: exactly 7 archives for each one-second `%d` stamp. The events in no file are one range per stamp, the ones written before the 7 archives that are left. The manual says of `max` (default `7`): "If that fails, it removes the oldest log file and rotates the remaining ones to make place for a new log archive."
- `direct` and `direct-max-1000`, 2.26.1: 58 to 234 archives per stamp, so `maxFiles` did not remove any. The events in no file are one event, or one file of 64 events, at a point where the stamp changes. The cause was not looked into.

## The reporter's in-process count

The reporter's test counts in the same JVM right after the last event, while archives are still being compressed. `Writer` repeats that count:

- `reporter`: the count stopped on `NoSuchFileException` (a `.log` or `.gz.tmp` file that was renamed during the walk) in 5 of 5 runs on 2.24.3 and 5 of 5 on 2.26.1
- `max-1000` and `nomax`, where no event is missing after exit: the count stopped on `NoSuchFileException` in 2 of 10 runs on 2.24.3 and 4 of 10 on 2.26.1, and came out 64 lower than the number written in 3 of 10 runs on 2.24.3 and 2 of 10 on 2.26.1 (for example 39,596 against 39,660)

So the reporter's test can also fail on a run in which every event is on disk once the JVM has exited.

## Workaround, run on 2.26.1

- `<DefaultRolloverStrategy max="1000" …>`: 0 of 5 lose. `max` has to be at least the number of archives one `%d` stamp can receive. These runs left 599 to 628 archives
- `<DefaultRolloverStrategy fileIndex="nomax" …>`: 0 of 5 lose
- `fileIndex="nomax"` with a `Delete` action on `IfLastModified age="P30D"`: 0 of 5 lose

## Not covered

- Oracle Linux and Windows 10, the reporter's systems
- A slow disk or a slow CPU, which the reporter names as the likely condition
- The reporter's production configuration, which is not in the issue
- There is no fix to run: no pull request is linked to the issue
