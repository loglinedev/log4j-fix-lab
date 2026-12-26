# PR #4385 — Port `2.26.2` milestone fixes to `2.26.x`

https://github.com/apache/logging-log4j2/pull/4385 · head `b2c892d534` · run 2026-12-03

Written by hand in the standard layout: the PR is a port of 56 fixes, so neither `oss run repro` nor `oss run pr` fits one issue. The repro samples four ported fixes end to end, one reverted item, and the two `2.x` fixes the port leaves out.

## Mechanism

- `Repro.java` calls the released API the way an application does: a JPA `ThrowableAttributeConverter` round trip (#4373, and #4401 which is not in the PR), `JavaLookup` with an unknown key (#4458), `%d` for an instant before the epoch (#4400, and #4489 which is still open), `Configurator.setAllLevels` on a name that is a prefix of a sibling logger (#4419), and the default `StringMapMessage` format that #4370 would have changed (reverted on the PR, so it must match 2.26.1).
- `CronRepro.java` prints `CronExpression.MIN_DATE` and asks for the previous fire time of `0 0 0 * * ?` (UTC) before 1970-01-02T06:00Z, the same call as `CronExpressionTest.testPrevFireTimeJustAfterEpochIsUnaffectedByBound`, which this PR adds through #4226. `MIN_CAL.set(1970, 0, 1)` keeps the time of day and the default zone of the JVM start, so `MIN_DATE` is not the epoch and the call returns `null` once `MIN_DATE` passes 1970-01-02T00:00Z. #4405 (`MIN_CAL.setTimeInMillis(0)`) fixes it on `2.x` and is not in the PR.
- The run started at 17:00 UTC. A real zone fails only while the UTC time of day is less than its offset west of UTC (America/Phoenix: 00:00 to 07:00 UTC), so the failing window was simulated with `-Duser.timezone=GMT-18:00`. The UTC run shows the bound is wrong even when the call still passes.
- The third column is the PR head with the two one-line main-code changes of #4405 and #4401 applied in the worktree, then restored.

## Commands

```bash
cd log4j-pr-4385-repro
./run.sh 2.26.1 2.26.1
./run.sh <dir with log4j-api, log4j-core, log4j-jpa 2.26.2-SNAPSHOT jars built from the PR head> 2.26.x-PR-HEAD-b2c892d534
./run.sh <same three jars built with the #4405 and #4401 lines applied> 2.26.x-PR-HEAD-plus-4405-4401
```

The jars come from `./mvnw -pl log4j-jpa -am package -DskipTests` in the PR worktree, never from `~/.m2`. `log4j-api` and `log4j-core` are always the same version. Outputs: `output/<label>/result.txt`, `cron-UTC.txt`, `cron-GMT-18.txt`, `log4j-jars.txt`.

## Results

| Case | Expected | 2.26.1 | PR head `b2c892d534` | Head + #4405 + #4401 |
|---|---|---|---|---|
| #4373 JPA message `line one\nline two` | round-trips | FAIL `StringIndexOutOfBoundsException` | PASS | PASS |
| #4401 JPA exception with only a no-arg constructor | message kept | FAIL `null` | **FAIL `null`** | PASS |
| #4458 `JavaLookup.lookup("nosuchkey")` | `null` | FAIL `IllegalArgumentException` | PASS | PASS |
| #4400 `%d` 1.5 s before the epoch | `1969-12-31 23:59:58.500` | FAIL `1969-12-31 23:59:0/.+00` | PASS | PASS |
| #4489 `%d` 1 ms before the epoch (open issue) | `1969-12-31 23:59:59.999` | FAIL, empty | FAIL, empty | FAIL, empty |
| #4419 `setAllLevels("com.foo")` and logger `com.foobar` | stays `INFO` | FAIL `DEBUG` | PASS | PASS |
| #4419 control, logger `com.foo.bar` | `DEBUG` | PASS | PASS | PASS |
| #4370 reverted, `StringMapMessage` `path="C:\tmp"` | unchanged | PASS | PASS | PASS |
| `MIN_DATE` is the epoch, UTC | 0 ms | FAIL 61571629 ms | **FAIL 61579572 ms** | PASS 0 ms |
| Previous fire time before 1970-01-02T06:00Z, UTC | 1970-01-02T00:00Z | PASS | PASS | PASS |
| Same call, zone `GMT-18:00` | 1970-01-02T00:00Z | FAIL `null` | **FAIL `null`** | PASS |
| #4226 previous fire time at the epoch returns promptly | under 1 s | FAIL about 3 s | PASS 0 ms | PASS 0 ms |

## Notes

- The `MIN_DATE` bug is in 2.26.1 already and harmless in production, since nobody rolls files dated 1970. What the PR adds is a test that depends on the fix.
- #4489 stays open on every column; it is on milestone 2.27.0 and not part of this port.
- Nothing here is committed or pushed.
