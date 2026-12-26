# Issue #4580 — `DirectWriteRolloverStrategy`: an asynchronous `Delete` action can delete the file being written

**Verdict: reproduced on 2.26.1 and on `origin/2.x` `ea152e344e`.** With `DirectWriteRolloverStrategy`, if the next file is written before the rollover's asynchronous `Delete` runs, a `Delete` condition that matches it removes it (`next file exists after async Delete = false`).
**PR #4581 head `0971674975` fixes it**: the same standalone repro on jars built from the head prints `next file exists after async Delete = true`. The PR's own checks (its test, revert test, line deletions) are in `../pr-4581/`.

Issue: https://github.com/apache/logging-log4j2/issues/4580 · PR: https://github.com/apache/logging-log4j2/pull/4581
Run on 2026-12-25, macOS 27.0.1, Darwin arm64 Apple M2, `openjdk version "17.0.14" 2025-01-21`.
Reviews: the maintainer's private review notes, the maintainer's private review notes.

## The reporter's steps

The reporter saw `RollingAppenderDirectCustomDeleteActionTest` fail `File count expected: 0, actual: 1` in 19 of the first 69 runs on `2.x` `3f259a7` with the CPU saturated on GitHub Actions (80 of 80 pass idle), and 50 of 50 pass with #4581 (their runs, linked from the issue). That loop was not rerun here: it needs CPU starvation to make the `Delete` late. The repro below makes the late `Delete` happen on every run instead.

## Layout

- `log4j-issue-4580-repro/src/main/java/Repro.java`: standalone `main`, `log4j-api` + `log4j-core` only
- `log4j-issue-4580-repro/src/test/java/Issue4580ReproTest.java`: the same steps as a JUnit 5 test for a log4j `2.x` checkout
- `log4j-issue-4580-repro/run.sh`:
  - `run.sh release <version> [label]`: `Repro.java` against the released jars in `~/.m2`
  - `run.sh jars <dir> <label>`: `Repro.java` against the `log4j-api` and `log4j-core` jars in `<dir>`; the head jars come from `../pr-4581/log4j-pr-4581-repro/target/head-<sha>/` (rebuild: see `../pr-4581/README.md`)
  - `LOG4J_WT=<2.x worktree> run.sh 2x [label]`: sets every `log4j-core` main file that differs from `origin/2.x` back to `origin/2.x`, copies in `Issue4580ReproTest`, runs `./mvnw -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.appender.rolling.Issue4580ReproTest` through `~/apache/log4j-wt/mvn1`, then restores the files. Run here in the PR #4581 review worktree, so it reset the PR's two files plus four files that changed on `2.x` after the PR's base (`RingBufferLogEventTranslator`, `CompositeConfiguration`, `ScriptFilter`, `Rfc5424Layout`): the main code was exactly `origin/2.x` `ea152e344e`
  - Every Java run goes through `~/apache/log4j-wt/mvn1` (one heavy run at a time on this machine)
- `output/<label>/`: `result.txt`; the `2x` row also `setup.txt`, `maven.log`, `surefire/`
- `output/scratchpad-test-phase-ea152e344e/2x-ea152e344e/`: the first `2x` run of 2026-12-25, made in a throw-away scratchpad worktree with the `test` phase, which the review skill does not accept; superseded by `output/2x-ea152e344e/`. The PR rows of that first pass moved to `../pr-4581/output/scratchpad-test-phase-ea152e344e/`

## Scenario

A `DeleteAction` with `IfFileName` `test-2.log`; write `test-1.log`; `strategy.rollover(manager)`; write the next file (`manager.getFileName()` = `test-2.log`); then `description.getAsynchronous().execute()`. One thread, no sleeps or timing.

## Results

| Version | Label | Result |
|---|---|---|
| 2.26.1 (released jars, the reporter's version) | `output/2.26.1` | `next file exists after async Delete = false` · `FAIL async Delete removed the file being written: test-2.log` |
| `origin/2.x` `ea152e344e` | `output/2x-ea152e344e` | `Issue4580ReproTest…:80 async Delete removed the file being written: test-2.log ==> expected: <true> but was: <false>` |
| PR #4581 head `0971674975` (jars built in the review worktree with `package`) | `output/head-0971674975` | `next file exists after async Delete = true` · `PASS file being written is kept` |

## Mechanism

1. `RollingFileManager.rollover(strategy)` schedules the strategy's asynchronous action, then opens the next file (`createFileAfterRollover()`).
2. `DirectWriteRolloverStrategy.rollover()` returns the custom actions merged into that asynchronous action (`merge(compressAction, customActions, …)`, `DirectWriteRolloverStrategy.java:487` on `ea152e344e`).
3. The `Delete` walks the directory and deletes every match, the file just opened included; the events written to it are lost.
4. `getCurrentFileName` takes the index from the files left on disk (`:404`, falls back to `1`), so a later rollover can reuse the name.

## Commands

```bash
cd log4j-issue-4580-repro
bash -n run.sh
~/apache/log4j-wt/mvn1 ./run.sh release 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh jars ../../pr-4581/log4j-pr-4581-repro/target/head-0971674975 head-0971674975
LOG4J_WT=~/apache/log4j-wt/pr4581 ./run.sh 2x
```

Written by hand: `oss run repro` scaffolds a scenario/config matrix against jars, and this case needs a test of the strategy's asynchronous action.
