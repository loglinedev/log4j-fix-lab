# PR #4505 — `%d` and JSON `timestamp` printed an empty date for an instant just before the epoch

**Verdict: 2.26.1 prints an empty string; PR head `675c4cd0a5` prints the date.** All nine boundary instants are correct on the head for every `%d` and JSON `timestamp` pattern, on the first and on the repeated call.

PR: https://github.com/apache/logging-log4j2/pull/4505 · Issue: https://github.com/apache/logging-log4j2/issues/4489 (its own folder: `../issue-4489/`)
Run on 2026-12-04, macOS, Java 17. Review: the maintainer's private review notes.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4505` stopped with "scenario source not found: …/ExceptionScenario.java".

## Layout

- `log4j-pr-4505-repro/pom.xml` — `log4j-api`, `log4j-core`, `log4j-layout-template-json` and `log4j-1.2-api`, all of one version
- `log4j-pr-4505-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch. Environment: `GROUPS_ARG` (`rfc5424 pattern json other`), `JAVA_OPTS`, `RESULT` (output file name), `TZ_ID` (default `UTC`)
- `log4j-pr-4505-repro/src/main/java/Sweep.java` — the defect-class sweep: one shared set of boundary instants through every formatter that receives an event time. The same file, byte for byte, is in `../pr-4495/`, `../issue-4490/` and `../issue-4489/`, so the outputs can be compared line by line
- `output/<label>/*.txt` — what each run printed
- `log4j-pr-4505-repro/target/head-jars-675c4cd0a5/` — the PR head jars (2.27.0-SNAPSHOT). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core,log4j-layout-template-json,log4j-1.2-api -am package -DskipTests -Dspotless.check.skip=true`, then copy the four jars from each module's `target/`

## Instants

Every event carries an explicit time (`Log4jLogEvent.Builder.setTimeMillis`); nothing reads the wall clock, except `HtmlLayout`, whose column is the event time minus the JVM start time and is compared after adding that start time back.

`-2208988800000` (1900-01-01T00:00:00Z), `-86400000` (one day), `-60000` (one minute), `-1000` (one second), `-999`, `-1`, then `1`, `999`, `1000` after the epoch. `0` is left out: `Log4jLogEvent.Builder` replaces a zero time with the clock time (`../issue-4489/` covers 0 through a scripted `Clock`).

Each formatter gets, per instant, a new instance on a new thread that formats the instant twice (`FRESH`), then one instance on one thread that formats all nine ascending and descending (`REUSED`).

## Commands

```bash
cd log4j-pr-4505-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-675c4cd0a5 pr-4505-head-675c4cd0a5
JAVA_OPTS=-Dlog4j2.instantFormatter=legacy RESULT=result-legacy-formatter ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-675c4cd0a5 pr-4505-head-675c4cd0a5
JAVA_OPTS=-Dlog4j2.enableThreadlocals=false RESULT=result-threadlocals-off ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-675c4cd0a5 pr-4505-head-675c4cd0a5
```

The same sweep on `2.x` without this PR is `../pr-4495/output/pr-4495-head-33ce3bcc4e/result.txt` (that head is `2.x` plus the `Rfc5424Layout` fix only).

## Results: the formatters this PR fixes

| Formatter | 2.26.1 | `2.x` without this PR (`../pr-4495/`) | PR head `675c4cd0a5`, default | head, `instantFormatter=legacy` | head, `enableThreadlocals=false` |
|---|---|---|---|---|---|
| `PatternLayout %d`, millisecond patterns (`yyyy-MM-dd'T'HH:mm:ss.SSS`, `DEFAULT`) | `-1`: empty; `-1000`, `-999`: wrong characters (`23:59:0/.000`, `'''`) | `-1`: empty | all nine correct | correct | correct |
| `PatternLayout %d`, second and minute patterns | `-1000`: empty; `-999`, `-1`: wrong second | `-1000`, `-999`, `-1`: empty | all nine correct | correct | correct |
| `JsonTemplateLayout` `timestamp` with a pattern | as `%d` | as `%d` | all nine correct | correct | correct |
| `PatternLayout %d{UNIX}`, JSON `epoch` `secs` rounded | `0` for `-999`, `-1` | correct (#4400) | correct | correct | correct |

`REUSED` rows (one formatter, nine instants up and down) pass on every version: the bug needs the first instant on a thread to be the seed.

## Results: formatters this PR does not touch, on the PR head (rows that differ from `java.time`)

| Formatter | PR head, all three modes | Belongs to |
|---|---|---|
| `Rfc5424Layout` TIMESTAMP | `-1`: `null`, `null`; `-1,-1,1,-1` on one layout: `null, null, 1970-01-01T00:00:00.001Z, 1969-12-31T23:59:59.999Z` | #4490 / PR #4495 |
| `JsonTemplateLayout` `timestamp` `epoch` `secs` | `-999`: `-.999000000`; `-1`: `{"t".:-1000000}`; `1`: `{"t.":1000000}`; `999`: `.999000000` | no issue yet: `InstantNumberFormatter.EPOCH_SECONDS` |
| `GelfLayout` `timestamp` | `0` for all six pre-epoch instants and for `1`, `999` | no issue yet: `GelfLayout.formatTimestamp` |
| `log4j-1.2-api` `ISO8601DateFormat`, `AbsoluteTimeDateFormat`, `DateTimeDateFormat` | `-1`: `…23:59:59,00-1`; `-999`: `…,00-999`; `1`, `999`: the cached `23:59:59,` prefix | no issue yet |

## Mechanism

`InstantPatternThreadLocalCachedFormatter` keeps, per thread, the key of the last instant (epoch millisecond or epoch second) and the text produced for it. A new thread's entry was `{-1L, empty StringBuilder}`. An instant whose key is `-1` matched the empty entry and the empty buffer was appended. The PR starts the entry with `null`, which no instant equals.
