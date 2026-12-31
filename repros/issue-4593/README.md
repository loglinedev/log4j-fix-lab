# Issue #4593 — `AbstractLoggerAdapter.close()` does not remove its shutdown listener

**Reproduced on 2.26.1 and on `2.x` (`AbstractLoggerAdapter.java` of `origin/2.x` `ea152e344e`). After `close()` the adapter stays in the core `LoggerContext` shutdown listeners.**
**PR #4594 (head `353d0c4235`) fixes it: the reporter's program prints `false` on the PR head. The PR runs are in `../pr-4594/`.**

Run 2026-12-25 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 (`openjdk version "17.0.14" 2025-01-21`); repro sources compiled with `--release 8`.

Written by hand in the standard layout. The repro is a plain `main` against jars plus a JUnit test copied into `log4j-core-test`; `oss run repro` scenarios do not cover an SPI lifecycle call.

This folder holds issue evidence only: the bug on the last release and on `2.x`.

Every run with the PR's code or the PR's tests is in `~/apache/log4j-fix-lab/repros/pr-4594/`.

Issue description: #4593 · last edited never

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

## Real configuration, settings (2026-12-29)

`log4j-issue-4593-repro/reach.sh` puts the defect through a real Tomcat. No test hook, no sleep to trigger anything, no call into a Log4j class by hand: the webapp (`reach/src/reach/LogServlet.java`) only does `LogFactory.getLog(LogServlet.class).info(...)` with Commons Logging 1.4.0 in `WEB-INF/lib`, and Log4j writes through `reach/conf/log4j2.xml` (a `File` appender, pattern `REACH4593 %c %m%n`).

One run: start Tomcat 11.0.26 with a fresh `CATALINA_BASE`, `GET /app/log`, three times `manager/text/reload?path=/app` plus `GET /app/log`, `manager/text/undeploy?path=/app`, then Tomcat's own `manager/text/findleaks` and `jcmd <pid> GC.class_histogram` (run twice, second one kept). Four class loaders of `/app` are dead at that point. The table counts how many of them are still alive. `events=5` (`events=8` with `RELOADS=6`) is the number of `REACH4593 reach.LogServlet` lines in the appender's file, one per request.

```bash
cd log4j-issue-4593-repro
CATALINA_HOME=<Tomcat 11.0.26 directory> ~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 5
CATALINA_HOME=<Tomcat 11.0.26 directory> RELOADS=6 ~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 5 sys-norelease common-norelease
```

Tomcat runs with `-Xmx256m` on JBR 17.0.14, macOS (Darwin 27.0.0, arm64). 85 runs, all under `output/reach-2.26.1/<cell>/result.txt`, one `RESULT` line per run in `output/reach-2.26.1/summary.txt`.

Jars, from `~/.m2/repository` (SHA-1 of each equals the `.sha1` on Maven Central):

| File | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-appserver-2.26.1.jar` | `fc330216d8118e715cf842e8a1fe42f730899dd3f7731ad596bb91642fed42bf` |
| `log4j-jakarta-web-2.26.1.jar` | `ab2cd29377a4e7379565e8539273decd5777667367e8825f3f05689285635e0b` |
| `commons-logging-1.4.0.jar` | `d175dbd751dd782a63bde28c7a039520e971f25e84b79c19b8435edc3603e0dc` |
| `catalina.jar` of Tomcat 11.0.26 | `8576d59e0f54f89af73f19b9a4ad5dd4758e2b420f58a67ec8fd850b502d819d` |

The reporter's version is 2.26.1, so there is one version column. "release" means the webapp's `web.xml` registers `org.apache.commons.logging.jakarta.ServletContextCleaner`, which calls `LogFactory.release()` on undeploy. The settings come from `jakarta.adoc` on `origin/2.x` (§ Replacing the application server logging subsystem, Tomcat. § Sharing Log4j Core between Web Applications and its warning) and from `log4j2.contextSelector` in the system properties page.

| Cell | Where Log4j 2.26.1 is | `release()` on undeploy | Undeployed class loaders still alive, 5 runs each | `findleaks` |
|---|---|---|---|---|
| `sys-norelease` | system class path with `log4j-appserver` (Tomcat itself logs through Log4j) | no | 4 of 4 in 5 of 5 runs | `/app /app /app /app` |
| `sys-release` | same | yes | 4 of 4 in 5 of 5 runs | `/app /app /app /app` |
| `sys-norelease`, `RELOADS=6` | same | no | 7 of 7 in 5 of 5 runs | seven `/app` |
| `sysbasic-norelease` | same, `-Dlog4j2.contextSelector=...BasicContextSelector` | no | 4 of 4 in 5 of 5 runs | `/app /app /app /app` |
| `sysbasic-release` | same | yes | 4 of 4 in 5 of 5 runs | `/app /app /app /app` |
| `sysweb-norelease` | system class path, plus `log4j-jakarta-web` in `$CATALINA_BASE/lib` | no | 2 of 4 in 5 of 5 runs | `/app /app` |
| `sysweb-release` | same | yes | 2 of 4 in 5 of 5 runs | `/app /app` |
| `common-norelease` | `$CATALINA_BASE/lib` (common class loader), Tomcat stays on JULI | no | 1 of 4 in 5 of 5 runs | `/app` |
| `common-release` | same | yes | 1 of 4 in 5 of 5 runs | `/app` |
| `common-norelease`, `RELOADS=6` | same | no | 1 of 7 in 5 of 5 runs | `/app` |
| `commonweb-norelease` | `$CATALINA_BASE/lib` with `log4j-jakarta-web` | no | 1 of 4 in 5 of 5 runs | `/app` |
| `commonweb-release` | same | yes | 1 of 4 in 5 of 5 runs | `/app` |
| `syswebinf-norelease` | system class path with `log4j-appserver`, and `log4j-api` + `log4j-core` also in the WAR | no | 0 of 4 in 5 of 5 runs | `No memory leaks found` |
| `syswebinf-release` | same | yes | 0 of 4 in 5 of 5 runs | `No memory leaks found` |
| `webinf-norelease` | only in the WAR (`WEB-INF/lib`) | no | 0 of 4 in 5 of 5 runs | `No memory leaks found` |
| `webinf-release` | same | yes | 0 of 4 in 5 of 5 runs | `No memory leaks found` |
| `sys-nologcall` (control) | system class path with `log4j-appserver`. The run requests `/app/plain`, which never calls Commons Logging | no | 0 of 4 in 5 of 5 runs | `No memory leaks found` |

What the runs show:

- With Log4j on the system class path every reload leaves one more class loader alive, and `ServletContextCleaner` changes nothing. The count of live `Log4jApiLogFactory$LogAdapter` instances equals the count of live class loaders in every run.
- With Log4j only in the common class loader one class loader stays alive, and the number did not grow from three reloads to six.
- With `log4j-api` and `log4j-core` in the WAR no class loader stays alive, also when Tomcat itself logs through Log4j. That is the only arrangement in the table that avoids the leak. It gives up the shared Log4j instance for that webapp.
- The same WAR without a Commons Logging call leaves nothing alive, so the harness and Tomcat do not hold the loaders by themselves.

Not run:

- PR #4594 head through Tomcat: this pass used released jars only
- which reference holds the one loader in the `common` and `commonweb` cells, and the two in `sysweb`: no heap dump was read
- JDK 25, Linux, and the reporter's Tomcat version (the issue does not name it)
- the other bridges built on `AbstractLoggerAdapter` (`log4j-slf4j2-impl`, `log4j-jcl`, `log4j-jul`), `JndiContextSelector`, the async selectors, and the other servers the manual lists

Written by hand in the standard layout: `oss run repro` has no servlet container scenario.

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
| `output/reach-2.26.1/` | one folder per cell with `result.txt` (and Tomcat's console where it wrote one), `summary.txt`, 2026-12-29 |
