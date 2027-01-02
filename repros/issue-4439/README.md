# Issue #4439 — `CronTriggeringPolicy` with `evaluateOnStartup="true"` can overwrite logs

**Verdict: reproduced on 2.26.1 with a real `RollingFile` configuration.** With `fileName`, a `%d` minute `filePattern` and `CronTriggeringPolicy evaluateOnStartup="true"`, both of the reporter's scenarios lost lines in 5 of 5 runs. Five other documented settings lost none in 5 of 5 runs.

Issue: https://github.com/apache/logging-log4j2/issues/4439 (closed 2026-11-17) · Fix: https://github.com/apache/logging-log4j2/pull/4440, merged to `2.x` as `7c6ee26686`, in no release on 2026-12-29
Issue description: #4439 · last edited 2026-11-13T09:28:19Z
Run on 2026-12-29, macOS 27.0.1, arm64, `openjdk version "17.0.14" 2025-01-21`. The reporter ran Ubuntu 22 and OpenJDK 17.0.20.1, which were not used here.
Earlier runs of the fix on PR-head jars: `../pr-4440/`.

## Layout

Written by hand in the layout of `../pr-4440/`. `oss run --pack` was not tried.

- `log4j-issue-4439-repro/src/main/java/Repro.java`: logs `run=<id> seq=<n>` every 250 ms through `LogManager.getLogger`, then `LogManager.shutdown()`. `log4j-api` and `log4j-core` only
- `log4j-issue-4439-repro/config/reporter.properties`: the reporter's three lines unchanged, plus what a configuration needs to load (appender type and name, `fileName`, layout, the `Policies` wrapper, root logger). The file is `artemis.log` under the run folder, not `/var/log`
- `log4j-issue-4439-repro/config/settings.xml`: six `RollingFile` appenders on the root logger, one per setting, each in its own folder
- `log4j-issue-4439-repro/run.sh <version> <config> <label> [runs]`: resolves the released jars from `~/.m2/repository` with Maven offline, records their hashes, runs the two scenarios `runs` times, counts lines
- `output/reach-2.26.1/<label>/`: `jars.txt`, `result.txt`, and per run and scenario `timeline.txt`, `expected.txt`, `status-<run>.txt` (the status logger lines for file time, `LastRollForFile`, renames and the next fire)

## The reporter's steps

Schedule `0 * * * * ?`, as in the issue. No test hook, no call into an internal class. The script only waits for a clock second before it starts a JVM.

- **S1, restart in the same minute:** JVM A from :50 for 20 s, so the scheduled roll at :00 happens. JVM B starts 3 s after A stops and runs 55 s, across the next :00.
- **S2, two fires missed:** JVM A from :26 for 20 s on a new file, stopped before :00. Down across two fires. JVM B from :49 two minutes later for 25 s, across the next :00. These are the reporter's times (12:48:26, 12:50:49, 12:51:00).

A line is lost when it was logged and is in no file of that appender's folder after both JVMs have exited.

## Real configuration, settings (2026-12-29)

```bash
cd log4j-issue-4439-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 reporter.properties reporter-config-short-pass 1 2>&1 | head -c 20000
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 settings.xml settings 5 2>&1 | head -c 20000
```

Jars (`shasum -a 256`), SHA-1 of both equal to the `.sha1` Maven Central serves:

- `log4j-api-2.26.1.jar` `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822`
- `log4j-core-2.26.1.jar` `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb`

Each cell: runs that lost lines, then lines lost of lines logged.

| Setting | S1 on 2.26.1 | S2 on 2.26.1 |
|---|---|---|
| `reporter.properties`: the reporter's configuration alone | 1 of 1 loses · 39 of 290 | 1 of 1 loses · 77 of 174 |
| `cron-startup`: `fileName`, `filePattern` `app.log.%d{yyyy-MM-dd-HH-mm}`, `CronTriggeringPolicy evaluateOnStartup="true"` (the reporter's setting) | 5 of 5 lose · 39 to 40 of 290 | 5 of 5 lose · 77 of 173 |
| `cron-default`: the same with `evaluateOnStartup` left at its default `false` | 0 of 5 lose | 0 of 5 lose |
| `cron-startup-index`: the reporter's setting with `.%i` added to `filePattern` | 0 of 5 lose | 0 of 5 lose |
| `cron-startup-direct`: the reporter's setting without `fileName` (`DirectWriteRolloverStrategy`) | 0 of 5 lose | 0 of 5 lose |
| `time-based`: `TimeBasedTriggeringPolicy` in place of the cron policy | 0 of 5 lose | 0 of 5 lose |
| `startup-time-index`: `Policies` with `OnStartupTriggeringPolicy` and `TimeBasedTriggeringPolicy`, `filePattern` with `.%i` | 0 of 5 lose | 0 of 5 lose |

Not run:

- First release with the fix: not run: no release contains `7c6ee26686`. No tag contains it, and Maven Central lists 2.26.1 as the newest 2.x.
- Jars built from `2.x` or `2.26.x`: not run: no Maven build was made for this check. `../pr-4440/output/pr-head-0b5cd23786/result.txt` holds the run of 2026-11-17 on the PR head: 0 lost in its two scenarios, one run each.
- `RollingRandomAccessFile`, `SizeBasedTriggeringPolicy`, compression, `Delete` actions: not run: the reporter's configuration has none of them.
- Ubuntu 22 and OpenJDK 17.0.20.1: not run: this machine is macOS with OpenJDK 17.0.14.
- A schedule other than `0 * * * * ?`: not run.

## What the files show (run 1 of `settings`, `output/reach-2.26.1/settings/result.txt`)

- `cron-startup`, S1: the lines JVM A wrote after the :00 roll (39) are in no file. Left are the archive of the minute before, an archive of the restart minute that starts with JVM B's first line, and `app.log`.
- `cron-startup`, S2: all 77 lines of JVM A are in no file. The one archive carries the restart minute and starts with JVM B's first line.
- `cron-default`: nothing lost. In S2 the lines of JVM A (23:23) and of JVM B up to the next fire are together in the archive named 23:25.
- `cron-startup-index`: nothing lost. The startup roll and the scheduled roll of the same minute are `.1` and `.2`.
- `cron-startup-direct`: nothing lost. In S2 the lines of JVM A stay in the file named after their own minute.
- `time-based` and `startup-time-index`: nothing lost. In S2 the lines of JVM A are archived under their own minute.

## Mechanism

Status logger lines from `output/reach-2.26.1/reporter-config-short-pass/run-1/`:

- S1, JVM B: `LastRollForFile …23:19:00, LastRegularRole …23:20:00`, then a rename of `artemis.log` to `artemis.log.2026-12-29-23-20` at startup, and the same rename to the same name by the scheduled thread at 23:21:00.
- S2, JVM B: `LastRollForFile …23:19:00, LastRegularRole …23:21:00`, then a rename to `artemis.log.2026-12-29-23-21` at startup, and the same rename to the same name at 23:22:00.

The second rename replaces the archive the first one made.
