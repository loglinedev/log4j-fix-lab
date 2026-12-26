# Issue #3155 — Missing/Faulty Logic in AbstractConfiguration for addLoggerAppender / addLoggerFilter / setLoggerAdditive

Reporter: JWT007, 2024-11-03, on 2.24.1 (a code-reading report, no reproducer in the issue).
Closed 2026-11-04 by #4419 (`37374d9fac`, on `2.x`, first release 2.27.0). Checked for the review of the closed PR #4423.

`log4j-issue-3155-repro/`: `Repro` checks the two things the report names that can be observed from outside.

```
cd log4j-issue-3155-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-9249a5af27 pr-4423-head-9249a5af27
~/apache/log4j-wt/mvn1 ./run.sh head target/jars-2x-4a6005db8f origin-2.x-4a6005db8f
```

Results of 2026-12-04, JDK 17.0.14 (`output/run-<label>.txt`):

| | 2.26.1 | PR #4423 head `9249a5af27` | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| point 1: the appender attached is the one the configuration holds | FAIL | PASS | FAIL |
| side note 1: `addLoggerFilter(null, filter)` returns | FAIL (NPE) | PASS | PASS |
| side note 1: `setLoggerAdditive(null, false)` returns | FAIL (NPE) | PASS | PASS |

Verdict: **reproduced on 2.26.1** (all three). **Side note 1 is fixed by the PR head and by `origin/2.x`.**
**Point 1 is fixed by the PR head only**, by attaching the registered instance, a change #4419 took back out
because it broke the Log4j 1.2 bridge tests; on `origin/2.x` point 1 is left as it was, by that decision.
The redundant `setParents()` / `updateLoggers()` calls the report mentions are not observable from this program;
the unit tests of #4419 cover them.
