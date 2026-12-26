# Finding: what Hadoop still needs to run on Log4j 2 through the Log4j 1 bridge

**Hadoop 3.5.0 on `log4j-1.2-api` 2.26.1 with `-Dlog4j1.compatibility=true`: 11 of 14 probes pass, 3 fail.**
**The 3 failures are 2 gaps in the bridge, both in Log4j, not in Hadoop.**

Run 2026-12-13 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · Hadoop 3.5.0 from Maven Central · no network at run time

Tracks HADOOP-16206 "Migrate from Log4j1 to Log4j2" (open since 2019) and its two open sub-tasks,
HADOOP-18207 and HADOOP-18208.

## What runs

Hadoop's own released classes, unchanged. `app/src/main/java/repro/Probes.java` calls the Hadoop code that
imports `org.apache.log4j` (16 main files on trunk `3ba007994e6`; 15 are byte-identical in 3.5.0, the other
differs by 3 lines) and the test helper `GenericTestUtils` that 42 test files rely on. Each probe runs in its
own JVM, in three modes:

| Mode | Classpath | JVM flag |
|---|---|---|
| `reload4j` | as Hadoop ships: `reload4j` 1.2.22, `slf4j-reload4j` 1.7.36 | none |
| `bridge` | reload4j jars removed; `log4j-api`, `log4j-core`, `log4j-1.2-api`, `log4j-slf4j-impl` 2.26.1 | none |
| `bridge-compat` | same as `bridge` | `-Dlog4j1.compatibility=true` |

```bash
cd ~/apache/log4j-fix-lab/repros/finding-hadoop-log4j1-bridge
~/apache/log4j-wt/mvn1 ./run.sh reload4j
~/apache/log4j-wt/mvn1 ./run.sh bridge
~/apache/log4j-wt/mvn1 ./run.sh bridge-compat
```

Results are in `output/<mode>/results.txt`, one log per probe next to it.

## Result

| Probe | Hadoop code exercised | reload4j | bridge | bridge-compat |
|---|---|---|---|---|
| `level-servlet` | `LogLevel.Servlet.process` (the `/logLevel` servlet) | pass | pass | pass |
| `level-direct` | `Logger.setLevel` as in `Log4JController`, `TOS`, `FsImageValidation`, rumen | pass | fail | pass |
| `test-set-log-level` | `GenericTestUtils.setLogLevel` | pass | pass | pass |
| `test-log-capturer` | `GenericTestUtils.LogCapturer` (`WriterAppender` added in code) | pass | fail | pass |
| `yarn-container-log-appender` | `ContainerLogAppender extends FileAppender` | pass | pass | pass |
| `yarn-container-rolling-log-appender` | `ContainerRollingLogAppender extends RollingFileAppender` | pass | pass | pass |
| `yarn-warning-error-metrics-appender` | `Log4jWarningErrorMetricsAppender` and its `findAppender()` | pass | pass | pass |
| `yarn-adhoc-log-dumper` | `AdHocLogDumper.dumpLogs` (appender added in code) | pass | pass | pass |
| `hdfs-async-rfa-appender` | `AsyncRFAAppender extends AsyncAppender` | pass | **fail** | **fail** |
| `mapred-tasklog-sync` | `TaskLog.syncLogs` (`getCurrentLoggers`, `getAllAppenders`, `Flushable`) | pass | pass | pass |
| `httpfs-configure-and-watch` | `PropertyConfigurator.configureAndWatch` as in httpfs `Server` | pass | fail | pass |
| `httpfs-configure-properties` | `resetConfiguration` + `PropertyConfigurator.configure(Properties)`, no logger yet | pass | fail | pass |
| `httpfs-configure-properties-after-start` | the same calls after a logger exists | pass | **fail** | **fail** |
| `distributedshell-property-helper` | `Log4jPropertyHelper.updateLog4jConfiguration` | pass | **fail** | **fail** |
| Total | | 14 / 0 | 7 / 7 | 11 / 3 |

## The two gaps

### 1. `org.apache.log4j.AsyncAppender` does not exist in the bridge

`log4j-1.2-api` 2.26.1 ships `Appender`, `AppenderSkeleton`, `ConsoleAppender`, `FileAppender`,
`RollingFileAppender`, `VectorAppender` and `WriterAppender`. It has an `AsyncAppenderBuilder` for
configuration files and no `AsyncAppender` class. Hadoop's `org.apache.hadoop.hdfs.util.AsyncRFAAppender`
(the HDFS audit log appender) extends it, so loading it throws:

```
java.lang.NoClassDefFoundError: org/apache/log4j/AsyncAppender
```

Same on `2.x` `d0f71b6b01` (2026-12-08): no `AsyncAppender.java` under `log4j-1.2-api`.

### 2. `LogManager.resetConfiguration()` leaves existing loggers dead

After `resetConfiguration()` followed by `PropertyConfigurator.configure(props)`, a logger obtained before
the reset keeps its old level and delivers nothing to the new appenders. A logger obtained after works.
Without the `resetConfiguration()` call everything works. Hadoop makes exactly this pair of calls in httpfs
`Server.java` and in `Log4jPropertyHelper.java`.

`app/src/main/java/repro/Isolate.java` shows it with no Hadoop code involved (`output/isolate/`):

| Order of calls | reload4j | bridge 2.26.1 |
|---|---|---|
| `configure` only | both loggers log | both loggers log |
| SLF4J logger first, then `configure` | both log | both log |
| SLF4J logger first, then `reset` + `configure` | both log | **the SLF4J logger stays at the old level and writes nothing** |
| Log4j 1 logger first, then `reset` + `configure` | both log | **the Log4j 1 logger stays at the old level and writes nothing** |
| no logger first, then `reset` + `configure` | both log | both log |

The status log shows the new configuration parsed and started (`Logger root level set to DEBUG`, appender
`F` added), so the configuration is right and the existing logger is not attached to it.

Cause, traced with `app/src/main/java/repro/Trace.java` (`output/isolate/trace-2.26.1.txt`):
`Hierarchy.resetConfiguration(LoggerContext)` calls `shutdown()`, which closes the Log4j 2 `LoggerContext`.
The next call creates a new context, and loggers obtained earlier still belong to the stopped one.

```
before reset: context@768b970c state=STARTED config=DefaultConfiguration
early logger's context@768b970c state after reset=STOPPED
after configure: context@3ee0fea4 state=STARTED config=PropertiesConfiguration
same core logger object=false early level=OFF late level=DEBUG early log4j1 debug=false
```

The same happens without `-Dlog4j1.compatibility=true` (`output/isolate/trace-2.26.1-no-flag.txt`): the
context is stopped and the early logger's level becomes `OFF`. Since #2778 the bridge is not supposed to
change the Log4j Core configuration unless that flag is set; on #3667 (2025-05-16) Piotr wrote that a few
methods that still do were missed. `LogManager.resetConfiguration()` is one of them.

In Log4j 1, `resetConfiguration()` closes appenders and resets levels; the loggers stay usable. The bridge
has had this since `2e222378f4` (2022-01-05, "Log4j 1.2 bridge adds org.apache.log4j.Hierarchy").

## What `bridge` without the flag shows

Without `-Dlog4j1.compatibility=true` the bridge ignores `log4j.properties` on the classpath and every
programmatic call (`PropertyConfigurator`, appenders added in code), so 4 more probes fail. Hadoop ships
11 `log4j.properties` files in main code and 43 in tests, so a first migration step needs that flag (or
`log4j1.compatibility=true` in a `log4j2.component.properties`) set everywhere Hadoop starts a JVM.

## Not checked

- Hadoop was not built. The probes run the released 3.5.0 jars, not trunk, and no Hadoop test suite ran.
- The 42 test files were not run; only the shared helper they use was.
- `hadoop-aws` `Log4JController`, `hadoop-tos` `TOS`, `FsImageValidation` and rumen were not called
  directly; `level-direct` makes the same two calls they make.
- `AllocationTagsManager` only declares a Log4j 1 logger and was not probed.
- Whether either gap is already reported upstream beyond a title search.
- Log4j 2 native configuration, performance, and Hadoop's shell scripts that pass `-Dhadoop.root.logger`.

## Update 2026-12-13: both gaps closed without a new Log4j API

| Setup | Result |
|---|---|
| Hadoop 3.5.0 as released, reload4j | 14 pass |
| Hadoop 3.5.0 as released, bridge 2.26.1, compatibility on | 11 pass, 3 fail |
| Hadoop 3.5.0 as released, bridge with apache/logging-log4j2#4570, compatibility on | 13 pass, 1 fail |
| Patched `AsyncRFAAppender`, bridge with #4570, compatibility on | 14 pass |
| Patched `AsyncRFAAppender`, reload4j | 14 pass |

The patched class is kept as `hadoop-asyncrfaappender.patch` in this folder (5 files, applies to Hadoop trunk
`3ba007994e6` with `git apply`). The local Hadoop branch was deleted on 2026-12-15: Hadoop decided on HADOOP-16206
(2022-03-31) to migrate to Log4j 2 without the bridge, and the class is marked temporary, so the patch was not filed. It extends `AppenderSkeleton`, formats on the calling thread and writes through a private
`RollingFileAppender` subclass on its own thread, so it needs no `org.apache.log4j.AsyncAppender`.
Property names are unchanged, so no `log4j.properties` edit is needed.

```bash
PATCH_SRC=~/apache/hadoop/hadoop-hdfs-project/hadoop-hdfs/src/main/java/org/apache/hadoop/hdfs/util/AsyncRFAAppender.java \
JAR_DIR=<dir with the three jars built from #4570> ./run.sh bridge-compat
```

Extra probe `hdfs-async-rfa-appender-rolling` (4 threads, 2000 lines, 4KB files, one exception): 2000 of 2000
lines across 15 files on reload4j unpatched, reload4j patched, bridge 2.26.1 with and without the flag, and the
#4570 jars.

Not run: the Hadoop build and the three edited HDFS tests (`TestAuditLogs`, `TestNameNodeMetricsLogger`,
`TestDataNodeMetricsLogger`), and `blocking=false` under a full buffer.
