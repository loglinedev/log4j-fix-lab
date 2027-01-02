# Issue #4487 — ZstdCompressAction: `.zst` rollover writes empty archive with commons-compress < 1.28.0

**reproduced on 2.x** (2.27.0-SNAPSHOT, `ZstdCompressAction` of `origin/2.x` at the PR's merge base `140ff0af9c`) with the reporter's exact steps, commons-compress 1.27.1 and 1.26.2. **Not reproduced on 2.26.1**, as the issue itself says ("not affected: 2.26.1"). **The head of PR #4511 (`1e12096979`) fixes it** for commons-compress 1.18 to 1.27.1; on 1.16.1 and 1.17 the head still writes a 0-byte archive where 2.26.1 does not.

https://github.com/apache/logging-log4j2/issues/4487 · run 2026-12-04 · macOS arm64 (`Mac OS X aarch64`), JDK 17.0.14; zstd-jni loads a native library, so no other platform is claimed.

Written by hand in the standard layout (`oss run --pack ~/apache/log4j-fix-lab repro` stopped with "scenario source not found" for the PR). An earlier, pre-filing run of the same defect is in `../finding-zstd-commons-compress-builder/`.

Issue description: #4487 · last edited never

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

## Real configuration, settings (2026-12-29)

Reach check on the last release: the `.zst` rollover is put through a configuration file and the real
appender only. `Reach.java` logs through `Logger.info` and ends with the reporter's own
`ctx.stop(30, TimeUnit.SECONDS)`. It never calls `getManager().rollover()` and has no sleep: the rollover
comes from the triggering policy of the configuration. Then it reads every file back: every `.zst` must be
non-empty and decompress, at most one uncompressed file may be left (the active one), and every logged line
must be found exactly once.

**No released jar carries the defect.** `ZstdCompressAction` is not in `log4j-core-2.26.1.jar`
(`unzip -l` lists `CommonsCompressAction`, `GzCompressAction`, `ZipCompressAction` only). The class is on
`origin/2.x` (`2.27.0-SNAPSHOT`, still with `builder()` at `:80` on `48da08cf3d`), and Maven Central lists
2.26.1 as the newest 2.x release. The issue says the same: "not affected: 2.26.1".

```bash
cd log4j-issue-4487-repro
ALL="reporter level5 size-small temp-pattern direct-write time-based cron on-startup random-access"
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 1.27.1 1.5.7-24 5 "$ALL"
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 1.26.2 1.5.7-24 5 "reporter level5"
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 1.28.0 1.5.7-24 5 "reporter level5"
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 1.27.1 1.5.7-4 5 "reporter level5"
```

`reach.sh <log4j release> <commons-compress> <zstd-jni> <runs> "<settings>"`, Maven and Java with `-Xmx256m`.
Outputs: `output/reach-2.26.1/<setting>-cc<version>-zstd<version>/run-<n>.txt`, the cell lines in
`output/reach-2.26.1/summary.txt`, the hashes in `output/reach-2.26.1/jars-*.txt`. A `status-<n>.txt` is kept
only when StatusLogger printed something at WARN: there is none. Run on macOS arm64, JDK 17.0.14.

Jars (`shasum -a 256`). The two Log4j jars match the `.sha1` files on Maven Central.

| Jar | SHA-256 |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `commons-compress-1.26.2.jar` | `9168a03141d8fc7eda21a2360d83cc0412bcbb1d6204d992bd48c2573cb3c6b8` |
| `commons-compress-1.27.1.jar` | `293d80f54b536b74095dcd7ea3cf0a29bbfc3402519281332495f4420d370d16` |
| `commons-compress-1.28.0.jar` | `e1522945218456f3649a39bc4afd70ce4bd466221519dba7d378f2141a4642ca` |
| `zstd-jni-1.5.7-24.jar` | `79f5e678ce437f09d5ab55df1c6e7fc8cf6a2eb8e73052f34b143464062fcb0b` |
| `zstd-jni-1.5.7-4.jar` | `e7f064bf1eab83fa785cf587f657f09649e3b0af6f27caa5382416953b5a35f8` |

Settings, one file each under `src/main/resources/reach/`. `reporter.xml` is the issue's configuration
unchanged, and 2,100,000 lines (about 227 MB) are logged so that `100 MB` rolls twice. The other files use
`size="100 KB"`, which is this repro's choice and not the reporter's. The settings come from the manual
(`rolling-file.adoc` at `rel/2.26.1`: `compressionLevel`, `tempCompressedFilePattern`, the two rollover
strategies, the triggering policies, the `.zst` extension).

Each cell is correct runs of 5. "2.x code" is the code that carries the defect.

| Setting | commons-compress / zstd-jni | 2.26.1 | 2.x code (2.27.0-SNAPSHOT) |
|---|---|---|---|
| reporter: `RollingFile`, `SizeBasedTriggeringPolicy size="100 MB"`, `DefaultRolloverStrategy max="5"` | 1.27.1 / 1.5.7-24 (the issue's classpath) | 5/5 | not run: no released jar, see below |
| same | 1.26.2 / 1.5.7-24 | 5/5 | not run |
| same | 1.28.0 / 1.5.7-24 | 5/5 | not run |
| same | 1.27.1 / 1.5.7-4 (the versions in the 2.26.1 `log4j-parent` pom) | 5/5 | not run |
| `compressionLevel="5"` (the issue's second setting), `100 KB` | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| same | 1.26.2 / 1.5.7-24 | 5/5 | not run |
| same | 1.28.0 / 1.5.7-24 | 5/5 | not run |
| same | 1.27.1 / 1.5.7-4 | 5/5 | not run |
| `SizeBasedTriggeringPolicy size="100 KB"` | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| `tempCompressedFilePattern` | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| `DirectWriteRolloverStrategy maxFiles="5"` | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| `TimeBasedTriggeringPolicy`, `%d{yyyy-MM-dd-HH-mm-ss}`, 1.5 s of logging | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| `CronTriggeringPolicy schedule="* * * * * ?"`, 1.5 s of logging | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| `OnStartupTriggeringPolicy minSize="1"`, two JVM starts | 1.27.1 / 1.5.7-24 | 5/5 | not run |
| `RollingRandomAccessFile`, `100 KB` | 1.27.1 / 1.5.7-24 | 5/5 | not run |

75 of 75 runs on 2.26.1 are correct. On 2.26.1 the `compressionLevel="5"` archives have the same sizes as
the default ones (1372, 1350 and 1270 bytes), and the 2.26.1 manual marks `.zst` as not supporting
`compressionLevel`.

**2.x code, not run here.** The reporter's version is `2.x at ea28f5a78b (2.27.0-SNAPSHOT)`, which has no
released jar. This check does not build Log4j, the jar directories of the 2026-12-04 run
(`target/jars-2x-base-140ff0af9c`, `target/jars-pr4511-1e12096979`) are no longer on disk, and a
`2.27.0-SNAPSHOT` jar in the local Maven repository has no known commit. The tables above this section are
the 2026-12-04 runs on those local builds, and they drive the rollover by hand with
`appender.getManager().rollover()`.

**Workaround.** On 2.26.1 no cell loses, so there is nothing to avoid. For the 2.x code a workaround
(commons-compress 1.28.0, or another extension) was not run through a real configuration in this check: no
jar. The 2026-12-04 hand-driven matrix above has commons-compress 1.28.0 passing with zstd-jni 1.5.6-3 and
newer.

