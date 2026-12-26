# PR #4392 — an idle `RollingFileManager` thread kept the JVM from exiting

https://github.com/apache/logging-log4j2/pull/4392

## Mechanism

#4165 (`7775e125ae`, unreleased) replaced the manager's unbounded `ThreadPoolExecutor(0, MAX_VALUE, 0 ms)` with `new ScheduledThreadPoolExecutor(1, threadFactory)` so the asynchronous rollover chain can be delayed. That executor keeps its one core thread forever, and `Log4jThreadFactory.createThreadFactory("RollingFileManager")` makes non-daemon threads, so after the first asynchronous rollover action (here `.gz` compression) the JVM never exits once `main` returns: the shutdown hook that would stop the manager only runs after the last non-daemon thread ends. The PR uses a zero-core executor with `allowCoreThreadTimeOut(true)` and a 1 s keep-alive. `Repro.java` logs 40 lines into a `RollingFile` (`SizeBasedTriggeringPolicy size="1 KB"`, `.gz` pattern), sleeps 3 s, lists the live non-daemon threads and returns; `run.sh` waits up to 15 s for the process to exit and kills it otherwise.

No release has the bug: 2.26.1 still has the old executor. The "before" column is therefore a 2.x build after #4165 and before #4392: the head of open PR #4175 (`b10b76ab00`, jars in `/tmp/work/wt/jars-pr-4175`), whose `RollingFileManager.java` differs from `1f23510d85^` only by the unrelated compression-level initialization and whose branch touches no rolling code.

## Commands

```bash
cd log4j-pr-4392-repro
./run.sh 2.26.1 2.26.1
./run.sh /tmp/work/wt/jars-pr-4175 2.x-pre-fix-b10b76ab00
./run.sh /tmp/work/wt/jars-2x 2.x-HEAD-ea28f5a78b
```

Outputs: `output/<label>/result.txt` and `app-stdout.txt`.

## Results

| Version | Case | Expected | Observed | Verdict |
|---|---|---|---|---|
| 2.26.1 | control: rollover ran | ≥ 1 `.gz` | 2 | PASS |
| 2.26.1 | non-daemon threads 3 s after the rollover | none | `[]` | PASS |
| 2.26.1 | JVM exits after `main` returns | exits | exited within 4 s | PASS |
| 2.x pre-fix b10b76ab00 | control: rollover ran | ≥ 1 `.gz` | 2 | PASS |
| 2.x pre-fix b10b76ab00 | non-daemon threads 3 s after the rollover | none | `[Log4j2-TF-1-RollingFileManager-1]` | FAIL |
| 2.x pre-fix b10b76ab00 | JVM exits after `main` returns | exits | still running after 15 s, killed | FAIL |
| 2.x HEAD ea28f5a78b | control: rollover ran | ≥ 1 `.gz` | 2 | PASS |
| 2.x HEAD ea28f5a78b | non-daemon threads 3 s after the rollover | none | `[]` | PASS |
| 2.x HEAD ea28f5a78b | JVM exits after `main` returns | exits | exited within 5 s | PASS |

## Rerun 2026-12-04 (IST): exit observed with a hard cap, with and without compression pending

Added for the retrospective review of the merged PR. Nothing above was changed or deleted; the earlier `run.sh` and its three output folders stay as they were.

New files: `log4j-pr-4392-repro/run-exit.sh`, `src/main/java/ExitRepro.java`, `src/main/resources/pending.xml`, `src/main/resources/delayed.xml`, `src/probe/StpeProbe.java`. Written by hand in the existing layout: `oss run --pack … repro` builds a single-scenario repro and this one needs three scenarios and an exit watch.

`run-exit.sh <version | jars dir> <label> <idle|pending|delayed>` starts the JVM, polls the process every 0.5 s for at most 25 s, and kills it at the cap. The exit is observed by the script (`kill -0`), never assumed. It refuses to reuse an output folder and never deletes one.

| Scenario | What `main` does | State when `main` returns |
|---|---|---|
| `idle` | the first run's `Repro`: 40 lines, two `.gz` rollovers, 3 s sleep | compression finished, executor idle |
| `pending` | 62 000 lines of 400 characters into a 24 MB `SizeBasedTriggeringPolicy`, returns at once | one gzip of a 24 MB file in flight |
| `delayed` | 25 lines into a 1 KB policy with `maxRandomDelay="6"`, returns at once | one compression scheduled 0 to 6 s ahead (2.26.1 does not know the attribute and compresses at once) |

### Jars (kept in `log4j-pr-4392-repro/target/jars/`)

| Label | What it is | How to rebuild |
|---|---|---|
| `2.26.1` | Maven Central, `log4j-api` and `log4j-core` 2.26.1 | resolved by `run-exit.sh` |
| `prefix-1f23510d85-parent` | PR head `dbc68465ba` with `RollingFileManager.java` from `1f23510d85^` (the branch one commit before the merge) | in a worktree at the PR head: `git show 1f23510d85^:log4j-core/src/main/java/org/apache/logging/log4j/core/appender/rolling/RollingFileManager.java > <same path>`, `./mvnw -pl log4j-core -am package -DskipTests`, copy the `log4j-api` and `log4j-core` jars, `git checkout -- <path>` |
| `head-dbc68465ba` | the PR head as pushed | `./mvnw -pl log4j-core -am package -DskipTests` at `dbc68465ba` |
| `2x-4a6005db8f` | `origin/2.x` on 2026-12-04, copied from `repros/pr-4484/log4j-pr-4484-repro/target/jars/2x-4a6005db8f` (built there on 2026-12-04; `javap` shows `createAsyncExecutor` in it) | `./mvnw -pl log4j-core -am package -DskipTests` at `4a6005db8f` |
| `alt-daemon-on-prefix` | the alternative that was not chosen: the pre-fix file with `createDaemonThreadFactory("RollingFileManager")` | as `prefix`, plus that one-word edit |

### Commands

```bash
cd log4j-pr-4392-repro
J=$PWD/target/jars
for s in idle pending delayed; do ~/apache/log4j-wt/mvn1 ./run-exit.sh 2.26.1 2.26.1 $s; done
for c in prefix-1f23510d85-parent head-dbc68465ba 2x-4a6005db8f alt-daemon-on-prefix; do
  for s in idle pending delayed; do ~/apache/log4j-wt/mvn1 ./run-exit.sh $J/$c $c $s; done
done
```

Outputs: `output/2026-12-04-<label>-<scenario>/result.txt` and `app-stdout.txt`.

### Results

| Build | `idle` | `pending` | `delayed` |
|---|---|---|---|
| 2.26.1 | exits, 3.4 s · 2 valid `.gz` | exits, 0.9 s · gzip thread alive at return · 1 valid `.gz` (317 367 bytes) | exits, 0.3 s · 1 valid `.gz` (no delay on this version) |
| `prefix-1f23510d85-parent` | **killed at the 25 s cap** · `[Log4j2-TF-1-RollingFileManager-1]` alive | **killed at the 25 s cap** · 1 valid `.gz` | **killed at the 25 s cap** · 1 valid `.gz` |
| `head-dbc68465ba` | exits, 3.5 s · no thread left | exits, 1.9 s · gzip thread alive at return · 1 valid `.gz` (317 367 bytes) | exits, 2.9 s · scheduled action ran first · 1 valid `.gz` |
| `origin/2.x` `4a6005db8f` | exits, 3.5 s · no thread left | exits, 1.8 s · 1 valid `.gz` (317 367 bytes) | exits, 1.9 s · 1 valid `.gz` |
| `alt-daemon-on-prefix` | exits, 3.4 s | exits, 0.9 s · 1 valid `.gz` | exits, 0.8 s · **no `.gz`: `app-1.log` (1 052 bytes) left uncompressed** |

- The merged fix exits in every scenario and never loses the archive: with a compression in flight or scheduled, the JVM waits for it (the thread is still non-daemon) and leaves about 1 s later, the keep-alive.
- The pre-fix build never exits in any scenario.
- Daemon threads would also let the JVM exit, but the scheduled compression is dropped when `main` returns. That is why the fix keeps the non-daemon factory.

### What each of the three new executor lines does (`src/probe/StpeProbe.java`, plain JDK, no Log4j)

```bash
/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/javac -d target/probe src/probe/StpeProbe.java
/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home/bin/java -cp target/probe StpeProbe   # output/2026-12-04-probe/jdk8.txt
java -cp target/probe StpeProbe                                                                   # output/2026-12-04-probe/jdk17.txt
```

One 3 s delayed task per variant; worker CPU measured over the first 2.5 s of the wait, then how long the worker lives after the task.

| Variant | JDK 1.8.0_504 | JDK 17.0.14 |
|---|---|---|
| merged: core 0, `setKeepAliveTime(1000)`, `allowCoreThreadTimeOut(true)` | 0 ms CPU, worker ends after 1005 ms | 1 ms CPU, ends after 1003 ms |
| `allowCoreThreadTimeOut(true)` deleted | 1 ms CPU, ends after 1005 ms (same) | 0 ms CPU, ends after 1005 ms (same) |
| `setKeepAliveTime` deleted | `IllegalArgumentException: Core threads must have nonzero keep alive times` | 14 ms CPU, ends after 12 ms |
| both deleted | **2495 ms CPU in 2.5 s** (busy spin, JDK-8129861), ends at once | 9 ms CPU, ends after 12 ms |
| first commit: core 1, both calls | 0 ms CPU, ends after 1000 ms | 0 ms CPU, ends after 1004 ms |
| before the PR: core 1 only | worker still alive after 4 s | worker still alive after 4 s |

- `allowCoreThreadTimeOut(true)` changes nothing once the core size is 0.
- `setKeepAliveTime(1000)` is what keeps a Java 8 JVM from spinning a core while a `maxRandomDelay` action waits. No unit test in the PR shows that: the tests run on JDK 17, where the default keep-alive is 10 ms.
