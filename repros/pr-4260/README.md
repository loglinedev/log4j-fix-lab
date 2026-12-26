# PR #4260 — Merge `log4j-*-java9` modules into `log4j-api` and `log4j-core`

**Verdict: no difference seen: the `META-INF/versions/9` entries, `module-info.class`, the `Multi-Release` header and a Java 17 run on the class path and on the module path are compared between 2.26.1 (Central) and the 2.x head `4a6005db8f`; the only differences come from other pull requests.**
State: MERGED into `2.x`, merge commit `c23805af3a14c5cadd95f71353c6b2c074260261` (an ancestor of `origin/2.x` `4a6005db8f`, checked with `git merge-base --is-ancestor`).
Release: unreleased (no `rel/` tag contains it).
Review file: the maintainer's private review notes
PR: https://github.com/apache/logging-log4j2/pull/4260 · run on 2026-12-04, macOS, Java 17.0.14.

A build change: the two helper modules are gone and `log4j-api` / `log4j-core` compile `src/main/java9` themselves. What a user can observe is the jar, so this folder holds the listings and one run; it makes no claim beyond them. Written by hand in the standard layout.

## Command

```bash
cd log4j-pr-4260-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-4a6005db8f 2x-head-4a6005db8f
```

`target/head-jars-4a6005db8f/` holds `log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core-2.27.0-SNAPSHOT.jar` built in the worktree at `origin/2.x` `4a6005db8f`
(`./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dcyclonedx.skip=true`, nothing installed).

`run.sh` writes, per jar, `output/<label>/<jar>-versions.txt` (`unzip -l`, `META-INF/versions` entries, at most 60), `<jar>-module.txt` (`jar --describe-module`, at most 120 lines) and `<jar>-manifest.txt`, then compiles `Repro.java` and runs it twice:
`java -cp api:core:work Repro` and `java -p api:core --add-modules org.apache.logging.log4j.core -cp work Repro`.

## Results: the jars

| | 2.26.1 | 2.x head `4a6005db8f` |
|---|---|---|
| `log4j-api` `Multi-Release` | `true` | `true` |
| `log4j-api` `META-INF/versions/9` classes | 4: `Base64Util` 1005, `ProcessIdUtil` 778, `StackLocator` 9188, `internal/DefaultObjectInputFilter` 2690 | 3: `Base64Util` 1005, `ProcessIdUtil` 778, `StackLocator` 9188 |
| `log4j-api` module | `org.apache.logging.log4j@2.26.1`, root `module-info.class` 1213 bytes | `org.apache.logging.log4j@2.27.0.SNAPSHOT`, root `module-info.class` 1265 bytes |
| `log4j-core` `Multi-Release` | `true` | `true` |
| `log4j-core` `META-INF/versions/9` classes | 6: `ExtendedStackTraceElement` 6268, `ExtendedStackTraceElementMixIn` 2766, `Log4jStackTraceElementDeserializer` 4638, `StackTraceElementMixIn` 1658, `UnsafeUtil` 1805, `UnsafeUtil$1` 1366 | the same 6, the same sizes |
| `log4j-core` module | `org.apache.logging.log4j.core@2.26.1`, root `module-info.class` 5201 bytes | `org.apache.logging.log4j.core@2.27.0.SNAPSHOT`, root `module-info.class` 5368 bytes |

The versioned entries are byte-size identical for every class both jars have. The differences, each from another change on `2.x`:

- `internal/DefaultObjectInputFilter` is gone from `versions/9` of `log4j-api`, and the descriptor has `qualified exports org.apache.logging.log4j.util.internal to org.apache.logging.log4j.core` in place of `contains org.apache.logging.log4j.util.internal`. The review file names #4365 as the change that deleted that class before this PR was rebased.
- `log4j-core`'s descriptor: `contains …appender.rolling.action.internal` is new, `requires java.rmi` is gone, `requires org.apache.commons.io static`, `tools.jackson.databind static` and `tools.jackson.dataformat.yaml static` are new. None of them is in this PR's diff.

`diff output/2.26.1/log4j-core-versions.txt output/2x-head-4a6005db8f/log4j-core-versions.txt` differs in the first line (jar name and size) only.

## Results: the run on Java 17

Identical on 2.26.1 and on the head, and identical on the class path and the module path (module `unnamed` versus `org.apache.logging.log4j` / `org.apache.logging.log4j.core`):

| Check | Observed | Verdict |
|---|---|---|
| `StackLocator`, `ProcessIdUtil`, `Base64Util`, `ExtendedStackTraceElement` loaded from | `META-INF/versions/9/…` | PASS |
| `UnsafeUtil`, `Log4jStackTraceElementDeserializer` (resource lookup, not loaded) resolve to | `META-INF/versions/9/…` | PASS |
| `StackLocatorUtil.getCallerClass(2)` from `Probe.callerClass()` | `Repro` | PASS |
| `StackLocatorUtil.calcLocation(Probe)` from `Probe.locate()` | `Repro.main` | PASS |
| `StackLocator` has a `StackWalker` field | `true` | PASS |
| `ProcessIdUtil.getProcessId()` equals `ProcessHandle.current().pid()` | `true` | PASS |

Full output in `output/<label>/result.txt`.

## Mechanism

Before: `log4j-api-java9` and `log4j-core-java9` compiled the Java 9 sources at release 9 and zipped them; `log4j-api` and `log4j-core` unpacked the zip under `META-INF/versions/9` at `prepare-package`. After: a second `maven-compiler-plugin` execution (`compile-java9`, `release 9`, `multiReleaseOutput`) over `src/main/java9` in each module. The packaged result is the same set of versioned classes.

## Not run

- Java 8 (the root classes instead of the versioned ones); the task asked for Java 17.
- Initialising `UnsafeUtil` on the module path. A first version of the probe did it by accident and got, on **both** 2.26.1 and the head, `IllegalAccessError: … UnsafeUtil$1 (in module org.apache.logging.log4j.core) cannot access class sun.misc.Unsafe (in module jdk.unsupported) because module org.apache.logging.log4j.core does not read module jdk.unsupported`. It is the same before and after this PR, so it is not this PR's; it is noted here and not looked into.
- An IDE import, and the `log4j-core` revert test the review lists as not run.
