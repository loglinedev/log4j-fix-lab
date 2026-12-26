# PR #4470 — Keep the `AsyncLogger` location when the ring buffer is full

https://github.com/apache/logging-log4j2/pull/4470

When `AsyncLogger.handleRingBufferFull` routes an event `SYNCHRONOUS` (or the recursion branch fires),
`logMessageInCurrentThread(fqcn, level, marker, message, thrown)` calls
`ReliabilityStrategy.log(...)` without a location, so `LoggerConfig` recomputes it from the stack.
A location passed with `LogBuilder.withLocation(...)` is therefore replaced by the caller frame.
The PR passes the already-resolved location down (`translator.getLocation()` / `location`) and calls
`Logger.log(level, marker, fqcn, location, message, thrown)`, for both translator types.
The "both translators" rows below ran the thread-local translator twice; the vararg translator is covered in [2026-12-04 recheck: vararg translator](#2026-12-04-recheck-vararg-translator).

## Setup

`AsyncLoggerContextSelector`, `asyncLoggerRingBufferSize=128`, `asyncQueueFullPolicy=AlwaysSynchronousPolicy`
(always `SYNCHRONOUS`), root `includeLocation="true"`, and a programmatic appender that blocks the
background thread on the first event. 300 fillers fill the buffer, then three events are logged from `main`:
`logger.info` (classic), `logger.atInfo().log` (builder), `logger.atInfo().withLocation(com.example.Caller.explicitMethod:4242).log` (explicit).
The appender records `event.getSource()` and the delivering thread (`thread=main` proves the synchronous route).
Each run covers `log4j2.enableThreadlocals=true` and `false`.

## Commands

```bash
cd log4j-pr-4470-repro
./run.sh 2.26.1 2.26.1
./run.sh <scratchpad>/wt/jars-pr-4470 pr-4470-head
./run.sh <scratchpad>/wt/jars-2x 2x-head
```

The jar directories hold `log4j-api` and `log4j-core`; disruptor 4.0.0 comes from Maven.

## Results

| Version | Case | Expected | Observed | Verdict |
|---|---|---|---|---|
| 2.26.1 | classic, both translators | `Repro.main:65` | `Repro.main:65 thread=main` | PASS |
| 2.26.1 | builder, both translators | `Repro.main:67` | `Repro.main:67 thread=main` | PASS |
| 2.26.1 | explicit, both translators | `com.example.Caller.explicitMethod:4242` | `Repro.main:68 thread=main` | **FAIL** |
| 2.x HEAD ea28f5a78b | explicit, both translators | `com.example.Caller.explicitMethod:4242` | `Repro.main:68 thread=main` | **FAIL** |
| PR head ac0eb401b0 | classic, both translators | `Repro.main:65` | `Repro.main:65 thread=main` | PASS |
| PR head ac0eb401b0 | builder, both translators | `Repro.main:67` | `Repro.main:67 thread=main` | PASS |
| PR head ac0eb401b0 | explicit, both translators | `com.example.Caller.explicitMethod:4242` | `com.example.Caller.explicitMethod:4242 thread=main` | PASS |

Full output in `output/<label>/result.txt`.

Notes: the classic and builder cases already resolve correctly on 2.26.1, because `LoggerConfig` recomputes
the location from `fqcn`; what that costs is the second stack walk the note mentions, which this repro does not measure.

## 2026-12-03 — rerun on the same head (`ac0eb401b0`), with the recursion branch and `ExtendedLoggerWrapper`

Follow-up 1 of the review. The PR head has not moved since the first pass. The repro was extended, so the
line numbers differ from the table above, and `output/2x-head/` is still the output of the first pass
(older `Repro`, three cases); it was not rerun.

What changed in the repro:

- `case-nested`: a second appender (`nesting`) logs `withLocation(com.example.Caller.nestedMethod:4243)` from inside
  `append` while the caller thread is delivering `case-explicit`. That is a recursive call on a full ring buffer, so it takes the
  recursion branch of `handleRingBufferFull` (the status logger prints the `LOG4J2-2031` warning). The nested event is recorded by
  the `recording` appender; the `nesting` appender never sees its own nested event, because `AppenderControl` blocks a recursive
  call into the same appender.
- `case-wrapper-enqueued` and `case-wrapper`: the same logger behind an `ExtendedLoggerWrapper`, which reaches
  `AsyncLogger.logMessage(fqcn, …)`; once before the buffer is full (background thread) and once on the full buffer (caller thread).
- Each check now also asserts the route: `caller-thread` or `background-thread`.
- `run.sh` takes the Disruptor version as a third argument (default 4.0.0), no longer deletes the output folder, stops when a jar
  directory has no `log4j-api` and `log4j-core` jar, and keeps at most 20 kB of stderr per run.
- `run-3x.sh` and `pom-3x.xml` run the same source on a 3.x release (`log4j-async-logger`, 3.x property names, Java 17).

Commands (each through the one-at-a-time wrapper on this machine):

```bash
cd log4j-pr-4470-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars pr-4470-head
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1-disruptor-3.4.4 3.4.4
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars pr-4470-head-disruptor-3.4.4 3.4.4
~/apache/log4j-wt/mvn1 ./run-3x.sh 3.0.0-beta3
```

Head jars: `target/head-jars/` (ignored by git) holds `log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core-2.27.0-SNAPSHOT.jar`, copied
from a build of the PR head. To rebuild them: check out `ac0eb401b0` (`gh pr checkout 4470`), run
`./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true`, and copy
`log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar` into `target/head-jars/`.

Results, identical for `log4j2.enableThreadlocals=true` and `false`, and for Disruptor 3.4.4 and 4.0.0:

| Version | Case | Route | Expected | Observed | Verdict |
|---|---|---|---|---|---|
| 2.26.1 | wrapper-enqueued | background | `Repro.main:95` | `Repro.main:95` | PASS |
| 2.26.1 | classic | caller | `Repro.main:102` | `Repro.main:102` | PASS |
| 2.26.1 | builder | caller | `Repro.main:104` | `Repro.main:104` | PASS |
| 2.26.1 | explicit | caller | `com.example.Caller.explicitMethod:4242` | `Repro.main:105` | **FAIL** |
| 2.26.1 | nested (recursion branch) | caller | `com.example.Caller.nestedMethod:4243` | `Repro$NestingAppender.append:71` | **FAIL** |
| 2.26.1 | wrapper | caller | `Repro.main:107` | `Repro.main:107` | PASS |
| PR head `ac0eb401b0` | all six | as above | as above | as expected | PASS |
| 3.0.0-beta3 | explicit | caller | `com.example.Caller.explicitMethod:4242` | `Repro.main:105` | **FAIL** |
| 3.0.0-beta3 | nested (recursion branch) | caller | `com.example.Caller.nestedMethod:4243` | `Repro$NestingAppender.append:71` | **FAIL** |
| 3.0.0-beta3 | classic, builder, wrapper | caller | `Repro.main:<line>` | as expected | PASS |
| 3.0.0-beta3 | wrapper-enqueued | background | `Repro.main:95` | `null` | not a signal, see below |

Outputs: `output/2.26.1/`, `output/pr-4470-head/`, `output/2.26.1-disruptor-3.4.4/`, `output/pr-4470-head-disruptor-3.4.4/`,
`output/3.0.0-beta3/`; `result.txt` in each.

Reading the 3.0.0-beta3 row: the logger class is `org.apache.logging.log4j.async.logger.AsyncLogger` and the events arrive on
`main`, so the real configuration, the 128-slot buffer and the custom policy were all applied. `explicit` and `nested` show the same
defect on the 3.x line, which is what the `port-to-main` label is for. `wrapper-enqueued` is `null` for a different reason: on 3.x the
translator computes a location only when `LoggerConfig.requiresLocation()` is true, that is when a location-aware appender asks for
it, and the two appenders of this repro are not location-aware. On 2.x the rule is `includeLocation` alone.

Not measured here: the cost of the second stack walk that the PR removes.

## 2026-12-04 recheck: vararg translator

The earlier "both translators" rows do not stand as written: `-Dlog4j2.enableThreadlocals=false` does not move `AsyncLogger` off the
thread-local translator, so those two columns ran `logWithThreadLocalTranslator` twice; their results are right for that translator only.

Why: `AsyncLogger.getTranslatorType()` reads `loggerDisruptor.isUseThreadLocals()`, a field of `AsyncLoggerDisruptor` that starts
`true` and is changed only by `AsyncLoggerContext.setUseThreadLocals(boolean)`. Nothing in `log4j-core` reads
`Constants.ENABLE_THREADLOCALS` for it; the only callers of the setter are the two `Log4jWebInitializerImpl` classes
(`log4j-web`, `log4j-jakarta-web`).

What was added (the existing `Repro.java` and `run.sh` are unchanged, so the line numbers are the ones of the 2026-12-03 table):

- `src/main/java/ReproTranslator.java`: calls `((AsyncLoggerContext) context).setUseThreadLocals(false)` before any logging when
  `-Drepro.setUseThreadLocals=false` is given, adds a `path` appender, then runs `Repro.main`. The `path` appender prints, for each
  `case-*` event, the `AsyncLogger.logWith…Translator` frame found on the delivering stack and whether `handleRingBufferFull` is on it.
- `run-translator.sh <version-or-jar-dir> [label] [disruptor]`: three modes per version, `property-true`
  (`-Dlog4j2.enableThreadlocals=true`), `property-false` (`-Dlog4j2.enableThreadlocals=false`) and `setter-false`
  (`-Drepro.setUseThreadLocals=false`); each Java run capped at 120 s; output in `output/recheck-vararg/<label>/`.

```bash
cd log4j-pr-4470-repro
~/apache/log4j-wt/mvn1 ./run-translator.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run-translator.sh ../target/recheck-vararg/2x-head 2x-head
~/apache/log4j-wt/mvn1 ./run-translator.sh ../target/recheck-vararg/pr-4470-head pr-4470-head
```

Jars: `target/recheck-vararg/2x-head/` is `origin/2.x` at `4a6005db8f`, `target/recheck-vararg/pr-4470-head/` is the PR head
`ac0eb401b0`, both built in the worktree with
`./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` (Java 8 toolchain: zulu-8).
Disruptor 4.0.0.

Which translator each mode takes (frame seen by the `path` appender on the five caller-thread cases, the same on all three versions):

| Mode | `Constants.ENABLE_THREADLOCALS` | Frame on the stack | `handleRingBufferFull` on the stack |
|---|---|---|---|
| `property-true` | `true` | `AsyncLogger.logWithThreadLocalTranslator` | yes |
| `property-false` | `false` | `AsyncLogger.logWithThreadLocalTranslator` | yes |
| `setter-false` | `true` | `AsyncLogger.logWithVarargTranslator` | yes |

Vararg translator (`setter-false`), queue full, `AlwaysSynchronousPolicy`:

| Version | Case | Route | Expected | Observed | Verdict |
|---|---|---|---|---|---|
| 2.26.1 | wrapper-enqueued | background | `Repro.main:95` | `Repro.main:95` | PASS |
| 2.26.1 | classic | caller | `Repro.main:102` | `Repro.main:102` | PASS |
| 2.26.1 | builder | caller | `Repro.main:104` | `Repro.main:104` | PASS |
| 2.26.1 | explicit | caller | `com.example.Caller.explicitMethod:4242` | `Repro.main:105` | **FAIL** |
| 2.26.1 | nested (recursion branch) | caller | `com.example.Caller.nestedMethod:4243` | `Repro$NestingAppender.append:71` | **FAIL** |
| 2.26.1 | wrapper | caller | `Repro.main:107` | `Repro.main:107` | PASS |
| 2.x HEAD `4a6005db8f` | wrapper-enqueued, classic, builder, wrapper | as above | as above | as expected | PASS |
| 2.x HEAD `4a6005db8f` | explicit | caller | `com.example.Caller.explicitMethod:4242` | `Repro.main:105` | **FAIL** |
| 2.x HEAD `4a6005db8f` | nested (recursion branch) | caller | `com.example.Caller.nestedMethod:4243` | `Repro$NestingAppender.append:71` | **FAIL** |
| PR head `ac0eb401b0` | all six | as above | as above | as expected | PASS |

The thread-local modes (`property-true`, `property-false`) give the same six verdicts per version, so the PR fixes `explicit` and
`nested` on both translators, and this run also fills the 2.x HEAD column of the 2026-12-03 table for the six-case repro.

Limits: `wrapper-enqueued` is delivered on the background thread, so the `path` appender sees no `AsyncLogger` frame for it; that it
went through the vararg translator in `setter-false` follows from the context-wide switch, not from a frame. Not run in this recheck:
Disruptor 3.4.4, 3.0.0-beta3, the `ENQUEUE` and `DISCARD` routes, and the cost of the second stack walk.
