# PR #4390 — Fix scope for log4j-slf4j2-impl bridge in library testing docs

Verdict: the PR's wording (`testRuntimeOnly`) is right on 2.26.1. With the page's current wording (`runtimeOnly`) the library publishes `log4j-slf4j2-impl` as a runtime dependency, and `log4j-core` comes with it.

- State: CLOSED without merge by its author (2026-10-18), base `2.x`, head `9e92dc2334` (the change is commit `89dc114536`)
- Merge commit: none; nothing replaced it. `origin/2.x` `4a6005db8f` and `origin/main` `f8fe2dedd2` still say `runtimeOnly` at `getting-started.adoc:385` (2026-12-04)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4390
- Linked issue: none, so no `issue-<N>` folder

Written by hand in the standard layout: `oss run ... repro` and `oss run ... pr --checkout --install` do not fit a docs-only PR, there is no jar to build from the head. "Release" and "head" here are the two wordings of the page, both run on the released 2.26.1 jars.

## Command

    cd log4j-pr-4390-repro
    ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1            # Maven pass
    GRADLE=1 ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1   # Maven pass and the Gradle check

`run.sh <version>` builds one small library (`log4j-api` and `slf4j-api` compile, `log4j-core` test, as the page says) twice: `-Dbridge.scope=runtime` is the page today, `-Dbridge.scope=test` is the page after the PR. For each it runs the one test and prints `dependency:tree` for the runtime and the test scope. With `GRADLE=1` the `gradle-check/` project declares the bridge with the exact word from the page (`runtimeOnly`, then `testRuntimeOnly`) and prints the classpaths and the published pom.

## Results, 2026-12-04, Log4j 2.26.1, JDK 17, Maven 3.9.16

| Wording | Test (SLF4J call reaches Log4j Core) | Bridge on the library's runtime tree | In the published pom (Gradle) |
|---|---|---|---|
| before, `runtimeOnly` / scope `runtime` | 1 run, 0 failures | yes: `log4j-slf4j2-impl:2.26.1:runtime`; Gradle `runtimeClasspath` also has `log4j-core:2.26.1` through it | yes, `<scope>runtime</scope>` |
| after, `testRuntimeOnly` / scope `test` | 1 run, 0 failures | no: only `log4j-api` and `slf4j-api` | no |

Outputs: `output/maven-2.26.1-bridge-scope-runtime.txt`, `output/maven-2.26.1-bridge-scope-test.txt`, `output/gradle-2.26.1-runtimeOnly.txt`, `output/gradle-2.26.1-testRuntimeOnly.txt`.

## Mechanism

The test passes with both wordings, because a runtime dependency is on the test classpath too. The difference is what the library hands to its users. A runtime dependency is transitive: every application that uses the library gets the SLF4J-to-Log4j bridge, and with it `log4j-core`, whether it wants Log4j Core or not. The callout next to the line says the bridge is "only needed in test scope", the Maven tab above it uses `<scope>test</scope>`, and the `log4j-core` line of the same Gradle section uses `testRuntimeOnly`.

Nothing here is committed. The run added no artifact to `~/.m2` that was not there; Gradle used its own cache under `~/.gradle`. `gradle-check/build` and `gradle-check/.gradle` are build output.
