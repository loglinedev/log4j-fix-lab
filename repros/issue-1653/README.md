# Issue #1653 — `Appender#stop` is not idempotent

**Verdict: reproduced on 2.26.1, 2.20.0 and 3.0.0-alpha1, only when application code calls `stop()` twice on the same appender.** Two appenders on one file share one manager. The second `stop()` on appender `A` closes the file, and every later event of appender `B` fails with `java.io.IOException: Stream Closed`. No configuration-driven path that was run (shutdown, reconfiguration, a second logger context stopped three times, a `Routing` idle purge) stops an appender twice.

Issue: https://github.com/apache/logging-log4j2/issues/1653 · PR: https://github.com/apache/logging-log4j2/pull/4608 (head `eb5f3cf525`, not run here)
Issue description: #1653 · last edited: not read (the `lastEditedAt` call is a GraphQL POST, and this run used GET calls only)
Run on 2026-12-29, macOS, `openjdk version "17.0.14" 2025-01-21`.

## The reporter's steps

> Call `stop()` multiple times on a file appender. All other appenders pointing to the same file will stop logging.

Version in the issue: "up to 2.20.0 and 3.0.0-alpha1". The issue gives no configuration and no code.

## Layout

```
issue-1653/
├── README.md
├── log4j-issue-1653-repro/
│   ├── reach.sh                       reach.sh <log4j version> [runs] [scenario ...]
│   └── src/main/
│       ├── java/ReachRepro.java       one scenario per JVM
│       └── resources/*.xml            the configuration files
└── output/reach-<version>/result.txt
```

Written by hand: the case needs two appenders on one file and a call sequence on one of them, which `oss run repro` does not scaffold.

## Real configuration, settings (2026-12-29)

```bash
cd log4j-issue-1653-repro
bash -n reach.sh
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 5
~/apache/log4j-wt/mvn1 ./reach.sh 2.20.0 5
~/apache/log4j-wt/mvn1 ./reach.sh 3.0.0-alpha1 5
```

Each run is its own JVM (`-Xmx256m`). The appenders come from an XML configuration file loaded with `Configurator.initialize`. Events go through `Logger.info`. There is no sleep and no test hook in any cell except the `Routing` one, which logs every 250 ms for 4 s so that the documented one-second `IdlePurgePolicy` fires. After the scenario the files are read back and the expected lines are counted.

Jars, from `~/.m2/repository`:

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-api-2.20.0.jar` | `2f43eea679ea66f14ca0f13fec2a8600ac124f5a5231dcb4df8393eddcb97550` |
| `log4j-core-2.20.0.jar` | `6137df848cdaed9f4d5076f75513c6c85da80b953f4e7acca38098b770763f55` |
| `log4j-api-3.0.0-alpha1.jar` | `3990bb6970c1f560ab10796c8fb3e2293b280c6eceb433a6917c8213955e3a2e` |
| `log4j-core-3.0.0-alpha1.jar` | `b060a92c76359400c6cff2fabdf830a1d1234155b215990bc734e623dbce4841` |
| `log4j-plugins-3.0.0-alpha1.jar` | `4cfb24a64efc089b43812693363d143bfa36716ca88e11568d9f92ef74ccc348` |

Five runs a cell. "loses" means none of `B`'s 10 events after the action is in the file. "keeps" means every expected line is there.

| Setting | Appender | 2.26.1 | 2.20.0 | 3.0.0-alpha1 |
|---|---|---|---|---|
| Reporter: `two-*.xml`, application code calls `A.stop()` twice (`double-stop`) | `File` | 5 of 5 lose, `Stream Closed` | 5 of 5 lose, `Stream Closed` | 5 of 5 lose, `Stream Closed` |
| same | `RollingFile` | 5 of 5 lose, `Stream Closed` | 5 of 5 lose, `Stream Closed` | 5 of 5 lose, `Stream Closed` |
| Application code calls `A.stop()` once (`single-stop`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| same | `RollingFile` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| Two appenders on one file, `LogManager.shutdown(context)` only (`shutdown-only`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| same | `RollingFile` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| Two appenders on one file, `LoggerContext.reconfigure()` between two batches (`reconfigure`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| same | `RollingFile` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| Two logger contexts on one file (`ctx-a-*.xml`, `ctx-b-*.xml`), context A stopped three times: `Configurator.shutdown` twice, then `LoggerContext.stop()` (`two-contexts-shutdown-twice`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| same | `RollingFile` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| `Routing` with two route-created `File` appenders on one file and `IdlePurgePolicy timeToLive="1"`: key `a` is purged (`Stopping appender F-a` in every run), key `b` keeps logging, key `a` logs again (`routing-idle-purge`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| Workaround: `if (A.isStarted()) A.stop();` twice (`guarded-double-stop`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| same | `RollingFile` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| Workaround: `AbstractConfiguration.removeAppender("A")` twice (`remove-appender-twice`) | `File` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |
| same | `RollingFile` | 5 of 5 keep | 5 of 5 keep | 5 of 5 keep |

Not run:

- PR #4608 head `eb5f3cf525`: this pass ran released jars only.
- `monitorInterval` reconfiguration: the reconfiguration cell used `LoggerContext.reconfigure()`, not a changed file.
- Socket, `RandomAccessFile`, `RollingRandomAccessFile`, `MemoryMappedFile`, `Console` and `OutputStream` appenders, and the writer, database, Kafka, JMS, JeroMQ and HTTP appenders.
- `immediateFlush="false"`, `bufferedIO="false"`, `locking="true"`, `createOnDemand="true"` and `ignoreExceptions="false"`: every cell used the defaults.

## Mechanism

1. `AbstractManager.getManager` returns one manager per name and counts its users. Two appenders with the same `fileName` give `count = 2`.
2. `AbstractOutputStreamAppender.stop(timeout, timeUnit, changeLifeCycleState)` calls `manager.stop(timeout, timeUnit)` on every call (`AbstractOutputStreamAppender.java:192` on `origin/2.x` `48da08cf3d`). It does not look at the appender's own state.
3. `AbstractManager.stop` lowers the count and releases the stream when it reaches zero. Two `stop()` calls on `A` take the count from 2 to 0 while `B` still holds the manager.
4. `AbstractConfiguration.stop` stops an appender only when `isStarted()` is true, and `AbstractConfiguration.removeAppender` takes the appender out of its map before stopping it. `LoggerContext.stop` returns early when the context is already stopped. That is why the configuration-driven cells keep every event.

The manual on `origin/2.x` (`manual/appenders/file.adoc`, `manual/appenders/rolling-file.adoc`, `manual/architecture.adoc#AbstractManager`) documents that appenders with the same `fileName` share a manager, across configurations and logger contexts. No manual page shows a call to `Appender.stop()` or `removeAppender` (`git grep` on `src/site/antora/modules/ROOT/pages`).
