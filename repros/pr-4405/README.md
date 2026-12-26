# PR #4405 — Fix intermittent failures in `CronExpressionTest`

**bug shown on 2.26.1, gone on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT)**
State: MERGED into `2.x` on 2026-10-18, merge commit `fcaa90b5bc40c49edd1854c604787521f52bd9cf` (an ancestor of `origin/2.x`, checked with `git merge-base --is-ancestor`).
Release that first carries it: **unreleased** (`git tag --contains fcaa90b5b` is empty; next is 2.27.0).
Review file: the maintainer's private review notes. Twin on `main`: #4406, `../pr-4406/`.
Linked issue: none on the PR, so no issue folder.

https://github.com/apache/logging-log4j2/pull/4405

Run 2026-12-04, 02:41 UTC, macOS, Java 17.0.14. Workout backfill: the reproduction only, no new review.
Written by hand in the pack layout; the title says "test", but the PR changes one main line, the `MIN_CAL` bound in `CronExpression`, and that is what runs here.

## Command

```bash
cd log4j-pr-4405-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-2x-4a6005db8f 2.x-4a6005db8f
ZONES="GMT-18:00" ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1      # chosen zones only
```

`run.sh <version | jar dir> [label]` resolves a release from Central, or swaps in the `log4j-api` and `log4j-core` jars of a directory. It starts `CronScenario` once per zone (`-Duser.timezone=UTC`, `America/Phoenix`, `GMT-18:00`, `Asia/Kolkata`), each JVM with a 60 s cap and a 40 s watchdog. Output: `output/<label>/result.txt` and one `cron-<zone>.txt` per zone.

Head jars: `target/head-jars-2x-4a6005db8f/` (`log4j-api` and `log4j-core` 2.27.0-SNAPSHOT), built in the worktree at `origin/2.x` with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true`, never installed.

## Scenario

`CronScenario.java` (the same file is in `../pr-4406/`) calls `CronExpression.getPrevFireTime` with explicit dates; every cron expression is pinned to UTC with `setTimeZone`, so only `-Duser.timezone` (the zone `MIN_CAL` is built in) varies. It prints `MIN_DATE` and `MIN_CAL`, then asks for the previous fire time of an hourly schedule before 00:30Z, 01:30Z, 06:30Z and 12:30Z on 1970-01-01, of a daily schedule before 1970-01-02T06:00Z (the call of `CronExpressionTest.testPrevFireTimeJustAfterEpochIsUnaffectedByBound`), two controls (1970-01-03 and 2026-07-28), and `getPrevFireTime(new Date(0))` with a 1 s limit.

The fixed code does not read the clock. The old code does: `MIN_DATE` is 1970-01-01 at the local time of day the class was loaded, so the 2.26.1 column depends on when it is run. This run started at 02:41 UTC.

## Results

| Case | Zone | 2.26.1 | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| `MIN_DATE` and `MIN_CAL` are the epoch | all four | FAIL: 1970-01-01T02:41Z (UTC, Asia/Kolkata), 1970-01-02T02:41Z (America/Phoenix, GMT-18:00) | PASS, 0 ms |
| hourly, before 1970-01-01T01:30Z → 01:00Z | all four | FAIL `null` | PASS |
| hourly, before 06:30Z → 06:00Z, and before 12:30Z → 12:00Z | UTC, Asia/Kolkata | PASS | PASS |
| same | America/Phoenix, GMT-18:00 | FAIL `null` | PASS |
| daily, before 1970-01-02T06:00Z → 1970-01-02T00:00Z (the unit test's call) | UTC, Asia/Kolkata | PASS | PASS |
| same | America/Phoenix | FAIL `null` | PASS |
| same | GMT-18:00 | FAIL `null` | PASS |
| controls: daily before 1970-01-03T06:00Z and before 2026-07-28T06:00Z | all four | PASS | PASS |
| `getPrevFireTime(new Date(0))`, weekly | all four | `null` after about 2.8 s (FAIL on the 1 s limit) | `null` in 0 ms |
| hourly, before 1970-01-01T00:30Z → the epoch itself | all four | FAIL `null` | FAIL `null` (see the last note) |

## Mechanism

`MIN_CAL = Calendar.getInstance(); MIN_CAL.set(1970, 0, 1)` changes year, month and day only; the time of day and the default zone of the JVM start stay. In a zone `UTC-k` the bound lands at `1970-01-01 <local time of day> + k`, and `getTimeBefore` returns `null` for every fire time before it. #4405 replaces the line with `MIN_CAL.setTimeInMillis(0)`.

## Notes

- Agrees with yesterday's #4385 workout (`../pr-4385/`): without #4405 the unit test's call returns `null` under `-Duser.timezone=GMT-18:00`, with it the call passes. Under GMT-18:00 the old bound is at least 18 h after the epoch at any time of day, and past 24 h (the unit test's value) while the UTC time of day is before 18:00.
- This run also fell inside the real failing window: America/Phoenix (UTC-7) fails the unit test's call from 00:00 to 07:00 UTC, and the run was at 02:41 UTC, so the Phoenix row is a real failure, not a simulated one.
- Against the review file: its run B (`Etc/GMT+12` at 14:25 UTC) did not reproduce the flake and says "no zone could trigger it" at that hour. That holds for real zones (offset at most 12 h); the custom id `GMT-18:00` triggers it from 00:00 to 18:00 UTC. The rest of the review file matches the run.
- The slow `getPrevFireTime(new Date(0))` on 2.26.1 and the 0 ms on `2.x` are the guard of #4226 (`prevCheckDate.getTime() < 0`), not this PR.
- Seen, not followed up: on `origin/2.x` a fire time exactly at the epoch is still not returned (`null` for hourly before 00:30Z). The #4226 guard returns `null` when the start minus the schedule's minimum increment (1 h here) is negative, before the bound is consulted. It is the same on every zone and not part of #4405.
- Not run: the review file's manual check 2 (2.26.x with only this commit cherry-picked, to show the loop without the guard).
