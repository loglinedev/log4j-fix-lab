# PR #4511 — Fix Zstd compression with older Commons Compress

https://github.com/apache/logging-log4j2/pull/4511 · fixes issue #4487 · head `1e120969798d12d355ff6a73e013f81028df61c9` · run 2026-12-04

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4511` stopped with
`scenario source not found: …/apps/core-java/src/main/java/org/apache/logging/bench/scenario/ExceptionScenario.java`.

**Verdict:** the PR head fixes `.zst` rollover on commons-compress 1.18, 1.21, 1.26.2 and 1.27.1 with every zstd-jni
version run, and is byte-identical to `origin/2.x` on 1.28.0. It does **not** work on commons-compress 1.16.1 and 1.17,
where 2.26.1 does (`NoSuchMethodError` on the two-argument constructor, added in 1.18).

**Platform:** macOS arm64 (`Mac OS X aarch64`), JDK 17.0.14. zstd-jni loads a native library; nothing here says
anything about Linux, Windows or x86-64.

## Mechanism

`origin/2.x` `ZstdCompressAction` calls `ZstdCompressorOutputStream.builder()` and reads `ZstdConstants`, both new in
commons-compress 1.28.0. On an older jar the rollover thread gets `NoSuchMethodError` / `NoClassDefFoundError`,
`CompressActionSupport.execute` has already opened the destination, so `app-N.log.zst` stays at 0 bytes and `app-N.log`
stays uncompressed. It is reported at `WARN`; StatusLogger defaults to `ERROR`, so nothing is printed.
The PR head calls `new ZstdCompressorOutputStream(OutputStream, int)` (present since 1.18; in 1.28.0 it delegates to
the builder) and uses the literals -131072 and 22 for the level bounds.

## Commands

```bash
cd log4j-pr-4511-repro
CCS="1.16.1 1.17 1.18 1.21 1.26.2 1.27.1 1.28.0"
ZSS="1.5.0-2 1.5.6-3 1.5.7-24 1.5.7-26 1.5.7-29 1.6.0-1"
~/apache/log4j-wt/mvn1 ./matrix.sh pr4511-head target/jars-pr4511-1e12096979 "$CCS" "$ZSS"
~/apache/log4j-wt/mvn1 ./matrix.sh 2x-base     target/jars-2x-base-140ff0af9c "$CCS" "$ZSS"
~/apache/log4j-wt/mvn1 ./matrix.sh 2.26.1      2.26.1 "$CCS" "$ZSS"
~/apache/log4j-wt/mvn1 ./matrix.sh probe-oldzstd-pr4511-head target/jars-pr4511-1e12096979 "1.18 1.28.0" "1.3.3-3"
~/apache/log4j-wt/mvn1 ./matrix.sh alt-builder-fallback target/jars-alt-builder-fallback "1.16.1 1.18 1.27.1 1.28.0" "1.5.7-24"
~/apache/log4j-wt/mvn1 ./matrix.sh alt-zstd-jni-direct  target/jars-alt-zstd-jni-direct  "1.16.1 1.18 1.27.1 1.28.0" "1.5.7-24"
STATUS=ERROR ./run.sh target/jars-2x-base-140ff0af9c 1.27.1 1.5.7-24 2x-base-cc1.27.1-status-default
```

- `run.sh <log4j version | dir with log4j-api and log4j-core jars> <commons-compress> <zstd-jni> [label]` runs one cell;
  `matrix.sh` loops and writes `output/matrix-<prefix>.md`, one row per cell. log4j-api and log4j-core are always the
  same version (both from the jar directory, or both the release).
- Each cell: nine `RollingFile` appenders (`.zst` default, `compressionLevel` 5, -5, 22, 23; controls `.bz2`,
  `.deflate`, `.xz`, `.gz`), 150 numbered lines each in three segments, two manual rollovers.
- Oracle: every archive is decompressed and compared **byte for byte** with what was logged, twice: in the JVM
  (`com.github.luben.zstd.ZstdInputStream`, sha256 printed) and with the `zstd` 1.5.7 command line (`zstd -dc | cmp`).
  A cell passes only with 2/2 non-empty archives, 2/2 byte-equal, no uncompressed `app-N.log` left, and `app.log`
  equal to the third segment, for all five `.zst` appenders, and 10/10 from the CLI.
- stderr is cut at 60 kB per cell (`status.txt`).

### Jars

`target/` is ignored by git. The four jar directories were built in the review worktree and copied here:

| Directory | Built from | Rebuild |
|---|---|---|
| `target/jars-pr4511-1e12096979` | PR head `1e12096979` | `gh pr checkout 4511`, `./mvnw -pl log4j-core -am package -DskipTests`, copy `log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar` |
| `target/jars-2x-base-140ff0af9c` | the PR head with `ZstdCompressAction.java` taken from `origin/2.x` (= the PR's merge base `140ff0af9c`) | `git show origin/2.x:<path> > <path>`, same build, `git checkout -- <path>` |
| `target/jars-alt-builder-fallback` | PR head patched to try `builder()` and fall back to the constructor on `LinkageError` | review alternative C |
| `target/jars-alt-zstd-jni-direct` | PR head patched to `new com.github.luben.zstd.ZstdOutputStream(output, level)` plus an optional zstd-jni dependency | review alternative F |

No snapshot was installed into `~/.m2`. The release jars Maven downloaded for the matrix (commons-compress 1.17, 1.18;
zstd-jni 1.3.3-3, 1.5.0-2, 1.5.7-29, 1.6.0-1 and their poms) come from Central and were left in `~/.m2`.

## Results

### PR head `1e12096979`

All five `.zst` cases, decompressed and byte-compared (JVM and `zstd` CLI). Controls passed in every cell.

| commons-compress \ zstd-jni | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.17 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.18 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.21 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.26.2 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.27.1 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.28.0 | **FAIL** | PASS | PASS | PASS | PASS | PASS |

Failing cells, first error on StatusLogger:

- `NoSuchMethodError: 'void org.apache.commons.compress.compressors.zstandard.ZstdCompressorOutputStream.<init>` — 12 cells, commons-compress 1.16.1, 1.17
- `NoSuchMethodError: 'int com.github.luben.zstd.Zstd.defaultCompressionLevel` — 1 cells, commons-compress 1.28.0

### `origin/2.x` code (merge base `140ff0af9c`)

All five `.zst` cases, decompressed and byte-compared (JVM and `zstd` CLI). Controls passed in every cell.

| commons-compress \ zstd-jni | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.17 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.18 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.21 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.26.2 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.27.1 | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** | **FAIL** |
| 1.28.0 | **FAIL** | PASS | PASS | PASS | PASS | PASS |

Failing cells, first error on StatusLogger:

- `NoSuchMethodError: 'org.apache.commons.compress.compressors.zstandard.ZstdCompressorOutputStream$Builder org.apach` — 36 cells, commons-compress 1.16.1, 1.17, 1.18, 1.21, 1.26.2, 1.27.1
- `NoClassDefFoundError: Could not initialize class org.apache.commons.compress.compressors.zstandard.ZstdConstants` — 1 cells, commons-compress 1.28.0

### Log4j 2.26.1 (last release)

All five `.zst` cases, decompressed and byte-compared (JVM and `zstd` CLI). Controls passed in every cell.

| commons-compress \ zstd-jni | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.17 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.18 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.21 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.26.2 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.27.1 | PASS | PASS | PASS | PASS | PASS | PASS |
| 1.28.0 | **FAIL** | PASS | PASS | PASS | PASS | PASS |

Failing cells, first error on StatusLogger:

- `NoSuchMethodError: 'int com.github.luben.zstd.Zstd.defaultCompressionLevel` — 1 cells, commons-compress 1.28.0

### Reading the three tables

| Cell | 2.26.1 | `origin/2.x` | PR head | Whose defect |
|---|---|---|---|---|
| commons-compress 1.18, 1.21, 1.26.2, 1.27.1, any zstd-jni | PASS | **FAIL**: 0-byte archive, `builder()` / `ZstdConstants` | PASS | #4487, fixed by the PR |
| commons-compress 1.28.0, zstd-jni 1.5.6-3 to 1.6.0-1 | PASS | PASS | PASS, archives byte-identical to `origin/2.x` (`cmp`, 10 of 10) | — |
| commons-compress 1.16.1, 1.17, any zstd-jni | PASS | **FAIL** | **FAIL**: `NoSuchMethodError … ZstdCompressorOutputStream.<init>(OutputStream, int)` | left by the PR: the constructor exists since 1.18 |
| commons-compress 1.28.0, zstd-jni 1.5.0-2 | **FAIL** | **FAIL** | **FAIL**: `NoSuchMethodError: Zstd.defaultCompressionLevel()` | commons-compress 1.28.0 needs a newer zstd-jni (its pom declares 1.5.7-4); same on every Log4j build |
| zstd-jni 1.3.3-3 (declared by commons-compress 1.16 to 1.18) | not run | not run | **FAIL**: `UnsatisfiedLinkError` | no `darwin/aarch64` library in that jar; says nothing about Log4j |

- zstd-jni 1.5.7-24 and 1.5.7-26 (the two sides of PR #4498) behave the same in every cell.
- Native level bounds read from each zstd-jni (`Zstd.minCompressionLevel()` etc.): 1.5.6-3, 1.5.7-24, 1.5.7-26,
  1.5.7-29 and 1.6.0-1 all report `min=-131072 max=22 default=3`, the PR's literals. 1.5.0-2 has no such methods.
- Levels: on the PR head `compressionLevel` -5 / 5 / 22 gives 349 B / 142 B / 93 B archives; on 2.26.1 the level is
  ignored for `.zst` (145 B / 142 B / 142 B). Level 23 falls back to the default with
  `WARN Unsupported Zstd compression level 23; using default level 0.`
- With the default StatusLogger level, `origin/2.x` on commons-compress 1.27.1 writes 0 bytes to stderr
  (`output/2x-base-cc1.27.1-status-default/status.txt`) while producing five pairs of 0-byte archives.

### Alternatives run for the review

| Build | 1.16.1 | 1.18 | 1.27.1 | 1.28.0 |
|---|---|---|---|---|
| C: builder with constructor fallback | **FAIL** | PASS | PASS | PASS |
| F: zstd-jni `ZstdOutputStream` directly | PASS | PASS | PASS | PASS |

zstd-jni 1.5.7-24. `zst/app-1.log.zst` has the same sha256 (`80e7f9842e6e…`) on the PR head with 1.27.1 and 1.28.0,
on C, on F and on 2.26.1.

## Unit-level runs in the review worktree

See `## Verified in this session` of
the maintainer's private review notes: the PR's test is green
with and without the fix on the default commons-compress 1.28.0, and red without the fix only when the test classpath
is switched to 1.27.1.
