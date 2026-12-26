# PR #4423 — putIfAbsent results and null arguments in AbstractConfiguration logger mutators

Closed unmerged 2026-10-25; its commit moved into #4419 (merged as `37374d9fac`). Head `9249a5af27`.
Review: the maintainer's private review notes

`log4j-pr-4423-repro/`: `Repro` calls `Logger.addAppender`, `addFilter`, `setAdditive` and the three
`Configuration` methods directly, with a duplicate appender name and with null arguments.

```
cd log4j-pr-4423-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-9249a5af27 pr-4423-head-9249a5af27
~/apache/log4j-wt/mvn1 ./run.sh head target/jars-2x-4a6005db8f origin-2.x-4a6005db8f
```

Results of 2026-12-04, JDK 17.0.14 (`output/run-<label>.txt`):

| | 2.26.1 | PR head `9249a5af27` | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| second appender instance under a taken name: who gets the event | given | registered, with a status warning | given |
| `addLoggerFilter(null, filter)` | NullPointerException | returns | returns |
| `setLoggerAdditive(null, false)` | NullPointerException | returns | returns |
| two filters on a logger without its own LoggerConfig | 1 config, 2 filters | same | same |
| after `context.stop()`: the given duplicate stopped | no | no | no |

- Verdict: the null checks behave the same on the head and on `origin/2.x`.
- The head differs in one place: it attaches the registered appender instead of the given one. #4419 reverted
  that (`3245e87948`) after `org.apache.log4j.LoggerTest` `testAdditivity2` / `testAdditivity3` failed; they fail
  on this head too and pass with the `origin/2.x` class.

Jars: `target/head-jars-9249a5af27/` was built from the PR head with
`./mvnw -pl log4j-core-test -am package -Dtest=…AbstractConfigurationTest`; `target/jars-2x-4a6005db8f/` is a copy of
`repros/issue-4262/log4j-issue-4262-repro/target/jars-2x-head-4a6005db8f/` (api and core always from the same build).
