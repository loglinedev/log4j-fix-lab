# PR #4576 — Fix RollingFile losing events after transient rollover reopen failure

**Head `e1a25b66fc` fixes #4574 for `RollingFile` and `RollingRandomAccessFile` (reporter's steps, release jars: 2.26.1 loses all 100 events, head keeps them). It also changes what every `OutputStreamManager` does after `stop()`: a write to a `File`, `RollingFile` or `RollingRandomAccessFile` appender after stop reopens the file and leaves one handle open, and `Console` / `OutputStream` appenders throw `IllegalStateException`. A rolling-only variant (`scoped`) fixes #4574 the same way without that change.**

Runs 2026-12-25 13:06–13:46 IST · macOS (Darwin 27.0.0 arm64, 8 GB) · OpenJDK 17.0.14 (JBR) · worktree `~/apache/log4j-wt/pr4576` (branch `review/pr-4576`, head `e1a25b66fc`, `origin/2.x` `ea152e344e`) · every Maven run through `~/apache/log4j-wt/mvn1`, `-pl log4j-core-test -am package`, fully qualified `-Dtest`, nothing installed into `~/.m2`.

Written by hand in the standard layout: `oss run --pack` has no mode for a worktree variant matrix, so `run.sh` follows the layout of `../pr-4594/`.

## Command

```
cd log4j-pr-4576-repro
~/apache/log4j-wt/mvn1 ./run.sh release 2.26.1      # Maven Central jars
./run.sh wt head head          # PR head as is
./run.sh wt base base          # OutputStreamManager + RollingRandomAccessFileManager from origin/2.x (revert test)
./run.sh wt nobase nobase      # only OutputStreamManager from origin/2.x
./run.sh wt norraf norraf      # only RollingRandomAccessFileManager from origin/2.x (line-deletion test)
./run.sh wt noguard noguard    # `if (outputStream == stream)` removed, field always cleared
./run.sh wt scoped scoped      # alternative: both PR files from origin/2.x, clear only when the reopen in createFileAfterRollover() throws
./run.sh wt pr4579 pr4579      # PR #4579 main code (patches/pr4579-3caa7e8f63.diff) on top of origin/2.x copies of the two #4576 files
```

`wt` mode applies the variant in the worktree, copies `in-tree/RollingRandomAccessFileManagerReopenTest.java` in, runs 14 test classes, copies the built `log4j-api` and `log4j-core` jars to `target/jars-<label>` (head, base, scoped, pr4579), runs `Repro` against them, then restores every file (`git checkout --`, test file removed; `git status` printed, clean after every run). `wt` calls `mvn1` itself.

Rebuild the head jars: `./run.sh wt head head` (they are in `target/jars-head/`). The review worktree was removed on 2026-12-25 after these runs; to rerun `wt` mode, recreate it first: `git -C ~/apache/logging-log4j2 fetch origin pull/4576/head && git -C ~/apache/logging-log4j2 worktree add -b review/pr-4576 ~/apache/log4j-wt/pr4576 FETCH_HEAD`.

## Scenarios (`src/main/java/Repro.java`, one JVM per scenario)

- `R1` / `R2`: the reporter's steps for `RollingFile` / `RollingRandomAccessFile` (see `../issue-4574/README.md`, *Reporter's steps on release jars*): active file 100 bytes under 64 KB, read-only active file and read-only `archive/` during the rollover, access restored, 100 markers. Control run without the permissions change.
- `S1`–`S6`: an appender is built, started, given one event, stopped; the file is deleted; then one more event is appended straight to the stopped appender (`ignoreExceptions=false`). The result line says whether it threw, whether the file came back, and how many handles `lsof` shows on it from the JVM.

## Results: scenarios against jars

| Scenario | 2.26.1 | base (2.x code) | head `e1a25b66fc` | scoped | pr4579 |
|---|---|---|---|---|---|
| R1 RollingFile, failure: `marker-99` written | **no** | **no** | yes | yes | yes |
| R1 file length / manager size after | 65,636 / 998 | 65,636 / 998 | 66,626 / 998 | 66,626 / 998 | 981 / 981 (rolled again) |
| R2 RollingRandomAccessFile, failure: `marker-99` written | **no** | **no** | yes | yes | **no** |
| R2 file length / manager size after | 65,636 / 0 | 65,636 / 0 | 66,626 / 990 | 66,626 / 990 | 65,636 / 0 |
| R1/R2 control | pass | pass | pass | pass | pass |
| S1 File, append after stop | `AppenderLoggingException` (`Stream Closed`), no file, 0 handles | same | **no exception, file recreated with `two`, 1 open handle** | as 2.26.1 | as 2.26.1 |
| S2 RollingFile, append after stop | as S1 | same | **no exception, file recreated, 1 open handle** | as 2.26.1 | as 2.26.1 |
| S3 RollingRandomAccessFile, append after stop | `AppenderLoggingException` (`Stream Closed`), no file, 0 handles | same | **no exception, file recreated, 1 open handle** | as 2.26.1 | as 2.26.1 |
| S4 OutputStream (user stream behind `CloseShieldOutputStream`) | written to the user stream | same | **`IllegalStateException: …OutputStreamManager must implement createOutputStream()`** | as 2.26.1 | as 2.26.1 |
| S5 Console | written to stdout | same | **`IllegalStateException` as S4** | as 2.26.1 | as 2.26.1 |
| S6 Socket TCP | `AppenderLoggingException: … socket not available` | same | same | same | same |

Outputs: `output/<label>/result.txt`.

## Results: JUnit in the worktree (`output/<label>/junit.txt`, full log `maven.log`)

| Variant | `RollingFileManagerTest` (PR test) | `RollingRandomAccessFileManagerReopenTest` (new, `in-tree/`) | Other 12 classes | Second surefire execution |
|---|---|---|---|---|
| head | 50/50 | pass | pass | `SocketAppenderTest.setupClass:76 NoClassDefFound com/fasterxml/jackson/databind/ObjectMapper` |
| base | **1 error**: `testWriteRecoversAfterTransientRolloverReopenFailure:350 » AppenderLogging Error writing to stream` | **error** `:75 » AppenderLogging Error writing to RandomAccessFile` | pass | not reached |
| nobase | **1 error**, same line | pass | pass | not reached |
| norraf | **50/50 pass** | **error** `:75` | pass | not reached |
| noguard | 50/50 | pass | pass | same jackson error |
| scoped | 50/50 | pass | pass | same jackson error |
| pr4579 | 50/50 | **error** `:75` | pass | not reached |

- The jackson `NoClassDefFound` shows on `scoped` too, which runs `origin/2.x`'s `OutputStreamManager`: it belongs to that surefire execution's classpath, not to the PR.
- `norraf`: removing the PR's `RollingRandomAccessFileManager` `finally` keeps every existing test green. Only the new in-tree test catches it.
- `noguard`: removing `if (outputStream == stream)` keeps every test green; `closeOutputStream()` is `synchronized`, so the field cannot change between the read and the `finally`.

## Mechanism

`closeOutputStream()` runs on rollover and on `stop()` (`releaseSub`). The PR clears `outputStream` there, so the lazy `getOutputStream()` creates a new stream on the next write. On rollover that is the fix. On stop it means a write that races the stop (or reaches a stopped appender) calls `createOutputStream()` again: `FileManager` opens the file (nobody closes it, the manager is out of the registry), and the base class throws `IllegalStateException`. The `scoped` variant clears the reference only in `RollingFileManager.createFileAfterRollover()` and `RollingRandomAccessFileManager.createFileAfterRollover()` when the reopen throws, so the stop path is unchanged.

After recovery the size counter starts from 0 while `app.log` still holds the old 65 KB (the rename failed), so the next size rollover comes about 64 KB late; #4579 reads the file length on reopen and rolls at the right size, but does not cover `RollingRandomAccessFile`.

## Earlier run, does not count

`output/2026-12-25-earlier-test-phase/` (moved from `../issue-4574/` on 2026-12-25) and `log4j-pr-4576-repro/patches/pr4576-e1a25b66fc.diff`: a `test`-phase run in a detached scratch worktree. The skill requires `package` in the review worktree, so these were redone above.

## Layout

```
pr-4576/
├── README.md
├── log4j-pr-4576-repro/
│   ├── pom.xml
│   ├── run.sh
│   ├── src/main/java/Repro.java
│   ├── in-tree/RollingRandomAccessFileManagerReopenTest.java
│   ├── patches/pr4576-e1a25b66fc.diff, pr4579-3caa7e8f63.diff
│   └── target/jars-{head,base,scoped,pr4579}/   (built jars, not committed)
└── output/{2.26.1,head,base,nobase,norraf,noguard,scoped,pr4579}/  and  2026-12-25-earlier-test-phase/
```
