# PR #4450 — workout

https://github.com/apache/logging-log4j2/pull/4450 — *Fix CronTriggeringPolicy with evaluateOnStartup archiving under the wrong period* (issue #4449, repro with the reporter's one-minute schedule in `../issue-4449/`)

**Status: run 2026-12-04 (IST) on 2.26.1, the PR base `fa95dbb532`, the closed PR head `1667769168`, and `origin/2.x` `4a6005db8f` (which has the same line through #4440, `7c6ee26686`).**

**Result: the PR's line fixes the reporter's case (E1: 8 lines lost on 2.26.1 and on the base, 0 on the head). On its own it makes the common case worse (E2: 15 lines lost on the base, 25 on the head). `origin/2.x` loses nothing in either: #4440 carries this line plus `getPrevFireTime(new Date(fileTime + 1))`.**

Written by hand in the layout of `../pr-4484/` (same author's Cron series): two JVM runs per scenario are needed, which `oss run --pack … repro` does not build.

## Run

```bash
cd log4j-pr-4450-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1                                         # release, from Maven Central
~/apache/log4j-wt/mvn1 ./run.sh head-1667769168 $PWD/target/jars/head-1667769168   # any local build: a folder with one log4j-api and one log4j-core jar
EVAL=false ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1-evaluateOnStartup-false       # alternative: the attribute off
CONF=timebased.xml ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1-timebased             # alternative: TimeBasedTriggeringPolicy
```

`run.sh <label> [jar dir]` pairs `log4j-api` with the `log4j-core` of the same build and writes `output/<label>/result.txt` plus one stamp folder per run. About 45 s per label. No folder is ever deleted.

## Scenarios

`RollingFile`, `CronTriggeringPolicy schedule="0/4 * * * * ?" evaluateOnStartup="true"`, pattern `app-%d{yyyy-MM-dd-HH-mm-ss}.log`, one line `run=<A|B> seq=<n> t=<ms>` every 100 ms. The policy has no clock to inject, so the 4-second tick is real; each JVM waits (bounded, 3 periods) until it is 1.2 to 1.6 s into a period before it initialises Log4j, so a start never races a fire and the file's creation second is inside the period.

| | Run A | Outage | Run B |
|---|---|---|---|
| **E1**, the issue's steps | no file; starts mid-period `P`, logs 1 s, stops before the fire at `P+4` | the fires at `P+4` and `P+8` are missed | starts at `P+9.2`, logs 9 s across the fires at `P+12` and `P+16` |
| **E2**, the file was made by a scheduled roll | no file; starts mid-period `P`, logs 4.3 s across the fire at `P+4`, which archives period `P` and creates a new `app.log` at `P+4` | the fires at `P+8` and `P+12` are missed | starts at `P+13.2`, logs 9 s across the fires at `P+16` and `P+20` |

Oracle (`Repro check`): unique lines found in all files against lines logged (`lost`), and which archive holds run A's lines, with `name − period of run A's file` in seconds.

## Results

| Build | E1 lost | E1: run A's lines | E2 lost | E2: run A's lines |
|---|---:|---|---:|---|
| 2.26.1 | **8** of 89 | in no file | **14** of 120 | first part only, `+0s` |
| PR base `fa95dbb532` (2.x on 2026-10-30) | **8** of 90 | in no file | **15** of 124 | first part only, `+0s` |
| **closed PR head `1667769168`** | 0 of 93 | archive `+0s` (own period) | **25** of 124 | second part only, in the archive named `+0s` |
| `origin/2.x` `4a6005db8f` (#4440) | 0 of 93 | archive `+0s` | 0 of 124 | `+0s` and `+4s`, each part under its own period |
| `origin/2.x` class with the second argument of the startup `rollover` replaced by `lastRollForFile` | 0 of 90 | archive `+0s` | 0 of 120 | `+0s` and `+4s` |
| 2.26.1, `evaluateOnStartup="false"` | 0 of 93 | archive `+8s`, mixed with run B's lines | 0 of 125 | `+0s`, and `+12s` mixed with run B's lines |
| 2.26.1, `TimeBasedTriggeringPolicy interval="4" modulate="true"` | 0 of 92 | own archive | 0 of 123 | two own archives |

Raw: `output/<label>/result.txt`; per-file rows in `output/<label>/<stamp>/E?-check.txt`.

## Mechanism

- 2.26.1 and the base: the startup branch of `CronTriggeringPolicy.initialize` calls the private `rollover()`. No fire has happened, so it names the archive after `getPrevFireTime(now)`, the current period. The next scheduled fire archives under the same name and replaces it: run A's lines are gone.
- Closed head: `manager.rollover(lastRollForFile, lastRegularRoll)` names the archive after the file's period. In E1 that is right. In E2 the file was created by the scheduled roll at `P+4`; its time is rounded to the second (#3872) and `getPrevFireTime` is strict, so `lastRollForFile` is `P`, the period before. The startup roll renames the `P+4` file onto the archive of `P` that the scheduled roll wrote: the 25 lines of period `P` are replaced.
- `origin/2.x`: #4440 has the same call and `getPrevFireTime(new Date(fileTime + 1))`, so the `P+4` file maps to `P+4`.

## How the jars were built

From the review worktree `~/apache/log4j-wt/pr4450` (removed after the review), never from `~/.m2`; kept in `log4j-pr-4450-repro/target/jars/<label>/`.

- `head-1667769168`: the worktree as checked out, `./mvnw -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.appender.rolling.CronTriggeringPolicyTest …`.
- `base-fa95dbb532`: `git show fa95dbb532:<CronTriggeringPolicy.java> > <same path>`, same build.
- `2x-4a6005db8f`: copied from `../pr-4484/log4j-pr-4484-repro/target/jars/2x-4a6005db8f` (built 2026-12-04 from `origin/2.x`).
- `2x-second-arg-mutated`: the closed head's tree with `CronTriggeringPolicy.java` from `origin/2.x` and `manager.rollover(lastRollForFile, lastRollForFile)`. It is not a full `origin/2.x` build; only the policy class is from there.

Nothing here is committed or pushed. Nothing was installed into `~/.m2`.
