# Issue #4429 — Fix `StatusLogger` crash when property access is denied

**reproduced on 2.26.1** with the reporter's exact steps (a security manager that denies `PropertyPermission("*", "read,write")`, or
`RuntimePermission("getenv.*")`, then `StatusLogger.getLogger()`): `ExceptionInInitializerError` in both cases.
**PR #4431 head `23d1e62312` (closed unmerged): fixes the crash, not the whole issue**: `StatusLogger` starts, but a level granted by name is read as `ERROR`.
**PR #4513 head `26adc9351e` (closed unmerged): fixes the crash, not the whole issue**: the same result as #4431, level read as `ERROR`.
**PR #4428 head `0230666664` (open): fixes it**: `StatusLogger` starts and the level granted by name is read.

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 (a security manager can still be installed there)

https://github.com/apache/logging-log4j2/issues/4429

Written by hand in the standard layout, from the scaffolding of `repros/pr-4428/`: the pack's `repro` command cannot install a security manager.

## The reporter's input, unchanged

> `StatusLogger.PropertiesUtilsDouble#readAllAvailableProperties` calls `System.getProperties()` and `System.getenv()` without catching `SecurityException`.
> Under a security manager denying either, `StatusLogger` fails to initialize and the API breaks with it.
> Reproduce: install a security manager denying `PropertyPermission("*", "read,write")` or `RuntimePermission("getenv.*")`, then call `StatusLogger.getLogger()`.

## What runs

`log4j-issue-4429-repro/src/main/java/Repro.java`, only `log4j-api` on the classpath, one JVM per case:

| Case | Security manager | Setting |
|---|---|---|
| `control` | none | `-Dlog4j2.StatusLogger.level=INFO` |
| `deny-props` | installed by the repro, throws on `PropertyPermission("*", "read,write")` only | `-Dlog4j2.StatusLogger.level=INFO` |
| `deny-env` | installed by the repro, throws on `RuntimePermission("getenv.*")` only | env `LOG4J_STATUS_LOGGER_LEVEL=DEBUG` |

The reporter's steps are already the minimal case: one permission denied, one call. The second check in each case (the level) is what
2.22.1 still did under the same denial: read a property the policy allows by name.

## Commands

```bash
cd log4j-issue-4429-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh target/pr-4431-head-jars pr-4431-head-23d1e62312
~/apache/log4j-wt/mvn1 ./run.sh target/pr-4513-head-jars pr-4513-head-26adc9351e
~/apache/log4j-wt/mvn1 ./run.sh target/pr-4428-head-jars pr-4428-head-0230666664
```

The head jars (`log4j-api-2.27.0-SNAPSHOT.jar`) were built in the review worktree and copied in; nothing was installed into `~/.m2`.
`pr-4431-head-jars`: the tree at `23d1e62312`. `pr-4513-head-jars`: the tree at `26adc9351e`. `pr-4428-head-jars`: the same tree with `StatusLogger.java` taken from `0230666664`
(`git show 0230666664:<path> > <path>`, then `./mvnw -pl log4j-api -am package -DskipTests`, then `git checkout -- <path>`); the class
holds `readEach` (`strings`). `run.sh` refuses to run when the jar directory holds no `log4j-api` jar.

## Results

| Case | Check | 2.26.1 | #4431 head `23d1e62312` | #4513 head `26adc9351e` | #4428 head `0230666664` |
|---|---|---|---|---|---|
| `control` | init, level `INFO`, `LogManager` | PASS | PASS | PASS | PASS |
| `deny-props` | `StatusLogger.getLogger()` | FAIL: `ExceptionInInitializerError <- SecurityException ... ("java.util.PropertyPermission" "*" "read,write")` | PASS | PASS | PASS |
| `deny-props` | level granted by name, expected `INFO` | not reached | FAIL: `ERROR` | FAIL: `ERROR` | PASS: `INFO` |
| `deny-env` | `StatusLogger.getLogger()` | FAIL: `ExceptionInInitializerError <- SecurityException ... ("java.lang.RuntimePermission" "getenv.*")` | PASS | PASS | PASS |
| `deny-env` | level granted by name, expected `DEBUG` | not reached | FAIL: `ERROR` | FAIL: `ERROR` | PASS: `DEBUG` |

Raw: `output/<label>/result.txt`, `stdout.txt`, `stderr.txt` (stderr capped at 200,000 bytes per case).

## Mechanism

`StatusLogger.Config` reads its settings once, in a static initialiser, through `PropertiesUtilsDouble.readAllAvailableProperties()`.
On 2.26.1 (and since 2.23.0) that method calls `System.getProperties()` and `System.getenv()` unguarded; either `SecurityException`
fails class initialisation. #4431 and #4513 catch both and use an empty source. #4428 catches both and then reads the ten documented
property names and five variable names one by one.
