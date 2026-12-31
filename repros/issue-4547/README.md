# Issue #4547 — `RegexFilter` with `useRawMsg="true"` matches the formatted message for parameterized logging since 2.24.0

**Verdict: reproduced through a configuration file on the released 2.24.0 and 2.26.1 jars, 5 of 5 runs, with the filter on an appender, an `AppenderRef` or a logger. 2.20.0 is correct in the same cells.**

Issue: https://github.com/apache/logging-log4j2/issues/4547 · no PR
Issue description: #4547 · last edited not read: the lookup is a GraphQL call, and this run used GET calls only
Run on 2026-12-29, macOS, `openjdk version "17.0.14" 2025-01-21`.

The first repro of this issue is `../sentry-java-6377/regexfilter-raw-repro/` (2026-12-04, results in `../sentry-java-6377/README.md` § Third run). This folder was written by hand in the same layout. It has no `pom.xml`: the script compiles one class with `javac` against the released jars in `~/.m2`.

## Layout

- `log4j-issue-4547-repro/src/main/java/ReachApp.java`: a `main` that makes six logging calls through `LogManager.getLogger`
- `log4j-issue-4547-repro/reach.sh <version> <runs> <variant>...`: writes one `log4j2` XML file per position and filter, runs `ReachApp` with `-Dlog4j2.configurationFile`, records which calls reach the console
- `output/reach-<version>/`: `summary.tsv`, `jars.sha256`, `configs/<position>-<filter>.xml`, `raw/<variant>-<position>-<filter>.txt` (the console output of every run)

## Real configuration, settings (2026-12-29)

```bash
~/apache/log4j-wt/mvn1 log4j-issue-4547-repro/reach.sh 2.26.1 5 default async threadlocals-off webapp messagefactory
~/apache/log4j-wt/mvn1 log4j-issue-4547-repro/reach.sh 2.24.0 5 default async
~/apache/log4j-wt/mvn1 log4j-issue-4547-repro/reach.sh 2.20.0 5 default async
```

Every JVM runs with `-Xmx256m`. No test hook, no sleep, no call into an internal class: a configuration file, the `Console` appender, `PatternLayout` `%m`, and the public logging API.

### Jars

Taken from `~/.m2/repository`. The SHA-1 of each `log4j-api` and `log4j-core` jar equals the `.jar.sha1` served by Maven Central (checked 2026-12-29).

| Jar | SHA-256 |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-api-2.24.0.jar` | `de99b52578c62ee0125dd345e7121502facfe29294314ae684a4a12314c4e55a` |
| `log4j-core-2.24.0.jar` | `3f5b93c80f0f3d2e8cfb166a7d64ec589f8c9326fa0d7c41d74d63b28f6fd62e` |
| `log4j-api-2.20.0.jar` | `2f43eea679ea66f14ca0f13fec2a8600ac124f5a5231dcb4df8393eddcb97550` |
| `log4j-core-2.20.0.jar` | `6137df848cdaed9f4d5076f75513c6c85da80b953f4e7acca38098b770763f55` |
| `disruptor-3.4.4.jar` (async loggers only) | `1524ed31f13bcabee1b6146e67be30c6317cb94fcd0c7c2f7c7a1f3e82087c51` |

### The six calls

| # | Call | Message class the manual names for `useRawMsg` |
|---|---|---|
| 1 | `log.info("user {} did {}", "a", 1)` | `ParameterizedMessage` (the reporter's call) |
| 2 | `log.info(new ParameterizedMessage("user {} did {}", "b", 2))` | `ParameterizedMessage` |
| 3 | `log.printf(Level.INFO, "user %s did %d", "c", 3)` | `StringFormattedMessage` |
| 4 | `log.info(new StringFormattedMessage("user %s did %d", "d", 4))` | `StringFormattedMessage` |
| 5 | `log.info(new MessageFormatMessage("user {0} did {1}", "e", 5))` | `MessageFormatMessage` |
| 6 | `log.info(new StructuredDataMessage("id1", "user sd did 6", "audit"))` | `StructuredDataMessage` |

### The four filters

Each is placed in four positions: on the appender, on the `AppenderRef`, on the root logger, and context-wide.

| Filter | Line | Result the manual describes (calls 1 to 6, P passes, D dropped) |
|---|---|---|
| `reporter` | `<RegexFilter regex="user \{\} did \{\}" useRawMsg="true" onMatch="ACCEPT" onMismatch="DENY"/>` | `PPDDDD` |
| `rawkinds` | `<RegexFilter regex="user \{\} did \{\}\|user %s did %d\|user \{0\} did \{1\}\|user sd did 6" useRawMsg="true" onMatch="ACCEPT" onMismatch="DENY"/>` | `PPPPPP` |
| `rawdeny` | `<RegexFilter regex="user \{\} did \{\}" useRawMsg="true" onMatch="DENY" onMismatch="NEUTRAL"/>` | `DDPPPP` |
| `formatted` | `<RegexFilter regex=".*user \w+ did \d" useRawMsg="false" onMatch="ACCEPT" onMismatch="DENY"/>` | `PPPPPP` |

### The five JVM variants

| Variant | JVM argument | Message factory printed by the run |
|---|---|---|
| `default` | none | `ReusableMessageFactory`, logger `Logger` |
| `async` | `-Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector` | `ReusableMessageFactory`, logger `AsyncLogger` |
| `threadlocals-off` | `-Dlog4j2.enableThreadlocals=false` | `ParameterizedMessageFactory` |
| `webapp` | `-Dlog4j2.isWebapp=true` | `ParameterizedMessageFactory` |
| `messagefactory` | `-Dlog4j2.messageFactory=org.apache.logging.log4j.message.ParameterizedMessageFactory` | `ParameterizedMessageFactory` |

### Results, setting × version

Five runs a cell. The five runs of a cell gave the same result in every cell. A result in bold differs from what the manual describes.

`useRawMsg="true"`, filter on the appender, the `AppenderRef` or the logger (the three positions gave the same result):

| Filter (manual) | 2.20.0 `default` | 2.20.0 `async` | 2.24.0 `default` | 2.24.0 `async` | 2.26.1 `default` | 2.26.1 `async` | 2.26.1 `threadlocals-off` | 2.26.1 `webapp` | 2.26.1 `messagefactory` |
|---|---|---|---|---|---|---|---|---|---|
| `reporter` (`PPDDDD`) | `PPDDDD` | `PPDDDD` | **`DPDDDD`** | **`DPDDDD`** | **`DPDDDD`** | **`DPDDDD`** | `PPDDDD` | `PPDDDD` | `PPDDDD` |
| `rawkinds` (`PPPPPP`) | `PPPPPP` | `PPPPPP` | **`DPPPPP`** | **`DPPPPP`** | **`DPPPPP`** | **`DPPPPP`** | `PPPPPP` | `PPPPPP` | `PPPPPP` |
| `rawdeny` (`DDPPPP`) | `DDPPPP` | `DDPPPP` | **`PDPPPP`** | **`PDPPPP`** | **`PDPPPP`** | **`PDPPPP`** | `DDPPPP` | `DDPPPP` | `DDPPPP` |

`useRawMsg="true"`, context-wide filter:

| Filter (manual) | 2.20.0 `default`, `async` | 2.24.0 `default`, `async` | 2.26.1, all five variants |
|---|---|---|---|
| `reporter` (`PPDDDD`) | `PPDDDD` | `PPDDDD` | `PPDDDD` |
| `rawkinds` (`PPPPPP`) | `PPPPPP` | `PPPPPP` | `PPPPPP` |
| `rawdeny` (`DDPPPP`) | `DDPPPP` | `DDPPPP` | `DDPPPP` |

`useRawMsg="false"` (`formatted`, manual `PPPPPP`):

| Position | 2.20.0 `default`, `async` | 2.24.0 `default`, `async` | 2.26.1, all five variants |
|---|---|---|---|
| appender, `AppenderRef`, logger | `PPPPPP` | `PPPPPP` | `PPPPPP` |
| context-wide | **`PPDPPP`** | **`PPDPPP`** | **`PPDPPP`** |

What the table shows:

- Only call 1, `log.info(String, Object...)`, is wrong, and only with `useRawMsg="true"` on an appender, an `AppenderRef` or a logger, on 2.24.0 and 2.26.1 with the reusable message factory (`default`, `async`). With `ACCEPT`/`DENY` the event is dropped. With `DENY`/`NEUTRAL` the event that should be denied is written.
- Calls 2 to 6 (explicit `ParameterizedMessage`, `printf`, `StringFormattedMessage`, `MessageFormatMessage`, `StructuredDataMessage`) are correct in every `useRawMsg="true"` cell.
- 2.20.0 is correct in every `useRawMsg="true"` cell.
- Not run: `2.x` at `4a6005db8f` (the third version the issue names). It needs a build of the 2.x checkout, which this run did not do. The 2026-12-04 run of it is in `../sentry-java-6377/README.md`.
- Seen in the same run, a different cell from the one #4547 reports: a context-wide filter with `useRawMsg="false"` drops call 3 (`printf`) on 2.20.0, 2.24.0 and 2.26.1. Not followed here.

### Workaround, run on 2.26.1

Each of these gave the manual's result for call 1 in 5 of 5 runs on 2.26.1:

| Setting | Cells |
|---|---|
| The filter context-wide instead of on the appender, `AppenderRef` or logger | `default` and `async`, `reporter`, `rawkinds`, `rawdeny` |
| `-Dlog4j2.enableThreadlocals=false` | `threadlocals-off`, all three positions |
| `-Dlog4j2.isWebapp=true` | `webapp`, all three positions |
| `-Dlog4j2.messageFactory=org.apache.logging.log4j.message.ParameterizedMessageFactory` | `messagefactory`, all three positions |
| `useRawMsg="false"` with a regex written for the formatted text | `formatted`, appender, `AppenderRef`, logger, `default` and `async` |
| `log.info(new ParameterizedMessage(...))` instead of `log.info(String, Object...)` | call 2, every cell |

Raw: `output/reach-<version>/summary.tsv` and `output/reach-<version>/raw/`.
