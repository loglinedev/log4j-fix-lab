# PR #4467 — Remove the deprecation of `RingBufferLogEventTranslator.updateThreadValues()`

https://github.com/apache/logging-log4j2/pull/4467

`AsyncLogger` keeps one `RingBufferLogEventTranslator` per thread. The translator caches the thread id,
name and priority; `updateThreadValues()` refreshes them. #3171 (2.25.0) deprecated the method and removed
its only call, which caused #4275 (stale `%t` after `Thread.setName`). #4280 restored the call on `2.x`
under the `UNCACHED` strategy but left `@Deprecated`. The PR removes the annotation and fixes the Javadoc.
No executable line changes, so the user-visible difference is at compile time.

Written by hand in the pack layout: `oss run repro` builds a runtime repro, and this PR's effect is a
compiler warning, which that template does not capture.

## Setup

`Repro.java` calls `new RingBufferLogEventTranslator().updateThreadValues()` directly, prints whether the
method carries `@Deprecated`, then logs twice from one pooled thread that is renamed and re-prioritised
before each event (`task-A` at priority 5, `task-B` at priority 10). `AsyncLoggerContextSelector`,
console pattern `thread=%t priority=%tp msg=%m%n`, default thread name strategy (`UNCACHED` on JDK 17).

`run.sh` compiles the class twice with `javac --release 8 -Xlint:deprecation` (the second time with
`-Werror`) and then runs it. JDK 17.0.14.

## Commands

```bash
cd log4j-pr-4467-repro
./run.sh 2.26.1 2.26.1 4.0.0
./run.sh 2.26.1 2.26.1 3.4.4
./run.sh <scratchpad>/pr4467/jars-2x-base 2x-base-953933a9b7 4.0.0
./run.sh <scratchpad>/pr4467/jars-pr-head pr-4467-head 4.0.0
./run.sh <scratchpad>/pr4467/jars-pr-head pr-4467-head 3.4.4
```

A jar directory holds `log4j-api` and `log4j-core` of the same build (`2.27.0-SNAPSHOT`, built in the
PR worktree with `./mvnw -pl log4j-core -am verify -DskipTests`); the script stops if either is missing.
`2x-base` is the PR head with `RingBufferLogEventTranslator.java` taken from `origin/2.x`.
The third argument is the LMAX Disruptor version, resolved by Maven.

## Results

| Version | Disruptor | `@Deprecated` on the method | `-Xlint:deprecation` warnings | `-Werror` exit | Second event | Verdict |
|---|---|---|---|---|---|---|
| 2.26.1 | 4.0.0 | true | 1 | 1 | `thread=task-A priority=5 msg=from task-B at priority 10` | warning, and stale thread values (#4275) |
| 2.26.1 | 3.4.4 | true | 1 | 1 | `thread=task-A priority=5 msg=from task-B at priority 10` | same |
| 2.x base `953933a9b7` | 4.0.0 | true | 1 | 1 | `thread=task-B priority=10 msg=from task-B at priority 10` | thread values fresh (#4280), warning still there |
| PR head `3a678f04d7` | 4.0.0 | false | 0 | 0 | `thread=task-B priority=10 msg=from task-B at priority 10` | PASS |
| PR head `3a678f04d7` | 3.4.4 | false | 0 | 0 | `thread=task-B priority=10 msg=from task-B at priority 10` | PASS |

The warning on 2.26.1 and on the 2.x base:

```
src/main/java/Repro.java:13: warning: [deprecation] updateThreadValues() in RingBufferLogEventTranslator has been deprecated
```

Full output in `output/<label>/disruptor-<version>/result.txt`.

## Mechanism

The runtime rows for the 2.x base and the PR head are identical: the PR changes no bytecode in the method
body. The row for 2.26.1 shows why the method cannot stay deprecated: without the per-event call the
second event carries the name and priority the thread had when the translator was created. On the 2.x
base the project's own `AsyncLogger.java:364` gets the same deprecation warning that user code gets here.
