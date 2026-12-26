# PR #4498: Bump com.github.luben:zstd-jni from 1.5.7-24 to 1.5.7-26

**Verdict, 2026-12-04:** the bump changes nothing a `.zst` rollover can see. 1.5.7-24 and 1.5.7-26 give the same result in all 25 version pairs run, with the same archive bytes (same SHA-256 and size for every archive). No `NoSuchMethodError`, `NoClassDefFoundError`, empty `.zst` or unequal decompression is caused by the bump. Every failing cell below fails the same way with 1.5.7-24: it is issue #4487 (unreleased `2.x` code, fixed by PR #4511) or a commons-compress requirement.

- PR: https://github.com/apache/logging-log4j2/pull/4498 (dependabot, base `2.x`), head `f1ce99f38149e48ec4815db1bc23d8749587dae6`
- No linked issue, so there is no `repros/issue-<N>/` folder for this PR.
- Review: the maintainer's private review notes
- **Platform: macOS arm64 only** (`darwin/aarch64/libzstd-jni-*.dylib`). zstd-jni loads a native library per platform; nothing here says anything about Linux, Windows or x86_64.
- This folder was written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4498` stopped with `scenario source not found: …/ExceptionScenario.java`. The project is the one from `repros/pr-4511/`, copied, with `JAVA` and `JAVA_OPTS` added to `run.sh`.

## What a cell is

`Repro.java` starts nine `RollingFile` appenders (five `.zst` cases: default level, 5, -5, 22, 23; four controls: `.bz2`, `.deflate`, `.xz`, `.gz`), forces two rollovers each, then checks every archive: not empty, decompressed with commons-compress and compared byte for byte with what was logged, no uncompressed leftover. `run.sh` then decompresses every `.zst` again with the `zstd` 1.5.7 command line and compares bytes. PASS means all of it for the five `.zst` cases and the four controls.

## Layout

- `log4j-pr-4498-repro/pom.xml`: properties `log4j.version`, `commons-compress.version`, `zstd.version` (default 1.5.7-26), `xz.version`
- `log4j-pr-4498-repro/run.sh <log4j version | jars dir> <commons-compress> <zstd-jni> [label]`: one cell; `JAVA=<path to java>` and `JAVA_OPTS` choose the JVM
- `log4j-pr-4498-repro/matrix.sh <prefix> <log4j version | jars dir> "<commons-compress versions>" "<zstd-jni versions>"`: writes `output/matrix-<prefix>.md`
- `log4j-pr-4498-repro/target/jars-pr4498-f1ce99f381/`: `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT built from the PR head. Rebuild: in a checkout of the head, `./mvnw -pl log4j-core -am package -DskipTests`, then copy the two jars here.
- `log4j-pr-4498-repro/target/jars-pr4511-1e12096979/`: the same pair from the #4511 head (copied from `repros/pr-4511/`)
- `output/<prefix>-cc<version>-zstd<version>/`: `result.txt`, `status.txt` (StatusLogger, capped at 60 kB), `classpath.txt`, `zstd-cli.txt`, the archives; `output/short-pass/` is the one-cell pass run before the matrix

The `log4j-core` jar is the same code for every zstd-jni column: `log4j-core` has no zstd-jni dependency, so the PR's pom line does not change the jar. The bump is exercised by the zstd-jni column.

## Matrix, 2026-12-04, 138 cells

Run through `~/apache/log4j-wt/mvn1`, one JVM at a time. Java 17.0.14 unless the table says Java 22.0.2 (multi-release jar; which binding the jar chose was not inspected).

(eval):1: command not found: f1ce99f381
| #4498 head f1ce99f381, Java 17: commons-compress ↓ / zstd-jni → | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.17 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.18 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.21 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.26.2 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.27.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.28.0 | **FAIL** | PASS | PASS | PASS | PASS | PASS |

| 2.26.1, Java 17: commons-compress ↓ / zstd-jni → | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.17 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.18 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.21 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.26.2 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.27.1 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.28.0 | **FAIL** | PASS | PASS | PASS | PASS | PASS |

(eval):1: command not found: 1e12096979
| #4511 head 1e12096979, Java 17: commons-compress ↓ / zstd-jni → | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.17 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.18 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.21 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.26.2 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.27.1 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.28.0 | **FAIL** | PASS | PASS | PASS | PASS | PASS |

| #4498 head, Java 22: commons-compress ↓ / zstd-jni → | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|
| 1.27.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.28.0 | PASS | PASS | PASS | PASS |

| 2.26.1, Java 22: commons-compress ↓ / zstd-jni → | 1.5.7-24 | 1.5.7-26 |
|---|---|---|
| 1.27.1 | PASS | PASS |
| 1.28.0 | PASS | PASS |

### Reading it

- **zstd-jni 1.5.7-24 against 1.5.7-26:** 25 pairs (7 + 7 + 7 on Java 17, 2 + 2 on Java 22), 0 differ. `diff` of the `PASS|FAIL|CELL` lines of `result.txt`, which carry each archive's SHA-256 and size.
- **#4498 head, commons-compress below 1.28.0: FAIL in every zstd-jni column**, `NoSuchMethodError: ZstdCompressorOutputStream.builder()`, empty `.zst`. That is issue #4487 on `2.x`; it is there with 1.5.7-24 too, and the #4511 head row shows it fixed for 1.18 to 1.27.1. Not caused by this PR.
- **commons-compress 1.28.0 with zstd-jni 1.5.0-2: FAIL on all three builds**, `NoSuchMethodError: Zstd.defaultCompressionLevel` raised inside commons-compress (`ZstdConstants`). commons-compress 1.28.0 needs a newer zstd-jni; 2.26.1 fails the same way.
- **#4511 head with commons-compress 1.16.1 and 1.17: FAIL**, `NoSuchMethodError: ZstdCompressorOutputStream.<init>(OutputStream,int)`; a finding of the #4511 review, independent of zstd-jni.
- The four controls pass in every one of the 138 cells.
- Newer zstd-jni (1.5.7-29, 1.6.0-1) behaves like 1.5.7-26 in every cell.

## Unit tests at the PR head

In the worktree, `./mvnw -pl log4j-core-test -am package -Dtest=<four classes>` (`ZstdCompressActionTest`, `RollingFileManagerTest`, `RollingAppenderSizeTest`, `AsyncLoggerUncachedThreadNameTest`):

| zstd-jni | Result |
|---|---|
| 1.5.7-26 (the PR) | 92 tests, 0 failures, 0 errors, in each of the 4 Surefire executions of `log4j-core-test` |
| 1.5.7-24 (`-Dzstd.version=1.5.7-24`, the line reverted) | 92, 0, 0 |
| 1.5.7-29 | 92, 0, 0 |
| 1.6.0-1 | 92, 0, 0 |

## Jars in ~/.m2

Release jars from Maven Central only (zstd-jni 1.5.0-2, 1.5.6-3, 1.5.7-24, 1.5.7-26, 1.5.7-29, 1.6.0-1 and the commons-compress versions), left in place. No snapshot was installed.
