# PR #4280 — Restore `UNCACHED` thread name updates in `AsyncLogger`

**bug shown on 2.26.1, gone on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT)**
State: MERGED into `2.x` on 2026-10-01, merge commit `e076aa5f230c77f0a873655c4308913dbdc35b28` (an ancestor of `origin/2.x`, checked with `git merge-base --is-ancestor`).
Release that first carries it: **unreleased** (`git tag --contains e076aa5f2` is empty). 2.25.0 to 2.26.1 all have the bug; the first release with the fix will be the next one cut from a branch that holds it (2.27.0 from `2.x`; the issue sits on milestone 2.26.2).
Review file: the maintainer's private review notes.
Linked issue: #4275 (`Fixes #4275` in the PR body), `../issue-4275/`, completed from this scenario.

https://github.com/apache/logging-log4j2/pull/4280

Run 2026-12-04, macOS, Java 17.0.14. Workout backfill: the reproduction only, no new review. Written by hand in the pack layout.

## Command

```bash
cd log4j-pr-4280-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1                                         # Disruptor 3.4.4, the version 2.x pins
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-2x-4a6005db8f 2.x-4a6005db8f
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1 4.0.0                                   # Disruptor 4.0.0
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-2x-4a6005db8f 2.x-4a6005db8f 4.0.0
```

`run.sh <version | jar dir> [label] [disruptor version]`. `log4j-api` and `log4j-core` are always the same version. `disruptor.version` is 3.4.4 in `log4j-parent/pom.xml` on both `rel/2.26.1` and `origin/2.x`; 4.0.0 is the other version the build tests. Each case is its own JVM with a 60 s cap. Output: `output/<label>/disruptor-<v>/result.txt`, plus `<case>.txt` (what the scenario printed) and `<case>.log` (the file the appender wrote).

Head jars: `target/head-jars-2x-4a6005db8f/`, built in the worktree at `origin/2.x` with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true`, never installed.

## Scenario

`ThreadNameScenario.java`: one pooled thread (single-thread executor) logs three events through a `File` appender with `%t|%tp|%m%n`: event 1 after `setName("task-A")`, event 2 after `setName("task-B")` and `setPriority(10)`, event 3 after the original name and priority 5 are restored. After `LogManager.shutdown()` the file is read back and each line's `%t` is compared with the name the thread had when it logged.

| Case | Setup |
|---|---|
| all-uncached-threadlocals | `AsyncLoggerContextSelector`, `log4j2.asyncLoggerThreadNameStrategy=UNCACHED`, `log4j2.enableThreadlocals=true` |
| all-default-strategy | `AsyncLoggerContextSelector` only, no other property |
| all-uncached-no-threadlocals | as the first, `log4j2.enableThreadlocals=false` |
| all-uncached-vararg-translator | as the first, and `AsyncLoggerContext.setUseThreadLocals(false)` called from the scenario |
| all-cached-threadlocals | strategy `CACHED`: the first name is kept by design, so `task-A` three times is the expected result |
| mixed-uncached-* | no selector, `<AsyncLogger name="scenario">` in the configuration, thread locals on and off |

## Results

Identical on Disruptor 3.4.4 and 4.0.0.

| Case | 2.26.1 | `origin/2.x` `4a6005db8f` |
|---|---|---|
| all-uncached-threadlocals | **FAIL**: events 2 and 3 print `task-A`, priority of event 2 prints 5 | PASS: `task-A`, `task-B` (priority 10), `pool-2-thread-1` |
| all-default-strategy | **FAIL**, same | PASS |
| all-uncached-no-threadlocals | **FAIL**, same | PASS |
| all-uncached-vararg-translator | PASS | PASS |
| all-cached-threadlocals | PASS (`task-A` three times, by design) | PASS, same |
| mixed-uncached-threadlocals, mixed-uncached-no-threadlocals | PASS | PASS |

## Mechanism

`AsyncLogger` keeps one `RingBufferLogEventTranslator` per thread; the translator reads the thread id, name and priority once, when it is created. #3171 (2.25.0) removed `initTranslatorThreadValues`, the call that refreshed them before each publish under `UNCACHED`. #4280 puts the call back in both `logWithThreadLocalTranslator` overloads. `<AsyncLogger>` in a mixed configuration builds the event on the caller thread through the event factory and never had the problem.

## Notes

- Agrees with yesterday's #4467 workout (`../pr-4467/`): 2.26.1 still shows the stale thread name of #4275, with both Disruptor versions.
- The default strategy is hit too, with no property set: on a current JDK the default is `UNCACHED`.
- Against the review file: it describes the thread-local translator as the path chosen by `log4j2.enableThreadlocals=true`. In the run, `log4j2.enableThreadlocals=false` does not move `AsyncLogger` off that path: 2.26.1 fails the same way. Only `AsyncLoggerContext.setUseThreadLocals(false)` selects the vararg translator, and in the source its only callers are the two `Log4jWebInitializerImpl` classes. So the property is not a workaround on 2.25.0 to 2.26.1. The review file's statement that the vararg path was never affected holds.
- The merged PR also touches `RingBufferLogEventTranslator` (5 lines), which the review file's head (`6753abe117`) did not have; the run is on the merged code.
- Not run: a 3.x column (the PR is `2.x` only), JDK 8.
