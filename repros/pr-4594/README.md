# PR #4594 — Remove the shutdown listener in `AbstractLoggerAdapter.close()`

**PR head `353d0c4235` fixes issue #4593: the reporter's program prints `true` on 2.26.1 and on the `2.x` code, `false` on the PR head. The PR's two new tests fail without its main-code change.**
**Two new lines survive deletion with every test green: the `listeners != null` guard and the `instanceof LoggerContextShutdownEnabled` check in `close()`. The leaner `close()` (iterate `registry.keySet()`, no copy) passes the same tests and the issue repro.**

Run 2026-12-25 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 (`openjdk version "17.0.14" 2025-01-21`); repro sources compiled with `--release 8`.

Written by hand in the standard layout; `oss run --pack ... pr 4594` builds with `install`, which the review run may not use. Issue evidence (2.26.1 and `2.x` only) is in `../issue-4593/`.

## Where it ran

- Review worktree `~/apache/log4j-wt/pr4594`, branch `review/pr-4594` at the PR head `353d0c42353e6769978b95c5fbe9ff5de2763aef`, base `3f259a78c5`. `origin/2.x` was `ea152e344e` (same as GitHub at 12:5x IST); `log4j-api` and `LoggerContext.java` have no change between the two.
- Every build: `~/apache/log4j-wt/mvn1 ./mvnw -B -o -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -pl <modules> -am package -Dtest=<fully qualified>`. `package`, not `test` or `verify`; nothing installed into `~/.m2`.
- The head jars of each run are kept in `log4j-pr-4594-repro/target/jars-<label>/` (`log4j-api` and `log4j-core` 2.27.0-SNAPSHOT from the same build).
- The worktree is removed after the review. To rerun: `git -C ~/apache/logging-log4j2 fetch origin pull/4594/head && git -C ~/apache/logging-log4j2 worktree add -b review/pr-4594 ~/apache/log4j-wt/pr4594 FETCH_HEAD`, then the commands below.

## Command

```
cd log4j-pr-4594-repro
./run.sh release 2.26.1
./run.sh wt head 2x-3f259a78c5-pr4594-head-353d0c4235
./run.sh wt base 2x-3f259a78c5-pr4594-tests-adapter-from-2x-ea152e344e
./run.sh wt nullguard 2x-3f259a78c5-pr4594-del-nullguard
./run.sh wt instanceof 2x-3f259a78c5-pr4594-del-instanceof
./run.sh wt removeone 2x-3f259a78c5-pr4594-del-removeone
./run.sh wt lean 2x-3f259a78c5-pr4594-suggestion-lean
```

| Variant | Change to `AbstractLoggerAdapter.java` before the build | Tests run |
|---|---|---|
| `head` | none | T1, J1, then M1, M2 on the jars |
| `base` | `git show origin/2.x:<path> > <path>` (revert test; PR tests kept) | T1, J1, then M1, M2 |
| `nullguard` | `if (listeners != null) {` → `if (true) {` | T1 |
| `instanceof` | `if (context instanceof LoggerContextShutdownEnabled) {` in `close()` → `if (true) {` | T1 |
| `removeone` | `listeners.removeIf(listener -> listener == this);` → `listeners.remove(this);` | T1 |
| `lean` | the suggested `close()`: loop over `registry.keySet()`, `removeIf` on `getListeners()` directly, then `registry.clear()` | T1, J1, then M1, M2 |

The file is restored with `git checkout -- <path>` after each run (trap on exit) and the copied J1 test is removed; `git status --short` was empty after every run.

| Check | What runs |
|---|---|
| T1 | `org.apache.logging.log4j.spi.LoggerAdapterTest` in `log4j-api-test`: the PR's `closeRemovesShutdownListener`, `closeRemovesShutdownListenerOfReusedContext` and the two existing tests |
| J1 | `org.apache.logging.log4j.core.issue4593.Issue4593ReproTest` (`log4j-pr-4594-repro/in-tree/`, copied into `log4j-core-test`): adapter registered after first use, gone after `close()`, on a core `LoggerContext`; runs in 4 surefire executions of `log4j-core-test` |
| M1 | The reporter's `CloseLeak` from #4593, unchanged |
| M2 | `CloseLeakCore`: registrations after `getLogger`, `close()`, reuse of a context dropped by `contextShutdown`, second `close()` |

## Results

| Check | 2.26.1 | `2.x` code (`base`) | PR head `353d0c4235` | suggestion `lean` |
|---|---|---|---|---|
| M1 `contains(adapter)` after `close()` | `true` | `true` | `false` | `false` |
| M2 after `getLogger` / `close()` / reuse / second `close()` | 1 / 1 / 3 / 3 | 1 / 1 / 3 / 3 | 1 / 0 / 2 / 0 | 1 / 0 / 2 / 0 |
| J1 | not run | FAIL ×4 `:55 still registered after close()` | PASS ×4 | PASS ×4 |
| T1 | not run | `Tests run: 4, Failures: 2` (`closeRemovesShutdownListener:163`, `closeRemovesShutdownListenerOfReusedContext:180`) | `Tests run: 4, Failures: 0` | `Tests run: 4, Failures: 0` |

Line deletion on the PR head (T1 only):

| Deleted | T1 | Verdict |
|---|---|---|
| `listeners != null` guard | `Tests run: 4, Failures: 0` | untested |
| `instanceof LoggerContextShutdownEnabled` in `close()` | `Tests run: 4, Failures: 0` | untested; without it `close()` would cast a context that has no shutdown support (`SimpleLoggerContext`, the `log4j-to-slf4j` and `log4j-to-jul` contexts) and throw `ClassCastException`; no test closes an adapter that used such a context |
| `removeIf(... == this)` → `remove(this)` | `Tests run: 4, Failures: 1` (`closeRemovesShutdownListenerOfReusedContext:180`, one registration left) | tested |

Suggested test for the `instanceof` line, `closeWithContextWithoutShutdownListeners` (an adapter used with a plain `TestLoggerContext`, then `close()`, then `getLoggerContexts()` is empty; diff in `output/2x-3f259a78c5-pr4594-suggestion-test-plain-context/test.diff`), run by hand in the worktree with the same `mvn1 ... -pl log4j-api-test -am package -Dtest=org.apache.logging.log4j.spi.LoggerAdapterTest`:

| Run | T1 |
|---|---|
| PR head + suggested test | `Tests run: 5, Failures: 0, Errors: 0` |
| PR head + suggested test, `instanceof` deleted | `Tests run: 5, Failures: 0, Errors: 1`: `closeWithContextWithoutShutdownListeners:188 » ClassCast class org.apache.logging.log4j.test.TestLoggerContext cannot be cast to class org.apache.logging.log4j.spi.LoggerContextShutdownEnabled` |

M2 "reuse" reads 2 on the head: `contextShutdown` dropped the context from the registry, so the old registration stays until the context is used again; the second `close()` then removes both.

Spotless on the `lean` suggestion with the unused `import java.util.List;` removed: see `output/2x-3f259a78c5-pr4594-suggestion-lean/spotless-check.txt`.

## Mechanism

- `getLoggersInContext` adds the adapter with `addShutdownListener(this)` under the write lock the first time it sees a context (`353d0c4235`, `AbstractLoggerAdapter.java:86-88`).
- The PR's `close()` (`:143-161`) takes the write lock, copies the keys with `getLoggerContexts()` (a new `HashSet`), clears the registry, then calls `getListeners().removeIf(listener -> listener == this)` on each context that implements `LoggerContextShutdownEnabled`.
- Core `LoggerContext.getListeners()` returns its live `CopyOnWriteArrayList` (`LoggerContext.java:220-223`); `removeIf` on it is one atomic copy, and `stop()` iterates a snapshot, so a concurrent stop is safe.
- The `lean` variant iterates `registry.keySet()` before `registry.clear()` under the same write lock: no `HashSet` copy, no call to the public, overridable `getLoggerContexts()`.

## Not run

- Tomcat redeploy with Commons Logging 1.4.0 (the reporter's environment)
- JDK 25 and a JDK 8 runtime
- A full `./mvnw verify` (the author reports `AsyncLoggerUncachedThreadNameTest` red without the change, #4587)
- No optional dependency touched, so no oldest/newest dependency run

## Output

| Folder | Files |
|---|---|
| `output/2.26.1/` | `result.txt` (M1, M2) |
| `output/2x-3f259a78c5-pr4594-head-353d0c4235/` | `junit.txt` (T1, J1 summary and the diff applied), `maven.log`, `result.txt` |
| `output/2x-3f259a78c5-pr4594-tests-adapter-from-2x-ea152e344e/` | same, revert test |
| `output/2x-3f259a78c5-pr4594-del-nullguard/`, `-del-instanceof/`, `-del-removeone/` | `junit.txt`, `maven.log` |
| `output/2x-3f259a78c5-pr4594-suggestion-lean/` | `junit.txt`, `maven.log`, `result.txt`, `spotless-check.txt`, `suggestion-with-import.diff` |
| `output/2x-3f259a78c5-pr4594-suggestion-test-plain-context/`, `...-del-instanceof/` | `test.diff`, `junit.txt`, `maven.log` |
| `output/2x-3f259a78c5-pr4594-suggestion-lean-t1-only/` | the first `lean` run, T1 only |
| `output/2026-12-25-scratch-worktree-not-counted/` | PR rows moved from `../issue-4593/output/`: built in a scratch worktree with `verify`, which the review skill does not count; they agree with the runs above |
