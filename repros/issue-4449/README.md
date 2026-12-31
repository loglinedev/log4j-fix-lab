# Issue #4449 — `evaluateOnStartup="true"` saves logs under wrong file names after missing scheduled roll

**Verdict: reproduced on 2.26.1 with the reporter's own configuration and steps: all 189 lines written before the outage are lost. Fixed at the head of PR #4450 (`1667769168`, closed unmerged) for these steps, and on `origin/2.x` `4a6005db8f`, which got the same line through #4440 (`7c6ee26686`). The PR head alone still loses lines in a neighbouring case (stale file created by a scheduled roll); see `../pr-4450/README.md`, scenario E2.**

https://github.com/apache/logging-log4j2/issues/4449 · run 2026-12-04 (IST) · PR workout in `../pr-4450/`

## The reporter's steps

The issue gives a properties fragment and wall-clock steps. `log4j-issue-4449-repro` uses them as written:

```properties
appender.log_file.filePattern = ${sys:logdir}/logFile.log.%d{yyyy-MM-dd-HH-mm}
appender.log_file.policies.cron.schedule = 0 * * * * ?
appender.log_file.policies.cron.evaluateOnStartup = true
```

(`src/main/resources/cron.properties` adds only what a complete file needs: the appender type, `fileName`, a `%m%n` layout and the root logger.)

1. No `logFile.log`. Run A starts 26 s into a minute `M` (the issue: 12:48:26), logs a line every 100 ms for 20 s and stops before `M+1`.
2. The process is down over the fires at `M+1` and `M+2`.
3. Run B starts 49 s into `M+2` (the issue: 12:50:49), logs for 25 s, across the fire at `M+3`.
4. `Repro check` counts the unique lines found in `logFile.log*` against the lines logged, and says which file holds run A's lines.

Each JVM waits for its second of the minute before it initialises Log4j (bounded: three periods), so one run takes about four minutes. The minimal case, the same steps on a 4-second schedule, is `../pr-4450/log4j-pr-4450-repro` (E1).

## Commands

```bash
cd log4j-issue-4449-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head-1667769168 $PWD/target/jars/head-1667769168
~/apache/log4j-wt/mvn1 ./run.sh 2x-4a6005db8f   $PWD/target/jars/2x-4a6005db8f
```

`run.sh <version | label> [jar dir]` pairs `log4j-api` with the `log4j-core` of the same build. The jars under `target/jars/` are copies of the ones in `../pr-4450/log4j-pr-4450-repro/target/jars/`; that README says how each was built.

## Results

| Build | Lines logged (A + B) | Lost | Where run A's 189 lines are |
|---|---:|---:|---|
| 2.26.1 (Maven Central) | 426 | **189** | in no file: `logFile.log.2026-12-04-13-01` holds only run B's 103 lines |
| PR head `1667769168` | 425 | 0 | `logFile.log.2026-12-04-13-02`, the file's own minute |
| `origin/2.x` `4a6005db8f` | 426 | 0 | `logFile.log.2026-12-04-13-05`, the file's own minute |

Outputs: `output/<label>/result.txt`, and `A.txt`, `B.txt`, `after-A.txt`, `check.txt` in the stamp folder beside it.

## Mechanism

On 2.26.1 the startup branch of `CronTriggeringPolicy.initialize` calls the private `rollover()`, which names the archive after the current minute (`M+2`). The fire at `M+3` archives the new file under the same name `M+2` and replaces it. With `manager.rollover(lastRollForFile, lastRegularRoll)` the stale file is archived under `M`.

Issue description: #4449 · last edited never

## Real configuration, settings (2026-12-29)

Reach check through the real entry point: a configuration file, the `RollingFile` or `RollingRandomAccessFile` appender, `Logger.info`, two JVMs one after the other. No test hook and no call into an internal class. `reach.sh` waits for the wall clock as the issue's steps do: JVM A starts at second 26 of a minute `M` and logs for 20 s, the fires at `M+1` and `M+2` pass with no JVM, JVM B starts at second 49 of `M+2` and logs for 25 s, across the fire at `M+3`. The schedule is the reporter's `0 * * * * ?`. Lost = lines logged minus unique lines found in all files of the setting's folder (`.gz` archives read through `gzip -dc`).

```bash
cd log4j-issue-4449-repro
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 reporter.properties reporter-config-short-pass 1 2>&1 | head -c 20000
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 settings.xml settings 5 2>&1 | head -c 20000
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 reporter.properties reporter-config 5 2>&1 | head -c 20000
```

New beside the first repro: `reach.sh`, `src/main/java/Reach.java`, `config/reporter.properties` (the reporter's three lines plus the appender type, `fileName`, a layout and the root logger), `config/settings.xml` (eight appenders, one per setting, in one JVM). Written by hand in the layout of `../issue-4439/`.

Jars from `~/.m2/repository` (`shasum -a 256`). The SHA-1 of both equals the `.sha1` file Maven Central serves. JDK: OpenJDK 17.0.14, macOS 27.0.1 arm64, `-Xmx256m`.

- `log4j-api-2.26.1.jar` `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822`
- `log4j-core-2.26.1.jar` `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb`

Each cell: runs that lost lines, then lines lost of lines logged, then where JVM A's lines are.

| Setting | 2.26.1 |
|---|---|
| `reporter.properties`: the reporter's configuration alone | 5 of 5 lose · 77 to 78 of 174 to 175 · in no file (short pass before the loop: 1 of 1 loses, 77 of 174) |
| `cron-startup`: the reporter's setting in XML (`fileName`, `filePattern` `logFile.log.%d{yyyy-MM-dd-HH-mm}`, `CronTriggeringPolicy evaluateOnStartup="true"`) | 5 of 5 lose · 77 of 173 to 174 · in no file |
| `cron-startup-raf`: the same on `RollingRandomAccessFile` | 5 of 5 lose · 77 of 173 to 174 · in no file |
| `cron-startup-gz`: the same with `.gz` at the end of `filePattern` | 5 of 5 lose · 77 of 173 to 174 · in no file |
| `cron-default`: `evaluateOnStartup` left at its default `false` | 0 of 5 lose · in the archive named `M+2`, together with JVM B's lines up to the fire at `M+3` |
| `cron-startup-index`: the reporter's setting with `.%i` added to `filePattern` | 0 of 5 lose · in `logFile.log.<M+2>.1`, JVM B's lines up to the fire in `.<M+2>.2` |
| `cron-startup-direct`: the reporter's setting without `fileName` (`DirectWriteRolloverStrategy`) | 0 of 5 lose · in the file named `M` |
| `time-based`: `TimeBasedTriggeringPolicy` in place of the cron policy | 0 of 5 lose · in the archive named `M` |
| `startup-time-index`: `Policies` with `OnStartupTriggeringPolicy` and `TimeBasedTriggeringPolicy`, `.%i` in `filePattern` | 0 of 5 lose · in `logFile.log.<M>.1` |

The "where" column is read from run 1 of each label (`output/reach-2.26.1/<label>/result.txt`). The lost counts are from all runs.

Not run:

- First release with the fix: not run: no release contains `7c6ee26686`. No tag contains it, and Maven Central lists 2.26.1 as the newest 2.x.
- Jars built from `2.x` or `2.26.x`: not run: no Maven build was made for this check. The table above this section holds the run of 2026-12-04 on jars built from `origin/2.x` `4a6005db8f`: 0 lost, one run.
- `SizeBasedTriggeringPolicy`, `Delete` and other rollover actions, `DefaultRolloverStrategy` attributes: not run: the reporter's configuration has none of them.
- Ubuntu 22 and OpenJDK 17.0.20.1 (the reporter's): not run: this machine is macOS with OpenJDK 17.0.14.
- A schedule other than `0 * * * * ?`, and an outage of other than two fires: not run.

Status logger, `output/reach-2.26.1/settings/run-1/status-R1B.txt`, appender `cron-startup`: `LastRollForFile …23:46:00, LastRegularRole …23:48:00`, a rename of `logFile.log` to `logFile.log.2026-12-29-23-48` at 23:48:49 on the `main` thread, and a rename of `logFile.log` to the same name at 23:49:00 on the scheduler thread.
