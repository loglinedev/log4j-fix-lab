# Issue #4241 — `AbstractDatabaseManager`: a manager whose startup failed still receives writes, and is never shut down

**reproduced on 2.26.1**: after a failed `startupInternal()` every event reaches `writeInternal()` (Cassandra: one `NullPointerException` per event, `this.preparedStatement is null`) and `stop()` never calls `shutdownInternal()`.
**real issue: yes** — fixed by PR #4246 (merge commit `e32663a474dc7c1b907c2d8552cc7cc93da4c7f9`, unreleased); on `origin/2.x` `4a6005db8f` the writes are skipped with one warning and `shutdownInternal()` runs once.

Issue: https://github.com/apache/logging-log4j2/issues/4241 (CLOSED) · PR: https://github.com/apache/logging-log4j2/pull/4246
Run on 2026-12-04, macOS, Java 17.0.14, loopback only, no container.
Review of the fix: the maintainer's private review notes.

This folder is the reproduction of `../pr-4246/`, the same source; `output/` is a copy of that run. The full table,
the scenarios and the mechanism are in `../pr-4246/README.md`, section "2026-12-04".

## Command

```bash
cd log4j-issue-4241-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../../pr-4246/target/head-jars 2.x-head-4a6005db8f
```

## The two claims of the issue

| Claim | 2.26.1 | `origin/2.x` `4a6005db8f` |
|---|---|---|
| `write()` does not check `isRunning()` | `stub`: `writeInternal` called 3 times for 3 events; `cassandra`: 3 x `ERROR Unable to write to database [DB]… NullPointerException … "this.preparedStatement" is null` | `writeInternal` called 0 times; 1 x `WARN <Manager> <name> is not running; skipping database write until startup succeeds` |
| `shutdown()` skips `shutdownInternal()` and returns `true` | `stub`: `stop()` returns `true`, `shutdownInternal` called 0 times; `cassandra`: `stop()` returns in 0 ms and a Netty non-daemon thread is still alive 3 s later | `shutdownInternal` called once; `cassandra`: `stop()` takes about 2 s (`cluster.close()`), no non-daemon thread left |

The issue's log lines (`Could not perform database startup operations`, then the `PreparedStatement.bind` `NullPointerException`
per event) are what the `cassandra` scenario prints on 2.26.1, with `NoHostAvailableException` (closed loopback port) in
place of the reporter's `InvalidQueryException: Keyspace 'log4j' does not exist`.

The issue says "JDBC, JPA, NoSQL". The real JDBC appender is not affected in this run: `JdbcDatabaseManager.startupInternal()`
is empty, so its startup cannot fail (`jdbc-h2` scenarios, identical on both versions).

## Not run

The JVM that cannot exit (#4242): `not run: needs a container, Docker Desktop crashes on this 8 GB machine` —
`docker compose -f infra/docker-compose.yml up -d cassandra` in `~/apache/log4j-fix-lab`, then the `cassandra` scenario against port 9042 with a keyspace that does not exist.
