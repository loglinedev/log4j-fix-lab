# PR #4246 — reproduction, run by hand

**Verdict: bug shown on 2.26.1, gone on `origin/2.x` `4a6005db8f`** (2026-12-04, section at the end of this file): after a failed manager startup 2.26.1 calls `writeInternal` for every event (Cassandra: one `NullPointerException` per event) and never calls `shutdownInternal`; `origin/2.x` skips the write with one warning and calls `shutdownInternal` once.
**Also shown: with `ignoreExceptions="false"` the logging call threw on 2.26.1 and returns normally on `origin/2.x`.**
PR state: MERGED on 2026-09-14, merge commit `e32663a474dc7c1b907c2d8552cc7cc93da4c7f9`, fixes #4241. Release: unreleased (no tag contains it; an ancestor of `origin/2.x`).
Review file: the maintainer's private review notes. Issue folder: `../issue-4241/`.
Command: `cd log4j-pr-4246-repro && ./run.sh 2.26.1 2.26.1` and `./run.sh ../target/head-jars 2.x-head-4a6005db8f`; outputs in `output/<label>/result.txt`.
The hand-run steps below (2026-08, JPA through the pack, Docker for Cassandra) were never run with saved output; the 2026-12-04 section replaces them as the way to run this.

https://github.com/apache/logging-log4j2/pull/4246 · fixes issue #4241 (yours)

Two things to demonstrate, and they pull in opposite directions:

- **A.** the bug the PR fixes — a manager whose startup failed keeps taking writes
- **B.** the regression the fix introduces — `ignoreExceptions="false"` stops working

Needs **no database service**. Everything below runs against the `jpa` app.

---

## Why JPA, and not Cassandra or NoSQL

| Manager                | `startupInternal` can fail?                | `writeInternal` guards `!isRunning()`? |
|------------------------|--------------------------------------------|----------------------------------------|
| `CassandraManager`     | ✅ `cluster.connect()`                      | ❌ **none — this is the NPE in #4241**  |
| `JpaDatabaseManager`   | ✅ `Persistence.createEntityManagerFactory` | ✅ throws `AppenderLoggingException`    |
| `NoSqlDatabaseManager` | ❌ empty method                             | ✅ throws `AppenderLoggingException`    |
| `JdbcDatabaseManager`  | ❌ empty method                             | n/a                                    |

Cassandra shows **A** but needs a live node (and the `cassandra-init` compose
service, not `cassandra` — the bare node stores nothing silently).

JPA is the only manager that fails startup for real with nothing external down,
**and** already handles the aftermath correctly. So it shows **B** — which is the
half worth arguing about on the PR, because the Cassandra half is not in dispute.

---

## Config

`configs/xml/repro-jpa-failed-startup.xml`. Two attributes carry the whole repro:

```xml
<JPA name="Jpa"
     persistenceUnitName="benchLoggingDoesNotExist"   <!-- not in persistence.xml -->
     entityClassName="org.apache.logging.bench.jpa.BenchLogEntity"
     bufferSize="0"
     ignoreExceptions="false"/>                        <!-- the point of the repro -->
```

`bufferSize="0"` matters: above 0 the appender batches and `write()` takes the
`buffer(event)` branch instead of `writeThrough`, which is not the path under test.

---

## B — the regression. Run this one.

### B1. Baseline, against a release. Do this first.

`--install` overwrites `2.27.0-SNAPSHOT`, so a baseline taken afterwards measures
the PR twice.

```bash
cd ~/apache/log4j-fix-lab
oss run run jpa --config xml/repro-jpa-failed-startup --version 2.26.1 messages
```

**Expect:** the run fails loudly. `AppenderLoggingException: Cannot write logging
event; JPA manager not connected to the database.` propagates out of the logging
call on the application thread, because `ignoreExceptions="false"`.

If it exits 0 and looks clean, do not conclude the config is wrong — raise the
level before assuming anything:

```bash
BENCH_JVM_ARGS='-Dlog4j2.debug=true -Dlog4j2.StatusLogger.level=TRACE' \
  oss run run jpa --config xml/repro-jpa-failed-startup --version 2.26.1 messages
```

Keep the output:

```bash
oss run run jpa --config xml/repro-jpa-failed-startup --version 2.26.1 messages \
  > repros/pr-4246/output/2.26.1-baseline.log 2>&1
```

### B2. Install the PR

Your clone has a staged change to `AsyncTraceContextBenchmark.java`, so stash
before switching branches:

```bash
cd ~/apache/logging-log4j2
git stash push -m "pre-4246" log4j-perf-test/src/main/java/org/apache/logging/log4j/perf/jmh/AsyncTraceContextBenchmark.java

cd ~/apache/log4j-fix-lab
oss run pr 4246 --checkout --install        # publishes the PR as 2.27.0-SNAPSHOT
```

### B3. After

```bash
oss run run jpa --config xml/repro-jpa-failed-startup messages \
  > repros/pr-4246/output/pr-4246-after.log 2>&1
```

**Expect:** no `AppenderLoggingException`. The run completes. One
`StatusLogger` line — *"JpaDatabaseManager Jpa is not running; skipping database
write until startup succeeds"* — and then nothing, for the life of the process.

**That difference is the finding.** A user who wrote `ignoreExceptions="false"`
asked to be told when logging to the database fails, and after this PR they are
not told.

### B4. Restore

```bash
cd ~/apache/logging-log4j2
git switch 2.x && git stash pop
mvn install -DskipTests      # put the real 2.27.0-SNAPSHOT back
```

That last step is easy to skip and expensive to forget — every later `oss run`
run defaulting to `2.27.0-SNAPSHOT` silently tests PR #4246 until you do.

---

## A — the underlying bug, if you want it too

Same config, but drop `ignoreExceptions="false"` to see what an ordinary user
gets, and compare Cassandra's behaviour:

```bash
docker compose -f infra/compose.yaml up -d cassandra-init      # NOT `cassandra`
oss run run nosql --config xml/appender-nosql --version 2.26.1
```

Then kill the node mid-run so `cluster.connect()` fails on reconfiguration.
`CassandraManager.writeInternal` has no `!isRunning()` guard, so it walks
`columnMappings` and dereferences a `preparedStatement` that `startupInternal`
never assigned — one NPE per event, each burying the original cause.

Your existing captures of this: `docs/evidence/nosql-cassandra-startup.log`,
`docs/evidence/nosql-hang-threads.txt`.

---

## What to conclude

If B reproduces, the PR should be asked to drop the `write()` change entirely and
instead add the missing guard to `CassandraManager.writeInternal` — three lines,
one module, no base-class contract change, and #4241 still closes.

Full reasoning and a paste-ready comment:
[the maintainer's private review notes](../../the maintainer's private review notes)

---

## 2026-12-04 — standalone repro, 2.26.1 against `origin/2.x`

Written by hand in the standard layout; no container, no database server, loopback only. Six JVMs per version, each capped
at 90 s, each with a `StatusListener` (level `WARN`) that counts the status logger lines, three events logged, then
`LoggerContext.stop(10, SECONDS)`, then a look at the live non-daemon threads and at whether the JVM exits by itself.

### Commands

```bash
cd log4j-pr-4246-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars 2.x-head-4a6005db8f
```

Head jars: `target/head-jars/` holds `log4j-api`, `log4j-core` and `log4j-cassandra` `2.27.0-SNAPSHOT`, built from `origin/2.x`
`4a6005db8f` (`git merge-base --is-ancestor e32663a47 4a6005db8f` is true) with
`./mvnw -pl log4j-core,log4j-cassandra -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true`.
Third-party jars are the same in both columns: `cassandra-driver-core` 3.11.5, `h2` 2.2.224.
`origin/2.x` carries later changes to the same two classes as well, so the right column is "the branch", not "the merge commit alone".

### Scenarios

| Scenario | Appender and manager | How startup fails |
|---|---|---|
| `stub`, `stub-strict` | `StubManager extends AbstractDatabaseManager` behind an `AbstractDatabaseAppender`, in `Repro.java`; `writeInternal` has the not-running guard `JpaDatabaseManager` and `NoSqlDatabaseManager` have | `startupInternal()` calls `DriverManager.getConnection("jdbc:h2:mem:missing;IFEXISTS=TRUE")`: embedded H2, in process, the database does not exist |
| `cassandra`, `cassandra-strict` | the real `<Cassandra>` appender of `log4j-cassandra` | contact point `127.0.0.1` on a port that was bound and closed again: `cluster.connect()` throws `NoHostAvailableException` |
| `jdbc-h2`, `jdbc-h2-strict` | the real `<JDBC>` appender with `<DriverManager connectionString="jdbc:h2:mem:missing;IFEXISTS=TRUE"/>` | it does not: `JdbcDatabaseManager.startupInternal()` is empty, the manager reports `isRunning=true` and connects on the first write |

`-strict` is the same with `ignoreExceptions="false"`.

### Results

| Scenario | What | 2.26.1 | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| all four `stub` / `cassandra` | after start | appender started, `manager.isRunning=false`, 1 x `ERROR … Could not perform database startup operations` | same |
| `stub` | 3 writes | return normally; `writeInternal` called 3 times; 3 x `ERROR Unable to write to database [STUB]…` and 3 x `ERROR An exception occurred processing Appender STUB` | return normally; `writeInternal` called 0 times; 1 x `WARN StubManager STUB is not running; skipping database write until startup succeeds` |
| `stub` | `stop(10 s)` | returns `true` in 1 ms; `shutdownInternal` called **0** times | returns `true` in 1 ms; `shutdownInternal` called **1** time |
| `stub-strict` | 3 writes | each **throws** `AppenderLoggingException: Cannot write logging event; stub manager not connected to the database.` to the caller | each **returns normally**; the one `WARN` above, nothing else |
| `cassandra` | 3 writes | return normally; 3 x `ERROR Unable to write to database [DB]… [NullPointerException: Cannot invoke "PreparedStatement.bind(Object[])" because "this.preparedStatement" is null]` and 3 x `ERROR An exception occurred processing Appender DB` | return normally; 1 x `WARN CassandraManager DB is not running; skipping database write until startup succeeds` |
| `cassandra` | `stop(10 s)` | returns `true` in 0 ms (nothing is closed); 3 s later the non-daemon thread `globalEventExecutor-6-2` is still alive | returns `true` in about 2050 ms (`cluster.close()` runs); no non-daemon thread left |
| `cassandra-strict` | 3 writes | each **throws** `AppenderLoggingException: Unable to write to database in appender: Cannot invoke "…PreparedStatement.bind(Object[])" because "this.preparedStatement" is null` | each **returns normally**; the one `WARN` |
| `jdbc-h2`, `jdbc-h2-strict` | 3 writes | first write takes about 5040 ms (the reconnect latch), then `AppenderLoggingException: Error sending to JdbcManager…`; writes 2 and 3 `Error writing to JDBC Manager…`; thrown to the caller with `ignoreExceptions="false"`, status `ERROR` lines otherwise | identical |
| `jdbc-h2`, `jdbc-h2-strict` | `stop(10 s)` | `true` in 3 to 6 ms | `true` in 6 ms |
| every scenario | JVM after `main` returns | exits on its own, exit 0 | exits on its own, exit 0 |

### Mechanism

`AbstractDatabaseManager.startup()` catches the exception from `startupInternal()` and leaves `running=false`. On 2.26.1
`write()` does not look at `running`, so every event reaches `writeInternal()` on a half-built manager, and `shutdown()` runs
`shutdownInternal()` only `if (isRunning())`, so whatever startup acquired is never released. On `origin/2.x` `write()` returns
early when the manager is not running and warns once, and `shutdown()` calls `shutdownInternal()` once whatever `running` says;
`CassandraManager.shutdownInternal()` tolerates a `null` session and closes the `Cluster`.

The JDBC appender is not on this path: its startup cannot fail, a connection that cannot be made surfaces on the write, and the
two versions behave the same.

### Against the review file

- Agrees: the `ignoreExceptions="false"` change the review measured with a test-tree manager (threw on `origin/2.x` before the
  merge, returns normally after) is what `stub-strict` and the real `cassandra-strict` show here.
- Not shown here: a shutdown that does not complete. With a closed loopback port the JVM exits on its own on 2.26.1 too; the
  only trace of the missing `cluster.close()` is the 0 ms `stop()` and one Netty thread that is still alive 3 s later. The JVM
  that cannot exit (#4242) needs a node that accepts the connection and a missing keyspace:
  `not run: needs a container, Docker Desktop crashes on this 8 GB machine` —
  `docker compose -f infra/docker-compose.yml up -d cassandra` in `~/apache/log4j-fix-lab`, then the `cassandra` scenario against port 9042 with a keyspace that does not exist.

### Not run

`JpaAppender` (`log4j-jpa`, a persistence unit that does not exist) — the `stub` scenarios stand in for it; the 3.x column.

