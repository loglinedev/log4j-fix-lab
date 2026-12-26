# PR #4479 — Fix overnight TimeFilter matching after startup and idle periods

https://github.com/apache/logging-log4j2/pull/4479 (AmarGhugare, base `2.x`, head `f32ef6090d`). No linked issue, so there is no `../issue-<N>/` folder for it.

A `TimeFilter` whose `end` is earlier in the day than `start` (an overnight window, like the manual's `start="16:00:00" end="08:00:00"`) caches one concrete window. On 2.26.1 both places that build it start the window on the date of the instant they are given, so an instant between midnight and `end` gets tonight's window instead of the one that began yesterday evening, and does not match. The PR makes the constructor and `adjustTimes` consider the previous day's window.

## Commands

Written by hand in the standard layout. `oss run --pack ~/apache/log4j-fix-lab repro 4479` was tried first (2026-12-04) and stopped with `error: scenario source not found: /opt/homebrew/Cellar/oss/4.10.6/libexec/apps/core-java/src/main/java/org/apache/logging/bench/scenario/ExceptionScenario.java`. `oss run --pack ... pr 4479 --checkout --install` was not used: it installs, and this run shares an 8 GB machine with another review where `mvn install` is not allowed. Every Maven and Java call goes through the one-at-a-time lock `~/apache/log4j-wt/mvn1`.

```bash
cd log4j-pr-4479-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1-quick quick          # short pass, S1 S2 S11 only
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1                             # last release
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars 2.x-PR4479-f32ef6090d
```

`run.sh <version | jars dir> [label] [quick]`. With a directory, third-party jars resolve at 2.26.1 and `log4j-api` and `log4j-core` are both replaced by the jars in the directory (the two are always the same version); the script stops if either is missing. `output/<label>/classpath.txt` lists the Log4j jars actually used, `result.txt` the table, `events.log` what the file appender wrote. Standard error is cut at 20 000 bytes into `status.txt` (0 bytes in all three runs).

Head jars: `target/head-jars/` holds `log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core-2.27.0-SNAPSHOT.jar` built from the PR head. `target/` is git-ignored; rebuild with `gh pr checkout 4479` in a clone, `./mvnw -pl log4j-core -am package -DskipTests`, then copy `log4j-api/target/` and `log4j-core/target/` `*-2.27.0-SNAPSHOT.jar` there.

## How time is driven

Nothing reads the wall clock and nothing sleeps.

- The public factory `TimeFilter.createFilter` picks its first window from `LocalDate.now(timeZone)`, which no property can pin. So `Repro` sits in the package `org.apache.logging.log4j.core.filter` and calls the package-private constructor that takes the date, the same one the project's tests use.
- A real `LoggerContext` is started from `log4j2-repro.xml` (one `File` appender). Each scenario attaches the appender to the root logger with its own `TimeFilter` and sends events with explicit timestamps through `LoggerConfig.log(LogEvent)`. "written" means the line is in `events.log`.
- S11 is the path with no event (a context-wide or logger filter): `-Dlog4j.Clock=...Repro$FixedClock` supplies the time and "written" there means the filter returned its `onMatch` result.
- The JVM runs with `-Duser.timezone=UTC`; every filter names its own zone.

## Results

JDK 17.0.14, macOS aarch64, 2026-12-04. Filters are `onMatch="ACCEPT" onMismatch="DENY"`.

| Scenario | Event (local time of the filter's zone) | Should be | 2.26.1 | PR head `f32ef6090d` |
|---|---|---|---|---|
| S1 startup, `22:00–02:00` UTC, filter created 2026-11-14 | 11-14 01:00 | written | **dropped** | written |
| | 11-14 12:00 | dropped | dropped | dropped |
| | 11-14 22:00 and 11-15 01:00 | written | written | written |
| S2 idle days, same window, created 11-12 | 11-12 23:00 | written | written | written |
| | 11-14 01:00, first event after the gap | written | **dropped** | written |
| | 11-17 01:00, first event after the next gap | written | **dropped** | written |
| S3 quiet day, created 11-13 | 11-13 23:00, 11-14 01:59 | written | written | written |
| | 11-15 00:30, nothing logged since 01:59 the night before | written | **dropped** | written |
| | 11-15 03:00 | dropped | dropped | dropped |
| S4 the manual's example, `16:00–08:00` Asia/Kolkata, created 11-14 | 11-14 07:00 | written | **dropped** | written |
| | 11-14 09:00 | dropped | dropped | dropped |
| | 11-14 17:00 | written | written | written |
| S5 idle, then exactly at `end` | 11-14 02:00:00.000 | written | **dropped** | written |
| | 11-14 02:00:00.001 | dropped | dropped | dropped |
| S6 spring forward, `22:00–02:00` America/Los_Angeles, created 2020-03-08 | 03-08 01:00 PST | written | **dropped** | written |
| | 03-08 03:00 PDT (02:00 does not exist; 4 hours after 22:00) | no expectation set | dropped | written |
| | 03-08 03:00:00.001 PDT | dropped | dropped | dropped |
| | 03-08 22:30 PDT | written | written | written |
| S7 fall back, same window, created 2020-11-01 | 11-01 00:30 PDT, 01:30 PDT (first 01:30) | written | **dropped** | written |
| | 11-01 01:30 PST (second 01:30, more than 4 hours after 22:00) | no expectation set | dropped | dropped |
| | 11-01 22:30 PST | written | written | written |
| S8 same-day control, `08:00–16:00` UTC | 07:00, 09:00, 09:00 three days later, 17:00 | dropped, written, written, dropped | as expected | as expected |
| S9 `start == end`, `05:00–05:00` UTC, created 11-14 | 11-14 03:00 | no expectation set | dropped | dropped |
| | 11-14 06:00 | no expectation set | written | written |
| | 11-16 03:00, first event after a gap | no expectation set | dropped | dropped |
| | 11-16 06:00 | no expectation set | written | written |
| S10 workaround on the release: two same-day filters in one `CompositeFilter`, `22:00–end of day` (`ACCEPT`/`NEUTRAL`) and `00:00–02:00` (`ACCEPT`/`DENY`) | 7 events incl. startup at 01:00, 23:59:59.999, 00:00, 01:00 after three idle days, 02:00:00.001 | as a `22:00–02:00` window | all 7 right | all 7 right |
| S11 no event, fixed `Clock`, `22:00–02:00` UTC, created 11-14 | 11-14 01:00 | match | **mismatch** | match |
| | 11-14 12:00 | mismatch | mismatch | mismatch |
| | 11-17 01:00 | match | **mismatch** | match |

Totals from `result.txt`: 2.26.1 `wrong: 11 of 44`, PR head `wrong: 0 of 44`. `events.log` has 19 lines on 2.26.1 and 29 on the head.

## Mechanism

`TimeFilter` keeps `start` and `end` as epoch milliseconds and matches `start <= t <= end`. `end` is always `start + duration`, `duration` being the wall-clock length of the configured window.

- 2.26.1, constructor: `start` = today at `startTime`. A `22:00–02:00` filter created on 11-14 holds `[11-14 22:00, 11-15 02:00]`, so 11-14 01:00 is before `start` (S1, S4, S6, S7, S11).
- 2.26.1, `adjustTimes(t)`, called when `t > end`: `start` = the date of `t` at `startTime`. The first event after the cached window expired, if it arrives between midnight and `end`, moves the window to that coming evening and is itself before `start` (S2, S3, S5, S11). The gap does not need to be days: S3 has no event between 01:59 and 00:30 the next night.
- PR head: the constructor starts from yesterday's date for an overnight window; `adjustTimes` first checks whether `t` is still inside the window that began yesterday (`t <= previousStart + duration`) and uses that one if so.
- S6 and S7 show the DST rule that came with LOG4J2-2805 and is unchanged: the window is a fixed number of elapsed hours from `start`, so it closes at 03:00 PDT on the spring-forward night and at the second 01:00 on the fall-back night.
- S9: with `start` equal to `end` the code computes a 24-hour `duration`, but the PR's two new conditions are `end.isBefore(start)`, so that configuration still drops the early-morning events on the head exactly as on the release.
- S10: same-day windows never had the defect, which is why the two-filter form works on 2.26.1.
