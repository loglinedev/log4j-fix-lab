# Issue #4502 — `EventLookup` throws `NullPointerException` for `${event:Message}` when the event has no message

**Verdict: reproduced on 2.26.1. The head of PR #4507 (`ad98a5feda`) fixes it.**

Issue: https://github.com/apache/logging-log4j2/issues/4502 · PR: https://github.com/apache/logging-log4j2/pull/4507
Run on 2026-12-04, macOS (arm64), Java 17 (JBR 17.0.14) and Java 8 (Zulu).
Review: the maintainer's private review notes.
Issue description: #4502 · last edited never

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4507` stopped with "scenario source not found … ExceptionScenario.java".

## The reporter's input, unchanged

The issue gives no configuration and no program. It makes two statements:

> `EventLookup.lookup` returns `event.getMessage().getFormattedMessage()` for the `Message` key without a null check (`EventLookup.java:68`). `Log4jLogEvent` accepts a null message, so `${event:Message}` throws `NullPointerException` for such an event. The `Marker` key already checks for null (`EventLookup.java:41`).
>
> `StrSubstitutor` catches it, so the expression stays literal, but every evaluation logs "Resolver failed to lookup event:Message" to the status logger.

`IssueRepro` runs exactly those two statements: a `Log4jLogEvent` built without a message, `new EventLookup().lookup(event, key)` for every key, then `StrSubstitutor.replace(event, "msg=[${event:Message}] …")` three times with a `StatusListener` counting the status lines. `ConfigRepro` is the minimal case with a real configuration.

## Layout

- `log4j-issue-4502-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version (for an IDE; `run.sh` compiles with `javac`)
- `log4j-issue-4502-repro/run.sh <version> [label]` — a released version from `~/.m2`; `run.sh head <jar dir> <label>` — jars built from a branch
- `src/main/java/IssueRepro.java`, `ConfigRepro.java`, `Status.java` (the in-process `StatusListener`)
- `src/main/resources/event-message.xml` — Console appender, pattern with `$${event:Message}`, `$${event:Logger}`, `$${event:Level}`, `%m`
- `output/2.26.1/run.txt`, `output/pr-4507-head-ad98a5feda/run.txt`
- `log4j-issue-4502-repro/target/head-jars/` — the PR head jars (2.27.0-SNAPSHOT, built from `ad98a5feda`). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core -am package -DskipTests` on JDK 17, then copy `log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar`

## Commands

```
./run.sh 2.26.1
./run.sh head target/head-jars pr-4507-head-ad98a5feda
```

## Results

| Check | 2.26.1 | PR #4507 head `ad98a5feda` |
|---|---|---|
| `EventLookup.lookup(event, "Message")`, event without a message (Java 17 and Java 8) | throws `NullPointerException` at `EventLookup.java:68` | `null` |
| the other keys on the same event (`Marker`, `ThreadName`, `Level`, `ThreadId`, `Timestamp`, `Exception`, `Logger`) | `null`, `"main"`, `"INFO"`, id, millis, `null`, the logger name | same |
| `EventLookup.lookup(event, "Message")`, event with a message | `"Hello, world!"` | same |
| `StrSubstitutor.replace`, 3 evaluations | text stays `msg=[${event:Message}]`; 3 status lines `ERROR Resolver failed to lookup event:Message <- java.lang.NullPointerException` | text stays `msg=[${event:Message}]`; 0 status lines |
| `ConfigRepro`, `log4j2.enableThreadlocals=false`: `info((Message) null)`, `atInfo().log((Message) null)`, `LoggerConfig.log(event without a message)` | `event:Message=[${event:Message}]`, 5 status errors for 5 such events | same output, 0 status errors |
| custom event with `AbstractLogEvent` defaults, key `Level` | throws `NullPointerException` at `EventLookup.java:47` | throws at `EventLookup.java:48` (not part of the issue; finding 1 of the review) |

## Mechanism

`EventLookup.lookup` called `event.getMessage().getFormattedMessage()`. `Log4jLogEvent` stores a null message as it is (`Log4jLogEvent.java:743`), so the call throws. `StrSubstitutor.resolveVariable` catches every `Throwable`, logs it at ERROR and leaves the variable unresolved. The PR returns `null` when there is no message; `Interpolator` then asks the default lookup for `Message`, finds nothing, and the text stays as written.

## Run again on 2026-12-29

```
./run.sh 2.26.1
./run.sh head target/base-jars base-2.x-48da08cf3d
./run.sh head target/head-jars pr-4507-head-ad98a5feda
```

`target/base-jars` holds `log4j-api` and `log4j-core` built from `2.x` at `48da08cf3d` (`./mvnw -pl log4j-core -am package -DskipTests`), `target/head-jars` the same two jars built from the PR head `ad98a5feda`.

| Check | 2.26.1 | `2.x` `48da08cf3d` | PR #4507 head `ad98a5feda` |
|---|---|---|---|
| `EventLookup.lookup(event, "Message")`, event without a message | throws `NullPointerException` at `EventLookup.java:68` | throws at `EventLookup.java:68` | `null` |
| `StrSubstitutor.replace`, 3 evaluations | text stays `msg=[${event:Message}]`, 3 status errors | text stays, 3 status errors | text stays, 0 status errors |
| custom event with `AbstractLogEvent` defaults, key `Level` | throws at `EventLookup.java:47` | throws at `EventLookup.java:47` | throws at `EventLookup.java:48` |

Outputs: `output/2.26.1/run.txt`, `output/base-2.x-48da08cf3d/run.txt`, `output/pr-4507-head-ad98a5feda/run.txt`.
