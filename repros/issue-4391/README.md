# Issue #4391 — RollingFileManager keeps one non-daemon thread per appender after a rollover, so the JVM does not exit

**Verdict: reproduced on `2.x` one commit before the fix (`1f23510d85^`): 30 idle `RollingFileManager` threads, JVM killed at the 20 s cap. Not reproducible on 2.26.1, as the issue says: no release has #4165. Fixed by PR #4392 (head `dbc68465ba`, merged as `1f23510d85`) and still fixed on `origin/2.x` `4a6005db8f`.**

https://github.com/apache/logging-log4j2/issues/4391 · run 2026-12-04 (IST) · fix checked in `../pr-4392/`

## The reporter's case

The issue gives no program, only the claim: "With 30 rolling appenders, 2.26.1 leaves no such threads and the JVM exits. `2.x` leaves 30 and the JVM keeps running." `log4j-issue-4391-repro` is that case: `log4j2.xml` has 30 `RollingFile` appenders (`SizeBasedTriggeringPolicy size="1 KB"`, `.gz` pattern), all on the root logger. `Repro` logs 40 lines (each appender rolls twice), sleeps 3 s, counts the live non-daemon threads whose name contains `RollingFileManager`, and returns from `main` without `LogManager.shutdown()`.

The minimal case, one appender, is `../pr-4392/log4j-pr-4392-repro` (`run-exit.sh … idle`).

## Commands

```bash
cd log4j-issue-4391-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
for c in prefix-1f23510d85-parent head-dbc68465ba 2x-4a6005db8f; do
  ~/apache/log4j-wt/mvn1 ./run.sh $PWD/target/jars/$c $c
done
```

`run.sh <version | jars dir> [label]` polls the process every 0.5 s for at most 20 s and kills it at the cap; it refuses to reuse an output folder. The jars under `target/jars/` are copies of the ones in `../pr-4392/log4j-pr-4392-repro/target/jars/`; that README says how each was built.

## Results

| Build | Control: 30 appenders rolled | Idle `RollingFileManager` threads 3 s after the last rollover | JVM exits after `main` returns |
|---|---|---|---|
| 2.26.1 (Maven Central) | 60 `.gz` | 0 | exits, 3.4 s |
| `2.x` before the fix (`1f23510d85^` file on the PR head) | 60 `.gz` | **30** (`Log4j2-TF-1-RollingFileManager-1`, `Log4j2-TF-10-RollingFileManager-10`, …) | **killed at the 20 s cap** |
| PR head `dbc68465ba` | 60 `.gz` | 0 | exits, 3.4 s |
| `origin/2.x` `4a6005db8f` | 60 `.gz` | 0 | exits, 3.5 s |

Outputs: `output/<label>/result.txt` and `app-stdout.txt`.

## Mechanism

#4165 (`7775e125ae`, unreleased) replaced `new ThreadPoolExecutor(0, Integer.MAX_VALUE, 0, MILLISECONDS, new EmptyQueue(), threadFactory)` with `new ScheduledThreadPoolExecutor(1, threadFactory)`. Its one core thread never ends and is non-daemon. #4392 builds the executor with core size 0 and a 1 s keep-alive.
