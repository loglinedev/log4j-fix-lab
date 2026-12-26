# Issue #4529 — reproduction

**reproduced on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT, built in the review worktree): forced order 4 of 4; without forcing 8 of 124 starts in a young JVM with status logging on the console, 0 of 1108 starts in every other condition tried**
**not reproduced on 2.26.1 and 3.0.0-beta3: the same forced order names the archive right there (3 of 3 on 2.26.1); the unstored future shows on 2.26.1 as the #2073 NPE instead (1 of 150 starts)**
**real issue: yes — `log4j-bug`, on unreleased `2.x` code only**
**PR #4530 (`1130394ca6`) applied to `origin/2.x`: forced order right 3 of 3; 0 of 120 young-JVM starts. The three open PRs together (#4528 + #4530 + #4484 rebased): forced order right 3 of 3.**

https://github.com/apache/logging-log4j2/issues/4529 — *`CronTriggeringPolicy` can name the first scheduled archive after the new period if it fires during startup* (GChuf, 2026-11-25). PR: #4530.

Run 2026-12-04 (IST). Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4529` stops with `scenario source not found` (oss 4.10.6), as it did for 4527.
The review: the maintainer's private review notes. The item is held on the reviewer's comment of 2026-11-26 on #4527; this folder only says whether the report is real and how often it happens.

## The report, unchanged

> If the first scheduled fire runs before `initialize()` stores `future`, `rollover()` uses `new Date()` instead of the scheduled fire time. […] One millisecond after the fire time, `getPrevFireTime(rollTime)` returns the fire time itself. The archive is then named after the period that just started. The next scheduled rollover uses the same archive name. Without `%i` in the file pattern, the rename replaces the earlier archive.
>
> The window is narrow. […] I haven't seen this race in a running application; the test below forces the thread order.

No configuration is given. The reporter's reproduction is `CronTriggeringPolicyFirstFireTest` in PR #4530: a `ConfigurationScheduler` whose `scheduleWithCron()` runs the command on another thread 50 ms after the fire time and returns only when it has finished or is blocked, with a mocked `RollingFileManager`.

## Run

```bash
cd log4j-issue-4529-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 prevfire                                              # a release from Maven Central
~/apache/log4j-wt/mvn1 ./run.sh head target/jars/2x-4a6005db8f 2x-4a6005db8f forced 3          # a local build: a folder with one log4j-api and one log4j-core jar
~/apache/log4j-wt/mvn1 ./run.sh head target/jars/2x-4a6005db8f 2x-4a6005db8f warm 4 3000 debug # one young JVM, 4 starts
~/apache/log4j-wt/mvn1 ./run.sh head target/jars/2x-4a6005db8f 2x-4a6005db8f cold 80 15000 debug
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3 config 60 50000
LOAD=16 ~/apache/log4j-wt/mvn1 ./run.sh head target/jars/2x-4a6005db8f 2x-4a6005db8f warm 200 3000
```

`run.sh` pairs `log4j-api` with the `log4j-core` of the same build (3.0.0-beta3 runs on `log4j-api` 2.24.1, which its POM asks for) and stops if the jar folder has no pair.
Every JVM has a hard cap (`perl -e 'alarm …'`), 128 MB heap, stderr cut at 3 MB. The `SIG` lines are appended to `output/<label>/result.txt`; each run keeps its trial lines in `output/<label>/<kind>-<UTC stamp>.txt` and the files of every hit under `output/<label>/<kind>-<UTC stamp>/`.

## What each part does

Time: the Cron policy has no clock to inject, so every run uses `schedule="* * * * * ?"` and the real tick, and aims the start at a random lead before a tick. The pattern is `app-%d{HHmmss}.log`, without `%i`, the shape the manual describes for a Cron-only appender. Line `A` is in `app.log` before the first fire; `B` is written after it, `C` after the second.

| Part | What |
|---|---|
| `prevfire` | `CronExpression.getPrevFireTime(fire + 0 / 1 / 50 / 999 ms)`: does a late wall clock give the fire itself? |
| `forced` | `Issue4529Forced`: the reporter's forced order (command run 50 ms after the fire time, before `scheduleWithCron()` returns) with a **real** `RollingFileManager` and real files, then the second fire as the policy would make it. `rolling` package, 2.x API |
| `warm` | `Issue4529Race`: the **real** scheduler, nothing forced. One JVM, N starts; each start builds a policy and a manager and calls `manager.initialize()` at tick − lead. A start is a hit when the first archive is named after the tick itself; the files are kept and line `A` is looked for. `debug` adds a status listener that prints every status event to stderr, as `status="debug"` does. With 4 starts per JVM this is the "young JVM" condition |
| `cold` | the same, one start per JVM |
| `LOAD=n` | n busy threads beside the start |
| `config` | `Issue4529Config`: `cron-only.xml` (`status="debug"`) started through `Configurator.initialize`, 60 starts in one JVM; only public API and the configuration, so it also runs on 3.x. Oracle: line `A` is in no file |

## Results

### 1. Is the wall clock one millisecond late enough? (`prevfire`)

| Input | 2.26.1 | `origin/2.x` `4a6005db8f` | 3.0.0-beta3 |
|---|---|---|---|
| fire + 0 ms | fire − 1 s | fire − 1 s | fire − 1 s |
| fire + 1 ms | fire − 1 s | **the fire itself** | fire − 1 s |
| fire + 50 ms | fire − 1 s | **the fire itself** | fire − 1 s |
| fire + 999 ms | fire − 1 s | **the fire itself** | fire − 1 s |

Only `2.x` has the rounding added by #4081 (`841efff2a9`, 2026-05-22, in no release). On 2.26.1 and 3.0.0-beta3 the fallback `getPrevFireTime(new Date())` is the ended period, the right name.

### 2. The forced order, on real files (`forced`)

| Build | First archive named after | Line `A` | Runs |
|---|---|---|---|
| 2.26.1 | the ended period (expected) | kept | 3 of 3 |
| `origin/2.x` `4a6005db8f` | **the new period** | **lost** | 4 of 4 |
| `2.x` + PR #4530 | the ended period | kept | 3 of 3 |
| `2.x` + #4528 + #4530 + #4484 | the ended period | kept | 3 of 3 |
| 3.0.0-beta3 | not run: the harness uses 2.x internals (`rollover(Date, Date)`, `getFileManager`); `prevfire` and `config` cover it | | |

Expected name against actual name, `origin/2.x` (`output/2x-4a6005db8f/forced-20261204T013205Z-1.txt`), first fire scheduled for 07:02:06.000 and run at 07:02:06.061:

| Rollover | Content | Expected name | Actual |
|---|---|---|---|
| first fire | `A` | `app-070205.log` | none: the line is in no file |
| second fire | `B` | `app-070206.log` | `app-070206.log` |

The first fire wrote `A` to `app-070206.log`; the second fire wrote `B` to the same name and replaced it.

### 3. Without forcing: how often (`warm`, `cold`, `config`)

Hits of starts, `origin/2.x` `4a6005db8f`:

| Condition | Lead before the tick | Status | Hits |
|---|---|---|---|
| young JVM, 31 JVMs × 4 starts | 0–3 ms | debug, on the console | **8 of 124** (start 1: 0 of 31, start 2: 7 of 31, start 3: 1 of 31, start 4: 0 of 31) |
| one JVM, 200 starts | 0–3 ms | debug, on the console | 0 of 200 |
| 80 JVMs, one start each | 0–15 ms | debug, on the console | 0 of 80 |
| one JVM, 200 starts, 16 busy threads | 0–3 ms | off | 0 of 200 |
| one JVM, 205 starts | 0–1 ms | off | 0 of 205 |
| one JVM, 200 starts | 0–1 ms | debug, to a listener only | 0 of 200 |
| 80 JVMs, one start each | 0–15 ms | off | 0 of 80 |
| 80 JVMs, one start each | 0–15 ms | debug, to a listener only | 0 of 80 |
| `cron-only.xml` through `Configurator.initialize`, 63 starts | 0–50 ms | `status="debug"` | 0 of 63 lost line `A` (the first 3 and 11 more passed the tick before the policy started) |

All 8 hits lost line `A` (`lineA=LOST`); their files are under `output/2x-4a6005db8f/warm-<stamp>/trials/`. In 7 of the 8 the lead was under 0.9 ms; among the second and third starts with a lead under 0.9 ms, 7 of 21 were hits.

One hit (`output/2x-4a6005db8f/warm-20261204T014417Z.txt`): tick 07:14:19.000, start 1.8 ms before it, `initialize()` took 5.1 ms, the fire ran at +3 ms with `prevFileTime` = the tick and `currentFileTime` = tick + 3 ms (the wall clock, so `future` was null), files afterwards `app-071419.log` = `B`, `app.log` = `C`.

The other builds:

| Build | Condition | Hits |
|---|---|---|
| `2.x` + PR #4530 | young JVM, 30 × 4, debug on the console | 0 of 120 (second and third starts with a lead under 0.9 ms: 0 of 22) |
| `2.x` + PR #4530 | one JVM, 200 starts, debug on the console | 0 of 200 |
| `2.x` + PR #4530 | 80 JVMs, debug on the console | 0 of 80 |
| `2.x` + PR #4530 | `cron-only.xml`, 60 starts | 0 of 60 |
| `2.x` + #4528 + #4530 + #4484 | one JVM, 150 starts, debug on the console | 0 of 150 |
| 2.26.1 | one JVM, 150 starts, debug on the console | 0 of 150 misnamed; **1 of 150 `NullPointerException` in `ConfigurationScheduler$CronRunnable.run` (`scheduledFuture` is null), the fire did not run**: #2073, fixed on `2.x` by #4118 |
| 3.0.0-beta3 | `cron-only.xml`, 63 starts | 0 of 63 lost line `A` |

Read it like this:

- The wrong name needs three things at once: the start lands within about a millisecond before a fire, `initialize()` is still running when the fire is due (so it runs at once, a few milliseconds late), and the scheduler thread reads `future` before the starting thread has stored it.
- That happened here only in a JVM that was a few seconds old and wrote status output to the console between scheduling and storing. It did not happen on a first start (0 of 111 first starts with console status), in a warmed-up JVM, under CPU load or with status logging off. Those zeros are counts for this machine (8 cores, macOS, Java 17.0.14), not proof that it cannot happen there.
- A start has to land in the last millisecond or so before a fire in the first place. With a daily schedule that is one start in tens of millions; the runs above aim every start at that window.
- When it does happen, the archive of the period that had just ended is replaced at the next fire: for a daily schedule, one day of log.
- 2.26.1 and 3.0.0-beta3 cannot show the wrong name (part 1). 2.26.1 has the same unstored future one level down and loses the fire instead.

## Mechanism

`CronTriggeringPolicy.initialize()` takes `now` at `:66` and stores the future only when `scheduleWithCron` has returned (`:91`, on `4a6005db8f`). `rollover()` reads `future` on the scheduler thread without a lock and falls back to `new Date()` (`:153`), then calls `manager.rollover(getPrevFireTime(rollTime), rollTime)` (`:154`). With the #4081 rounding, a wall clock one millisecond past the fire gives the fire itself, so the archive carries the new period's `%d` value, and the next fire, `rollover(fire, fire + period)`, writes the same name.
PR #4530 stores and reads `future` under `synchronized (this)`.

## The reporter's test in the clone

Run in `~/apache/log4j-wt/issue4529` (`origin/2.x` `4a6005db8f`), files restored afterwards:

- `CronTriggeringPolicyFirstFireTest` with only the test applied: `Tests run: 1, Failures: 1` in each of the 4 surefire executions ("Wanted: 06:58:21, 06:58:22 … Actual: 06:58:22, 06:58:22").
- With #4530's main change: that test, `CronTriggeringPolicyTest`, the rolling Cron tests, `RollingFileManagerTest` and `ConfigurationSchedulerTest`: 72 tests, 0 failures, 4 executions.

## How the jars were built

In the review worktree `~/apache/log4j-wt/issue4529` (removed after the review), never from `~/.m2`, nothing installed:

- `target/jars/2x-4a6005db8f`: the worktree as checked out; the jars are from the test run above (`./mvnw -o -pl log4j-core-test -am … -Dtest=org.apache.logging.log4j.core.appender.rolling.CronTriggeringPolicyFirstFireTest`).
- `target/jars/2x-4a6005db8f+pr4530`: `gh pr diff 4530` applied with `git apply`; `CronTriggeringPolicy.java` is kept beside the jars. `javap` shows 2 `monitorenter` in the class, 0 in the base jar.
- The three-PR build is the one in `../issue-4527/log4j-issue-4527-repro/target/jars/2x-4a6005db8f+pr4528+pr4530+pr4484`.

## Notes

- The first chain's "status debug" runs delivered status events to the harness listener only (a registered listener replaces the console fallback), so nothing was written to the console. They are kept in the table as their own rows and marked in `result.txt`. The listener now prints to stderr.
- `run.sh` was edited while one run was still executing; that run printed `./run.sh:90: parse error` after its result line had been written. Its numbers are complete.
- In `warm`, `cold` and `config` the manager, the policy and the scheduler are the library's own; the harness only chooses when to start.
- Nothing here is committed or pushed.
