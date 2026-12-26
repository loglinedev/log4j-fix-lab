# PR #4495 — `Rfc5424Layout` printed `null` as TIMESTAMP for an event at -1 ms

**Verdict: 2.26.1 prints `null`; PR head `33ce3bcc4e` prints `1969-12-31T23:59:59.999Z`.** All nine boundary instants are correct on the head.

PR: https://github.com/apache/logging-log4j2/pull/4495 · Issue: https://github.com/apache/logging-log4j2/issues/4490 (its own folder: `../issue-4490/`)
Run on 2026-12-04, macOS, Java 17. Review: the maintainer's private review notes.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4495` stopped with "scenario source not found: …/ExceptionScenario.java".

## Layout

- `log4j-pr-4495-repro/pom.xml` — `log4j-api`, `log4j-core`, `log4j-layout-template-json` and `log4j-1.2-api`, all of one version
- `log4j-pr-4495-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch. Environment: `GROUPS_ARG` (`rfc5424 pattern json other`), `JAVA_OPTS`, `RESULT` (output file name), `TZ_ID` (default `UTC`)
- `log4j-pr-4495-repro/src/main/java/Sweep.java` — the defect-class sweep: one shared set of boundary instants through every formatter that receives an event time. The same file is in `../issue-4490/`, `../pr-4505/` and `../issue-4489/`, so the outputs can be compared line by line
- `output/<label>/*.txt` — what each run printed
- `log4j-pr-4495-repro/target/head-jars-33ce3bcc4e/` — the PR head jars (2.27.0-SNAPSHOT). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core,log4j-layout-template-json,log4j-1.2-api -am package -DskipTests -Dspotless.check.skip=true`, then copy the four jars from each module's `target/`

## Instants

Every event carries an explicit time (`Log4jLogEvent.Builder.setTimeMillis`); nothing reads the wall clock, except `HtmlLayout`, whose column is the event time minus the JVM start time and is compared after adding that start time back.

`-2208988800000` (1900-01-01T00:00:00Z, far negative, a day boundary), `-86400000` (one day), `-60000` (one minute), `-1000` (one second), `-999`, `-1`, then `1`, `999`, `1000` after the epoch. `0` is left out: `Log4jLogEvent.Builder` replaces a zero time with the clock time.

Each formatter gets, per instant, a new instance on a new thread that formats the instant twice (`FRESH`), then one instance on one thread that formats all nine ascending and descending (`REUSED`). Two more `Rfc5424Layout` rows: `-1,-1,1,-1` on one layout (`SEED`), and a first event at `Long.MIN_VALUE`.

## Commands

```bash
cd log4j-pr-4495-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-33ce3bcc4e pr-4495-head-33ce3bcc4e
JAVA_OPTS=-Dlog4j2.instantFormatter=legacy RESULT=result-legacy-formatter ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-33ce3bcc4e pr-4495-head-33ce3bcc4e
JAVA_OPTS=-Dlog4j2.enableThreadlocals=false RESULT=result-threadlocals-off ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-33ce3bcc4e pr-4495-head-33ce3bcc4e
TZ_ID=Asia/Kolkata GROUPS_ARG=rfc5424 RESULT=result-rfc5424-asia-kolkata ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-33ce3bcc4e pr-4495-head-33ce3bcc4e
```

## Results: the layout this PR fixes

| Row | 2.26.1 | PR head `33ce3bcc4e` |
|---|---|---|
| `FRESH` `-1` ms | `null`, `null` — FAIL | `1969-12-31T23:59:59.999Z` twice — PASS |
| `FRESH`, the other eight instants | PASS | PASS |
| `REUSED`, nine instants up and down | PASS | PASS |
| `SEED` `-1,-1,1,-1` on one layout | `null, null, 1970-01-01T00:00:00.001Z, 1969-12-31T23:59:59.999Z` — FAIL | all four correct — PASS |
| first event at `Long.MIN_VALUE` ms | `292269055-12-02T16:47:04.192Z` (a BC year, printed without an era) | `null` (the new seed; a time 292 million years back) |
| default zone `Asia/Kolkata`, all rows | not run | PASS, offsets print as `+05:30` |

## Results: every other formatter, on the PR head (rows that differ from `java.time`)

| Formatter | 2.26.1 | PR head, default | head, `instantFormatter=legacy` | head, `enableThreadlocals=false` | Belongs to |
|---|---|---|---|---|---|
| `PatternLayout %d`, millisecond patterns | `-1`: empty; `-1000`, `-999`: wrong characters | `-1`: empty | correct | correct | #4489 / PR #4505 (arithmetic part fixed by #4400) |
| `PatternLayout %d`, second and minute patterns | `-1000`: empty; `-999`, `-1`: wrong second | `-1000`, `-999`, `-1`: empty | correct | correct | #4489 / PR #4505 |
| `PatternLayout %d{UNIX}` | `0` for `-999`, `-1` | correct | correct | correct | fixed by #4400 |
| `JsonTemplateLayout` `timestamp` with a pattern | as `%d` | as `%d` | correct | correct | #4489 / PR #4505 |
| `JsonTemplateLayout` `timestamp` `epoch` `secs` | `-999`: `-.999000000`; `-1`: `{"t".:-1000000}`; `1`: `{"t.":1000000}`; `999`: `.999000000` | the same | the same | the same | no issue yet: `InstantNumberFormatter.EPOCH_SECONDS` |
| `GelfLayout` `timestamp` | `0` for all six pre-epoch instants and for `1`, `999` | the same | the same | the same | no issue yet: `GelfLayout.formatTimestamp` |
| `log4j-1.2-api` `ISO8601DateFormat`, `AbsoluteTimeDateFormat`, `DateTimeDateFormat` | `-1`: `…23:59:59,00-1`; `-999`: `…,00-999`; `1`, `999`: the cached `23:59:59,` prefix | the same | the same | the same | no issue yet |
| `SyslogLayout` (BSD), `HtmlLayout` default column, `%d{UNIX_MILLIS}`, JSON `epoch` `nanos`, `millis`, rounded forms | correct (rounded seconds wrong on 2.26.1 at `-999`, `-1`) | correct | correct | correct | — |

## Mechanism

`Rfc5424Layout.computeTimeStampString(long now)` keeps a one-entry cache: `lastTimestamp` and `timestamppStr`. It returns `timestamppStr` when `now == lastTimestamp`. The fields started at `-1` and `null`, so a first event at `-1` ms hit the empty entry and `StringBuilder.append((String) null)` wrote `null`. The PR starts `lastTimestamp` at `Long.MIN_VALUE`.
