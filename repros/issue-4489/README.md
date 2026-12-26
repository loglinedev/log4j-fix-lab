# Issue #4489 — `%d` and JSON `timestamp` print an empty date for the instant 1 ms or 1 s before the epoch

**Verdict: reproduced on 2.26.1** with the reporter's configuration and code, unchanged: `[]` instead of `[23:59:59.999]`, and `[]` for `%d{HH:mm:ss}{UTC}` at `-1000` ms.
**PR #4505 head `675c4cd0a5` fixes it**: `[23:59:59.999]` and `[23:59:59]`; every line of the issue's log block passes.

Issue: https://github.com/apache/logging-log4j2/issues/4489 · PR: https://github.com/apache/logging-log4j2/pull/4505 (its folder: `../pr-4505/`)
Run on 2026-12-04, macOS, Java 17. Review: the maintainer's private review notes.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4505` stopped with "scenario source not found: …/ExceptionScenario.java".

## Layout

- `log4j-issue-4489-repro/pom.xml` — `log4j-api`, `log4j-core`, `log4j-layout-template-json`, `log4j-1.2-api`, all of one version
- `log4j-issue-4489-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch. Environment: `MAIN` (`Issue4489` or `Sweep`), `GROUPS_ARG`, `JAVA_OPTS`, `RESULT`, `TZ_ID`
- `log4j-issue-4489-repro/src/main/resources/issue4489.xml` — the reporter's configuration (appender `MS`), plus one appender per line of the issue's log block
- `log4j-issue-4489-repro/src/main/java/Issue4489.java` — the reporter's code, statement for statement (R1), the second case in the issue text (R2), then each line of the log block (L1–L8)
- `log4j-issue-4489-repro/src/main/java/ScriptedClock.java` — the `log4j2.clock` of line L8; it returns the times the test sets, never the wall clock
- `log4j-issue-4489-repro/src/main/java/Sweep.java` — the minimal case: the shared boundary instants through `%d` and the JSON `timestamp` resolver (the same file as in `../pr-4505/`, `../pr-4495/`, `../issue-4490/`)
- `output/<label>/reporter*.txt`, `output/<label>/result.txt`
- `log4j-issue-4489-repro/target/head-jars-675c4cd0a5/` — the PR head jars. To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core,log4j-layout-template-json,log4j-1.2-api -am package -DskipTests -Dspotless.check.skip=true`, then copy the four jars from each module's `target/`

## The reporter's input, unchanged

```xml
<Configuration status="WARN">
  <Appenders>
    <Console name="MS"><PatternLayout pattern="%d{HH:mm:ss.SSS}{UTC}"/></Console>
  </Appenders>
  <Loggers><Root level="OFF"/></Loggers>
</Configuration>
```

```java
LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
Appender app = ctx.getConfiguration().getAppender("MS");
LogEvent event = Log4jLogEvent.newBuilder()
        .setLoggerName("repro").setLevel(Level.INFO)
        .setMessage(new SimpleMessage("m"))
        .setTimeMillis(-1)
        .build();
Thread t = new Thread(() -> System.out.println(
        "[" + new String(app.getLayout().toByteArray(event), StandardCharsets.UTF_8) + "]"));
t.start();
t.join();
```

One difference from the issue's log block: its lines with an event at `0` ms are sent at `1` ms in L1 and L3, because `Log4jLogEvent.Builder` replaces a zero time with the clock time. L8 keeps the issue's exact `-1,-1,0,-1` through the scripted clock.

## Commands

```bash
cd log4j-issue-4489-repro
MAIN=Issue4489 RESULT=reporter ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
MAIN=Issue4489 RESULT=reporter-threadlocals-off JAVA_OPTS=-Dlog4j2.enableThreadlocals=false ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
MAIN=Issue4489 RESULT=reporter-legacy-formatter JAVA_OPTS=-Dlog4j2.instantFormatter=legacy ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
MAIN=Issue4489 RESULT=reporter ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-675c4cd0a5 pr-4505-head-675c4cd0a5
GROUPS_ARG="pattern json" ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
GROUPS_ARG="pattern json" ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-675c4cd0a5 pr-4505-head-675c4cd0a5
```

## Results

| Case | 2.26.1 | PR head `675c4cd0a5` |
|---|---|---|
| R1, the reporter's code: `%d{HH:mm:ss.SSS}{UTC}`, `-1` ms, new thread | `[]` — reproduced | `[23:59:59.999]` — fixed |
| R2, `%d{HH:mm:ss}{UTC}`, `-1000` ms | `[]` — reproduced | `[23:59:59]` — fixed |
| L1, `-1,-1,1,-1` ms on one thread | `<empty>, <empty>, 00:00:00.001, 00:00:00.00/` | four correct values |
| L2, `%d{DEFAULT}{UTC}`, `-1` ms | `<empty>` | `1969-12-31 23:59:59,999` |
| L3, `%d{HH:mm:ss}{UTC}`, `-1000,-1000,1,-1000` ms | `<empty>, <empty>, 00:00:00, 00:00:0/` | four correct values |
| L4, `%d{yyyy-MM-dd HH:mm}{UTC}`, `-1000` ms | `<empty>` | `1969-12-31 23:59` |
| L5, `JsonTemplateLayout` `timestamp` `HH:mm:ss.SSS`, `-1` ms | `{"t":""}` | `{"t":"23:59:59.999"}` |
| L6, `%d{HH:mm:ss}{UTC}`, `-500` ms (the issue's `2.x` line) | `00:00:00` (the arithmetic of #4399; on `2.x` before this PR the issue records `<empty>`) | `23:59:59` |
| L7, `%d{UNIX_MILLIS}`, `-1` ms | `-1` — correct, as the issue says | `-1` |
| L8, custom clock `-1,-1,0,-1`, `Logger.info` to a `File` appender | `\|a, \|b, 00:00:00.000\|c, 00:00:00.00/\|d` | four correct lines |
| Claim "correct with `-Dlog4j2.instantFormatter=legacy`" | all ten lines pass — as claimed | not needed |
| Claim "correct with `-Dlog4j2.enableThreadlocals=false`" | **not as claimed on 2.26.1**: no empty text, but `23:59:00.00/` and `23:59:0/` (the arithmetic of #4399, fixed on `2.x` by #4400). On the PR head with the same flag the sweep in `../pr-4505/` is all correct | — |
| Minimal case, nine boundary instants through five `%d` patterns and two JSON patterns | 4, 4, 2, 4, 3 and 4, 4 of 10 rows differ | all of those rows correct. The JSON `epoch` `secs` rows in the same file still differ (5 of 10); that is `InstantNumberFormatter`, not this issue |

## Mechanism

`InstantPatternThreadLocalCachedFormatter` starts each thread's cache entry as `{-1L, empty buffer}`. An instant whose epoch millisecond (millisecond patterns) or epoch second (coarser patterns) is `-1` matches that entry and the empty buffer is appended. The entry is replaced only when a different instant is formatted on that thread. The PR starts the entry with `null`.

The `00:00:00.00/` and `'''` characters on 2.26.1 are a different defect (truncating division in `InstantPatternDynamicFormatter`, #4399), fixed on `2.x` by #4400.
