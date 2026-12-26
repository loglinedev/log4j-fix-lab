# Issue #4487 — ZstdCompressAction: `.zst` rollover writes empty archive with commons-compress < 1.28.0

**reproduced on 2.x** (2.27.0-SNAPSHOT, `ZstdCompressAction` of `origin/2.x` at the PR's merge base `140ff0af9c`) with the reporter's exact steps, commons-compress 1.27.1 and 1.26.2. **Not reproduced on 2.26.1**, as the issue itself says ("not affected: 2.26.1"). **The head of PR #4511 (`1e12096979`) fixes it** for commons-compress 1.18 to 1.27.1; on 1.16.1 and 1.17 the head still writes a 0-byte archive where 2.26.1 does not.

https://github.com/apache/logging-log4j2/issues/4487 · run 2026-12-04 · macOS arm64 (`Mac OS X aarch64`), JDK 17.0.14; zstd-jni loads a native library, so no other platform is claimed.

Written by hand in the standard layout (`oss run --pack ~/apache/log4j-fix-lab repro` stopped with "scenario source not found" for the PR). An earlier, pre-filing run of the same defect is in `../finding-zstd-commons-compress-builder/`.

## The reporter's input, unchanged

Classpath in the issue: log4j-api and log4j-core at 2.x HEAD, `org.apache.commons:commons-compress:1.27.1`, `com.github.luben:zstd-jni:1.5.7-24`.

`src/main/resources/log4j2-reporter.xml`:

```xml
<Configuration>
  <Appenders>
    <RollingFile name="zst" fileName="logs/app.log" filePattern="logs/app-%i.log.zst">
      <PatternLayout pattern="%m%n"/>
      <SizeBasedTriggeringPolicy size="100 MB"/>
      <DefaultRolloverStrategy max="5"/>
    </RollingFile>
  </Appenders>
  <Loggers>
    <Root level="INFO"><AppenderRef ref="zst"/></Root>
  </Loggers>
</Configuration>
```

`src/main/java/ReporterSteps.java`, first eight lines of `main`:

```java
LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
Logger logger = LogManager.getLogger("zst");
RollingFileAppender appender = ctx.getConfiguration().getAppender("zst");
for (int i = 1; i <= 50; i++) logger.info("line-" + i);
appender.getManager().rollover();
for (int i = 51; i <= 100; i++) logger.info("line-" + i);
ctx.stop(30, TimeUnit.SECONDS);
```

Expected by the reporter: `logs/app-1.log.zst` is a valid Zstandard archive holding lines 1-50, and there is no `logs/app-1.log`. The rest of `ReporterSteps` checks exactly that: it decompresses `logs/app-1.log.zst` and compares it byte for byte with lines 1-50; `run.sh` repeats the comparison with the `zstd` command line.

## Commands

```bash
cd log4j-issue-4487-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1                                  # last release, reporter's classpath
~/apache/log4j-wt/mvn1 ./run.sh target/jars-2x-base-140ff0af9c          # 2.x code
~/apache/log4j-wt/mvn1 ./run.sh target/jars-pr4511-1e12096979           # head of PR #4511
CCS="1.16.1 1.17 1.18 1.21 1.26.2 1.27.1 1.28.0"; ZSS="1.5.0-2 1.5.6-3 1.5.7-24 1.5.7-26 1.5.7-29 1.6.0-1"
~/apache/log4j-wt/mvn1 ./matrix.sh 2.26.1 2.26.1 "$CCS" "$ZSS"
~/apache/log4j-wt/mvn1 ./matrix.sh 2x-base-140ff0af9c target/jars-2x-base-140ff0af9c "$CCS" "$ZSS"
~/apache/log4j-wt/mvn1 ./matrix.sh pr4511-head-1e12096979 target/jars-pr4511-1e12096979 "$CCS" "$ZSS"
```

`run.sh <log4j version | dir with log4j-api and log4j-core jars> [commons-compress, default 1.27.1] [zstd-jni, default 1.5.7-24] [label]`.
Each run does two things, outputs under `output/<label>/`:

1. **The reporter's steps** (`reporter/`): the config and code above, run from that directory so `logs/` is relative as in the issue.
2. **The minimal case** (`Repro`, the same program as `../pr-4511/`): five `.zst` appenders (default, `compressionLevel` 5, -5, 22, 23) and four controls (`.bz2`, `.deflate`, `.xz`, `.gz`), 150 lines, two rollovers, every archive decompressed and compared byte for byte, in the JVM and with `zstd -dc | cmp`.

log4j-api and log4j-core are always the same version. The jar directories under `target/` (ignored by git) are copies of the ones in `../pr-4511/log4j-pr-4511-repro/target/`; that README says how to rebuild them. stderr is cut at 60 kB per run.

## Results: the reporter's classpath (commons-compress 1.27.1, zstd-jni 1.5.7-24)

| Version | Reporter's steps | Observed | Verdict |
|---|---|---|---|
| 2.26.1 | `logs/app-1.log.zst` valid, no `logs/app-1.log` | `app-1.log.zst=137B app.log=401B`; decompresses to lines 1-50 byte for byte (JVM and `zstd` CLI) | PASS, not affected |
| 2.x (`140ff0af9c`) | same | `app-1.log=391B app-1.log.zst=0B app.log=401B`; `WARN Exception reported by action … NoSuchMethodError: … ZstdCompressorOutputStream.builder()` | **FAIL, reproduced** |
| PR #4511 head `1e12096979` | same | `app-1.log.zst=137B app.log=401B`; decompresses to lines 1-50 byte for byte | PASS, fixed |

## Results: same matrix columns as the PR workout

Each cell is `reporter's steps / minimal case`. Full rows, with the first StatusLogger error per cell, are in `output/matrix-*.md`.

### Log4j 2.26.1

| commons-compress \ zstd-jni | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.17 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.18 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.21 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.26.2 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.27.1 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.28.0 | **FAIL** / **FAIL** | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |

### 2.x code (`140ff0af9c`)

| commons-compress \ zstd-jni | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.17 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.18 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.21 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.26.2 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.27.1 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.28.0 | **FAIL** / **FAIL** | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |

### PR #4511 head `1e12096979`

| commons-compress \ zstd-jni | 1.5.0-2 | 1.5.6-3 | 1.5.7-24 | 1.5.7-26 | 1.5.7-29 | 1.6.0-1 |
|---|---|---|---|---|---|---|
| 1.16.1 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.17 | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** | **FAIL** / **FAIL** |
| 1.18 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.21 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.26.2 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.27.1 | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |
| 1.28.0 | **FAIL** / **FAIL** | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS | PASS / PASS |

- commons-compress 1.18 to 1.27.1: broken on 2.x, fixed by the PR head, with all six zstd-jni versions.
- commons-compress 1.16.1 and 1.17: fine on 2.26.1, broken on 2.x and still broken on the PR head
  (`NoSuchMethodError … ZstdCompressorOutputStream.<init>(OutputStream, int)`; the constructor was added in 1.18).
- commons-compress 1.28.0 with zstd-jni 1.5.0-2 fails on all three, 2.26.1 included
  (`NoSuchMethodError: Zstd.defaultCompressionLevel()` inside commons-compress, which declares zstd-jni 1.5.7-4):
  not a Log4j defect.
- zstd-jni 1.5.7-24 and 1.5.7-26 give the same result in every cell.

## Mechanism

`fa95dbb532` (#4234) replaced `CommonsCompressAction("zstd")` with `ZstdCompressAction`, which calls
`ZstdCompressorOutputStream.builder()` (`:80` on `origin/2.x`) and `ZstdConstants` (`:23,57`), both new in
commons-compress 1.28.0. The class links lazily on the rollover thread; `CompressActionSupport.execute` has already
opened the destination, so the archive stays at 0 bytes and the source is not deleted. No line is lost: the rolled
`app-1.log` keeps the 50 lines. PR #4511 switches to `new ZstdCompressorOutputStream(OutputStream, int)` and literal
level bounds.
