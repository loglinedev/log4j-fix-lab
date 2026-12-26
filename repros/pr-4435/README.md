# PR #4435: prevent recursive `ScriptFilter` evaluation (#3335)

Written by hand: `oss run … pr 4435 --checkout` checks out in the main log4j2 checkout, which was in use;
the review ran in the worktree `~/apache/log4j-wt/pr4435`. The release run resolves jars from Maven Central.
The head run takes a directory holding the `log4j-api`, `log4j-core` and `log4j-jul` jars built from the PR
head (`./mvnw -pl log4j-core-test -am package`, `./mvnw -pl log4j-jul -am package -DskipTests`), never
`~/.m2` snapshots. Third-party jars are the same in both runs: Groovy JSR-223 4.0.33, Nashorn 15.7, JDK 17.

```bash
log4j-pr-4435-repro/run.sh 2.26.1
log4j-pr-4435-repro/run.sh head <dir with the three head jars> pr-head-9ac5ed590a
```

Each scenario is its own JVM. The application logs `first` and `second` at INFO to a console appender.
`ScriptFilter` has no attributes (`onMatch=NEUTRAL`, `onMismatch=DENY`) unless noted. S2 to S4 run with
`-Djava.util.logging.manager=org.apache.logging.log4j.jul.LogManager`.

| Scenario | 2.26.1 | PR head `9ac5ed590a` (2026-12-03) and `ff7ec69519` (rerun 2026-12-23, same results; S5 on 2.26.1 wrote 848 copies in the rerun) |
|---|---|---|
| S1 global filter, Groovy script calls `logger.info(...)` (Log4j API) | `StackOverflowError` out of `logger.info("first")` | `first`, `second`, ends normally |
| S2 global filter, Groovy script calls JUL `Logger.info(...)` | `StackOverflowError` | `first`, `second` |
| S3 global filter, Groovy script calls JUL `Logger.isLoggable(INFO)` | `StackOverflowError` | `first`, `second` |
| S4 global filter, Nashorn script `true;` (the engine calls JUL itself, the #3335 case) | `StackOverflowError` | `first`, `second` |
| S5 filter under `<Root>`, Groovy script logs through `LogManager.getLogger("nested")` | no exception, but 846 copies of the script's message for two events, and one status `ERROR An exception occurred processing Appender CONSOLE` (2,901 output lines) | `first`, `second` |
| S6 global filter with `onMatch=NEUTRAL onMismatch=NEUTRAL`, script calls `logger.info(...)` | `StackOverflowError` | the script's message, then the event, for each of the two events |

Mechanism: `ScriptFilter` ran its script on every `isEnabled` and log call. A script, or a script engine,
that logs came back into the same filter on the same thread. The PR puts all four `filter` overloads through
one `evaluate` method with a per-instance `ThreadLocal` flag; a nested call on the same thread returns
`onMismatch` without running the script. So with the default `onMismatch=DENY` the script's own message is
dropped (S1 to S5), and with `NEUTRAL` it goes through the level check and is logged (S6).

Outputs: `output/2.26.1/`, `output/pr-head-9ac5ed590a/`. `result.txt` holds the per-scenario summary
(distinct console lines with counts, status logger lines, the `RESULT` line); `S<n>.first200.txt` the first
200 raw lines. The run script never stores the full stream: S5 on 2.26.1 prints thousands of lines.
