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
