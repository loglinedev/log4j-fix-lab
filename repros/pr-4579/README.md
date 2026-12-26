# PR #4579 — Retry opening the active rolling file after a transient rollover failure

**PR head `3caa7e8f63` fixes #4574 for `RollingFile`: events lost on 2.26.1 and on 2.x `ea152e344e` are written once the file is writable again, and the size counter matches the file. It does not fix `RollingRandomAccessFile`, and it removes that appender's recovery at the next rollover, which 2.26.1 has.**

Issue folder: `../issue-4574/` (in-tree JUnit repro). Run 2026-12-25 13:51–14:00 IST · macOS (Darwin 27.0.0 arm64, 8 GB) · JBR 17.0.14 · every run through `~/apache/log4j-wt/mvn1`.

## Command

```
cd log4j-pr-4579-repro
./run.sh 2.26.1     # release jars from ~/.m2
./run.sh base       # target/jars-base-ea152e344e: origin/2.x main code + the PR's test (revert build)
./run.sh head       # target/jars-head-3caa7e8f63: PR head
./run.sh s1         # head + RollingRandomAccessFileManager clears randomAccessFile before reopening
./run.sh s1b        # s1 + RRAF size read from the file on reopen (patches/s1b-rraf-reopen.diff)
./run.sh s2         # head, with setOutputStream(null) moved from the rollover() catch into
                    # RollingFileManager.createFileAfterRollover(), + s1b (patches/s2-clear-in-createFileAfterRollover.diff)
./run.sh alt4576    # origin/2.x + PR #4576 main code (e1a25b66fc)
./run.sh perf 7     # base and head alternating, 7 rounds (ORDER="head base" to swap)
```

Jars were built in `~/apache/log4j-wt/pr4579` with `./mvnw -pl log4j-core[-test] -am package` and copied into `target/`. To rebuild one: check out the PR head, apply the patch named above (or `git show origin/2.x:<RollingFileManager.java>` for `base`), build, and copy `log4j-api/target/*.jar` and `log4j-core/target/*.jar`.

## What the program does

`Repro.java` uses the reporter's setup: `RollingFile` (or `RollingRandomAccessFile`), `SizeBasedTriggeringPolicy` 1 MB, `DefaultRolloverStrategy`, `%m%n`, `app.log` / `app-%i.log.gz` in a temporary directory (`src/main/resources/rf.xml`, `rraf.xml`).

- `lock`: `app.log` is created 10 bytes below 1 MB before Log4j starts. One 100-byte event crosses the limit. Then `app.log` and its directory are made read-only (the reporter used a read-only file plus a `NOSHARE_DELETE` handle on Windows; here the read-only directory stops the rename and the copy). One event triggers the rollover, which fails, and the reopen fails with `FileNotFoundException (Permission denied)`. Write access is restored, then `marker` and 100 more events are logged. All files are read after shutdown, `.gz` included.
- `lockroll`: the same, plus `manager.rollover()` right after write access is restored, as a time-based trigger would do.
- `sizefail`: two good events, then the manager's stream is swapped (reflection) for one that throws on write; five events fail; one more good event. This is the reporter's second finding (issue comment, 2026-12-17).
- `perf`: 200,000 warm-up and 1,000,000 measured 60-byte events on one thread; ns per event and bytes allocated per event on the calling thread.

## Results

`RESULT` lines from `output/<label>/result.txt`. "Recovered" = `marker` found once and all 100 later events found, in any file. "match" = size counter equals the active file length.

| Scenario | 2.26.1 | base `ea152e344e` | head `3caa7e8f63` | s1 | s1b | s2 | alt #4576 |
|---|---|---|---|---|---|---|---|
| `lock`, RollingFile | lost (0 of 101) | lost | **recovered**, match, `marker` in `app-1.log.gz` | recovered, match | recovered, match | recovered, match | recovered, counter 905 vs file 1,049,563 |
| `lock`, RollingRandomAccessFile | lost | lost | **lost** | recovered, counter 897 vs 1,049,563 | recovered, match, no rollover | recovered, match, rolled | recovered, counter 897 vs 1,049,563 |
| `lockroll`, RollingFile | recovered, match | recovered, match | recovered, match | recovered, match | recovered, match | recovered, match | recovered, counter 905 vs 1,049,563 |
| `lockroll`, RollingRandomAccessFile | recovered, match | recovered, match | **lost** | recovered, counter 897 vs 1,049,563 | recovered, match, no rollover | recovered, match | recovered, match |
| `sizefail`, RollingFile | counter 50 vs file 15 | 50 vs 15 | **15 vs 15** | 15 vs 15 | 15 vs 15 | 15 vs 15 | 50 vs 15 |

What the rows show:

- Head, RollingFile: the reopen after write access returns appends to the old `app.log` (the rename had failed). The size is read from the file (1,048,673), so the next event rolls it to `app-1.log.gz` and the 100 later events go to a new `app.log` (890 B). `alt4576` also recovers but keeps counting from 8, so `app.log` stays at 1,049,563 B, over the 1 MB limit, until about 1 MB more is written.
- Head, RollingRandomAccessFile: `rollover()` in `RollingFileManager` runs `setOutputStream(null)` in its catch block for both managers. `RollingRandomAccessFileManager` keeps `NullOutputStream` in that field (factory, `RollingRandomAccessFileManager.java:273`), so afterwards `hasOutputStream()` is false and every `rollover()` returns at its first line (`RollingFileManager.java:598`). On 2.26.1 and base the next rollover reopens the file (`lockroll` recovered); on head it does not.
- s1b: RRAF recovers with the right counter, but no rollover follows because of the same early return. s2 moves the clear into `RollingFileManager.createFileAfterRollover()`, which `RollingRandomAccessFileManager` overrides, and every row recovers with a matching counter.

### perf (this run; laptop numbers move 10–25 % between identical runs)

| Run | base ns/event | head ns/event | base B/event | head B/event |
|---|---|---|---|---|
| 1, base first (`output/perf/result-run1.txt`) | 2,414–3,677 | 2,454–3,626 | 0 in 6 JVMs, 24 in 1 | 0 in 2, 24 in 5 |
| 2, head first (`output/perf/result-run2-head-first.txt`) | 2,213–2,448 | 2,176–2,462 | 0 in 5, 24 in 2 | 0 in 3, 24 in 4 |

No time difference. Allocation is 0 or 24 B per event on both builds. The 24 B also shows on base, so it is not an object the PR's lines create; three head JVMs under JFR (`profile` settings) gave 0 B and named nothing. The PR's write path adds one read of the volatile `outputStream` field and one null check per write, no allocation; `new File(fileName).length()` runs only when the stream was null before the write.

## Earlier runs moved here

`output/issue4574-test-pr4579/` and `output/issue4574-test-revert-pr4579/`, with `log4j-pr-4579-repro/patches/pr4579-3caa7e8f63.diff`, came from `../issue-4574/` on 2026-12-25. They ran `./mvnw -o ... test` in a temporary worktree. The `test` phase does not count under the review skill; the `package` runs in the review file replace them (same results: PR test passes on head, fails on 2.x main code).

## Layout

```
pr-4579/
├── README.md
├── log4j-pr-4579-repro/
│   ├── pom.xml, run.sh
│   ├── patches/{pr4579-3caa7e8f63.diff, s1b-rraf-reopen.diff, s2-clear-in-createFileAfterRollover.diff}
│   ├── src/main/java/Repro.java, src/main/resources/{rf.xml, rraf.xml}
│   └── target/jars-*/ (head, base, s1, s1b, s2, alt #4576 jars), target/classes-*/
└── output/<label>/result.txt, output/perf/, output/issue4574-test-*/
```

Nothing here is committed. `~/.m2` was not changed.
