# PR #4507 — Fix NullPointerException in EventLookup for null messages

**Verdict: the fix works.** On 2.26.1 `${event:Message}` throws for an event without a message and the status logger gets one ERROR per evaluation; on the PR head `ad98a5feda` it returns `null`, the status logger stays quiet, and every other key and a non-null message behave as before. 13 other readers of `LogEvent.getMessage()` still throw for the same event on both.

PR: https://github.com/apache/logging-log4j2/pull/4507 · Issue: https://github.com/apache/logging-log4j2/issues/4502 (its own folder: `../issue-4502/`)
Run on 2026-12-04, macOS (arm64), Java 17 (JBR 17.0.14); scenario B on Java 8 (Zulu).
Review: the maintainer's private review notes.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4507` stopped with "scenario source not found … ExceptionScenario.java".

## Layout

- `log4j-pr-4507-repro/pom.xml` — for an IDE; `run.sh` compiles with `javac`
- `log4j-pr-4507-repro/run.sh <version> [label]` — a released version from `~/.m2`; `run.sh head <jar dir> <label> [patched class dir]` — jars built from a branch, optionally with a directory of patched classes first on the class path. `SCENARIOS="A C"` narrows a run
- `src/main/java/IssueRepro.java` — the two statements of #4502, every key, three event kinds
- `src/main/java/ConfigRepro.java` — ten logging calls through a real configuration; the step name travels in the thread context (`%X{step}`)
- `src/main/java/Sweep.java` — every reader of `LogEvent.getMessage()` that a configuration can build, fed a `Log4jLogEvent` without a message
- `src/main/java/Status.java` — in-process `StatusListener` (level WARN); the positive capture is scenario A on 2.26.1
- `src/main/resources/event-message.xml`, `event-message-property.xml` (adds `<Property name="Message">`), `routing.xml` (`Routes pattern="$${event:Message}"`), `sweep.xml`
- `output/<label>/run.txt` — `2.26.1`, `pr-head-ad98a5feda`, `alt-empty`, `alt-logger`, `alt-event`
- `target/head-jars/` — the PR head jars (2.27.0-SNAPSHOT, built from `ad98a5feda`). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core -am package -DskipTests` on JDK 17, then copy `log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar`
- `target/alt-patches/*.diff` and `target/alt-{empty,logger,event}/` — the three alternatives of the review, as diffs against the PR head and as compiled classes
- `target/suggested-changes.diff` — the review's three suggestions, applied and tested in the checkout

Side jars, the same in every run: `log4j-1.2-api` 2.26.1, `log4j-layout-template-json` 2.26.1, `commons-csv` 1.14.1 (+ `commons-io` 2.20.0, `commons-codec` 1.19.0), `disruptor` 3.4.4. `log4j-api` and `log4j-core` are always a pair of the same version. In the head runs the two side Log4j modules are therefore 2.26.1 next to a 2.27.0-SNAPSHOT core; the PR does not touch them.

## Commands

```
./run.sh 2.26.1
./run.sh head target/head-jars pr-head-ad98a5feda
SCENARIOS="A C D E F G H" ./run.sh head target/head-jars alt-empty  target/alt-empty
SCENARIOS="A C D E F G H" ./run.sh head target/head-jars alt-logger target/alt-logger
SCENARIOS="A C D E F G H" ./run.sh head target/head-jars alt-event  target/alt-event
```

## Scenarios

| | What it does |
|---|---|
| A | `IssueRepro` on Java 17: lookup of every key on an event without a message, on an event with one, on a custom event with `AbstractLogEvent` defaults; then `StrSubstitutor.replace` three times |
| B | the same on Java 8 |
| C | `ConfigRepro`, `event-message.xml`, default event factory (`ReusableLogEventFactory`) |
| D | the same with `-Dlog4j2.enableThreadlocals=false` (`DefaultLogEventFactory`, what a web application gets) |
| E | D with a configuration property named `Message` |
| F | D with a `Routing` appender keyed on `$${event:Message}` |
| G | `Sweep`: 33 calls into layouts, filters, lookups, converters, appenders and the event classes |
| H | C with all loggers asynchronous |

## Results

| Check | 2.26.1 | PR head `ad98a5feda` |
|---|---|---|
| A, B: `${event:Message}`, event without a message | throws `NullPointerException` at `EventLookup.java:68` | `null` |
| A: the other seven keys, same event | resolve | same values |
| A: `${event:Message}`, event with a message | `"Hello, world!"` | same |
| A: `StrSubstitutor.replace` ×3 | text stays literal, 3 status ERRORs | text stays literal, 0 |
| A: custom event, `${event:Level}` | throws at `EventLookup.java:47` | throws at `EventLookup.java:48` |
| C: status errors (only step 7 has a null message here) | 1 | 0 |
| D: steps 3, 5, 6, 7, 9 (null message) | `event:Message=[${event:Message}]`, 5 status errors | same output, 0 |
| E: same steps, property `Message` defined | `event:Message=[${event:Message}]` | `event:Message=[VALUE_OF_THE_Message_PROPERTY]` |
| F: routing | `route=default` for the null-message events, `route=hello` for `hello` | same |
| C–F, H step 10: message text `${java:version} ${event:Logger} ${Message}` | printed verbatim by `$${event:Message}` | same: a lookup value is not evaluated again |
| G: readers that throw for a null message | 13 of 33 | 13 of 33 |
| H: asynchronous loggers, steps 3, 5, 6, 9 | `%m=[]`, `event:Message=[]` (`RingBufferLogEvent` returns an empty message) | same |

Alternatives (all on the head jars, with patched classes first):

| Label | Patch | `${event:Message}` on the issue's event | G: readers that throw |
|---|---|---|---|
| `alt-empty` | `EventLookup` returns `""` | `""`, text becomes empty, no property fallback | 13 |
| `alt-logger` | `Logger.log` replaces a null message; `EventLookup` as on `2.x` | still throws (the event never passes `Logger`); API calls with a null `Message` give an empty message | 13 (+ the lookup) |
| `alt-event` | `Log4jLogEvent` constructor stores an empty `SimpleMessage`; `EventLookup` as on `2.x` | `""` | 0 |

The 13 readers that throw (scenario G): `CsvLogEventLayout`, `CsvParameterLayout`, `GelfLayout`, `HtmlLayout`, `JsonTemplateLayout` (`MessageResolver`, `MessageParameterResolver`), `Log4j1SyslogLayout`, `Log4j1XmlLayout`, `RegexFilter`, `Rfc5424Layout`, `StringMatchFilter`, `SyslogLayout`, `LogEventAdapter.getRenderedMessage`.

## Mechanism

`EventLookup.lookup` dereferenced `event.getMessage()`; `Log4jLogEvent` keeps a null message as null (`MutableLogEvent` and `RingBufferLogEvent` return an empty `SimpleMessage` instead). The PR adds the null test in the lookup. `Logger.logMessage` would replace a null `Message` from the API with an empty one, but `AbstractLogger` calls `Logger.log`, which does not.

## Private, not for a public comment or issue

Scenario C, steps 8 and 9, on both versions: with the default event factory, `info((Message) null)` right after `info("previous-message-text")` prints `previous-message-text` again. It is outside the PR. The review file's *Security check* has the note; `@ppkarwasz` / `@vy` decide where it is discussed.

## Run again on 2026-12-29

```
./run.sh 2.26.1
./run.sh head target/base-jars base-2.x-48da08cf3d
./run.sh head target/head-jars pr-head-ad98a5feda
```

`target/base-jars` holds `log4j-api` and `log4j-core` built from `2.x` at `48da08cf3d`, `target/head-jars` the same two jars built from the PR head `ad98a5feda`. Scenarios A to H on all three.

| Check | 2.26.1 | `2.x` `48da08cf3d` | PR head `ad98a5feda` |
|---|---|---|---|
| A, B: `${event:Message}`, `Log4jLogEvent` without a message | throws `NullPointerException` | throws | `null` |
| A: `StrSubstitutor.replace`, 3 evaluations | 3 status errors | 3 status errors | 0 |
| D: `info((Message) null)` with `log4j2.enableThreadlocals=false` | `event:Message=[${event:Message}]`, 5 status errors | same as 2.26.1 | same text, 0 status errors |
| E: the same with a property named `Message` | `event:Message=[${event:Message}]` | same as 2.26.1 | `event:Message=[VALUE_OF_THE_Message_PROPERTY]` |
| F: `Routes pattern="$${event:Message}"`, events without a message | `route=default` | `route=default` | `route=default` |
| G: 33 readers of `getMessage()` | 20 return, 13 throw | 20 return, 13 throw | 20 return, 13 throw |

The `alt-empty`, `alt-logger` and `alt-event` outputs are from 2026-12-04 and were not run again. Their patched classes are not in this folder.
