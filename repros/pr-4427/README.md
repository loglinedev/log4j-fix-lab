# PR #4427: JUnit 5 `SecurityManagerExtension` in `log4j-api-test` (#4430)

Written by hand: `oss run … pr 4427 --checkout --install` checks out in the main log4j2 checkout and installs
snapshots, and both were off limits for this run. The release run resolves `log4j-api` and `log4j-api-test`
from Maven Central (same version for both). The head run uses the jars built in the PR worktree
(`run.sh head <clone> <label>`), never `~/.m2` snapshots. Tests are compiled with `javac` and run with the
JUnit Platform console launcher 1.14.4, Jupiter engine only, as a downstream Jupiter-only build would.

```bash
JAVA_HOME=<jdk 17> log4j-pr-4427-repro/run.sh 2.26.1
JAVA_HOME=<jdk 21> log4j-pr-4427-repro/run.sh 2.26.1 2.26.1-java21
JAVA_HOME=<jdk 17> log4j-pr-4427-repro/run.sh head <clone of PR head> pr-head-16ab707b1c-java17
JAVA_HOME=<jdk 21> log4j-pr-4427-repro/run.sh head <clone of PR head> pr-head-16ab707b1c-java21
JAVA_HOME=<jdk 21> log4j-pr-4427-repro/run.sh head <clone with the try/catch removed> pr-head-without-abort-java21
```

| Scenario | 2.26.1 (Java 17 and 21) | PR head `16ab707b1c`, Java 17 | PR head, Java 21 | head without the `UnsupportedOperationException` catch, Java 21 |
|---|---|---|---|---|
| S0 downstream JUnit 4 test with `SecurityManagerTestRule`, Jupiter engine only | compiles; 0 tests found | compiles; 0 tests found | compiles; 0 tests found | same |
| S1 downstream JUnit 5 test with `@RegisterExtension SecurityManagerExtension` | does not compile: `cannot find symbol class SecurityManagerExtension` | 1 test successful; manager is `null` again after the class | 1 test aborted; manager `null` after | 1 test failed: `UnsupportedOperationException: The Security Manager is deprecated and will be removed in a future release` |

Mechanism: the JUnit 4 rule only works under the vintage engine, so a Jupiter-only build silently runs none of
the tests that use it (S0, the state #4430 describes for `log4j-api-test` itself). The PR adds a Jupiter
extension that installs the given manager before each test and restores the previous one after. On a JVM that
refuses `System.setSecurityManager` (Java 18+ without `-Djava.security.manager=allow`) it aborts the test
instead of failing it.

Outputs: `output/2.26.1/`, `output/2.26.1-java21/`, `output/pr-head-16ab707b1c-java17/`,
`output/pr-head-16ab707b1c-java21/`, `output/pr-head-without-abort-java21/`.

Nothing here is committed or pushed.
