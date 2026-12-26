# Issue #4574 — RollingFile keeps writing to a closed stream after a transient failure to reopen the active file

**Reproduced on `2.x` head `ea152e344e` (2.27.0-SNAPSHOT). Fixed by PR #4579 (`3caa7e8f63`); its own test fails without its fix; its runs moved to `../pr-4579/` on 2026-12-25 (see the README there). PR #4576 (`e1a25b66fc`) also fixes it: its runs moved to `../pr-4576/` on 2026-12-25 (see the README there).**
**Reproduced on 2.26.1 with the reporter's steps (release jars, read-only active file plus a blocked rename, POSIX mapping): after access is restored, 100 more events never reach `app.log`, for `RollingFile` and `RollingRandomAccessFile`. PR #4576 head `e1a25b66fc` fixes both (run 2026-12-25 13:50 IST, section *Reporter's steps on release jars*).**
**Real issue: yes. Class: `log4j-bug`. If `createFileAfterRollover()` throws, `RollingFileManager` keeps the closed stream, and every later write fails with `Stream Closed` even after the file can be created again.**

Run 2026-12-25 12:18–12:26 IST · macOS 27.0.1 (Darwin arm64, 8 GB) · OpenJDK 17.0.14 (JBR) · Maven via `./mvnw -o`, a reactor run of `log4j-core,log4j-core-test` (nothing installed into `~/.m2`).

I wrote this by hand in the standard layout. It is a JUnit test that runs inside a Log4j worktree, not against release jars, because the failure needs a custom `RolloverStrategy` and direct access to the manager.

## Reporter's input

The reporter ran it on Windows with OpenJDK 17.0.9, on 2.26.1 and 2.17.2. Before rollover, they made the active file read-only and held a `NOSHARE_DELETE` handle on it, so the reopen after rollover failed. After they restored access, the file did not grow for 100 more events. Diagnostics, as reported:

    Failed to create file after rollover: java.io.FileNotFoundException
    java.io.IOException: Stream Closed

The Windows lock steps were not replayed here. The test makes the reopen fail in a way that works on any OS (below).

## Command

```
cd log4j-issue-4574-repro
./run.sh base            # origin/2.x ea152e344e + Issue4574ReproTest
```

The `pr4576` and `revert-pr4576` rows, their outputs and `patches/pr4576-e1a25b66fc.diff` moved to `../pr-4576/` on 2026-12-25 (`output/2026-12-25-earlier-test-phase/`, `log4j-pr-4576-repro/patches/`). `run.sh pr4576` no longer finds its patch here. The same holds for `pr4579` and `revert-pr4579`: their outputs and `patches/pr4579-3caa7e8f63.diff` moved to `../pr-4579/` on 2026-12-25 (`output/issue4574-test-pr4579/`, `output/issue4574-test-revert-pr4579/`, `log4j-pr-4579-repro/patches/`). A run close to the reporter's steps, with release jars and the reporter's configuration (read-only `app.log` and directory instead of the Windows handle), is in `../pr-4579/`: 2.26.1 loses all 101 events after the failure for `RollingFile` and `RollingRandomAccessFile`.

For each row, `run.sh`:

1. Adds a detached worktree of `$CLONE` (default `~/apache/logging-log4j2`) at `$BASE` (default `ea152e344e`) in `$WT` (default `$TMPDIR/log4j-issue-4574-wt-<label>`).
2. Copies the test in and applies the patch.
3. Runs:

```
./mvnw -o -Dspotless.skip -Drat.skip -Dspotbugs.skip -Denforcer.skip -Drevapi.skip -Dcyclonedx.skip -Dmaven.javadoc.skip -Dbnd.baseline.skip \
  -pl log4j-core,log4j-core-test test -Dtest=<tests> -Dsurefire.failIfNoSpecifiedTests=false
```

4. Writes `output/<label>/summary.txt`, `mvn.log` and the surefire reports.
5. Removes the worktree.

The patches are `gh pr diff` output, taken at the head SHAs in their file names (both heads re-checked 2026-12-25).

## What the test does

`src/test/java/.../rolling/Issue4574ReproTest.java` works as follows:

- It builds a `RollingFileManager` with `NoOpTriggeringPolicy` and a `RolloverStrategy`. The strategy's synchronous action moves `app.log` to `app-1.log` and then creates a **directory** named `app.log`. This makes `createFileAfterRollover()` fail with `FileNotFoundException (Is a directory)`.
- It writes `before`, calls `rollover()`, and deletes the directory, so the file can be created again.
- It writes `marker` and asserts that the write does not throw and that `app.log` contains `marker`.

## Results

| Row | Code under test | `Issue4574ReproTest` | `RollingFileManagerTest` | Key line |
|---|---|---|---|---|
| `base` | 2.x `ea152e344e` | **FAIL** | 49/49 pass | `Failed to create file after rollover: java.io.FileNotFoundException: …/app.log (Is a directory)`, then `AppenderLoggingException: Error writing to stream …/app.log / cause java.io.IOException: Stream Closed`; `active exists=false` |

`log4j-core-test` has several surefire executions, so a passing row prints its `Tests run:` lines four times. A failing row stops after the first execution.

## Where it lives

- `origin/2.x` `ea152e344e`:
  - `RollingFileManager.rollover()` only logs the `IOException` from `createFileAfterRollover()` (`:625-627`).
  - `OutputStreamManager.closeOutputStream()` (`:311-325`) does not clear `outputStream`.
  - `getOutputStream()` (`:174-178`) reopens only when the field is `null`.
- `origin/main` `f8fe2dedd2` has the same code: `RollingFileManager.java:427-429` and `:455-456`, `OutputStreamManager.java:308-322`. There is no main PR.
- #3226 (`7959176b05`, 2024-11-22) reopens the file after a failed synchronous action. It does not cover a failure of the reopen itself.

## Reporter's steps on release jars (added 2026-12-25 for PR #4576)

`log4j-issue-4574-repro/pom.xml`, `src/main/java/Issue4574Repro.java` and `run-release.sh <version>` run the reporter's steps against jars, with a real `RollingFile` (or `RollingRandomAccessFile`) configuration built through `ConfigurationBuilder`, `SizeBasedTriggeringPolicy` 64 KB, `DefaultRolloverStrategy`, archive pattern `archive/app-%i.log`, layout `%m%n`:

1. `app.log` is created 100 bytes below 64 KB before the logger starts; one 200-byte event crosses the threshold.
2. The reporter's Windows locks are mapped to POSIX: `app.log` is made `r--r--r--` (the reopen fails with `Permission denied`) and `archive/` is made `r-xr-xr-x` (the rename and the copy fail with `AccessDeniedException`).
3. One event triggers the rollover. Access is restored.
4. 100 `marker-<i>` events are logged with the same logger. A control run skips step 2.

```
cd log4j-issue-4574-repro
~/apache/log4j-wt/mvn1 ./run-release.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run-release.sh ../../pr-4576/log4j-pr-4576-repro/target/jars-head pr4576-head
```

| Row | Jars | Control | Failure run: `marker-99` in `app.log` | Failure run: file length / manager size after |
|---|---|---|---|---|
| `2.26.1` | Maven Central | pass | **no**, `Stream Closed` on every event | 65,636 / 998 (RollingFile), 65,636 / 0 (RRAF) |
| `pr4576-head` | built from `e1a25b66fc` in `~/apache/log4j-wt/pr4576` (`package`) | pass | yes | 66,626 / 998 (RollingFile), 66,626 / 990 (RRAF) |

Outputs: `output/2.26.1/result.txt`, `output/pr4576-head/result.txt`. The head's size counter stays far below the file length after recovery; see `../pr-4576/README.md` for that and for the other variants.

## Not covered

- The reporter's Windows file-lock steps themselves (mapped to POSIX permissions above).
- The size-counter claim from the reporter's comment of 2026-12-17.
- `RollingRandomAccessFileManager`. It has the same pattern on 2.x (`:325-326`, `:351`, `:373-381`), but that is a lead only, not run.
- PR #4576's runs (head, revert, line deletions, RRAF, socket and other managers): `../pr-4576/README.md`.

## Layout

```
issue-4574/
├── README.md
├── log4j-issue-4574-repro/
│   ├── run.sh
│   ├── run-release.sh, pom.xml, src/main/java/Issue4574Repro.java   (release-jar run, 2026-12-25)
│   └── src/test/java/org/apache/logging/log4j/core/appender/rolling/Issue4574ReproTest.java
└── output/<label>/{summary.txt, mvn.log, surefire *.txt}
```
