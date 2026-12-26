# Issue #4490 — `Rfc5424Layout` prints `null` as the timestamp of an event 1 ms before the epoch

**Verdict: reproduced on 2.26.1** (`<128>1 null localhost app 44355 - - m`), with one correction to the reporter's steps: the snippet in the issue builds the event without a message and throws `NullPointerException` in `Rfc5424Layout.appendMessage` before it reaches the assertion, on 2.26.1 and on the PR head alike. With a message set, as PR #4495's own test does, it prints `null`.
**PR #4495 head `33ce3bcc4e` fixes it** (`<128>1 1969-12-31T23:59:59.999Z localhost app 45169 - - m`).

Issue: https://github.com/apache/logging-log4j2/issues/4490 · PR: https://github.com/apache/logging-log4j2/pull/4495 (its folder: `../pr-4495/`)
Run on 2026-12-04, macOS, Java 17, `-Duser.timezone=UTC` as the issue says. Review: the maintainer's private review notes.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4495` stopped with "scenario source not found: …/ExceptionScenario.java".

## Layout

- `log4j-issue-4490-repro/pom.xml` — `log4j-api`, `log4j-core`, `log4j-layout-template-json`, `log4j-1.2-api`, all of one version
- `log4j-issue-4490-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch. Environment: `MAIN` (`Issue4490` or `Sweep`), `GROUPS_ARG`, `RESULT`, `TZ_ID`
- `log4j-issue-4490-repro/src/main/java/Issue4490.java` — the reporter's reproduction, statement for statement, then the other claims in the issue text
- `log4j-issue-4490-repro/src/main/java/Sweep.java` — the minimal case: the shared boundary instants through `Rfc5424Layout` (the same file as in `../pr-4495/`, `../pr-4505/`, `../issue-4489/`)
- `output/<label>/reporter.txt`, `output/<label>/result.txt`
- `log4j-issue-4490-repro/target/head-jars-33ce3bcc4e/` — the PR head jars. To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core,log4j-layout-template-json,log4j-1.2-api -am package -DskipTests -Dspotless.check.skip=true`, then copy the four jars from each module's `target/`

## The reporter's input, unchanged

```java
@Test
void rfc5424BeforeTheEpoch() { // with a UTC default time zone
    final Rfc5424Layout layout = Rfc5424Layout.newBuilder().setAppName("app").build();
    final LogEvent event = Log4jLogEvent.newBuilder().setTimeMillis(-1).build();
    final String timestamp = layout.toSerializable(event).split(" ")[1];
    assertEquals("1969-12-31T23:59:59.999Z", timestamp); // actual: null
}
```

## Commands

```bash
cd log4j-issue-4490-repro
MAIN=Issue4490 RESULT=reporter ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
GROUPS_ARG=rfc5424 ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
MAIN=Issue4490 RESULT=reporter ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-33ce3bcc4e pr-4495-head-33ce3bcc4e
GROUPS_ARG=rfc5424 ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-33ce3bcc4e pr-4495-head-33ce3bcc4e
```

## Results

| Case | 2.26.1 | PR head `33ce3bcc4e` |
|---|---|---|
| R1, the reporter's test as written (no message) | `NullPointerException` at `Rfc5424Layout.appendMessage` | the same exception |
| R1m, the same with `setMessage(new SimpleMessage("m"))` | `null` — reproduced | `1969-12-31T23:59:59.999Z` — fixed |
| R2, claim "stays `null` until another time arrives": `-1,-1,1,-1` ms on one layout | `null, null, 1970-01-01T00:00:00.001Z, 1969-12-31T23:59:59.999Z` — as claimed | four correct timestamps |
| R3, claim "`-2` ms is always correct" | `1969-12-31T23:59:59.998Z` — as claimed | the same |
| R4, the issue's "Related" note (a separate defect): year 999 | `999-06-10T00:00:00.000Z` | the same; not touched by the PR |
| Minimal case, nine boundary instants, new layout each, formatted twice | `-1`: `null`, `null`; the other eight correct | all nine correct |
| Minimal case, one layout, nine instants up and down | correct | correct |
| First event at `Long.MIN_VALUE` ms | `292269055-12-02T16:47:04.192Z` | `null` (the PR's new seed) |

## Mechanism

`Rfc5424Layout.computeTimeStampString(long now)` returns the cached string when `now == lastTimestamp`. The cache started at `lastTimestamp = -1` with no string, so a first event at `-1` ms returned `null` and `StringBuilder.append` wrote the four characters. The cache is replaced only on a miss, so `-1` ms stays `null` until another time arrives. The PR starts the key at `Long.MIN_VALUE`.

R1's exception is a different matter: `appendMessage` calls `message.getFormattedMessage()` on an event built without a message. It is the same on both versions and is not what the issue is about.
