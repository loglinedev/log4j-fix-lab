# PR #4509 — Fix `ArrayIndexOutOfBoundsException` in `SortedArrayStringMap` (#4508)

**Verdict: the PR head `99fe09d335` fixes both ways the exception is reached** (a second `ContextDataProvider`, and async loggers with a `<Property>`), with the same allocation per event as before. Each of its three new assignments is needed, and none is held by the PR's own test.

PR: https://github.com/apache/logging-log4j2/pull/4509 · Issue: https://github.com/apache/logging-log4j2/issues/4508 (reporter's steps in `../issue-4508/`)
Run on 2026-12-04, macOS, Java 17.0.14, 8 GB. Review: the maintainer's private review notes.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4509` stopped with "scenario source not found: …/ExceptionScenario.java".

## Layout

- `log4j-pr-4509-repro/pom.xml` — `log4j-api`, `log4j-core` (same version) and `disruptor` 3.4.4; used only to resolve jars missing from `~/.m2`
- `log4j-pr-4509-repro/run.sh <version> [label]` · `run.sh head <jar dir> <label>` · `SCENARIOS="unit provider …"` picks scenarios, `FORKS=7` sets the JVM count per allocation case
- `log4j-pr-4509-repro/matrix.sh` — the releases, the base, the head and the four variants in one go
- `log4j-pr-4509-repro/src/main/java/Unit.java` — map-level cases, `log4j-api` only
- `log4j-pr-4509-repro/src/main/java/Workout.java`, `ExtraProvider.java`, `CountingErr.java`, `src/main/resources/log4j2-sync.xml`, `log4j2-props.xml` — end-to-end logging to a file; stderr is counted in-process and only its first 4000 bytes are kept
- `output/<label>/result.txt` — what each run printed
- `log4j-pr-4509-repro/target/` — jars, all `log4j-api` with `log4j-core` 2.27.0-SNAPSHOT of the same build:
  - `head-jars-99fe09d335/` — the PR head
  - `base-jars-2x-4a6005db8f/` — the head with `SortedArrayStringMap.java` taken from `origin/2.x` `4a6005db8f`
  - `variant-del-branch1/`, `variant-del-branch2/`, `variant-del-branch3/` — the head with one new assignment removed (line 254; lines 255–257; line 260)
  - `variant-suggestion/` — the three assignments replaced by `threshold = keys == EMPTY ? other.threshold : keys.length;`
  - `alt-ensure-capacity/` — `2.x` with `ensureCapacity()` also resizing when `size >= keys.length`
  - `alt-injector-copy/` — `2.x` API, and `ThreadContextDataInjector.ForGarbageFreeThreadContextMap` copying key by key
  - To rebuild any of them: in a checkout of the PR head apply the change, `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true`, copy the two jars from `log4j-api/target` and `log4j-core/target`.
- `log4j-pr-4509-repro/target/ser/<label>.ser` — the serialized map each run wrote (U10), read by the later runs (U11)

## Scenarios

One thread everywhere except `async-props`, where the Disruptor thread handles the events. Nothing sleeps.

| Scenario | What it does |
|---|---|
| `unit` U1 | the PR's test: a capacity-4 map is used, cleared, refilled from a capacity-16 map with 4 entries, then gets a 5th |
| `unit` U2–U5 | copy constructor from a non-empty and from an empty map, `putAll` into a new map, `putAll` of a map that does not fit; then growth |
| `unit` U6 | a map reused after a `merge` |
| `unit` U7–U9 | null key, frozen target, remove then put |
| `unit` U10, U11 | the refilled map through `ObjectOutputStream` and back, same version and across versions |
| `unit` U12 | 20000 random sequences of put, remove, clear, `putAll`, copy against a `TreeMap` (seed 4509), counting exceptions, wrong content and steps where `threshold` is above the array length |
| `provider` | garbage-free thread context, thread locals, a second provider with 3 entries: 1 event with an empty thread context, then 1000 with 4 entries |
| `provider-control` | the same without the garbage-free thread context |
| `sync-props` | garbage-free, no extra provider, `<Property name="app">` on the root logger, synchronous: 256 + 256 events |
| `async-props` | the same with `AsyncLoggerContextSelector` and a 128-slot ring buffer |
| `alloc` | bytes allocated by the logging thread per event (`ThreadMXBean.getThreadAllocatedBytes`), 100000 events after 30000 of warm-up, 7 JVMs per case |

## Results

Delivered events (`provider`: of 1000; `async-props`: of 256) and the random sequences that threw (of 20000):

| Jars | U1 | U12 threw | `provider` | `provider-control` | `sync-props` | `async-props` |
|---|---|---|---|---|---|---|
| 2.25.6 | FAIL | 122 | 999 | — | — | — |
| 2.26.1 | FAIL | 122 | 999 | 1000 | 256 | **0** |
| `2.x` base `4a6005db8f` | FAIL | 122 | 999 | 1000 | 256 | **0** |
| PR head `99fe09d335` | ok | 0 | 1000 | 1000 | 256 | 256 |
| head minus line 254 | ok | 16711 (U2 fails) | 1000 | — | — | 256 |
| head minus lines 255–257 | ok | 5484 (U3 fails) | 1000 | — | — | 256 |
| head minus line 260 | ok | 77 | 1000 | — | — | 256 |
| one-assignment form | ok | 0 | 1000 | — | — | 256 |
| `ensureCapacity` guard | ok | 0 (threshold above the arrays at 5879 steps) | 1000 | — | — | 256 |
| injector copies key by key | FAIL | 122 | 1000 | — | — | 256 |

Allocation, B/event, lowest to highest of 7 forks (most forks sit on the upper value; the low ones are single forks where the JIT removed an allocation):

| Case | 2.26.1 | `2.x` base | PR head | `ensureCapacity` guard | injector copy |
|---|---|---|---|---|---|
| thread context of 4 from the first event, no extra provider | 48.0–48.0 | 26.3–48.0 | 47.2–48.0 | 24.0–48.0 | 24.0–48.0 |
| the same plus a 3-entry provider | 76.4–80.1 | 57.8–80.1 | 58.6–80.1 | 70.2–80.0 | 62.7–80.0 |
| one event with an empty thread context first, then as above | 595.0–616.1, 1 event lost | 632.0–632.1, 1 event lost | 80.1–80.1 | 56.0–80.0 | 56.0–80.0 |

Serialization: a stream written by 2.25.6 from the refilled map (capacity 4, `threshold` 16) is read back in that state by the base and by the head, and the next `putValue` throws there too (U11). A stream written by the head has `threshold` 4. 2.26.1 streams are not readable on `2.x` (`InvalidClassException`, different `serialVersionUID`).

## Mechanism

- `initFrom0` kept the target's arrays when the source fitted, and copied the source's `threshold`. `ensureCapacity` trusts `threshold`, so the next insert did not grow the arrays.
- Synchronous path: the exception is thrown inside `ReusableLogEventFactory.createEvent`, before the `try` that releases the event, so the thread's `MutableLogEvent` stays reserved and every later event on the thread allocates a new one. One event is lost per thread, then 515 to 552 B/event more than at the head.
- Async path: the ring-buffer slot's map is filled from the thread context on the publishing thread, and `AsyncLogger.onPropertiesPresent` inserts the `<Property>` on the handler thread. The slot keeps its small arrays, so every event in it fails for as long as the thread context has that size.
- `sync-props` passes on 2.26.1: the property is inserted first, the map is not empty, and `putAll` takes `merge`.

## Commands

```bash
cd log4j-pr-4509-repro
~/apache/log4j-wt/mvn1 ./matrix.sh
SCENARIOS="unit provider async-props alloc" ~/apache/log4j-wt/mvn1 ./run.sh head target/alt-ensure-capacity alt-ensure-capacity
SCENARIOS="unit provider async-props alloc" ~/apache/log4j-wt/mvn1 ./run.sh head target/alt-injector-copy alt-injector-copy
```

`output/short-pass-2.26.1/` is the short pass (`unit` and `provider` only) run before the full matrix.

## Not run

- Log4j 3 (`main`): it uses the released `log4j-api` 2.26.1 and has no copy of the class.
- Throughput: not measured; this laptop moves 10–25 % between identical runs.

## Re-run 2026-12-25 on the same head `99fe09d335`

The head has not changed since 2026-12-04. `origin/2.x` is now `ea152e344e`; the PR's two Java files are byte-identical there to the PR base, and `git merge-tree --write-tree origin/2.x 99fe09d335` merges without conflict.

New jars: `log4j-pr-4509-repro/target/head-jars-99fe09d335-20261225/`, a fresh Maven build of the head in `~/apache/log4j-wt/pr4509` (`~/apache/log4j-wt/mvn1 ./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true`, then the two jars from `log4j-api/target` and `log4j-core/target`). `target/` and `*.jar` are ignored by the repository's `.gitignore`, so rebuild them that way.

```bash
cd log4j-pr-4509-repro
SCENARIOS="unit provider" ~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-99fe09d335-20261225 short-pass-head-20261225
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1-20261225
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-99fe09d335-20261225 pr-4509-head-99fe09d335-20261225
```

| Jars | U1 | U12 threw (of 20000) | `provider` (of 1000) | `provider-control` | `sync-props` (of 256) | `async-props` (of 256) |
|---|---|---|---|---|---|---|
| 2.26.1 | FAIL | 122 (threshold above the arrays at 6233 steps) | 999 | 1000 | 256 | **0** |
| PR head `99fe09d335`, built 2026-12-25 | ok | 0 (threshold above the arrays at 0 steps) | 1000 | 1000 | 256 | 256 |

Allocation, B/event, lowest to highest of 7 forks:

| Case | 2.26.1 | PR head |
|---|---|---|
| thread context of 4, no extra provider | 24.0–48.0 | 33.0–48.0 |
| the same plus a 3-entry provider | 74.5–80.0 | 57.0–80.0 |
| one empty-context event first, then as above | 594.2–616.0, 1 event lost per fork | 72.9–80.0, none lost |

Same picture as 2026-12-04: the head delivers every event on both paths, with no extra allocation in the steady state. Without the fix, one lost event costs 515–540 B/event for the rest of the run. `UNIT FAIL 4` on the head comes only from U11: streams written by 2.25.6 and by the patched-`2.x` jars of 2026-12-04 come back with capacity 4 and threshold 16. That is the separate `readObject` question in the review, not this PR.

### Moved here from `../issue-4508/` on 2026-12-25

`output/2x-ea152e344e-plus-pr4509-20261225/` and its jars, now at `log4j-pr-4509-repro/target/jars-2x-ea152e344e-plus-pr4509/`, were made earlier the same day with the issue folder's `run.sh` (`../issue-4508/log4j-issue-4508-repro/run.sh head <that jar dir> 2x-ea152e344e-plus-pr4509-20261225`). The jars are the 2.26.1 `log4j-api`/`log4j-core` jars with `SortedArrayStringMap*.class` and `SerializationUtil*.class` replaced by classes compiled from `origin/2.x` `ea152e344e` plus `gh pr diff 4509`. That is not a Maven build. The paths inside `result.txt` still name the old folder. Result: R1 logs `First` and `Second`, R2 and R3 log both, and M1 prints `PASS size=5`. So the PR's change also fixes the reporter's steps on today's `2.x` code.
