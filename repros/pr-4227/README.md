# PR #4227 — Name direct write cron files after the rollover period they cover

**bug shown on 2.26.1, gone on the closed PR's head `6da4b6c4a9` and on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT)**
State: CLOSED unmerged on 2026-08-25, no merge commit. The author closed it "in favour of #4226, which now carries this change as well", at the reviewer's request to review both together.
The behaviour #4227 wanted **is on `origin/2.x`**, through #4226 (`d1f9355a55`, "Fix startup delay and direct write file naming in CronTriggeringPolicy", an ancestor of `origin/2.x`). Release that first carries it: **unreleased** (`git tag --contains d1f9355a55` is empty).
Review file: the maintainer's private review notes.
Linked issue: none on the PR, so no issue folder.

https://github.com/apache/logging-log4j2/pull/4227

Run 2026-12-04 (Friday), 09:59 IST, macOS, Java 17.0.14. Workout backfill: the reproduction only, no new review. Written by hand in the pack layout.
Later Cron naming work is not part of this folder: #4440 (merged), #4528 and #4530 (open), with `../pr-4440/`, `../issue-4527/`, `../issue-4529/`, `../issue-4483/` and `../pr-4484/`.

## Command

```bash
cd log4j-pr-4227-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-2x-4a6005db8f 2.x-4a6005db8f
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-pr-4227-6da4b6c4a9 pr-4227-head-6da4b6c4a9
```

`run.sh <version | jar dir> [label]`: one JVM, 90 s cap, about 12 s. Output: `output/<label>/<UTC stamp>/result.txt`, and the files the appenders wrote under `logs/`.

Jars, `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT each, built in the worktree with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true`, never installed:
- `target/head-jars-2x-4a6005db8f/` from `origin/2.x`
- `target/head-jars-pr-4227-6da4b6c4a9/` from `git fetch origin pull/4227/head` (still fetches; two commits on `04c93c1d33`, builds as it is)

## Scenario

`DirectWriteScenario.java`: five `RollingFile` appenders without `fileName` (direct write), each in its own folder and its own `LoggerContext`, one after the other.

| Case | Configuration | Expected file |
|---|---|---|
| yearly | `CronTriggeringPolicy schedule="0 0 0 1 1 ?"`, `yearly.log-%d{yyyyMMdd}` | `yearly.log-20260101`, the start of the period |
| weekly | the PR body's configuration: `schedule="0 0 0 ? * SUN" evaluateOnStartup="true"`, `error.log-%d{yyyyMMdd}` | `error.log-20261129`, last Sunday |
| size-only (control) | `SizeBasedTriggeringPolicy`, `size.log-%d{yyyyMMdd}-%i` | today, LOG4J2-3339 must not come back |
| time-based (control) | `TimeBasedTriggeringPolicy`, `time.log-%d{yyyyMMdd-HHmm}` | the current minute |
| tick | `schedule="0/2 * * * * ?"`, `tick.log-%d{HHmmss}`; the appender starts 1.25 s into a 2-second period and a line carrying its own time is written every 150 ms for 6.5 s, none within 200 ms of a tick | every file is named after the even second that starts the period of its lines; no line lost |

The expected dates are computed with `java.time`, not with `CronExpression`. The yearly and weekly cases cannot tell the versions apart on 1 January or on a Sunday; the tick case does not depend on the date.

## Results

| Case | 2.26.1 | `origin/2.x` `4a6005db8f` | PR head `6da4b6c4a9` |
|---|---|---|---|
| yearly | **FAIL** `yearly.log-20261204` (the start day) | PASS `yearly.log-20260101` | PASS `yearly.log-20260101` |
| weekly | **FAIL** `error.log-20261204` | PASS `error.log-20261129` | PASS `error.log-20261129` |
| size-only | PASS | PASS | PASS |
| time-based | PASS | PASS | PASS |
| tick, first file (started at :35.25, :45.25, :05.25) | **FAIL** `tick.log-095935`, period name `tick.log-095934` | PASS `tick.log-095944` | PASS `tick.log-100004` |
| tick, the three files after a Cron rollover | PASS | PASS | PASS |
| tick, lines found | 32 of 32 | 32 of 32 | 32 of 32 |

## Mechanism

`CronTriggeringPolicy.initialize` stores the period start in the pattern processor (`setCurrentFileTime(lastRegularRoll)`), but on 2.26.1 `DirectWriteRolloverStrategy.getCurrentFileName` overwrites it with `System.currentTimeMillis()` (the LOG4J2-3339 line), so the first file is named after the moment the appender started. The PR removes that line and passes `rollTime` instead of `lastRollDate` to `manager.rollover`. Both changes are in `origin/2.x` through #4226: `getCurrentFileName` no longer sets the time, and `CronTriggeringPolicy.rollover` calls `manager.rollover(cronExpression.getPrevFireTime(rollTime), rollTime)`.

## Notes

- The run agrees with the review file's reading: the two controls are unchanged, so removing the LOG4J2-3339 line does not rename size-only or time-based direct write files. The review file ran nothing; this is the first run.
- On 2.26.1 the files opened after a Cron rollover are already named after their period, because the name is taken from the clock at the first write after the roll; only the file opened at start is wrong.
- Not run: a restart on a later day inside one period (the "seven files in a week" of the PR body), which needs a clock the Cron policy does not let a test inject; the yearly and weekly cases show the name such a restart would get.
