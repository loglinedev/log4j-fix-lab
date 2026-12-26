# PR #4522: JDBC `ColumnMapping` parameters bound at the wrong index, on `main`

Verdict: reproduced on 3.0.0-beta3 and on `origin/main` `f8fe2dedd2` (wrong column written with no error, or the event lost with an exception, depending on the column order and types). The PR head `5feb8ec85c` stores the right row in every case that broke.

The `2.x` half is in `repros/pr-4521`. No issue is linked to either PR, so there is no `repros/issue-*` folder.

Written by hand, from the pr-4521 harness. `oss run --pack ~/apache/log4j-fix-lab repro 4522` stopped with `scenario source not found: …/core-java/src/main/java/org/apache/logging/bench/scenario/ExceptionScenario.java` on 2026-12-04.

No Docker. The database is in-process: H2 in memory (the driver `log4j-jdbc` tests with), and HSQLDB in memory as a second engine.

## Command

```sh
cd ~/apache/log4j-fix-lab/repros/pr-4522/log4j-pr-4522-repro
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3                  # newest 3.x on Central, H2 2.4.240 (the version main pins)
~/apache/log4j-wt/mvn1 ./run.sh main-f8fe2dedd2              # origin/main
~/apache/log4j-wt/mvn1 ./run.sh pr4522-head                  # PR head
~/apache/log4j-wt/mvn1 ./run.sh pr4522-head 2.5.252          # newest H2 on Central
~/apache/log4j-wt/mvn1 ./run.sh pr4522-head 2.4.240 hsqldb   # HSQLDB 2.7.4 (pinned, and the newest on Central)
~/apache/log4j-wt/mvn1 ./run.sh alt-two-counters             # the alternative fix that keeps setFields
```

- `run.sh <dir>` takes the name of a jar directory under `target/`. Every run sets `-Dlog4j.configuration.location=<scenario>.xml`, the Log4j 3 property. Each row printed comes from the table after Log4j has stopped, so a row can only exist if the real configuration was loaded and the appender wrote it.
- `target/3.0.0-beta3/`: `log4j-core`, `log4j-plugins`, `log4j-kit`, `log4j-jdbc` 3.0.0-beta3 with log4j-api 2.24.1.
- `target/main-f8fe2dedd2/`: `log4j-jdbc` built with `JdbcDatabaseManager.java` put back to `origin/main` (`git show origin/main:<path> > <path>`); the other three jars are the head's, which are the same as `main`'s (the PR touches `log4j-jdbc` only); log4j-api 2.26.1, the version `main` pins.
- `target/pr4522-head/`: jars built from the clean PR head with `./mvnw -pl log4j-jdbc -am clean package -Dtest=… -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` in the worktree, plus a `SHA` file. To rebuild: `gh pr checkout 4522`, run that, copy the four jars.
- `target/alt-two-counters/`: `main` plus five lines (skip literals in the typed loop, `j++` for a mapping with no layout), `setFields` kept.
- One JVM per scenario, one at a time, `-Xmx256m`. Only the result lines are kept. Nothing was added to `~/.m2`.

## What it does

`ColumnIndexRepro` creates one table `logs`, starts Log4j with the scenario's configuration (`ignoreExceptions="false"`), logs one event (a `StringMapMessage {id=7, text=hello, resourceId=res-1}` or the plain text `plain text`, level `ERROR`, context map `user=alice`), stops Log4j, then runs `SELECT * FROM logs` and prints every column.

The scenarios are those of pr-4521 written for Log4j 3: `type` instead of `columnType`, no `<MessageLayout/>` (the JDBC appender has no layout element on `main`). N is new.

| Scenario | Columns in the configuration, in order | Message |
|---|---|---|
| A-source-first-varchar | `id` source, `level` pattern, `msg` pattern; all `VARCHAR` | map |
| B-source-first-int | as A, `id` is `INTEGER` | map |
| C-source-middle | `level` pattern, `id` source, `msg` pattern | map |
| D-literal-default-type | `seq` literal `42`, `level` pattern, `ts` `java.sql.Timestamp`, `msg` pattern | plain |
| E-literal-date-type-first | `created` literal `CURRENT_TIMESTAMP` with `type="java.sql.Timestamp"`, `level`, `msg` | plain |
| F-literal-date-type-last | `level`, `msg`, then the same literal | plain |
| G-literal-contextmap-type | `tag` literal `'fixed'` with `type` `ThreadContextMap`, `level`, `msg` | plain |
| H-mapping-plus-column | `ColumnMapping` `id` source, then `<Column>` `level` pattern and `<Column>` `ts` `isEventTimestamp` | map |
| I-manual-example | the shape of the manual's `column-mapping.xml`, written with `type` | map |
| J-all-source | `id` (name only), `msg` source `text` | map |
| K-source-first-plain | as A | plain |
| L-buffered | as A with `bufferSize="2"`, two events | map |
| M-buffered-all-source | only `source` columns, `bufferSize="2"`, two events | map |
| N-manual-example-columnType | I exactly as the manual prints it, with `columnType` | map |

## Results (2026-12-04)

3.0.0-beta3 and `origin/main` give the same output, line for line. Each version gives the same result on H2 2.4.240 and H2 2.5.252; HSQLDB 2.7.4 agrees unless noted.

| Scenario | 3.0.0-beta3 and `origin/main` `f8fe2dedd2` | PR head `5feb8ec85c` |
|---|---|---|
| A | **row stored, wrong, no error**: `id=[ERROR] level=[id="7" …] msg=NULL` | correct |
| B | throws, 0 rows (`NumberFormatException: For input string: "ERROR"`; HSQLDB: `invalid character value for cast`) | correct, `id=[7]` |
| C | **row stored, wrong, no error**: `level=[ERROR] id=[id="7" …] msg=NULL` | correct |
| D | correct | correct |
| E | throws, 0 rows (`Invalid value "3" for parameter "parameterIndex"`) | correct |
| F | throws, 0 rows (same) | correct |
| G | throws, 0 rows (same; HSQLDB: `incompatible data type in conversion`) | correct, `tag=[fixed]` |
| H | throws, 0 rows (`Parameter "#3" is not set`) | correct |
| I | correct | correct |
| J | correct | correct |
| K | throws, 0 rows (`Parameter "#3" is not set`) | throws, 0 rows (`Parameter "#1" is not set`) |
| L | **two rows stored, both wrong, no error** | correct, two rows |
| M | correct, two rows | correct, two rows |
| N | row stored with `ts=NULL mdc=NULL`, no error | the same |

- Silent wrong data before the PR: a `source` column placed before a pattern (or typed) column, with compatible column types (A, C, L).
- An exception and a lost event before the PR: the same order with an incompatible type (B), a literal with a `Date` or context type anywhere (E, F, G), a `source` mapping followed by `<Column>` elements (H).
- Not affected: literals with the default type, `source` columns placed last, only `source` columns (D, I, J, M).
- K is not fixed and was broken before: a `source` column gets nothing when the message is not a `MapMessage`.
- N is a different defect, not this PR's: `ColumnMapping` on `main` has no `columnType` attribute (`2.x` has had it since 2.21.0, and `main`'s manual uses it), so the `Date` and context-map columns are treated as plain columns with no layout and stay `NULL`.
- Unlike `2.x`, buffering works with `MapMessage` on `main` (L and M store both rows at the head): `main` reads the message from the event, not from a layout.
- HSQLDB: in I the write returns, but the harness cannot read the `OTHER` column back, so no row line is printed. In L and M the flush reports `statement is not in batch mode` on every version, so no row line either. Both are the same before and after the PR.
- `alt-two-counters`: identical to the head on all 14 (H2 2.4.240).

## Mechanism

Same as on `2.x` (see pr-4521): `setFields` numbers the non-literal mappings from 1 and binds the map values; `writeInternal` then numbers again from 1, counts a `Date` or context-typed literal, and does not count a mapping with no layout. The head binds in one pass with one counter and skips literals.

## Files

- `log4j-pr-4522-repro/src/main/java/ColumnIndexRepro.java`, `src/main/resources/*.xml`, `run.sh`, `pom.xml` (for an IDE; `run.sh` uses `javac` and `java` directly)
- `output/3.0.0-beta3-h2-2.4.240.txt`, `output/3.0.0-beta3-h2-2.5.252.txt`, `output/3.0.0-beta3-hsqldb-2.7.4.txt`
- `output/main-f8fe2dedd2-h2-2.4.240.txt`, `output/main-f8fe2dedd2-h2-2.5.252.txt`, `output/main-f8fe2dedd2-hsqldb-2.7.4.txt`
- `output/pr4522-head-5feb8ec85c-h2-2.4.240.txt`, `output/pr4522-head-5feb8ec85c-h2-2.5.252.txt`, `output/pr4522-head-5feb8ec85c-hsqldb-2.7.4.txt`
- `output/alt-two-counters-h2-2.4.240.txt`
