# PR #4521: JDBC `ColumnMapping` parameters bound at the wrong index

Verdict: reproduced on 2.26.1 (wrong column written with no error, or the event lost with an exception, depending on the column order and types). The PR head `3936687b19` stores the right row in every case that broke.

Written by hand, in the same layout as the other `repros/pr-*` folders. `oss run --pack ~/apache/log4j-fix-lab repro 4521` stopped with `scenario source not found: …/core-java/src/main/java/org/apache/logging/bench/scenario/ExceptionScenario.java` on 2026-12-04.

No Docker. The database is in-process: H2 in memory (the driver `log4j-core-test` uses), and HSQLDB in memory as a second engine.

## Command

```sh
cd ~/apache/log4j-fix-lab/repros/pr-4521/log4j-pr-4521-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1                 # release, H2 2.2.224 (the version the build pins)
~/apache/log4j-wt/mvn1 ./run.sh head                   # PR head jars in target/head
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.5.252         # newest H2 on Central
~/apache/log4j-wt/mvn1 ./run.sh head 2.5.252
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.2.224 hsqldb  # HSQLDB 2.7.4 (pinned, and the newest on Central)
~/apache/log4j-wt/mvn1 ./run.sh head 2.2.224 hsqldb
```

- `run.sh <version>` takes a Log4j version found in `~/.m2` (log4j-api and log4j-core of the same version), or the name of a directory under `target/` that holds the jars.
- `target/head/` holds `log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core-2.27.0-SNAPSHOT.jar` built from the PR head `3936687b19` with `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` in the worktree, plus a `SHA` file. To rebuild: `gh pr checkout 4521`, run that command, copy the two jars.
- `target/alt-two-counters/` holds the jars of an alternative fix that keeps `setFields` (used for the "should this PR exist" check of the review).
- `target/3.0.0-beta3/` holds the Log4j 3 beta jars (`log4j-jdbc` fetched from Central, the others copied from `~/.m2`, with log4j-api 2.24.1). For those the script sets `log4j.configuration.location`. Nothing was added to `~/.m2`.
- One JVM per scenario, one at a time, `-Xmx256m`. Only the result lines are kept, 12 lines at most per scenario.

## What it does

`ColumnIndexRepro` creates one table `logs`, starts Log4j with the scenario's configuration (`src/main/resources/<scenario>.xml`, `ignoreExceptions="false"`), logs one event (a `StringMapMessage {id=7, text=hello, resourceId=res-1}` or the plain text `plain text`, level `ERROR`, context map `user=alice`), stops Log4j, then runs `SELECT * FROM logs` and prints every column.

| Scenario | Columns in the configuration, in order | Message |
|---|---|---|
| A-source-first-varchar | `id` source, `level` pattern, `msg` pattern; all `VARCHAR` | map |
| B-source-first-int | as A, `id` is `INTEGER` | map |
| C-source-middle | `level` pattern, `id` source, `msg` pattern | map |
| D-literal-default-type | `seq` literal `42`, `level` pattern, `ts` `java.sql.Timestamp`, `msg` pattern | plain |
| E-literal-date-type-first | `created` literal `CURRENT_TIMESTAMP` with `columnType="java.sql.Timestamp"`, `level`, `msg` | plain |
| F-literal-date-type-last | `level`, `msg`, then the same literal | plain |
| G-literal-contextmap-type | `tag` literal `'fixed'` with `columnType` `ThreadContextMap`, `level`, `msg` | plain |
| H-mapping-plus-column | `ColumnMapping` `id` source, then `<Column>` `level` pattern and `<Column>` `ts` `isEventTimestamp` | map |
| I-manual-example | the shape of the manual's `column-mapping.xml`: literal, two patterns, `java.util.Date`, `ThreadContextMap`, source last | map |
| J-all-source | `id` (name only), `msg` source `text` | map |
| K-source-first-plain | as A | plain |
| L-buffered | as A with `bufferSize="2"`, two events | map |

## Results (2026-12-04)

Same result on H2 2.2.224, H2 2.5.252 and HSQLDB 2.7.4 unless noted. Expected row for A: `id=7 level=ERROR msg=id="7" resourceId="res-1" text="hello"`.

| Scenario | 2.26.1 | PR head `3936687b19` |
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
| L | throws at the flush, 0 rows of 2 (`Parameter "#3" is not set`) | throws at the flush, 0 rows of 2 (`Parameter "#1" is not set`) |
| M | throws at the flush, 0 rows of 2 (`Parameter "#1" is not set`) | the same |

Scenario M (`M-buffered-all-source`: only `source` columns, `bufferSize="2"`, two `MapMessage`s) was added after the first passes; all eight combinations were then run again. 3.0.0-beta3 stores both rows in M.

- Silent wrong data on 2.26.1: a `source` column placed before a pattern (or typed) column, with compatible column types (A, C).
- An exception and a lost event on 2.26.1: the same order with an incompatible type (B), a literal with a `Date` or context type anywhere (E, F, G), a `source` mapping followed by `<Column>` elements (H).
- Not affected: literals with the default type, `source` columns placed last, only `source` columns (D, I, J).
- K and L are not fixed by the PR and were broken before it. K: a `source` column gets nothing when the message is not a `MapMessage`. L: with `bufferSize > 0` the manager passes no `MapMessage` to the binder at all (`JdbcDatabaseManager` calls `super(name, bufferSize)` without the layout).
- HSQLDB, scenario I: the write returns, but the harness cannot read the `OTHER` column back with `getBytes`, so no row line is printed. Same on both versions. On HSQLDB, L reports `statement is not in batch mode` on both versions.
- `alt-two-counters`: identical to the head on all 13.
- `3.0.0-beta3`: A and C store the same wrong row; B and H throw. The configurations here use `columnType` and `<MessageLayout/>`, which Log4j 3 does not have (`type` only, no layout element), so D to G and I are not a valid reading on 3.x. The 3.x runs with 3.x configurations are in `repros/pr-4522`.

## Mechanism

- The statement is `insert into logs (…) values (…)` with one `?` per column, and none for a literal.
- 2.26.1 binds in two passes. `setFields` numbers every non-literal mapping from 1 and binds the map value. Then `writeInternal` numbers again from 1, counts a `Date` or context-typed mapping even when it is a literal, and does not count a mapping with no layout. A pattern column after a `source` column is therefore bound one index too low and overwrites the `source` value.
- The head binds in one pass with one counter and skips literals.

## Files

- `log4j-pr-4521-repro/src/main/java/ColumnIndexRepro.java`, `src/main/resources/*.xml`, `run.sh`, `pom.xml` (for an IDE; `run.sh` uses `javac` and `java` directly)
- `output/2.26.1-h2-2.2.224.txt`, `output/2.26.1-h2-2.5.252.txt`, `output/2.26.1-hsqldb-2.7.4.txt`
- `output/head-3936687b19-h2-2.2.224.txt`, `output/head-3936687b19-h2-2.5.252.txt`, `output/head-3936687b19-hsqldb-2.7.4.txt`
- `output/alt-two-counters-h2-2.2.224.txt`, `output/3.0.0-beta3-h2-2.2.224.txt`
