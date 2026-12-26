# PR #4398 — OnStartupTriggeringPolicy and a file created by the same JVM

Closed unmerged 2026-10-15 as a duplicate of #4372 (merged as `49ed76ba35`). Head `8ad4502f58`.
Review: the maintainer's private review notes

`log4j-pr-4398-repro/`: `Repro` starts two `LoggerContext`s on one `RollingFile` with `OnStartupTriggeringPolicy`,
writes one event from the first, then reports whether the second rolled the file. `Rounding` prints the comparison table.
The second loop sets `-DcreateOnDemand=true`.

```
cd log4j-pr-4398-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-8ad4502f58 pr-4398-head-8ad4502f58
~/apache/log4j-wt/mvn1 ./run.sh head target/jars-2x-4a6005db8f origin-2.x-4a6005db8f
```

Results of 2026-12-04, JDK 17.0.14, macOS (`output/<label>/result.txt`):

| | 2.26.1 | PR head `8ad4502f58` | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| runs with the rounded file time below the JVM start | 25 of 30 | 25 of 30 | 25 of 30 |
| the JVM's own file rolled | 25 | 10 | 10 |
| `createOnDemand="true"`: rolled | 10 of 10 | 10 of 10 | 10 of 10 |

- Verdict: the head and `origin/2.x` behave the same. Both stop the rolls where the JVM started in the first half of a second.
- Still rolled on both: runs where the JVM started in the second half of a second (on this machine `creationTime()` is in whole seconds), and every `createOnDemand="true"` run (file time `0`).

Jars: `target/head-jars-8ad4502f58/` was built from the PR head with
`./mvnw -pl log4j-core-test -am package -Dtest=…OnStartupTriggeringPolicyTest`; `target/jars-2x-4a6005db8f/` is a copy of
`repros/issue-4262/log4j-issue-4262-repro/target/jars-2x-head-4a6005db8f/`. Rebuild either with the same command at that commit
and copy `log4j-api/target/*.jar` and `log4j-core/target/*.jar` (api and core always from the same build).
