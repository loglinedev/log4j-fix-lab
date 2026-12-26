# Issue #4275 — `AsyncLogger` ignores `Thread.setName()` changes despite the `UNCACHED` strategy since 2.25.0

**reproduced on 2.25.0 and 2.26.1; not on 2.24.3; gone on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT)**
**real issue: yes** — a regression of 2.25.0 (#3171), fixed by PR #4280 (merge commit `e076aa5f23`, unreleased), `../pr-4280/`.

https://github.com/apache/logging-log4j2/issues/4275 — closed as completed on 2026-10-01, milestone 2.26.2.

Run 2026-12-04, macOS, Java 17.0.14. This folder held only `log4j-issue-4275-repro.zip` (2026-09-01, kept as it is, not used by `run.sh`); the project, the outputs and this file were added by the workout backfill from the scenario of `../pr-4280/`.

## Command

```bash
cd log4j-issue-4275-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.24.3 2.24.3                                         # Disruptor 4.0.0, the reporter's
~/apache/log4j-wt/mvn1 ./run.sh 2.25.0 2.25.0
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-2x-4a6005db8f 2.x-4a6005db8f
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1 3.4.4                                   # Disruptor 3.4.4, the version 2.x pins
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-2x-4a6005db8f 2.x-4a6005db8f 3.4.4
```

Output: `output/<label>/disruptor-<v>/result.txt`. Each case is its own JVM with a 60 s cap.

## Scenarios

- `reporter`: `AsyncThreadNameExample.java` and `log4j2.xml` copied from the issue body, unchanged (the class sets the selector, `UNCACHED` and `enableThreadlocals=true` itself).
- The cases of `../pr-4280/` (`ThreadNameScenario.java`), described there.

## Results

| Case | 2.24.3 | 2.25.0 | 2.26.1 | `origin/2.x` `4a6005db8f` |
|---|---|---|---|---|
| reporter, second line (expected `[second-job] Executing second-job`) | `[second-job]` | **`[first-job]`** | **`[first-job]`** | `[second-job]` |
| all-uncached-threadlocals | PASS | **FAIL** `task-A` on events 2 and 3 | **FAIL** | PASS |
| all-default-strategy (no property but the selector) | PASS | **FAIL** | **FAIL** | PASS |
| all-uncached-no-threadlocals | PASS | **FAIL** | **FAIL** | PASS |
| all-uncached-vararg-translator | PASS | PASS | PASS | PASS |
| all-cached-threadlocals (`task-A` three times by design) | PASS | PASS | PASS | PASS |
| mixed `<AsyncLogger>`, thread locals on and off | PASS | PASS | PASS | PASS |

2.26.1 and the `2.x` build give the same results on Disruptor 3.4.4 and 4.0.0. The reporter's two outputs (2.24.3 and 2.25.0) are matched line for line.

## Mechanism

The thread-local `RingBufferLogEventTranslator` reads the thread name once. #3171 removed the per-event refresh under `UNCACHED` in 2.25.0; #4280 restores it. See `../pr-4280/README.md`.

## Notes

- `log4j2.enableThreadlocals=false` is not a workaround on 2.25.0 to 2.26.1: `AsyncLogger` stays on the thread-local translator unless `AsyncLoggerContext.setUseThreadLocals(false)` is called.
- Seen, not followed up: on 2.24.3 the mixed case with thread locals off prints priority 5 for event 2 (name correct); from 2.25.0 on it prints 10.
