# PR #4525 — Synchronize `Category.aai` access in log4j-1.2-api (fixes #4512)

**PR head `1410e3fe50` fixes the race of #4512: on 2026-12-25 the deterministic cases D1, D2 and D3 come out as on Log4j 1.2.17 and the `callAppenders` stress shows 0 failing runs in 10, against 8 failing runs in 10 on 2.26.1 and on the base (`Category.java` of `origin/2.x` `ea152e344e`).**
**Untested at the head: the new locks in `getAllAppenders`, `getAppender` and `isAttached` (each removed alone, every test stays green); the first two are not reachable from any `log4j-1.2-api` test because `log4j-core` is on the test classpath.**

Issue evidence (the bug on releases and on `2.x`, without PR code): `../issue-4512/`.

Run 2026-12-25 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · every Maven and Java run through `~/apache/log4j-wt/mvn1`.

## Commands

```
cd log4j-pr-4525-repro
./verify-worktree.sh 2026-12-25-worktree-1410e3fe50          # in ~/apache/log4j-wt/pr4525: head, revert, d1..d6, then copies the jars
./run.sh 2.26.1 2026-12-25-2.26.1                             # release jars from ~/.m2
./run.sh head target/jars-base-category-ea152e344e 2026-12-25-base-ea152e344e
./run.sh head target/jars-head-1410e3fe50 2026-12-25-head-1410e3fe50
./verify-suggestion.sh 2026-12-25-suggestion-head             # suggested lock test at the head
./verify-suggestion.sh 2026-12-25-suggestion-d3 3             # same, with the isAttached lock removed
```

- `verify-worktree.sh` runs `./mvnw -pl log4j-1.2-api -am package -Dtest=org.apache.log4j.CategoryConcurrencyTest,org.apache.log4j.Issue4512RaceTest` in the review worktree (branch `review/pr-4525` at `1410e3fe50`). `Issue4512RaceTest` (`src/junit/`) is copied into the worktree for the run and deleted after it. Steps: `head`; `revert` (`git show origin/2.x:<Category.java> > <Category.java>`, run, `git checkout -- <Category.java>`); `d1`..`d6` (one new `synchronized (this)` block removed at a time, run, `git checkout`). After `head` and `revert` it copies `log4j-api`, `log4j-core` and `log4j-1.2-api` jars to `target/jars-head-1410e3fe50` and `target/jars-base-category-ea152e344e`. Nothing is installed into `~/.m2`.
- `target/` is git-ignored. To rebuild the jars: create the worktree at `1410e3fe50` (`git fetch origin pull/4525/head`, `git worktree add -b review/pr-4525 ~/apache/log4j-wt/pr4525 FETCH_HEAD`) and run `./verify-worktree.sh <label> head revert`.
- The base jars are the PR tree with `Category.java` from `origin/2.x` `ea152e344e`. `Category.java` is the same on the merge-base `c33cc96b26` and on `ea152e344e`; the only `log4j-1.2-api` commit in between is `3f259a78c5` (#4571: `Hierarchy`, `PropertiesConfiguration`, `ContextUtil` and tests), not part of this race.
- `run.sh` is the issue repro's script, unchanged (sections in `../issue-4512/README.md`).

## Results

Unit runs in the worktree (`output/2026-12-25-worktree-1410e3fe50/`):

| Run | `CategoryConcurrencyTest` (PR, 2 tests) | `Issue4512RaceTest` (5 s) |
|---|---|---|
| head | 2 of 2 pass | pass, 0 NPE in 0.93 M calls |
| revert (`Category.java` of `origin/2.x`) | 2 of 2 fail | fail, 1,625,988 NPE in 53.6 M calls |
| d1 `getAllAppenders` lock removed (`:366-368`) | 2 of 2 pass | pass |
| d2 `getAppender` lock removed (`:382-384`) | 2 of 2 pass | pass |
| d3 `isAttached` lock removed (`:493-495`) | 2 of 2 pass | pass |
| d4 `removeAllAppenders` lock removed (`:582-592`) | 2 of 2 fail | fail |
| d5 `removeAppender(Appender)` lock removed (`:610-616`) | 1 of 2 fail (stress test) | fail |
| d6 `removeAppender(String)` lock removed (`:634-640`) | 1 of 2 fail (stress test) | pass |

Line ranges are at `1410e3fe50`. d5 and d6 turn red through the stress test only, a count, not a deterministic check.

Workout, same script on three jar sets (`output/2026-12-25-<label>/run.txt`):

| Case | 2.26.1 | base (`Category.java` of `ea152e344e`) | head `1410e3fe50` |
|---|---|---|---|
| 0a/0b no `log4j-core`, default JVM | `NoClassDefFoundError: org/apache/logging/log4j/core/LogEvent` | same | same |
| 1 reporter's sketch, no core, default JVM | does not load | does not load | does not load |
| 2 sketch, with core | 0 throws | 0 throws | 0 throws |
| D1 `removeAllAppenders()` returned while `callAppenders` was inside `doAppend` | true | true | false |
| D2 `removeAppender(Appender)` | NPE `Category.java:600` | NPE `Category.java:600` | no exception |
| D3 appender B attached at the end | false | false | true |
| 5 stress, no core, verification off | 3 failing runs in 5 | 3 failing runs in 5 | 0 failing runs in 5 |
| 6 stress, no core, `-Xint` | 5 failing runs in 5 | 5 failing runs in 5 | 0 failing runs in 5 |
| 7 stress, with core | 0 throws | 0 throws | 0 throws |

1.2.17 for comparison (2026-12-04, `../issue-4512/`): D1 false, D2 no exception, D3 true. The head matches it.

Throughput on the head's stress (section 5): 11 M to 15 M `callAppenders` calls in 3 s, the same as 2.26.1, while `addAppender`+`removeAllAppenders` cycles drop from 12 M–15 M to 8 M–10 M, because the remover now waits for an in-flight `callAppenders`, as in 1.2.17.

## Mechanism

- `removeAllAppenders`, both `removeAppender` and `isAttached` now read and write `aai` under the `Category` monitor that `callAppenders` and `addAppender` already hold. `fireRemoveAppenderEvent` runs after the monitor is released.
- With `log4j-core` (every default JVM since 2.18.0) the logging methods never reach these blocks; `getAllAppenders` and `getAppender` return before the lock.

## Superseded runs moved here from `../issue-4512/`

- `output/pr4525-1410e3fe50/` — 2026-12-04, `run.sh` on jars built with `package -DskipTests` at `4a6005db8f` with the PR's `Category.java`; same outcome as the head row above.
- `output/2026-12-25-pr4525-1410e3fe50/`, `output/2026-12-25-2.x-ea152e344e/` — made by `log4j-pr-4525-repro/run-2x.sh` in a scratch worktree with the `test` phase; that run also installed 2.27.0-SNAPSHOT jars into `~/.m2`. Not counted; redone above with `package` in the review worktree.
- `log4j-pr-4525-repro/src/pr4525/pr4525-1410e3fe50.diff` — `gh pr diff 4525` at `1410e3fe50`, used by `run-2x.sh`.

## Files

- `log4j-pr-4525-repro/verify-worktree.sh`, `verify-suggestion.sh` — worktree runners
- `log4j-pr-4525-repro/run.sh`, `pom.xml`, `src/main/` — the issue repro, copied from `../issue-4512/`
- `log4j-pr-4525-repro/src/junit/.../Issue4512RaceTest.java`, `src/race/java/CallRace.java` — copied from `../issue-4512/`
- `log4j-pr-4525-repro/src/suggestion/.../CategoryLockSuggestionTest.java` — the lock check suggested to the author
- `output/2026-12-25-worktree-1410e3fe50/<step>.txt`, `<step>.maven.log`, `<step>-surefire/`
