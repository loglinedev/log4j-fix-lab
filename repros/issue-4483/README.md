# Issue #4483 — reproduction

**Verdict: reproduced on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT): `lastRollDate` is written three times and never read. Not reproduced on the last release 2.26.1: tried the released jar's bytecode and a compile of its source with the field removed, and the field is read there (`CronTriggeringPolicy.java:153`).**
**The PR head (#4484, `c6c6210e6a`) fixes it: the class has no such field. The PR head is based before #4440 and needs a rebase.**

https://github.com/apache/logging-log4j2/issues/4483 — *Unused `lastRollDate` variable in `CronTriggeringPolicy`* (GChuf, 2026-11-14). PR: #4484, workout in `../pr-4484/`.

Run 2026-12-04 (IST). Built by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4484` stopped with `scenario source not found` (oss 4.10.6), and a "field is unused" report has no scenario to scaffold.

## The report, unchanged

> `lastRollDate` is only written to, it is never read.

No version, no steps. So the reporter's "exact steps" are the claim itself, checked two ways (bytecode, compile), and then the minimal case: does anything a user sees change when the field is gone.

## Run

```bash
log4j-issue-4483-repro/run.sh 2.26.1                                                  # release, jar and sources from Maven Central
log4j-issue-4483-repro/run.sh origin-2.x-4a6005db8f target/jars/2x-4a6005db8f          # local build: log4j-api jar, log4j-core jar, CronTriggeringPolicy.java
log4j-issue-4483-repro/run.sh pr-head-c6c6210e6a target/jars/head-c6c6210e6a
```

`run.sh <version | label> [jar dir]` does five things and writes `output/<label>/result.txt`:

1. `javap -p -c` on `CronTriggeringPolicy` and `CronTriggeringPolicy$CronTrigger`: counts the declaration, `putfield` and `getfield` of `lastRollDate`.
2. Removes only the declaration from the source (`src/main/python/remove_field.py … declaration-only`) and compiles it against the same jar: `javac` then names every use.
3. Removes the declaration and every assignment (`… all-writes`) and compiles again: it compiles only if nothing reads the field.
4. Behaviour with the stock jar: the four rollover scenarios of `../pr-4484/` (Cron alone and Cron + size, each with and without `evaluateOnStartup`, 2-second cron tick, 7 s each).
5. If step 3 compiled: the same four scenarios with the field-removed class in front of the jar on the classpath, and a comparison of the two.

## Results

| Version | Bytecode: declared / written / read | Declaration removed: uses `javac` names | Declaration and writes removed | Claim "only written, never read" | Names with against without the field |
|---|---|---|---|---|---|
| 2.26.1 | 1 / 3 / 1 | 4: writes at 76, 88, 154 and one **read** at 152 (`manager.rollover(cronExpression.getPrevFireTime(rollTime), lastRollDate)`) | does not compile, 1 error at the read | **false** | cannot be run, the class does not compile without the field |
| `origin/2.x` `4a6005db8f` | 1 / 3 / 0 | 3: writes at 77, 89, 155; no read | compiles | **true** | identical in S1–S4 |
| PR head `c6c6210e6a` | 0 / 0 / 0 | field absent | — | no longer applies | — |

The line numbers in the third column are those of the stripped source (one line less than the repository file).

Behaviour (`SIG` lines, `name − period of first line` in seconds, old-file archive, lines lost):

| Version | S1 Cron | S2 Cron, startup | S3 Cron + size | S4 Cron + size, startup |
|---|---|---|---|---|
| 2.26.1 | `[0]` | `[0]`, old `8s`, lost 0 | `[-2, 0]` | `[-2, 0]`, old `8s`, lost 0 |
| `origin/2.x`, stock | `[0]` | `[0]`, old `0s`, lost 0 | `[-2, 0]` | `[-10, -2, 0]`, old `0s`, lost 0 |
| `origin/2.x`, field removed | `[0]` | `[0]`, old `0s`, lost 0 | `[-2, 0]` | `[-10, -2, 0]`, old `0s`, lost 0 |
| PR head `c6c6210e6a` | `[0]` | `[0]`, old none, **lost 3** | `[-2, 0]` | `[-2, 0]`, old `10s`, lost 0 |

The PR head differs from `origin/2.x` in S2 and S4 because its base `ea28f5a78b` is older than #4440 (merged 2026-11-17), not because of the removal:
the PR base with the field gives the same lines as the PR head (see `../pr-4484/README.md`).

## Mechanism

The field held the previous fire time and was the second argument of `RollingFileManager.rollover(Date, Date)`, which sets the "current file time" used for the `%d` part of the archive name.
That is still so on 2.26.1 and on `main`. On `2.x`, #4226 (`d1f9355a55`, merged 2026-08-31, not released) passes the local `rollTime` instead and left the declaration and the three assignments.
So the report is true for `2.x` since 2026-08-31 and false for every released version.

## Where the jars come from

`target/jars/2x-4a6005db8f` and `target/jars/head-c6c6210e6a` are copies of the jars in `../pr-4484/log4j-pr-4484-repro/target/jars/`; that README says how they were built from the review worktree. Each folder holds the `CronTriggeringPolicy.java` of its build.
Nothing was installed into `~/.m2`. Nothing here is committed or pushed.

An earlier stamp folder under `output/2.26.1` and `output/origin-2.x-4a6005db8f` (19:43Z–19:45Z) is a first pass with a loose start alignment, where one run started late in a period and showed `-10` in S4 only on one side; `result.txt` is from the second pass.

## Re-check 2026-12-25

Run 2026-12-25 (06:56Z–07:01Z) with `log4j-issue-4483-repro/suite.sh`, against the local clone `~/apache/logging-log4j2` (reactor build in a throw-away worktree, nothing installed into `~/.m2`).

```bash
log4j-issue-4483-repro/suite.sh origin/2.x grep       # git grep only
log4j-issue-4483-repro/suite.sh origin/main grep
log4j-issue-4483-repro/suite.sh origin/2.x stock      # Cron suite, CronTriggeringPolicy* + RollingAppender*Cron*
log4j-issue-4483-repro/suite.sh origin/2.x removed    # same suite with the declaration and the 3 writes removed (remove_field.py all-writes)
```

`suite.sh <ref> <grep|stock|removed>` writes `output/<ref>-<sha>[-suite-<mode>]/result.txt` and a stamp folder with `git-grep.txt`, and for a suite run `mvn.log`, `surefire-reports/` and (removed) `removed.diff`. Env `CLONE` and `WT_ROOT` set the clone and the worktree parent.

| Ref | `lastRollDate` in `CronTriggeringPolicy.java` | Reads | Cron suite, stock | Cron suite, field removed |
|---|---|---|---|---|
| `origin/2.x` `ea152e344e` | declared `:47`, written `:78`, `:90`, `:156` | **0** | mvn exit 0, 21 tests, 0 failures, 0 errors (`20261225T065627Z`) | 6 lines removed, compiles, mvn exit 0, 21 tests, 0 failures, 0 errors (`20261225T065848Z`) |
| `origin/main` `f8fe2dedd2` | declared `:48`, written `:78`, `:90`, `:155` | **1** at `:153` (`manager.rollover(..., lastRollDate.getTime())`) | not run | not applicable, the field is read |

Verdict unchanged: the claim holds on `2.x` only, and removing the field changes no tested behaviour there. `main` still reads it (dead there only once #4226 is ported).
All outputs above come from `suite.sh` as committed in this folder; each suite run removes its worktree after copying the reports (`worktree removed:` line in `result.txt`), and `git worktree list` showed no leftover afterwards.
