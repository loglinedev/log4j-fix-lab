# PR #4411 — skip provider-reserved root fields in NoSQL `MapMessage` documents

https://github.com/apache/logging-log4j2/pull/4411 (issue #4331)

With a `MessageLayout`, `NoSqlDatabaseManager.setFields(MapMessage, ...)` copies every `MapMessage` key into the root document.
On MongoDB a key named `_id` therefore becomes the document's primary key: the application controls it, and a repeated value makes
the insert fail with `E11000 duplicate key`, losing the event. The PR adds `NoSqlConnection#isReservedFieldName` (default `false`),
implements it in `MongoDb4Connection` (`_id` only, from `reserved-fields.properties`) and `CouchDbConnection` (`(?s)_.*`), and makes
the manager skip reserved keys with one StatusLogger `WARN` per manager. `log4j-mongodb` has no connection class of its own and
reuses `MongoDb4Connection`, so the `MongoDb` appender gets the same behaviour.

The repro uses the `mongodb` service of `infra/docker-compose.yml` (`mongo:7`, started for this run and left running), a
`NoSql` appender with `MessageLayout` and `MongoDb4`, and logs two `StringMapMessage`s, both with `_id=fixed-id`, `user=u1|u2` and
`_rev=r1|r2`. The oracle reads the collection back with the driver.

## Commands

Run of 2026-12-03 on PR head `3078809d23` (base `4a6005db8f`). Jars come from `./mvnw -pl log4j-core-test,log4j-couchdb,log4j-mongodb4 -am package`
in the review worktree (`log4j-api`, `log4j-core`, `log4j-mongodb4` 2.27.0-SNAPSHOT, same build, never `~/.m2`), copied to a jars directory.
Docker Desktop was started for this run only, inside the one-at-a-time lock wrapper, and quit afterwards.

```bash
docker compose -f ~/apache/log4j-fix-lab/infra/docker-compose.yml up -d mongodb
log4j-pr-4411-repro/run.sh 2.26.1 2.26.1
log4j-pr-4411-repro/run.sh <jars dir> pr-head-3078809d23
MONGO_VERSION=5.13.0 log4j-pr-4411-repro/run.sh <jars dir> pr-head-3078809d23-driver-5.13.0
log4j-pr-4411-repro/run.sh <jars dir without reserved-fields.properties in log4j-mongodb4> pr-head-3078809d23-no-resource
```

`run.sh` takes the MongoDB driver version from `MONGO_VERSION` (default 4.11.5, the version `log4j-mongodb4` 2.26.1 declares) and caps
stderr at 2 MB.

## Results

| Version | Driver | Case | Expected | Observed | Verdict |
|---|---|---|---|---|---|
| 2.26.1 | 4.11.5 | both events stored | 2 documents | 1 (`users=[u1]`); `ERROR Unable to write to database` on the second | FAIL |
| 2.26.1 | 4.11.5 | `_id` not taken from the message | `ObjectId` | `String:fixed-id` | FAIL |
| 2.26.1 | 4.11.5 | non-reserved `_rev` kept (control) | `r1` present | `[r1]` | PASS |
| PR head `3078809d23` | 4.11.5 | both events stored | 2 documents | 2 (`users=[u1, u2]`) | PASS |
| PR head `3078809d23` | 4.11.5 | `_id` not taken from the message | `ObjectId` | two generated `ObjectId`s | PASS |
| PR head `3078809d23` | 4.11.5 | non-reserved `_rev` kept (control) | `r1` present | `[r1, r2]` | PASS |
| PR head `3078809d23` | 5.13.0 | all three cases | as above | 2 documents, two `ObjectId`s, `[r1, r2]` | PASS |
| PR head `3078809d23`, `reserved-fields.properties` deleted from the `log4j-mongodb4` jar | 4.11.5 | both events stored | 2 documents | 0; `ExceptionInInitializerError` caused by `IllegalStateException: Missing reserved-field resource: org.apache.logging.log4j.mongodb4.MongoDb4Connection: reserved-fields.properties` | FAIL |

StatusLogger on the PR head: one `WARN NoSQL manager ... ignored reserved field '_id'` for two skipped keys.

The no-resource row is not a defect of a normal install; it shows what a repackaged jar that drops the properties file does: every event
is lost with an `ERROR`, where 2.26.1 reads no resource at all.

## Without Docker: in-process provider

`ReproInProcess` needs no MongoDB and no Docker daemon. It builds a `NoSqlAppender` with `MessageLayout` over a fake `NoSqlProvider` whose
connection keeps documents in a list, rejects a repeated `_id` the way a unique primary key does, and reports `_id` as reserved through
`isReservedFieldName` (an extra method on 2.26.1, an override on the PR head). Written by hand in the pack layout because the pack
commands start the MongoDB container.

```bash
log4j-pr-4411-repro/run-inprocess.sh 2.26.1 inprocess-2.26.1
log4j-pr-4411-repro/run-inprocess.sh <jars dir> inprocess-pr-head-3078809d23
```

| Version | Case | Expected | Observed | Verdict |
|---|---|---|---|---|
| 2.26.1 | both events stored | 2 documents | 1 (`users=[u1]`); `ERROR Unable to write to database` | FAIL |
| 2.26.1 | `_id` not copied | no `_id` key | `{_rev=r1, _id=fixed-id, user=u1}` | FAIL |
| 2.26.1 | `_rev` kept (control) | `r1` present | `[r1]` | PASS |
| PR head `3078809d23` | both events stored | 2 documents | 2 (`users=[u1, u2]`) | PASS |
| PR head `3078809d23` | `_id` not copied | no `_id` key | `{_rev=r1, user=u1}`, `{_rev=r2, user=u2}` | PASS |
| PR head `3078809d23` | `_rev` kept (control) | `r1` present | `[r1, r2]` | PASS |

One `WARN NoSQL manager ... ignored reserved field '_id'` on the head. Use this variant on machines where Docker Desktop cannot run.

Side line, not part of the PR: `INFO gelf-lead MapMessage key id written as _id: true` on every row. `GelfLayout` writes a `MapMessage`
key `id` as the additional field `_id`. A lead for a separate issue; no Graylog server was run.

Earlier run (2026-11-16, head `e0ec46b7a9`): same three PASS rows; output kept under `output/pr-head-e0ec46b7a9/`.

Raw: `output/<label>/result.txt`, `output/<label>/status.txt`.

Notes: CouchDB (`(?s)_.*`) was not run end to end; `CouchDbConnectionTest` covers it with a mocked client. The design questions in the
review note (properties-file loader or plain checks, skip or prefix, the second still unanswered on #4331) are not settled by this run.
