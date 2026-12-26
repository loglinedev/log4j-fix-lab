# Issue #4362 — OnStartupTriggeringPolicy rolls a file created by the same JVM when a second LoggerContext starts (2.25.2+)

Reporter: MartijnVisser, 2026-09-28. Closed 2026-11-04 by #4372 (`49ed76ba35`, on `2.x`, first release 2.27.0).
Checked for the review of the closed duplicate PR #4398.

`log4j-issue-4362-repro/`: the reporter's `Log4jRepro.java` and `log4j2.properties`, unchanged. Each run prints
`jvmStart<TAB>fileCreation<TAB>exposed<TAB>rolled`.

```
cd log4j-issue-4362-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-8ad4502f58 pr-4398-head-8ad4502f58
~/apache/log4j-wt/mvn1 ./run.sh head target/jars-2x-4a6005db8f origin-2.x-4a6005db8f
```

Results of 2026-12-04, 40 runs each, JDK 17.0.14, macOS:

| JVM started in | 2.26.1 | PR #4398 head `8ad4502f58` | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| first half of a second | 19 of 19 rolled | 0 of 19 | 0 of 21 |
| second half of a second | 15 of 21 rolled | 15 of 21 | 14 of 19 |
| all | 34 of 40 | 15 of 40 | 14 of 40 |

Verdict: **reproduced on 2.26.1.** The reported case (first half of the second) is **fixed by the PR head and by `origin/2.x`**.
**Not fully fixed on either:** on this machine `creationTime()` is in whole seconds, and a start in the second half of the
second still rolls the file. Not checked on Linux.
