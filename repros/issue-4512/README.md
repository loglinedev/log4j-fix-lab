# Issue #4512 — [1.2 bridge] `callAppenders` can throw NPE when `removeAllAppenders` runs concurrently

**reproduced on 2.17.2 with a default JVM; on 2.26.1 and on `2.x` head `4a6005db8f` (2.27.0-SNAPSHOT) reproduced only without `log4j-core` and with bytecode verification switched off. On a default JVM those two do not reach the code: without `log4j-core` `org.apache.log4j.Category` fails to load, with `log4j-core` the `aai` field is never assigned.**
**real issue: yes — class `log4j-bug` — the missing lock is in the code and the `NullPointerException` at `Category.callAppenders` was produced; a user on 2.18.0 to 2.26.1 with a standard HotSpot JVM cannot reach it (Java 8 and 17 run here; other JVMs not run).**
**fixed by PR #4525 head `1410e3fe50`: yes** — evidence in `../pr-4525/` (2026-12-25, `package` build in `~/apache/log4j-wt/pr4525`).

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14, Zulu 8 (1.8.0_504) for the Java 8 load check.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4512` stops with `scenario source not found`.

## Reporter's input

The issue has no code and no run. Its reproduction section, unchanged:

> Unrun sketch (two threads sharing one Category: one calling a logging method in a tight loop, one calling `removeAllAppenders()` repeatedly; expect intermittent NPE from `callAppenders`).

Claimed site: `Category.java:249`, `c.aai.appendLoopOnAppenders(event)`, after `removeAllAppenders()` sets `aai = null` at line 584. Version: "2.x branch HEAD (verified 2026-11-21)".

## Command

```
cd log4j-issue-4512-repro
./run.sh 2.26.1                                         # release jars from ~/.m2
./run.sh log4j1                                         # the original, log4j:log4j:1.2.17
./run.sh head target/jars-head 2.x-4a6005db8f           # jars built in the review worktree
VERIFY=on ./run.sh 2.17.2 2.17.2-default-jvm            # first release with the aai field
ONLY=link ./run.sh 2.18.0 link-2.18.0                   # load check only
```

`run.sh` compiles `src/main/java` with `javac --release 8` against the jars of one version and runs every section with a 60 s hard cap per JVM and `-Xmx128m`. Stress sections: 3 s per run or 200,000,000 calls, whichever comes first, 5 runs (`RUNS`, `STRESS_MS`, `CAP`).

The head jars: `./mvnw -pl log4j-1.2-api -am package -DskipTests` in the worktree at `4a6005db8f`, three jars copied to `target/jars-head`. The PR run of that day moved to `../pr-4525/` (see the 2026-12-25 section below).

## What each section does

| Section | What runs |
|---|---|
| 0a, 0b | No `log4j-core`: which bridge classes load (`Link`), then `getLogger`, `addAppender`, `callAppenders`, `removeAllAppenders` on one thread (`Probe`), Java 17 and Java 8 |
| 0c | The same `Probe` with `-XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote` |
| 1, 2 | The reporter's sketch as written: one thread `log.info("m")` in a loop, one thread `addAppender(a); removeAllAppenders()` in a loop; without and with `log4j-core` |
| 2b, 3 (S lines) | One thread: `addAppender(A)`, look up, `removeAllAppenders()`, look up |
| 3, 4 (D lines) | Three latch-driven cases, one pass each, no timing luck |
| 5, 6 | Minimal stress: one thread `callAppenders(event)`, one thread `addAppender(a); removeAllAppenders()`; default JIT and `-Xint` |
| 7 | The same stress with `log4j-core` |

The deterministic cases use public API only:

- **D1** an appender blocks inside `doAppend` while `callAppenders` holds the `Category` monitor; a second thread calls `removeAllAppenders()`. Prints whether it returned while the first thread was still inside.
- **D2** `removeAppender(probe)`: `AppenderAttachableImpl.isAttached` calls `probe.equals(...)`, which sits between the null check and the second read of `aai` (`Category.java:596-600`). In that hook a second thread runs `removeAllAppenders()`.
- **D3** `removeAllAppenders()` fires its remove event before it sets `aai = null`; in the event listener a second thread calls `addAppender(B)`. Prints whether B is still attached at the end.

There is no seam between the two reads of `c.aai` in `callAppenders` (`Category.java:248-249` are adjacent field reads), so the reported line itself is reached by the stress run only; D1 shows its precondition without timing.

## Results

Load check without `log4j-core`, default JVM, Java 8 and Java 17 the same:

| Version | `Category`, `Logger`, `LogManager` | `callAppenders` on one thread |
|---|---|---|
| 1.2.17 (original) | load | ok |
| 2.17.2 | load | ok |
| 2.18.0, 2.19.0, 2.20.0, 2.21.0, 2.22.0, 2.23.0, 2.24.3, 2.25.6, 2.26.1 | `NoClassDefFoundError: org/apache/logging/log4j/core/LogEvent` | not reached |
| 2.x `4a6005db8f`, PR #4525 `1410e3fe50` | `NoClassDefFoundError: org/apache/logging/log4j/core/LogEvent` | not reached |

With verification off every 2.x version loads and `Probe` passes.

The race. "no core" columns for 2.26.1, head and the PR run with verification off; 2.17.2 and 1.2.17 run on a default JVM.

| Case | 1.2.17 | 2.17.2 | 2.26.1 | 2.x `4a6005db8f` | PR #4525 `1410e3fe50` |
|---|---|---|---|---|---|
| 1 sketch, no core, default JVM | 0 throws in 11.0 M `info` calls | 0 throws in 97 M | `NoClassDefFoundError` | `NoClassDefFoundError` | `NoClassDefFoundError` |
| 2 sketch, with core | n/a | 0 throws in 25 M | 0 throws in 17 M | 0 throws in 18 M | 0 throws in 19 M |
| D1 `removeAllAppenders()` returned while `callAppenders` was inside `doAppend` | false | true | true | true | false |
| D2 `removeAppender(Appender)` | no exception | NPE `Category.java:618` | NPE `Category.java:600` | NPE `Category.java:600` | no exception |
| D3 appender B attached at the end | true | false | false | false | true |
| 5 stress, no core, default JIT | 0 failing runs in 5 (55.7 M calls) | 5 failing runs in 5 (1,465 NPE in 95 M calls) | 3 failing runs in 5 (4 NPE in 64 M calls) | 2 failing runs in 5 (4 NPE in 71 M calls) | not observed in 5 runs (66 M calls) |
| 6 stress, no core, `-Xint` | 0 failing runs in 5 (12.4 M calls) | 2 failing runs in 5 (2 NPE in 3.7 M calls) | 5 failing runs in 5 (58 NPE in 3.2 M calls) | 5 failing runs in 5 (55 NPE in 3.7 M calls) | not observed in 5 runs (2.8 M calls) |
| 7 stress, with core | n/a | 1 failing run in 1 (138 NPE in 19 M calls) | 0 throws in 22 M, 1 run | 0 throws in 26 M, 1 run | 0 throws in 23 M, 1 run |
| D cases with core | n/a | same as no core | D1 true, D2 and D3 hooks never fire | same as 2.26.1 | same as 2.26.1 |

Every NPE in sections 5 to 7 has the same top frame: `org.apache.log4j.Category.callAppenders(Category.java:249)` (`:241` on 2.17.2).

"not observed" for the PR column is a count, not a proof: 10 runs, 69 M calls. D1, D2 and D3 are the deterministic evidence for it.

With `log4j-core`, one thread (section 2b):

| Version | after `addAppender(A)` | after `removeAllAppenders()` |
|---|---|---|
| 1.2.17 | `getAppender("A")` found, `isAttached(A)` true | not found, false |
| 2.17.2 | found, true | not found, false |
| 2.26.1, 2.x head, PR #4525 | found, `isAttached(A)` **false** | **still found**, `getAllAppenders()` still has it |

### 2026-12-25 · PR rows moved to `../pr-4525/`

Every run that contains code of PR #4525 (its `Category.java` or its `CategoryConcurrencyTest`) now lives in `../pr-4525/`, so this folder holds the bug alone, on releases and on `2.x`:

- `output/pr4525-1410e3fe50/` (2026-12-04, jars from the review worktree with the PR's `Category.java`) → `../pr-4525/output/pr4525-1410e3fe50/`
- `output/2026-12-25-pr4525-1410e3fe50/` and `output/2026-12-25-2.x-ea152e344e/` (both made by `run-2x.sh`, which applies the PR diff or the PR's test) → `../pr-4525/output/`; those two ran with the `test` phase in a scratch worktree and are superseded, see `../pr-4525/README.md`
- `src/junit/java/org/apache/log4j/Issue4512RaceTest.java`, `src/race/java/CallRace.java` — JUnit race test and standalone `callAppenders` race (no `log4j-core`); a copy and their runner live in `../pr-4525/log4j-pr-4525-repro/`
- `output/<label>/run.txt` — one per run; `short-2.26.1-first-pass` is the first short pass, before the load check and the verification-off sections were added (it shows the `NoClassDefFoundError` that led to them, and with the default configuration a `NullPointerException` from `LogEventWrapper.getSource` inside the console appender, not followed up here)

Not run: no JVM other than HotSpot (OpenJ9, GraalVM native image, Android); no 3.x column, `log4j-1.2-api` is not on `main`.
