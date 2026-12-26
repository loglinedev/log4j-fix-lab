# PR #4513 — fix: status logger property access

**crash shown on 2.26.1, gone on the PR head `26adc9351e`; a level the policy grants by name is lost on the PR head** (`ERROR` read where `INFO` / `DEBUG` was set).
**PR state:** CLOSED unmerged 2026-11-24 (duplicate of the older open PR #4428)
**Review file:** the maintainer's private review notes
**Linked issue:** #4429, folder `../issue-4429/`

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 (a security manager can still be installed there; Java 18 to 23 need `-Djava.security.manager=allow`, Java 24 has none)

https://github.com/apache/logging-log4j2/pull/4513

Written by hand in the standard layout, from the scaffolding of `repros/pr-4431/` (itself from `repros/pr-4428/`): the pack's `repro` command cannot pass the
security-manager JVM flags.

## What runs

Only `log4j-api` is on the classpath (SimpleLogger provider), so there is no core jar to pair. `Repro <mode> <expected level>`
starts `StatusLogger`, reads the fallback listener level and, in two modes, logs once through `LogManager`. One JVM per case:

| Case | Security manager | Setting |
|---|---|---|
| `control` | none | `-Dlog4j2.StatusLogger.level=INFO` |
| `deny-props` | installed by the repro, throws on `PropertyPermission("*", "read,write")` only (the issue's first step) | `-Dlog4j2.StatusLogger.level=INFO` |
| `deny-env` | installed by the repro, throws on `RuntimePermission("getenv.*")` only (the issue's second step) | env `LOG4J_STATUS_LOGGER_LEVEL=DEBUG` |
| `policy` | `-Djava.security.manager=default` with `src/main/policy/named-properties-only.policy` (grants `log4j2.*` by name, neither bulk permission) | `-Dlog4j2.StatusLogger.level=INFO` |

## Commands

```bash
cd log4j-pr-4513-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh target/head-jars pr-head-26adc9351e
```

`target/head-jars/log4j-api-2.27.0-SNAPSHOT.jar` was built in the review worktree at `26adc9351e` with
`./mvnw -pl log4j-api-test -am package -Dtest=org.apache.logging.log4j.status.StatusLoggerPropertiesUtilDoubleTest ...` and copied here;
nothing was installed into `~/.m2`. To rebuild: check out `26adc9351e`, run `./mvnw -pl log4j-api -am package -DskipTests`, copy
`log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar`. `run.sh` refuses to run when the jar directory holds no `log4j-api` jar.

## Results

| Case | Check | 2.26.1 | PR head `26adc9351e` |
|---|---|---|---|
| `control` | init, level `INFO`, `LogManager` | PASS, PASS, PASS | PASS, PASS, PASS |
| `deny-props` | `StatusLogger` init | FAIL: `ExceptionInInitializerError <- SecurityException ... ("java.util.PropertyPermission" "*" "read,write")` | PASS |
| `deny-props` | level granted by name, expected `INFO` | not reached | **FAIL: `ERROR`** |
| `deny-env` | `StatusLogger` init | FAIL: `ExceptionInInitializerError <- SecurityException ... ("java.lang.RuntimePermission" "getenv.*")` | PASS |
| `deny-env` | level granted by name, expected `DEBUG` | not reached | **FAIL: `ERROR`** |
| `policy` | `StatusLogger` init | FAIL: `ExceptionInInitializerError <- AccessControlException: access denied ("java.util.PropertyPermission" "*" "read,write")` | PASS |
| `policy` | level granted by name, expected `INFO` | not reached | **FAIL: `ERROR`** |
| `policy` | `LogManager.getLogger(...).info(...)` | not reached | PASS |

Raw: `output/<label>/result.txt`, `stdout.txt`, `stderr.txt` (stderr capped at 200,000 bytes per case; 66,379 bytes used on the head).

## Mechanism

On 2.26.1 `StatusLogger.PropertiesUtilsDouble.readAllAvailableProperties()` calls `System.getProperties()` and `System.getenv()` with no
guard, so `StatusLogger.Config` fails class initialisation. The PR head catches the `SecurityException` at both reads and treats the
denied source as empty. It never asks for a property by name, so a setting the policy does allow (`log4j2.StatusLogger.level`,
`LOG4J_STATUS_LOGGER_LEVEL`) is dropped and the fallback listener stays at its default, `ERROR`. Up to 2.22.1 such a setting was read.
The same three cases on the head of #4428 read `INFO` / `DEBUG`: see `../issue-4429/` and `../pr-4428/`.
