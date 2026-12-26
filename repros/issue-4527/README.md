# Issue #4527 — reproduction

**reproduced on 2.26.1, on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT, built in the review worktree) and on 3.0.0-beta3: 3 of 3 runs each**
**real issue: yes — `log4j-bug`**
**PR #4528 (`521b23054a`) applied to `origin/2.x`: gone, 3 of 3. The three open PRs together (#4528 + #4530 + #4484 rebased): gone, 3 of 3.**

https://github.com/apache/logging-log4j2/issues/4527 — *`CronTriggeringPolicy` with `SizeBasedTriggeringPolicy` names size-based archives after the previous period* (GChuf, 2026-11-25). PR: #4528. Same cause, direct write only: #2492 (2024).

Run 2026-12-04 (IST). Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4527` stopped with `scenario source not found` (oss 4.10.6).
The review: the maintainer's private review notes. The item is held on the reviewer's comment of 2026-11-26; this folder only says whether the report is real.

## The report, unchanged

```xml
<RollingFile name="File" fileName="logs/app.log" filePattern="logs/app-%d{yyyy-MM-dd}-%i.log">
  <PatternLayout pattern="%m%n"/>
  <Policies>
    <CronTriggeringPolicy schedule="0 0 0 * * ?"/>
    <SizeBasedTriggeringPolicy size="10 MB"/>
  </Policies>
  <DefaultRolloverStrategy max="2"/>
</RollingFile>
```

```
expected: {app-2026-11-13-1.log=yesterday, app-2026-11-14-1.log=today}
but was:  {app-2026-11-13-1.log=yesterday, app-2026-11-13-2.log=today}
```

> With the real scheduler, `schedule="* * * * * ?"` and `filePattern="app-%d{yyyyMMdd-HHmmss}-%i.log"`, data written after the rollover at 09:39:27 was archived as `app-20261114-093926-1.log`.

The reporter's reproduction is `CronAndSizeRolloverFileNameTest` in PR #4528; it calls `manager.rollover(prevFire, fire)` directly and then forces size rollovers.

## Run

```bash
~/apache/log4j-wt/mvn1 log4j-issue-4527-repro/run.sh 2.26.1 3                                   # a release from Maven Central, 3 passes
~/apache/log4j-wt/mvn1 log4j-issue-4527-repro/run.sh 3.0.0-beta3 3
~/apache/log4j-wt/mvn1 log4j-issue-4527-repro/run.sh head target/jars/2x-4a6005db8f 2x-4a6005db8f 3   # a local build: a folder with one log4j-api and one log4j-core jar
SCEN="E" ~/apache/log4j-wt/mvn1 log4j-issue-4527-repro/run.sh 2.26.1 3                          # chosen scenarios only
```

`run.sh` pairs `log4j-api` with the `log4j-core` of the same build (for a release Maven resolves the pair; 3.0.0-beta3 runs on `log4j-api` 2.24.1, which is what its POM asks for).
Each scenario is its own JVM with a 60 s cap and its own folder `output/<label>/<UTC stamp>/<scenario>/logs`; the `SIG` lines are appended to `output/<label>/result.txt`.
One pass of the default set takes about 35 s.

## Scenarios

Time: the Cron policy has no clock to inject, so the tick is real. Everything uses the reporter's `schedule="* * * * * ?"` and `app-%d{yyyyMMdd-HHmmss}-%i.log`, 5 periods, start aligned to 20–100 ms after a tick, 100-byte lines that begin with their own timestamp.

| | What |
|---|---|
| T1, T2 | the reporter's two test bodies as a `main` (`Issue4527DirectCall`, in the `rolling` package because `RollingFileManager.write` is protected): daily Cron + size `1`, `manager.rollover(prevFire, fire)`, then size rollovers. T1 `DefaultRolloverStrategy max="2"`, T2 direct write. 2.x jars only |
| R | the reporter's real-scheduler sentence: `fileName` + Cron + size 1500 B, `max="40"`, a line every 25 ms |
| D40 | `fileName` + Cron + size 700 B, `max="40"`; per period 8 lines at +350 ms, 8 at +550 ms, 1 at +750 ms, 1 at +900 ms: two size rollovers and one Cron rollover per period |
| D3 | D40 with `max="3"`: three archives per period, so a correctly named run deletes nothing |
| W | direct write (no `fileName`), Cron + size 700 B, a line every 25 ms |
| WZ | W with `.log.gz` |
| E | D40 with `evaluateOnStartup="true"` and an `app.log` of 3 lines, 5 periods old |
| O1, O2 | a sweep lead, not the report: D40 with `OnStartupTriggeringPolicy` after (O1) or before (O2) the Cron policy, same old `app.log` |

Oracle per archive: the `%d` value in its name minus the Cron period most of its lines were written in, in seconds. `0` is what the manual describes: "`%d{...}` formats the date of the **previous** rollover" (https://logging.apache.org/log4j/2.x/manual/appenders/rolling-file.html#conversion-patterns), and Cron + size with `%i` is a documented combination (`#SizeBasedTriggeringPolicy`).
`lost` = lines written − lines found in all files. `maxFileBytes` against `limit` shows whether the size policy still works.

## Results

3 of 3 passes identical unless a range is shown.

| Scenario | 2.26.1 | `origin/2.x` `4a6005db8f` | `2.x` + PR #4528 | `2.x` + #4528 + #4530 + #4484 | 3.0.0-beta3 |
|---|---|---|---|---|---|
| T1 | names differ, "yesterday" deleted | names differ, "yesterday" deleted | as expected | as expected | not run (2.x API) |
| T2 | 4 of 4 files | **2 of 4 files** | 4 of 4 | 4 of 4 | not run (2.x API) |
| R | 5 of 10 named −1 s | 4 of 10 named −1 s | 0 of 10 | 0 of 10 | 5 of 10 named −1 s |
| D40 | 10 of 15 named −1 s | 8 of 15 named −1 s | 0 of 15 | 0 of 15 | 10 of 15 named −1 s |
| D3 | 10 of 15 named −1 s, lost 0 | 8 of 13 named −1 s, **lost 16 of 90** | 0 of 15, lost 0 | 0 of 15, lost 0 | 10 of 15 named −1 s, lost 0 |
| W | largest file 3100 B, limit 700 B | largest 3100–3200 B | largest 800 B, 21 files | largest 800 B (one pass: 1 of 22 files holds one boundary line) | largest 3100 B |
| WZ | **lost 112–118 of 158–162** | **lost 93–102 of 159–162** | lost 0 | lost 0 | **lost 112–114 of 157–159** |
| E | `[-1, 0, 4]`, 11 of 16 wrong | `[-5, -1, 0]`, 10 of 16 wrong | `[0]` | `[0]` | `[-1, 0, 4]`, 11 of 16 wrong |
| O1 (Cron, then OnStartup) | old file +4 s (1 pass) | old file **+5 s** (2 of 2) | old file still +5 s (1 pass) | not run | not run |
| O2 (OnStartup, then Cron) | old file 0 s | old file 0 s | 0 of 16 | not run | not run |

Expected name against actual name, D3 on `origin/2.x` (`output/2x-4a6005db8f/20261204T010145Z/D3.txt`):

| # | made by | lines | first line | expected name | actual name | actual − expected |
|---|---|---|---|---|---|---|
| 1 | cron | 2 | 06:32:00.751 | `app-20261204-063200-<i>.log` | `app-20261204-063200-1.log` | 0 s |
| 2 | size | 8 | 06:32:01.353 | `app-20261204-063201-<i>.log` | `app-20261204-063200-2.log` | −1 s |
| 3 | size | 8 | 06:32:01.550 | `app-20261204-063201-<i>.log` | `app-20261204-063200-3.log` | −1 s |
| 4 | cron | 2 | 06:32:01.751 | `app-20261204-063201-<i>.log` | `app-20261204-063201-1.log` | 0 s |
| 5 | size | 8 | 06:32:02.352 | `app-20261204-063202-<i>.log` | `app-20261204-063201-2.log` | −1 s |
| 6 | size | 8 | 06:32:02.550 | `app-20261204-063202-<i>.log` | `app-20261204-063201-3.log` | −1 s |

The two size archives of the first period (16 lines) are missing from that listing: `max="3"` deleted them when the second period's size archives took the same `%d` value.
The full table of every pass is in `output/<label>/<stamp>/<scenario>.txt`.

Read it like this:

- Wrong date: every size-based archive after the first Cron rollover is one period back, in every version. The Cron archives are right.
- `DefaultRolloverStrategy`: in steady state a wrongly named run has as many archives per `%d` value as a right one, so `max` deletes nothing extra. The loss is at the hand-over on `2.x`, once per start: the first period is named right (#4226), the next one period back, and the first period's `%d` value overflows (D3, 16 lines). 2.26.1 and 3.0.0-beta3 name the first period one back as well, so D3 loses nothing there.
- Direct write: after the first Cron rollover one file per period, far over the limit (W); with `.gz` 58–74 % of the lines are lost (WZ). This is #2492.
- T2 passes on 2.26.1 while W fails there: 2.26.1 stamps the wall clock into the direct-write name, so a test that passes "tomorrow" by hand does not see it.
- O1 is a sibling no open PR covers: Cron listed before `OnStartupTriggeringPolicy` archives the old file under the current period.

## Mechanism

`RollingFileManager.rollover(Date, Date)` (`RollingFileManager.java:589-594` on `4a6005db8f`) sets `prevFileTime` to the start of the period being archived and rolls.
The strategies name archives and search indexes from `prevFileTime`.
A size rollover calls `PatternProcessor.updateTime()` (`:234-239`), which moves `prevFileTime` only for a non-time-based processor or one with `nextFileTime` set; Cron marks the processor time-based and never sets `nextFileTime`.
So every later size rollover uses the ended period until the next fire. PR #4528 adds one line after the roll: `setPrevFileTime(prevRollTime.getTime())`.

## The reporter's test in the clone

Run in `~/apache/log4j-wt/issue4527` (`origin/2.x` `4a6005db8f`), files restored afterwards:

- `CronAndSizeRolloverFileNameTest` without the fix: `Tests run: 2, Failures: 2` in each of the 4 surefire executions.
- With #4528's line: 131 tests in 17 rolling classes, 0 failures, 4 executions.
- With all three PRs, spotless on: 132 tests, 0 failures, 4 executions.

## How the jars were built

All in the review worktree `~/apache/log4j-wt/issue4527` (removed after the review), never from `~/.m2`, nothing installed:

```bash
~/apache/log4j-wt/mvn1 ./mvnw -o -q -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dbnd.baseline.skip=true
cp log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar <repro>/target/jars/<label>/
```

- `2x-4a6005db8f`: the worktree as checked out.
- `2x-4a6005db8f+pr4528`: `gh pr diff 4528` applied with `git apply`; the jar is from the test run above. `RollingFileManager.java` is kept beside the jars.
- `2x-4a6005db8f+pr4528+pr4530+pr4484`: both PR diffs applied, then `lastRollDate` and its three writes removed; `consolidated-main.diff` beside the jars is the whole main-code change.

## Notes

- `output/<label>/result-short-pass.txt` holds the first short passes; on 2.26.1 the very first one still used an earlier D-scenario shape (one size rollover per period, `max="2"`), which cannot lose anything and was replaced by D3.
- Nothing here is committed or pushed.
