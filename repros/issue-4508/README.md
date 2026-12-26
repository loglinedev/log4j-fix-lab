# Issue #4508 — `ArrayIndexOutOfBoundsException` in `SortedArrayStringMap` with the garbage-free thread context map and a second `ContextDataProvider`

**Verdict: reproduced on 2.26.1** from the reporter's exact steps: `First` is logged, `Second` is dropped with the reporter's stack trace, frame for frame (`SortedArrayStringMap.insertAt(SortedArrayStringMap.java:223)` … `Repro.main(Repro.java:19)`).
**PR #4509 head `99fe09d335` fixes it**: `First` and `Second` are both logged, no exception.

Issue: https://github.com/apache/logging-log4j2/issues/4508 · PR: https://github.com/apache/logging-log4j2/pull/4509
Run on 2026-12-04, macOS, Java 17.0.14. Review: the maintainer's private review notes.

## Layout

- `log4j-issue-4508-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version (used only to resolve a release that is not in `~/.m2` yet)
- `log4j-issue-4508-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch
- `log4j-issue-4508-repro/src/main/java/Repro.java` and `src/main/resources/META-INF/services/org.apache.logging.log4j.core.util.ContextDataProvider` — the reporter's two files, as written in the issue
- `log4j-issue-4508-repro/src/main/java/Minimal.java` — the minimal case, `log4j-api` only
- `output/<label>/result.txt` — what each run printed
- `log4j-issue-4508-repro/target/head-jars-99fe09d335/` — the PR head jars (`log4j-api` and `log4j-core` 2.27.0-SNAPSHOT). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true`, then copy the two jars from `log4j-api/target` and `log4j-core/target`.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4509` stopped with "scenario source not found … ExceptionScenario.java".

## Scenarios

`run.sh` does what the issue says: `javac` against the two jars, then `java` with the reporter's three system properties and the repro classes after `log4j-core` on the class path. Nothing sleeps, nothing is timed, one thread.

| Scenario | What it does |
|---|---|
| R1 | the reporter's steps, unchanged: `-Dlog4j2.status.LoggerLevel=WARN -Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j2.enable.threadlocals=true -cp api:core:.` |
| R2 | the reporter's control: the same without `log4j2.garbagefreeThreadContextMap` |
| R3 | R1 with the repro classes before `log4j-core`, so `ExtraProvider` runs before `ThreadContextDataProvider` |
| M1 | minimal, no logging: a default `SortedArrayStringMap` gets 3 entries, `clear()`, `putAll` from a capacity-16 map with 4 entries, then one `putValue` |

## Results

| Scenario | 2.26.1 | PR #4509 head `99fe09d335` |
|---|---|---|
| R1 | `ERROR First`, then `WARN … AbstractLogger caught java.lang.ArrayIndexOutOfBoundsException logging ReusableSimpleMessage: Second`, `arraycopy: last destination index 5 out of bounds for object array[4]`; `Second` is not logged | `ERROR First`, `ERROR Second` |
| R2 | `ERROR First`, `ERROR Second` | same |
| R3 | `ERROR First`, `ERROR Second` | same |
| M1 | `FAIL java.lang.ArrayIndexOutOfBoundsException: arraycopy: last destination index 5 out of bounds for object array[4]` | `PASS size=5 {a=1, b=2, c=3, d=4, span_id=s}` |

Deterministic: one thread, fails on the first run and every run; no race is involved.

## Mechanism

1. `First`: the thread context is empty, the provider adds 3 entries with `putValue`, the event's reused map allocates arrays of length 4.
2. The event is released, the map is cleared, the arrays stay.
3. `Second`: `putAll` from the thread context (a `SortedArrayStringMap` of capacity 16 holding 4 entries) goes through `initFrom0`. 4 entries fit in 4 slots, so the arrays are kept, and `threshold` is copied from the source: 16.
4. The provider's first `putValue` finds `size (4) < threshold (16)`, does not grow the arrays, and `System.arraycopy` runs past the end.

R3 passes on 2.26.1 because the map is not empty when the thread context is copied, so `putAll` takes `merge`, which sets its own `threshold`.

## Commands

```bash
cd log4j-issue-4508-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-99fe09d335 pr-4509-head-99fe09d335
```

## Not covered here

The async-logger path, the allocation per event, the copy-constructor cases and the random sequences are in `../pr-4509/`.

## Re-run 2026-12-25 on `origin/2.x` `ea152e344e`

Jar set `log4j-issue-4508-repro/target/jars-2x-ea152e344e-base`: the 2.26.1 `log4j-api`/`log4j-core` jars with `SortedArrayStringMap*.class` and `SerializationUtil*.class` replaced by classes compiled from `origin/2.x` `ea152e344e`. Not a full Maven build of `2.x`. It answers one question: is the bug still on today's branch.

```bash
./run.sh 2.26.1 2.26.1-rerun-20261225
./run.sh head target/jars-2x-ea152e344e-base 2x-ea152e344e-20261225
```

| Scenario | 2.26.1 | `2.x` `ea152e344e` |
|---|---|---|
| R1 | `Second` lost, `ArrayIndexOutOfBoundsException` | same |
| R2, R3 | both logged | both logged |
| M1 | `FAIL … index 5 out of bounds for object array[4]` | same |

Verdict on 2026-12-25: still reproduced on `2.x` `ea152e344e`. The same jar set with the PR's change applied (`2x-ea152e344e-plus-pr4509-20261225`) is PR evidence and moved to `../pr-4509/` on 2026-12-25, with its jars.
