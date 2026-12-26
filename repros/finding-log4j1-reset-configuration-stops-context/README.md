# Finding: `LogManager.resetConfiguration()` in the Log4j 1 bridge stops the logger context

**reproduced on 2.26.1 and on `origin/2.x` `d0f71b6b01` (2.27.0-SNAPSHOT)**
**real issue: yes, class `log4j-bug`** (`log4j-1.2-api`, `org.apache.log4j.Hierarchy.resetConfiguration`)
**fixed on local branch `fix/log4j1-reset-configuration-keeps-context`** (not committed, not pushed)

Run 2026-12-13 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · no network at run time

No upstream issue yet. Found while running Hadoop 3.5.0 on the bridge:
`../finding-hadoop-log4j1-bridge/README.md`.

Written by hand in the standard layout; there is no issue number for `oss run repro` to start from.

## What runs

`log4j-reset-configuration-repro/src/main/java/repro/Repro.java` uses the Log4j 1 API only and is compiled
once against `log4j:log4j:1.2.17`. Each scenario obtains a logger first, then resets, in its own JVM:

- `1.2.17`: real Log4j 1.2.17, nothing of Log4j 2 on the classpath
- `2.26.1`: `log4j-api`, `log4j-core`, `log4j-1.2-api` 2.26.1 with `-Dlog4j1.compatibility=true`
- `2.26.1-no-compat`: the same jars with `-Dlog4j1.compatibility=false` (the default)
- `fix-d0f71b6b01`, `fix-d0f71b6b01-no-compat`: the three jars built in the clone on the fix branch

```bash
cd ~/apache/log4j-fix-lab/repros/finding-log4j1-reset-configuration-stops-context/log4j-reset-configuration-repro
./run.sh 1.2.17
./run.sh 2.26.1
COMPAT=false ./run.sh 2.26.1
JAR_DIR=target/jars/fix-d0f71b6b01 ./run.sh fix-d0f71b6b01
COMPAT=false JAR_DIR=target/jars/fix-d0f71b6b01 ./run.sh fix-d0f71b6b01
```

Results are in `output/<label>/results.txt`.

## Result, compatibility on

Does the logger obtained before the reset still log?

| Scenario | 1.2.17 | 2.26.1 | fix |
|---|---|---|---|
| `reset-then-configure`: `resetConfiguration()` then `PropertyConfigurator.configure(props)` | yes | **no** | yes |
| `basic-reset-then-configure`: `BasicConfigurator.resetConfiguration()` then `configure(props)` | yes | **no** | yes |
| `reset-key-in-properties`: `configure(props)` with `log4j.reset=true` | yes | **no**, and a new logger writes nothing either | yes |
| `reset-then-appender-in-code`: reset, then `BasicConfigurator.configure(appender)`, one ERROR event | 1 event | **0 events** | 1 event |
| `reset-only`: is ERROR still enabled after the reset | yes | **no** | yes |
| `reset-twice-then-configure` | yes | **no** | yes |

## Result, compatibility off (the default)

`PropertyConfigurator` is a no-op here by design, so only two rows say anything:

| Scenario | 2.26.1 | fix |
|---|---|---|
| `reset-only`: is ERROR still enabled after the reset | **no** | yes |
| `reset-then-appender-in-code`: ERROR events at the appender | **0** | 1 |

So on 2.26.1 any code that calls `LogManager.resetConfiguration()` turns existing loggers off, flag or no flag.

## Mechanism

`Hierarchy.resetConfiguration(LoggerContext)` calls `shutdown()`, which calls
`LoggerContext.close()`. The next call creates a new context. Loggers obtained earlier belong to the stopped
one: their level reads `OFF` and they deliver nothing. Since `2e222378f4` (2022-01-05).

`PropertiesConfiguration.doConfigure` calls `LogManager.resetConfiguration()` when the file has
`log4j.reset=true`, so the same stop happens in the middle of building a configuration.

## The fix

- `Hierarchy.resetConfiguration`: reload the configuration of the same context
  (`ContextUtil.reconfigure`) instead of closing the context. Changes made in code (appenders, levels) are
  still discarded, as before; the context and its loggers stay.
- `PropertiesConfiguration.doConfigure`: no reset call for `log4j.reset=true`. A new Log4j 2 configuration
  always replaces the old one, so there is nothing left to reset. With the reload in place the call would
  recurse when the file is the one being reloaded (`StackOverflowError` in the revert run).

## Verified in the clone

| Check | Result |
|---|---|
| `LogManagerResetConfigurationTest`, 6 tests, fix in place | 6 pass |
| `Hierarchy.java` restored from `origin/2.x` | 4 of 6 fail; the file-release test passes on both, so the reset still stops a configured file appender |
| `PropertiesConfiguration.java` restored from `origin/2.x` | 1 fails, `StackOverflowError` (run with 5 tests) |
| `./mvnw -pl log4j-1.2-api -am verify`, bridge tests | 351 run, 0 failures; Spotless and `bnd-baseline` pass |

## Hadoop 3.5.0 probes on the fixed jars

`JAR_DIR=<fix jars> ../finding-hadoop-log4j1-bridge/run.sh bridge-compat`, results in
`../finding-hadoop-log4j1-bridge/output/bridge-compat-fix/`.

| Setup | 2.26.1 | fix |
|---|---|---|
| bridge, compatibility on | 11 pass, 3 fail | 13 pass, 1 fail |
| bridge, compatibility off | 7 pass, 7 fail | 7 pass, 7 fail, same probes |

`httpfs-configure-properties-after-start` and `distributedshell-property-helper` now pass. The one left is
`hdfs-async-rfa-appender` (`NoClassDefFoundError: org/apache/log4j/AsyncAppender`), a separate gap.

## Differences from Log4j 1 that stay

- After a reset Log4j 1 leaves an empty configuration with the root logger at `DEBUG`. The bridge reloads the
  default configuration, so the root level is whatever that configuration says. The `reset-only` row shows
  it: DEBUG is enabled on 1.2.17 and not on the fix. This is the same result as before the fix, minus the
  stopped context.
- `LogManager.shutdown()` still closes the context. That is what it is for.
- An appender added in code (`Logger.addAppender`) is not closed by a reset. Log4j 1 closes it. Same on 2.26.1 and on the fix; not touched here.

## Not checked

- A run without `log4j-core` on the classpath (bridge over another Log4j API implementation).
- Whether the reset should be a no-op when `log4j1.compatibility` is off, as #2778 did for
  `PropertyConfigurator`. A first attempt at that broke 8 existing tests in `LoggerTest` and `CategoryTest`
  that reset between cases without the flag.
- `git fetch` did not complete, so the branch is on the local `origin/2.x` ref of 2026-12-08.
