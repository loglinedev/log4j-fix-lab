# Issue #4593 — `AbstractLoggerAdapter.close()` does not remove its shutdown listener

**Reproduced on 2.26.1 and on `2.x` (`AbstractLoggerAdapter.java` of `origin/2.x` `ea152e344e`). After `close()` the adapter stays in the core `LoggerContext` shutdown listeners.**
**PR #4594 (head `353d0c4235`) fixes it: the reporter's program prints `false` on the PR head. The PR runs are in `../pr-4594/`.**

Run 2026-12-25 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 (`openjdk version "17.0.14" 2025-01-21`); repro sources compiled with `--release 8`.

Written by hand in the standard layout. The repro is a plain `main` against jars plus a JUnit test copied into `log4j-core-test`; `oss run repro` scenarios do not cover an SPI lifecycle call.

This folder holds issue evidence only: the bug on the last release and on `2.x`. Every run with the PR's code or the PR's tests is in `~/apache/log4j-fix-lab/repros/pr-4594/`.

## Reporter's input

The `CloseLeak` program from the issue, unchanged (`log4j-issue-4593-repro/src/main/java/CloseLeak.java`). It prints whether the closed adapter is still a shutdown listener of `LogManager.getContext(false)`. The reporter saw `true` on 2.26.1, Linux, OpenJDK 25.0.5, and a retained webapp class loader on Tomcat with Commons Logging 1.4.0:

```
ParallelWebappClassLoader
  <- Log4jApiLogFactory$LogAdapter
  <- LoggerContext.listeners
```

## Checks

| Check | What runs |
|---|---|
| M1 | The reporter's `CloseLeak`: `getLogger("test")`, `close()`, print `getListeners().contains(adapter)` on `LogManager.getContext(false)` (a core `LoggerContext`) |
| M2 | `CloseLeakCore`: an explicit core `LoggerContext`; counts how often the adapter is registered after `getLogger`, after `close()`, after reuse of a context that `contextShutdown` dropped, and after a second `close()` |
| J1 | `Issue4593ReproTest` (`log4j-issue-4593-repro/in-tree/`) copied into `log4j-core-test`: the adapter is registered after first use (line 53) and gone after `close()` (line 55) |

## Results

| Check | 2.26.1 (release jars) | `2.x`: `AbstractLoggerAdapter.java` from `origin/2.x` `ea152e344e` |
|---|---|---|
| M1 `contains(adapter)` after `close()` | `true` | `true` |
| M2 after `getLogger` | 1 | 1 |
| M2 after `close()` | 1 | 1 |
| M2 after reuse of a shut-down context | 3 | 3 |
| M2 after second `close()` | 3 | 3 |
| J1 | not run (needs a source tree) | FAIL in all 4 `log4j-core-test` surefire executions: `:55 still registered after close() ==> expected: <false> but was: <true>` |

With PR #4594: M1 `false`, M2 1 / 0 / 2 / 0, J1 passes. See `../pr-4594/README.md`.

## Commands

```
cd log4j-issue-4593-repro
./run.sh release 2.26.1
../../pr-4594/log4j-pr-4594-repro/run.sh release 2.26.1
../../pr-4594/log4j-pr-4594-repro/run.sh wt base 2x-3f259a78c5-pr4594-tests-adapter-from-2x-ea152e344e
```

- `release` takes the `log4j-api` and `log4j-core` 2.26.1 jars from `~/.m2` (Central releases, not snapshots), compiles `src/main/java` and runs M1 and M2.
- The `2.x` column comes from the PR folder's `wt base` run: in the review worktree `~/apache/log4j-wt/pr4594` (branch `review/pr-4594`, base `3f259a78c5`), `AbstractLoggerAdapter.java` is replaced by `git show origin/2.x:<path>`, J1 is copied into `log4j-core-test`, and `~/apache/log4j-wt/mvn1 ./mvnw -B -o -pl log4j-api-test,log4j-core-test -am package -Dtest=org.apache.logging.log4j.spi.LoggerAdapterTest,org.apache.logging.log4j.core.issue4593.Issue4593ReproTest` runs; the built jars then run M1 and M2. `log4j-api` and `LoggerContext.java` are identical between `3f259a78c5` and `origin/2.x` `ea152e344e` (`git diff --stat` empty). The worktree is removed after the review; to rerun, recreate it with `git -C ~/apache/logging-log4j2 worktree add -b review/pr-4594 ~/apache/log4j-wt/pr4594 353d0c4235`.
- `run.sh tree` and `run.sh prtests` in this folder build in a detached worktree under a scratch directory. The PR review skill forbids that, so their 2026-12-25 results are not counted and were moved to `output/2026-12-25-scratch-worktree-not-counted/` (issue rows) and `../pr-4594/output/2026-12-25-scratch-worktree-not-counted/` (PR rows). They agree with the runs above.

## Mechanism

- `AbstractLoggerAdapter.getLoggersInContext` registers the adapter with `addShutdownListener(this)` the first time it sees a context (`origin/2.x` `ea152e344e`, `AbstractLoggerAdapter.java:85-87`). The listener came with LOG4J2-2366 (`4ac441d1f9`, 2019) for the opposite case, an adapter that outlives its context.
- `close()` (`:142-149`) only calls `registry.clear()`. The core `LoggerContext` keeps the adapter in its `CopyOnWriteArrayList` (`LoggerContext.java:209-223`) until the context stops, and `stop()` (`:457-465`) only calls `contextShutdown` on each listener; it never empties the list.
- `origin/main` (`f8fe2dedd2`) has no `log4j-api` in its tree; it uses `log4j-api` 2.26.1 (`pom.xml:323`).

## Not run

- Tomcat redeploy with Commons Logging 1.4.0 (the reporter's environment)
- JDK 25 (the reporter's JDK); a JDK 8 runtime

## Output

| Folder | Files |
|---|---|
| `output/2.26.1/` | `result.txt` (M1, M2), first run 2026-12-25 12:19 |
| `output/2.26.1-pr4594-wt-rerun/` | `result.txt` (M1, M2), rerun 2026-12-25 13:24 |
| `output/2x-ea152e344e-adapter-wt-pr4594-base/` | `result.txt` (M1, M2), `junit-J1.txt` (J1 lines of the run) |
| `output/2026-12-25-scratch-worktree-not-counted/2x-ea152e344e/` | the earlier scratch-worktree run, not counted |
