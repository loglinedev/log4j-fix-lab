# PR #4581 — Keep Delete actions away from the file a direct write rollover opens next

**Verdict: the head `0971674975` fixes #4580 on both `Delete` paths (path conditions and `ScriptCondition`), but the PR's own tests cover only the path-condition path.** Two new lines survive deletion with every test green: the `isPreserved` check in `DeleteAction.delete(Path)` (the `ScriptCondition` path) and the `Files.exists` checks in `isPreserved`. The PR also adds public API (`DeleteAction.preserving(Path)`, `@since 2.27.0`).

PR: https://github.com/apache/logging-log4j2/pull/4581 · Issue: https://github.com/apache/logging-log4j2/issues/4580 (issue evidence: `../issue-4580/`)
Run on 2026-12-25, macOS 27.0.1, Darwin arm64 Apple M2, `openjdk version "17.0.14" 2025-01-21`, in the review worktree `~/apache/log4j-wt/pr4581` (branch `review/pr-4581` at the PR head), `origin/2.x` `ea152e344e`.
Review: the maintainer's private review notes.

## Layout

- `log4j-pr-4581-repro/run.sh <row>`: patches the review worktree for that row, copies in the two extra tests, runs one reactor build through `~/apache/log4j-wt/mvn1`, then restores every file (`git checkout --`) and removes the copied tests. Nothing is installed into `~/.m2`
  - build: `./mvnw -pl log4j-core-test -am package -Dtest=<fully qualified list> -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` (`CLEAN=clean` on the first run)
  - tests (25 classes, 41 tests): `DirectWriteDeleteNextFileTest` (the PR's), `Pr4581ScriptGuardTest` (this folder), `Issue4580ReproTest` (from `../issue-4580/`), every `RollingAppenderDirect*`, `RollingAppenderDelete*`, `RollingRandomAppenderDirect*`, `RollingDirect*` class, `action.DeleteActionTest`, `action.ScriptConditionTest`
  - `run.sh jars`: copies the head `log4j-api` and `log4j-core` jars (built by the `head` row) to `target/head-<sha>/`, used by `../issue-4580/` for the standalone repro. To rebuild them: `CLEAN=clean ./run.sh head && ./run.sh jars`
- `log4j-pr-4581-repro/src/test/java/Pr4581ScriptGuardTest.java`: the PR's own test with the `IfFileName` condition replaced by a Groovy `ScriptCondition` that selects every file (`pathList`); asserts the next file is kept and the closed file deleted
- `log4j-pr-4581-repro/src/test/java/Pr4581NoApiProbeTest.java`: probe for the no-new-API question (row `probe`); a fact-finding test, not a fix
- `log4j-pr-4581-repro/pr4581.diff`: `gh pr diff 4581` fetched on 2026-12-25 (head `0971674975`)
- `output/<row>-<sha>/`: `result.txt`, `setup.txt`, `applied.diff` (the exact tree change), `maven.log` (authoritative), `surefire/` (the rows `head` to `del-nonematch` and `alt-sync` run the same list, so every copied report is from that row; for `probe` and `alt-sync` the reports left over from earlier rows were pruned by hand, and `run.sh` now copies only reports written after the build started)
- `output/scratchpad-test-phase-ea152e344e/`: the first runs of 2026-12-25 (rows `pr`, `revert`, `guard`), moved here from `../issue-4580/output/`. They ran in a throw-away scratchpad worktree with the `test` phase, which the review skill does not accept; kept for the record, superseded by the rows below

## Rows and results (head `0971674975`, 2026-12-25)

Every row: Maven exit 0, `BUILD SUCCESS` (failures are collected with `-Dmaven.test.failure.ignore=true`; each surefire execution of the module runs the list, so a failing test shows several times).

| Row | Tree change | Result |
|---|---|---|
| `head` | none | 41 tests, 0 failures, 1 skipped (`RollingAppenderDirectWriteTempCompressedFilePatternTest`, `@DisabledOnOs(OS.MAC)`) · `Issue4580: next file exists after async Delete = true` · `Pr4581Script: next=test-2.log exists=true previous exists=false` |
| `revert-strategy` | `DirectWriteRolloverStrategy.java` from `origin/2.x` (`DeleteAction` change kept) | 3 failures: `DirectWriteDeleteNextFileTest…:89 the file being written is kept`, `Issue4580ReproTest…:80 async Delete removed the file being written: test-2.log`, `Pr4581ScriptGuardTest…:83 the file being written is kept by a ScriptCondition Delete` |
| `revert-all` | both main files from `origin/2.x` | the same 3 failures |
| `del-script-guard` | `if (isPreserved(path)) { return; }` removed from `DeleteAction.delete(Path)` | 1 failure, `Pr4581ScriptGuardTest` only · **every test of the PR and of the module stays green** |
| `del-visitor-guard` | the anonymous `DeletingVisitor.delete` override calls `super.delete(file)` unconditionally | 2 failures: `DirectWriteDeleteNextFileTest`, `Issue4580ReproTest` |
| `del-exists` | `!Files.exists(path) \|\| !Files.exists(preservedFile)` removed from `isPreserved` | 0 failures · **untested** |
| `del-nonematch` | the `noneMatch(DeleteAction.class::isInstance)` early return removed | 0 failures (expected: it only skips work when no `Delete` is configured) |
| `verify-core` | none · `./mvnw -pl log4j-core -am verify -DskipTests` (by hand, not in `run.sh`) | exit 0, `BUILD SUCCESS` in 50 s · Spotless clean · bnd-baseline vs 2.26.1 succeeded (`rolling.action` MINOR, already `@Version("2.27.0")` on `2.x`, so the new method is not flagged; full report in `bnd-baseline-log4j-core.txt`) · `javap -protected` vs 2.26.1 (`javap-DeleteAction.diff`): one new member, `public DeleteAction preserving(java.nio.file.Path)`; `DirectWriteRolloverStrategy` unchanged; `DeleteAction$1` is the anonymous visitor |
| `probe` | none; runs only `Pr4581NoApiProbeTest` (this folder): a `DeletingVisitor` that skips one file, passed to the existing public `DeleteAction.execute(FileVisitor)` | 2 tests, 0 failures · `Pr4581Probe conditions: a.log=false b.log=true` (path conditions honoured, file kept) · `Pr4581Probe script: execute() keeps a.log=true · execute(visitor) keeps a.log=false b.log=true` (a script that selects nothing deletes nothing through `execute()`, but `execute(visitor)` ignores the script and deletes every file it walks) |
| `alt-sync` | `DirectWriteRolloverStrategy.java` from `origin/2.x`, custom actions moved to the synchronous slot of the `RolloverDescription`, compression left asynchronous | the 3 unit tests that call `getAsynchronous().execute()` fail with `NullPointerException` (no asynchronous action left); every appender-level test passes, including `RollingAppenderDirectCustomDeleteActionTest` |

## Rows and results (head `3eb0e115a9`, 2026-12-29)

The head no longer has `DeleteAction.preserving(Path)`. The next file is handed to `DeleteAction` through `PreservedFile` (a `ThreadLocal<Path>` set while the wrapped custom action runs), in the non-exported package `rolling.action.internal`. Run in the main checkout `~/apache/logging-log4j2` on the PR branch at `3eb0e115a9` (`LOG4J_WT` default changed in `run.sh`), `origin/2.x` `48da08cf3d`, JDK 17.0.14. Test list as above plus `action.internal.PreservedFileTest` (26 classes, 44 tests). Rows `del-exists` and `del-nonematch` of the old head no longer apply. `run.sh` now has `del-exists` on `PreservedFile.matches` and the new rows below.

| Row | Tree change | Result |
|---|---|---|
| `head` | none | 44 tests, 0 failures, 1 skipped (`RollingAppenderDirectWriteTempCompressedFilePatternTest`, `@DisabledOnOs(OS.MAC)`) |
| `revert-all` | `DirectWriteRolloverStrategy.java` and `DeleteAction.java` from `origin/2.x` | 3 classes fail: `DirectWriteDeleteNextFileTest…:94 the file being written is kept` (both parameters), `Issue4580ReproTest…:80`, `Pr4581ScriptGuardTest…:83` |
| `del-script-guard` | `if (isPreserved(path)) { return; }` removed from `DeleteAction.delete(Path)` | 1 failure, `Pr4581ScriptGuardTest` only · **every test of the PR stays green** |
| `del-visitor-guard` | the anonymous `DeletingVisitor.delete` override calls `super.delete(file)` unconditionally | `DirectWriteDeleteNextFileTest…:94` (both parameters), `Issue4580ReproTest…:80` fail |
| `del-exists` | `Files.exists(path) && Files.exists(file) &&` removed from `PreservedFile.matches` | 0 failures · **untested** |
| `del-remove` | `CURRENT.remove();` removed from `PreservedFile.during` | `DirectWriteDeleteNextFileTest…:100 the file is only preserved during the rollover action` fails (both parameters) |
| `del-empty` | the `actions.isEmpty()` early return removed from `preserveNextFile` | 0 failures (it only skips work when no custom action is configured) |
| `del-close` | `action.close();` removed from the wrapper | `PreservedFileTest.closeReachesTheWrappedAction:42` fails |
| `del-iscomplete` | wrapper `isComplete()` returns `super.isComplete()` only | `PreservedFileTest.completionOfTheWrappedActionIsReported:53` fails |
| `del-tostring` | wrapper `toString()` returns `super.toString()` | 0 failures (the text is only used in the manager's debug line) |
| `probe` | none; `Pr4581NoApiProbeTest` only | 0 failures · `Pr4581Probe conditions: a.log=false b.log=true` · `Pr4581Probe script: execute() keeps a.log=true · execute(visitor) keeps a.log=false b.log=true` (same as on the old head) |
| `alt-sync` | `DirectWriteRolloverStrategy.java` from `origin/2.x`, custom actions in the synchronous slot | the 3 unit tests that call `getAsynchronous().execute()` fail with `NullPointerException`; every appender-level test passes (same as on the old head) |
| `verify-core` | none · `./mvnw -pl log4j-core,log4j-core-test -am verify -DskipTests` (by hand) | exit 0, `BUILD SUCCESS` · Spotless check ran on both modules · bnd-baseline vs 2.26.1 succeeded: `appender.rolling.action` is now `MICRO` (it was `MINOR` on the old head), `appender.rolling` `MINOR` · `javap -protected` vs 2.26.1: `DeleteAction` and `DirectWriteRolloverStrategy` have no member change · the jar's `Export-Package` and `module-info` list `appender.rolling` and `appender.rolling.action`, not `appender.rolling.action.internal` |

## Mechanism

1. On `2.x` `RollingFileManager.rollover(strategy)` schedules the asynchronous action first (`asyncExecutor.schedule`) and only then opens the next file (`createFileAfterRollover()` → `getFileName()` → `DirectWriteRolloverStrategy.getCurrentFileName`), whose index comes from the files then on disk.
2. A `Delete` whose condition matches the next file removes it after it is opened; when it removes every match, `getCurrentFileName` falls back to index 1.
3. The head computes `getCurrentFileName(manager)` inside `rollover()`, before the action is scheduled, and gives each `DeleteAction` that name through `preserving(nextFile)`. The manager's later `getFileName()` returns the cached name, so the directory scan moves from after the scheduling to before it; it is not added.
4. `DeleteAction` skips the preserved file in both delete paths: `delete(Path)` (script) and an anonymous `DeletingVisitor` (path conditions), comparing with `Files.isSameFile` after two `Files.exists` checks.

## Cost on the rollover path (read, not measured)

- One `stream().noneMatch` over the custom actions per rollover; with a `Delete`, one new `DeleteAction` (conditions copied to an array) per rollover. Rollover only, never per event.
- No extra directory scan: the scan `getCurrentFileName` does is the one the manager did right after on `2.x`.
- Per file selected for deletion: `Files.exists(path)`, `Files.exists(preservedFile)`, then `Files.isSameFile` (two more `stat` calls when the paths differ), on the asynchronous action's thread. Catching `NoSuchFileException` around `Files.isSameFile` would do the same with two `stat` calls instead of four.

## Commands

```bash
cd log4j-pr-4581-repro
bash -n run.sh
CLEAN=clean ./run.sh head
./run.sh jars
for r in revert-strategy revert-all del-script-guard del-visitor-guard del-exists del-nonematch probe alt-sync; do ./run.sh $r; done
(cd ~/apache/log4j-wt/pr4581 && ~/apache/log4j-wt/mvn1 ./mvnw -pl log4j-core -am verify -DskipTests)
```

Written by hand: `oss run repro` scaffolds a scenario/config matrix against jars, and these rows patch the source tree.
