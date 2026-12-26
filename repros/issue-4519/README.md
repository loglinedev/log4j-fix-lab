# Issue #4519 — Java 9+ tests in `log4j-api-test` are skipped in every CI build

**Reproduced on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT): with `CI=true` the two `ObjectInputFilter` tests of `SerializationUtilTest` are skipped, because `default-test` forks on Java 8 and no other Surefire execution exists.**
**PR #4523 at head `e60593b894` fixes it:** both tests run on the build JDK in a second execution, `test-serial-filter`; no test that ran before stops running and none runs twice.

2.26.1 is not a column. The issue is about which tests a CI build of the source tree runs, not about a released jar, so there is nothing to run against a release.

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · Maven on JBR 17.0.14 · Java 8 toolchain Zulu 8 (1.8.0_504, arm64)

## Reporter's input

The issue gives no command. It names the two tests
(`SerializationUtilTest.readWrappedObjectUsesObjectInputFilterOfOuterStream` and
`…OfOuterFilteredStream`, both `@EnabledForJreRange(min = JRE.JAVA_9)`), the cause (the
`java8-tests` profile of `log4j-parent`, active when `env.CI=true`, puts `default-test` on a Java 8
toolchain) and the CI line `Tests run: 25, Failures: 0, Errors: 0, Skipped: 2` from `2.25.x`.

The reporter's exact case is a CI build, so the reproduction is the tree's own build, run the way CI
runs it: `apache/logging-parent` `build-reusable.yaml@gha/v0` runs
`./mvnw --show-version --batch-mode --errors --no-transfer-progress -DtrimStackTrace=false -DinstallAtEnd=true clean install`
with Zulu 8 and 17 installed and `CI=true`. Here the goal is `clean verify` on `-pl log4j-api-test -am`
(nothing is installed into `~/.m2`).

The same line in real CI: `2.x` build run 46461843613 (`4a6005db8f`, ubuntu job 142081141987),
`default-test @ log4j-api-test`, toolchain `Java_Zulu_jdk/8.0.514-1`:
`Tests run: 25, Failures: 0, Errors: 0, Skipped: 2 … -- in …SerializationUtilTest`, module total
`Tests run: 956, Failures: 0, Errors: 0, Skipped: 4`, then Failsafe `java9-variant-tests` `Tests run: 6`.
The local `ci17` run below gives the same three numbers.

Written by hand in the standard layout, not with `oss run --pack`: there is no application.
`pom.xml` only says so. `run.sh` does the work.

## Command

```bash
cd log4j-issue-4519-repro
~/apache/log4j-wt/mvn1 ./run.sh origin/2.x 2.x-4a6005db8f                                    # base
~/apache/log4j-wt/mvn1 ./run.sh e60593b894800ed47d59856267d77278add79562 pr-head-e60593b894   # PR #4523 head
python3 -I src/compare.py ../output/2.x-4a6005db8f/ci17.tsv ../output/pr-head-e60593b894/ci17.tsv
```

`run.sh <ref> [label]` resolves the ref in `~/apache/logging-log4j2` (`LOG4J_REPO`), exports that
commit with `git archive` into `target/src-<sha>/` (no worktree, no checkout), and builds
`log4j-api-test` there once per mode. To get the PR head as a ref again:
`git -C ~/apache/logging-log4j2 fetch origin pull/4523/head` and pass `FETCH_HEAD`.

| Mode | `CI` | Maven runs on | Test JVMs |
|---|---|---|---|
| `ci17` | `true` | JBR 17.0.14 | `default-test` on the Java 8 toolchain, everything else on 17: the shape of the real CI |
| `local17` | unset | JBR 17.0.14 | 17 |
| `local21` | unset | JBR 17.0.14 | Microsoft 21.0.12.1, through Surefire's `-Djvm=` |
| `local22` | unset | JBR 17.0.14 | Temurin 22.0.2, through Surefire's `-Djvm=` |

Maven itself cannot run on 21 or 22: the build's enforcer rule allows `[17,18)` only
(`Detected JDK version 21.0.12-1 … is not in the allowed range [17,18)`, first attempt of this
run). Java 8 cannot run Maven either, so 8 appears only as the toolchain of `ci17`.

`src/toolchains.xml` is a scratch toolchains file passed with `-t`. The user's
`~/.m2/toolchains.xml` points Java 8 at an x86_64 Temurin that does not start on this arm64 Mac
and was not touched.

`src/report.py` reads the Maven log (execution ids, toolchain lines, `Tests run` lines) and the
Surefire and Failsafe XML reports (`java.version` of the forked JVM, one row per test method) and
writes `output/<label>/<mode>.txt` and `<mode>.tsv`. `src/compare.py` compares two `.tsv` files.

## Results

Which JDK each execution really used is the `java.version` property in the Surefire report
header, not the pom.

### `ci17` (the CI shape)

| Ref | Execution | Fork JDK | Classes | Tests run | Failures | Errors | Skipped |
|---|---|---|---:|---:|---:|---:|---:|
| `origin/2.x` `4a6005db8f` | `surefire:default-test` | 1.8.0_504 | 73 | 956 | 0 | 0 | 4 |
| | `failsafe:java9-variant-tests` | 17.0.14 | 1 | 6 | 0 | 0 | 0 |
| PR head `e60593b894` | `surefire:default-test` | 1.8.0_504 | 73 | 954 | 0 | 0 | 2 |
| | `surefire:test-serial-filter` | 17.0.14 | 1 | 2 | 0 | 0 | 0 |
| | `failsafe:java9-variant-tests` | 17.0.14 | 1 | 6 | 0 | 0 | 0 |

- Base, skipped: the two `SerializationUtilTest` filter tests (`SerializationUtilTest: run 25, skipped 2`) and two `Unbox2ConfigurableTest` tests.
- Head, skipped: the two `Unbox2ConfigurableTest` tests only. `test-serial-filter` runs `SerializationUtilTest` with 2 tests, 0 skipped, and prints no toolchain line.
- `compare.py`: test methods run, base 958, head 960. Run at base and not at head: 0. Run at head and not at base: the 2 filter tests. Run more than once: 0 at base, 0 at head.

### `local17`, `local21`, `local22`

| Ref | Execution | 17.0.14 | 21.0.12.1 | 22.0.2 |
|---|---|---|---|---|
| `origin/2.x` | `surefire:default-test` | 956 run, 3 skipped | 956 run, 3 skipped | 956 run, 3 skipped |
| | `failsafe:java9-variant-tests` | 6 run | 6 run | 6 run |
| PR head | `surefire:default-test` | 954 run, 3 skipped | 954 run, 3 skipped | 954 run, 3 skipped |
| | `surefire:test-serial-filter` | 2 run, 0 skipped | 2 run, 0 skipped | 2 run, 0 skipped |
| | `failsafe:java9-variant-tests` | 6 run | 6 run | 6 run |

- Skipped on all three JDKs, base and head alike: `StackLocatorUtilTest#testStackTraceEquivalence` (`@EnabledOnJre(JRE.JAVA_8)`) and the two `Unbox2ConfigurableTest` tests.
- `compare.py`, each of the three: 959 test methods run at base and at head; none lost, none new, none run twice; the two filter tests move from `default-test` to `test-serial-filter` on the same JDK.

Every build ended `BUILD SUCCESS`. Outputs: `output/2.x-4a6005db8f/` and
`output/pr-head-e60593b894/` (`<mode>.log`, `<mode>.txt`, `<mode>.tsv`), `output/compare-<mode>.txt`.

## Mechanism

`log4j-parent/pom.xml` has a profile `java8-tests`, active when `env.CI=true`, that sets
`jdkToolchain [1.8, 9)` on the Surefire execution `default-test` and on nothing else. On
`origin/2.x`, `log4j-api-test` has that one Surefire execution, so every Surefire test of the module
forks on Java 8 in CI, where JUnit disables the two `@EnabledForJreRange(min = JRE.JAVA_9)` tests.
Failsafe `java9-variant-tests` has no toolchain and runs on 17, but it includes only
`util/java9/*IT.java`.

PR #4523 tags the two tests `serialization`, excludes that tag from `default-test`, and adds a
second execution `test-serial-filter` with `<groups>serialization</groups>` and no toolchain.

The deliberate-failure runs (a broken assertion, and the `copyObjectInputFilter` call removed
from `SerializationUtil`) were done in the PR worktree and are recorded in the review file
the maintainer's private review notes,
`## Verified in this session`. Their Maven logs (`wt-W0…` to `wt-W13….log`), the two helper scripts
(`wt.sh`, `exp.sh`) and the trial IT class are kept in `output/worktree-runs/`. The scripts point at
the PR worktree `~/apache/log4j-wt/pr4523`, which was removed after the review; to rerun them, check
the PR out again and change the path in both.

| Run (CI shape, `-Dtest=…SerializationUtilTest`) | `origin/2.x` pom and test | PR head |
|---|---|---|
| one filter assertion broken | `Tests run: 25 … Skipped: 2`, `BUILD SUCCESS` | `test-serial-filter`: `Tests run: 2, Failures: 1`, `BUILD FAILURE` |
| `copyObjectInputFilter(in, ois)` removed from `SerializationUtil` | `Tests run: 25 … Skipped: 2`, `BUILD SUCCESS` | `test-serial-filter`: `Tests run: 2, Failures: 2`, `BUILD FAILURE` |

## Housekeeping

- `target/src-4a6005db8f/` and `target/src-e60593b894/` are the exported trees with their build
  output (86 MB together); they can be deleted, `run.sh` exports again.
- Nothing was installed into `~/.m2` by these runs (`verify`, not `install`). Maven may have
  downloaded plugin or dependency jars it did not have; none was removed.
- Nothing here is committed.
