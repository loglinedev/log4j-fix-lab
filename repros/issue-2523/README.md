# Issue #2523 — Removing all keys from `ThreadContextMap` does not clear the `ThreadLocal`

**Verdict: reproduced on 2.26.1** for `DefaultThreadContextMap`: after the reporter's `put` / `try` / `finally remove` on a pooled thread, the thread still holds the map's `ThreadLocal` entry, value `Object[1]{0}`. The harm the issue describes (not safe in a web application) is **not reproduced on 2.26.1**: the web application's class loader is collected in 3 of 3 JVMs. It is reproduced on 2.23.1, where `CopyOnWriteSortedArrayThreadContextMap` was the default and left a `SortedArrayStringMap` in the thread (class loader still reachable after 30 GCs, 3 of 3); that class was deleted in 2.24.0.
**PR #4524 head `3851634013` fixes the part that is left**: the entry is absent after the `finally`. The next read of the map on that thread puts back an entry with a `null` value.

Issue: https://github.com/apache/logging-log4j2/issues/2523 · PR: https://github.com/apache/logging-log4j2/pull/4524 (wider runs in `../pr-4524/`)
Run on 2026-12-04, macOS, Java 17.0.14. Review: the maintainer's private review notes.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4524` stopped with "scenario source not found … ExceptionScenario.java".

## Layout

- `log4j-issue-2523-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version (used only to resolve a release that is not in `~/.m2` yet)
- `log4j-issue-2523-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch
- `src/main/java/Repro.java`, `src/main/resources/log4j2-issue.xml` — the reporter's snippet as written in the issue (`ThreadContext.put("key", "value"); try { … } finally { ThreadContext.remove("key"); }`), run on a pooled thread with one log event in the `try`; the thread's `ThreadLocalMap` is then read by reflection
- `src/main/java/Minimal.java` — the minimal case: a `DefaultThreadContextMap` alone, `log4j-api` only
- `src/driver/java/Driver.java`, `Peek.java`, `src/webapp/java/WebApp.java` — the web-application case: `log4j-api`, `log4j-core` and the class that runs the snippet in a child `URLClassLoader`, a pooled thread that outlives the loader, then up to 30 `System.gc()` and a `WeakReference` check, with a control that must be collected (`none`) and one that must not (`pin-control`)
- `output/<label>/result.txt` — what each run printed
- `log4j-issue-2523-repro/target/head-jars-3851634013/` — the PR head jars (`log4j-api` and `log4j-core` 2.27.0-SNAPSHOT). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-api,log4j-core -am package -DskipTests -Dspotless.check.skip=true`, then copy the two jars from `log4j-api/target` and `log4j-core/target`.

## Commands

```
./run.sh 2.23.1
./run.sh 2.26.1
./run.sh head target/head-jars-3851634013 head-3851634013
```

Reflection needs `--add-opens java.base/java.lang=ALL-UNNAMED`; `run.sh` passes it.

## Results

| Case | 2.23.1 | 2.26.1 | PR head `3851634013` |
|---|---|---|---|
| Reporter's steps, default map | `CopyOnWriteSortedArrayThreadContextMap`; entry present, value `SortedArrayStringMap({})` | `DefaultThreadContextMap`; entry present, value `Object[1]{0}` | `DefaultThreadContextMap`; entry **absent** |
| Next task on the same thread calls `ThreadContext.isEmpty()` | `true`; value `SortedArrayStringMap({})` | `true`; value `Object[1]{0}` | `true`; entry present, value `null` |
| Log line written inside the `try` | `value\|work` | `value\|work` | `value\|work` |
| Reporter's steps, `DefaultThreadContextMap` asked for by name (`log4j2.threadContextMap`) | entry present, value `Collections$UnmodifiableMap({})` | as the default | as the default |
| Reporter's steps, `CopyOnWriteSortedArrayThreadContextMap` asked for by name | as the default | `ClassNotFoundException` logged, `NoOpThreadContextMap` used, log line `\|work` | the same as 2.26.1 |
| Minimal: `remove` of the last key | `Collections$UnmodifiableMap({})` | `Object[1]{0}` | absent |
| Minimal: two `put`s, `removeAll` | `Collections$UnmodifiableMap({})` | `Object[5]{0,null,null,null,null}` | absent |
| Minimal: `put`, `clear` | absent | absent | absent |
| Minimal: then `isEmpty()` | present, value `null` | present, value `null` | present, value `null` |
| Web application, controls | `none` collected 3 of 3; `pin-control` reachable 3 of 3 | the same | the same |
| Web application, reporter's steps, default map | **reachable after 30 GCs, 3 of 3**; the thread holds `SortedArrayStringMap({})`, a class loaded by the child loader | **collected 3 of 3**; no entry with a child-loaded key or value | collected 3 of 3 |
| Web application, `DefaultThreadContextMap` by name | not usable: "Unable to locate configured ThreadContextMap" from inside the child loader, the default map is used | collected 3 of 3 | collected 3 of 3 |
| Web application, `CopyOnWriteSortedArrayThreadContextMap` by name | reachable 3 of 3 (`SortedArrayStringMap({})`) | not usable: the class does not exist; the error is logged on the pool thread and the status logger's own `ParameterizedMessage$FormatBufferHolder` thread-local keeps the loader reachable | the same as 2.26.1 |

A "reachable" verdict is paired with the reflection line of the same run naming the strongly held, child-loaded value. A GC check alone would be inconclusive.

## Mechanism

- 2.23.1: with thread locals enabled the default map is `CopyOnWriteSortedArrayThreadContextMap`. Its `remove` stores a new, empty `SortedArrayStringMap` in the `ThreadLocal`. `SortedArrayStringMap` is a `log4j-api` class, so the thread keeps the class and its class loader: the web-application leak of the issue.
- 2.24.0 (#2330, #2690): the copy-on-write class is gone and `DefaultThreadContextMap` stores an `Object[]`: the entry count as an `Integer`, then keys and values. After the last `remove` the array is `{0}`. JDK types only, so nothing is pinned, but the `ThreadLocal` is still "not cleared", which is the issue's title.
- PR #4524: `remove` and `removeAll` call `ThreadLocal.remove()` when the result is empty. `ThreadLocal.get()` on a thread with no entry creates one with a `null` value, so the entry returns with the next read.
