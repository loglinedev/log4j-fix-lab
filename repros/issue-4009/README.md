# Issue #4009 — Deadlock when use TimeoutBlockingWaitStrategy

**Verdict: not reproduced.** I ran the reporter's settings (`BasicAsyncLoggerContextSelector`, `AsyncQueueFullPolicy=Discard`, `DiscardThreshold=ERROR`, `WaitStrategy=TIMEOUT`, `Timeout=100`) against 2.18.0 with Disruptor 3.4.1 (the reporter's versions), 2.25.1, 2.25.3 and `origin/2.x` `ea152e344e`. None of them deadlocked or stalled.

Issue: https://github.com/apache/logging-log4j2/issues/4009 · no linked PR.
Run on 2026-12-25 on macOS (Darwin arm64, Apple M2, 8 CPUs) with OpenJDK 1.8.0_504. The reporter used jdk8u192 on CentOS 7, which was not available here.
Review: the maintainer's private review notes.

## Layout

- `log4j-issue-4009-repro/pom.xml`: `log4j-api`, `log4j-core` and `disruptor`. It is used only to resolve a release that is not in `~/.m2` yet.
- `log4j-issue-4009-repro/run.sh <version> [label]` runs a released version. `run.sh head <jar dir> <label>` runs jars built from a branch. Environment variables: `DISRUPTOR` (default 3.4.4), `SECONDS_PER_PART` (90), `THREADS` (64), `JAVA8_HOME`.
- `log4j-issue-4009-repro/src/main/java/org/apache/logging/log4j/core/async/Repro4009.java`: the test program. It sits in Log4j's package because `TimeoutBlockingWaitStrategy` is package-private.
- `log4j-issue-4009-repro/src/main/resources/log4j2.component.properties`: the reporter's five properties, plus `AsyncLogger.RingBufferSize=128` (so the queue fills and Discard runs) and `log4j2.configurationFile`.
- `log4j-issue-4009-repro/src/main/resources/log4j2-repro.xml`: a Root logger at INFO writing to a `File` appender on `/dev/null`.
- `log4j-issue-4009-repro/target/jars-2x-ea152e344e/`: `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT, built from `origin/2.x` `ea152e344e` in a scratch worktree with `./mvnw -q -o -pl log4j-core -am -DskipTests -Dspotless.skip -Dspotless.check.skip=true package`.
- `output/<label>/result.txt`: the full output of each run, unedited.

## Scenarios

| Scenario | What it does |
|---|---|
| P1 | `TimeoutBlockingWaitStrategy` (timeout 100 ms) used directly: 1 consumer in `waitFor` and 64 producers that each advance the cursor and call `signalAllWhenBlocking`. Runs for 90 s. |
| P2 | The real Async Loggers path with the properties above: 64 threads calling `logger.info` with the ring buffer full and events discarded (the `Async queue is full, discarding event` WARN is in every log). Runs for 90 s. |

Both scenarios call `ThreadMXBean.findMonitorDeadlockedThreads()` every second and exit 2 on a deadlock. They exit 3 when the counter does not move for 5 s. Either way they print a full thread dump first.

## Verification matrix

| Log4j | Disruptor | JDK | P1 (strategy alone) | P2 (AsyncLogger, Discard) | exit |
|---|---|---|---|---|---|
| 2.18.0 (reporter's) | 3.4.1 (reporter's) | 1.8.0_504 | no deadlock, 169,560,760 events | no deadlock, 227,093,248 events | 0 |
| 2.25.1 (reporter's newer build) | 3.4.4 | 1.8.0_504 | no deadlock, 176,648,194 | no deadlock, 226,430,272 | 0 |
| 2.25.3 (asked for by vy) | 3.4.4 | 1.8.0_504 | no deadlock, 206,045,186 | no deadlock, 249,638,395 | 0 |
| `origin/2.x` `ea152e344e` | 3.4.4 | 1.8.0_504 | no deadlock, 212,112,115 | no deadlock, 192,020,223 | 0 |

## Commands

```bash
cd log4j-issue-4009-repro
./run.sh head target/jars-2x-ea152e344e 2x-ea152e344e-20261225
./run.sh 2.25.3
./run.sh 2.25.1
DISRUPTOR=3.4.1 ./run.sh 2.18.0 2.18.0-disruptor-3.4.1
```

## What the code says

- On `origin/2.x`, `log4j-core/src/main/java/org/apache/logging/log4j/core/async/TimeoutBlockingWaitStrategy.java` locks one monitor in two places: `waitFor` (line 64) and `signalAllWhenBlocking` (lines 84–85). `mutex.wait(...)` at line 108 releases that monitor, so the class has no lock-ordering cycle.
- `git diff -w rel/2.18.0 origin/2.x` on that file shows only formatting and `final`. The logic is unchanged since LOG4J2-3473 (06b75ef230).
- In the reporter's dump the monitor is "held by UNKNOWN_owner_addr=0x00007f6808dbd000", so no Java thread is named as the owner. The consumer is BLOCKED inside `Object.wait`, re-acquiring the monitor, and the owner thread is cut out of the paste.

## Not covered here

- jdk8u192 on Linux: not run, and that JVM may matter. I found no proof either way that this dump pattern matches a known HotSpot bug.
- `origin/main` has the same class in `log4j-async-logger`. It was not run.
- A 90 s stress run cannot rule out a very rare race.
