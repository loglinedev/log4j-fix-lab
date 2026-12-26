# PR #4484 — workout

https://github.com/apache/logging-log4j2/pull/4484 — *Remove unused `lastRollDate` variable in `CronTriggeringPolicy` (#4483)* (issue #4483, repro in `../issue-4483/`)

**Status: run 2026-12-04 (IST) on 2.26.1, the PR base `ea28f5a78b`, the PR head `c6c6210e6a`, `origin/2.x` `4a6005db8f`, `origin/2.x` with the field removed, and `origin/2.x` with the field's reader put back.**

**Result: the removal changes no archive name and loses no line. Head equals its base; `origin/2.x` with the field removed equals `origin/2.x`.**

Built by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4484` stopped with
`scenario source not found: …/apps/core-java/…/ExceptionScenario.java` (oss 4.10.6).

## Run

```bash
log4j-pr-4484-repro/run.sh 2.26.1                                   # release, from Maven Central
log4j-pr-4484-repro/run.sh head-c6c6210e6a target/jars/head-c6c6210e6a   # any local build: a folder with one log4j-api and one log4j-core jar
```

`run.sh <label> [jar dir]` pairs `log4j-api` with the `log4j-core` of the same build, prints the bytecode count of `lastRollDate`
(`javap -p -c`, declared / `putfield` / `getfield`) and runs four scenarios, each in a new JVM and a new folder under `output/<label>/<UTC stamp>/`.
`LINES=25` gives a short pass (about 20 s per label); the default 70 lines takes about 45 s per label.

## Scenarios

`RollingFile`, `CronTriggeringPolicy schedule="0/2 * * * * ?"`, pattern `app-%d{yyyy-MM-dd-HH-mm-ss}.log` (`-%i` with the size policy), one 100-byte line every 100 ms.

| | Policies | `evaluateOnStartup` | Starts with |
|---|---|---|---|
| S1 | Cron | false | no file |
| S2 | Cron | true | an `app.log` of 3 lines whose creation time is 5 periods (10 s) old |
| S3 | Cron + `SizeBasedTriggeringPolicy size="700 B"` | false | no file |
| S4 | Cron + size | true | the same old `app.log` |

Time: the policy takes its clock from `new Date()` and the configuration scheduler, there is no clock to inject, so the cron tick is real.
It is a 2-second tick and each scenario runs 7 s. The app waits (at most 4 s, in 5 ms steps) until it is 250–350 ms into a period before it starts, so the startup roll never races a fire.

Oracle, per archive: `name − period of its first line`, in seconds. `0` = the archive is named after the period its content starts in.
The `SIG` line keeps the distinct values, the value for the archive that holds the old file, and the lines lost (written − found). Archive counts are printed after `|` and are not compared; they move by one with timing.

## Results

| Build | `lastRollDate` in bytecode (declared / written / read) | S1 | S2 | S3 | S4 |
|---|---|---|---|---|---|
| 2.26.1 | 1 / 3 / 1 | `[0]` | `[0]`, old `8s`, lost 0 | `[-2, 0]` | `[-2, 0]`, old `8s`, lost 0 |
| PR base `ea28f5a78b` | 1 / 3 / 0 | `[0]` | `[0]`, old none, **lost 3** | `[-2, 0]` | `[-2, 0]`, old `10s`, lost 0 |
| **PR head `c6c6210e6a`** | 0 / 0 / 0 | `[0]` | `[0]`, old none, **lost 3** | `[-2, 0]` | `[-2, 0]`, old `10s`, lost 0 |
| `origin/2.x` `4a6005db8f` | 1 / 3 / 0 | `[0]` | `[0]`, old `0s`, lost 0 | `[-2, 0]` | `[-10, -2, 0]`, old `0s`, lost 0 |
| **`origin/2.x` + field removed** | 0 / 0 / 0 | `[0]` | `[0]`, old `0s`, lost 0 | `[-2, 0]` | `[-10, -2, 0]`, old `0s`, lost 0 |
| `origin/2.x` + reader restored | 1 / 3 / 1 | `[0]` | `[0]`, old `0s`, lost 0 | `[-2, 0]` | `[-10, -2, 0]`, old `0s`, lost 0 |

Raw: `output/<label>/result.txt` (second pass, 19:46Z–19:50Z on 2026-12-03 UTC) and the per-archive rows in `output/<label>/<stamp>/S?.txt`.

Read it in pairs:

- **Head against its base:** identical in all four scenarios. The 3 lost lines in S2 are on both: the head sits on a base from before #4440, which fixed that overwrite.
- **`origin/2.x` with the field removed against `origin/2.x`:** identical in all four scenarios. This is what a rebased #4484 gives.
- **2.26.1 against `origin/2.x`:** they differ (old-file archive `8s` against `0s`, and `-10` in S4). That is #4226 and #4440, both merged after 2.26.1. It is not this PR.
- **`[-2, 0]` in S3 and S4 on every build:** size-based archives are named one period back. That is #2492 / #4527, on 2.26.1 too.
- **Reader restored:** the same names in these four scenarios; the difference it makes is in direct-write mode, where `RollingAppenderDirectCronTest` fails with it (run in the clone, see the review file).

## Mechanism

`CronTriggeringPolicy.rollover()` passes two times to `RollingFileManager.rollover(Date, Date)`, and those decide the `%d` part of the archive name.
On 2.26.1 the second one was the field `lastRollDate`. #4226 (`d1f9355a55`, 2026-08-31) replaced it with the local fire time `rollTime`.
Since then the field is written in three places and read nowhere (`getfield` count 0 on every 2.27.0-SNAPSHOT build above), so deleting it cannot change a name.
The field is `volatile`; with no read there is no happens-before edge to lose either.

## How the jars were built

All from the review worktree `~/apache/log4j-wt/pr4484` (removed after the review), never from `~/.m2`:

```bash
./mvnw -pl log4j-core-test -am package -Dtest=<nine cron test classes, fully qualified> -Dsurefire.failIfNoSpecifiedTests=false \
  -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
cp log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar <repro>/target/jars/<label>/
```

- `head-c6c6210e6a`: the worktree as checked out.
- `base-ea28f5a78b`: `git show HEAD~1:<CronTriggeringPolicy.java> > <same path>`, `-pl log4j-core -am package -DskipTests`.
- `2x-4a6005db8f`: every file that differs from `origin/2.x` under `pom.xml`, `log4j-bom`, `log4j-parent`, `log4j-api*`, `log4j-core*` (31 changed, 7 added) written from `git show origin/2.x:<path>`.
- `2x-4a6005db8f-field-removed`: the same tree, `CronTriggeringPolicy.java` passed through `../issue-4483/log4j-issue-4483-repro/src/main/python/remove_field.py … all-writes`.
- `2x-4a6005db8f-read-restored`: the same tree, `rollover()` calling `manager.rollover(cronExpression.getPrevFireTime(rollTime), lastRollDate)` as on 2.26.1.

The jars are kept in `log4j-pr-4484-repro/target/jars/<label>/`, each beside the `CronTriggeringPolicy.java` it was built from.

## Notes

- `output/short-2.26.1`, `output/short-head` and the earlier stamp folders (19:37Z–19:42Z) are the short pass and a first full pass.
  That first pass waited for one exact millisecond to start and often missed it, so the startup phase moved between runs; the start window fixed it. `result.txt` is from the second pass.
- Nothing here is committed or pushed. Nothing was installed into `~/.m2`.
