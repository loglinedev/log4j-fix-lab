# PR #4406 — Fix intermittent failures in `CronExpressionTest` (`main`)

**bug shown on 3.0.0-beta3, gone on `origin/main` `f8fe2dedd2` (3.0.0-SNAPSHOT)**
State: MERGED into `main` on 2026-10-18, merge commit `7719ea9c51ef55e3d9f0f0a57ea3fab96845cd71` (an ancestor of `origin/main`, checked with `git merge-base --is-ancestor`).
Release that first carries it: **unreleased** (`git tag --contains 7719ea9c5` is empty; 3.0.0-beta3 is the newest 3.x release).
Review file: the maintainer's private review notes. Twin on `2.x`: #4405, `../pr-4405/`.
Linked issue: none on the PR, so no issue folder.

https://github.com/apache/logging-log4j2/pull/4406

Run 2026-12-04, 04:25 UTC, macOS, Java 17.0.14. Workout backfill: the reproduction only, no new review.
Written by hand in the pack layout. The PR changes two things in `CronExpression` on `main`: the `MIN_CAL` bound (`setTimeInMillis(0)`) and the `prevCheckDate.getTime() < 0` guard in `getTimeBefore`, ported from #4226.

## Command

```bash
cd log4j-pr-4406-repro
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3 3.0.0-beta3
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-main-f8fe2dedd2 main-f8fe2dedd2 2.26.1
```

`run.sh <log4j-core 3.x version | jar dir> [label] [log4j-api version]`. A release runs on the `log4j-api` its POM asks for (2.24.1 for 3.0.0-beta3); the `main` build runs on `log4j-api` 2.26.1, which is what `main` pins. One JVM per zone (`UTC`, `America/Phoenix`, `GMT-18:00`, `Asia/Kolkata`), 60 s cap each. Output: `output/<label>/result.txt` and one `cron-<zone>.txt` per zone.

Head jars: `target/head-jars-main-f8fe2dedd2/` (`log4j-core`, `log4j-kit`, `log4j-plugins` 3.0.0-SNAPSHOT), built in the worktree at `origin/main` with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true`, never installed.

No configuration file is involved: the scenario calls `CronExpression` directly, so there is no `DefaultConfiguration` trap in this 3.x column. Each run prints the `log4j-core` version it loaded.

## Scenario

`CronScenario.java` is the file of `../pr-4405/`, unchanged: `getPrevFireTime` with explicit dates, every cron expression pinned to UTC, only `-Duser.timezone` varies. The 3.0.0-beta3 column depends on the time of day of the run (the bug); the `main` column does not.

## Results

| Case | Zone | 3.0.0-beta3 | `origin/main` `f8fe2dedd2` |
|---|---|---|---|
| `MIN_DATE` and `MIN_CAL` are the epoch | all four | FAIL: 1970-01-01T04:25Z (UTC, Asia/Kolkata), 1970-01-02T04:25Z (America/Phoenix, GMT-18:00) | PASS, 0 ms |
| hourly, before 1970-01-01T01:30Z → 01:00Z | all four | FAIL `null` | PASS |
| hourly, before 06:30Z → 06:00Z, and before 12:30Z → 12:00Z | UTC, Asia/Kolkata | PASS | PASS |
| same | America/Phoenix, GMT-18:00 | FAIL `null` | PASS |
| daily, before 1970-01-02T06:00Z → 1970-01-02T00:00Z (the unit test's call on `2.x`) | UTC, Asia/Kolkata | PASS | PASS |
| same | America/Phoenix, GMT-18:00 | FAIL `null` | PASS |
| controls: daily before 1970-01-03T06:00Z and before 2026-07-28T06:00Z | all four | PASS | PASS |
| `getPrevFireTime(new Date(0))`, weekly | all four | `null` after about 2.9 s (FAIL on the 1 s limit) | `null` in 0 ms |
| hourly, before 1970-01-01T00:30Z → the epoch itself | all four | FAIL `null` | FAIL `null` (see the last note) |

## Mechanism

Same as #4405: `MIN_CAL.set(1970, 0, 1)` keeps the time of day and the default zone of the JVM start, so the lower bound of `getTimeBefore` is not the epoch and moves past real fire times west of UTC. On `main` the PR also adds the #4226 guard, which is what turns the 2.9 s backward search at `new Date(0)` into an immediate `null`.

## Notes

- Agrees with the `2.x` twin and with yesterday's #4385 workout: the same call returns `null` under `GMT-18:00` without the fix. America/Phoenix was inside its real failing window (00:00 to 07:00 UTC) at 04:25 UTC.
- Nothing in the run contradicts the review file.
- Not run: the review file's run A (the guard removed from the PR head, `getPrevFireTime(new Date(0))` never returns). On 3.0.0-beta3, which has neither half, the call ends after 2.9 s because the old bound stops the search.
- Seen, not followed up: on `origin/main`, as on `origin/2.x`, a fire time exactly at the epoch is not returned (`null` for hourly before 00:30Z); the guard returns `null` when the start minus the schedule's minimum increment is negative.
