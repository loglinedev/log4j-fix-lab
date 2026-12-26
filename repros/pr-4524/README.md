# PR #4524 — fix: clear empty `DefaultThreadContextMap` `ThreadLocal` state (#2523)

**Verdict: the PR head `3851634013` does what it says for the default map** — after the last key is removed by `remove`, `removeAll` or `CloseableThreadContext.close()`, the pooled thread no longer holds the map's `ThreadLocal` entry (2.26.1 leaves an `Object[1]{0}`) — **until the thread next reads the map, which puts back an entry with a `null` value.** It costs one more 32 B `ThreadLocalMap.Entry` per put-then-remove cycle.
**It does not change any class-loader outcome**: the default map pins no class loader on 2.26.1 and none at the head. **The thread-context stack does, before and after the PR**: after `push` then `pop`, `trim(0)` or `CloseableThreadContext.push().close()` an empty `MutableThreadContextStack` stays in the thread and the child class loader is still reachable after 30 GCs in 3 of 3 JVMs. The same change applied to `DefaultThreadContextStack` (variant below) clears that.

PR: https://github.com/apache/logging-log4j2/pull/4524 · Issue: https://github.com/apache/logging-log4j2/issues/2523 (reporter's steps in `../issue-2523/`)
Run on 2026-12-04, macOS, Java 17.0.14, 8 GB. Review: the maintainer's private review notes.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4524` stopped with "scenario source not found: …/ExceptionScenario.java".

## Layout

- `log4j-pr-4524-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version; used only to resolve a release missing from `~/.m2`
- `log4j-pr-4524-repro/run.sh <version> [label]` · `run.sh head <jar dir> <label>` · `SCENARIOS="behave pool classloader classloader-webapp alloc"` picks scenarios, `FORKS=7` JVMs per allocation mode, `LOADER_RUNS=3` JVMs per class-loader mode, `ALLOC_MODES="…"` picks allocation modes
- `src/driver/java/Peek.java` — reads a thread's `ThreadLocalMap` by reflection (`Thread.threadLocals`, `Thread.inheritableThreadLocals`, the `table`, each entry's weak key and `value`); needs `--add-opens java.base/java.lang=ALL-UNNAMED`. No heap histogram is used.
- `src/driver/java/Driver.java` — class-loader check. Its class path has no Log4j. It starts a one-thread pool, creates a child `URLClassLoader` (parent: the platform loader) over `log4j-api`, `log4j-core` and `target/webapp-<label>`, runs `WebApp.run(mode)` on the pool thread, lists entries of that thread whose key or value class was loaded by the child, closes and drops the loader, then `System.gc()` up to 30 times, 100 ms apart, and reports whether a `WeakReference` to the loader was cleared. The pool thread stays alive throughout.
- `src/webapp/java/WebApp.java` — the "application": one static method, one mode per thread-context operation, plus two controls
- `src/main/java/Pool.java`, `src/main/resources/log4j2-pool.xml` — a 4-thread pool, 1000 requests per workload logged to a file through `%X{requestId}|%m%n`, then each idle pool thread reports its map and stack entries; then one operation per fresh thread
- `src/main/java/Behave.java` — everything an emptied map answers, inheritance into child threads, `CloseableThreadContext` restore
- `src/main/java/Alloc.java` — bytes allocated per request by the calling thread (`com.sun.management.ThreadMXBean.getThreadAllocatedBytes`), 100000 requests after 30000 of warm-up
- `variants/*.diff` — the source changes behind the variant jars, against the PR head
- `output/<label>/result.txt` — what each run printed
- `log4j-pr-4524-repro/target/` — jars, each directory holding `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT (the core jar is always the head build):
  - `head-jars-3851634013/` — the PR head
  - `base-jars-2x-140ff0af9c/` — the head with `DefaultThreadContextMap.java` taken from `origin/2.x` (the PR's merge base `140ff0af9c`)
  - `variant-stack-putall/` — the head plus `variants/stack-and-putall.diff`: `DefaultThreadContextStack` removes its entry when a copy is empty (`pop`, `remove`, `removeAll`, `retainAll`, `trim`), and `DefaultThreadContextMap.putAll` returns early on an empty map
  - `alt-stack-only/` — `origin/2.x` map (no PR) plus `variants/stack-remove-when-empty.diff`
  - `variant-stack-remove/` — the head plus the stack change only; built, not run (superseded by `variant-stack-putall/`)
  - To rebuild any of them: in a checkout of the PR head apply the diff, `./mvnw -pl log4j-api,log4j-core -am package -DskipTests -Dspotless.check.skip=true`, copy the two jars from `log4j-api/target` and `log4j-core/target`.

## Commands

```
./run.sh 2.26.1
./run.sh head target/head-jars-3851634013 head-3851634013
./run.sh head target/base-jars-2x-140ff0af9c base-2x-140ff0af9c
SCENARIOS="pool classloader alloc" ALLOC_MODES="put-remove put-log-remove closeable-log push-log-pop" ./run.sh head target/variant-stack-putall variant-stack-putall
SCENARIOS="classloader alloc" ALLOC_MODES="put-remove put-log-remove closeable-log push-log-pop" ./run.sh head target/alt-stack-only alt-stack-only
SCENARIOS=alloc ALLOC_MODES=push-log-pop ./run.sh head target/head-jars-3851634013 head-3851634013-push-pop
SCENARIOS=alloc ALLOC_MODES="put2-log-removeAll put-log-remove" ./run.sh <…> <label>-rerun        (2.26.1, base, head)
SCENARIOS=classloader-webapp ./run.sh <…> <label>-iswebapp                                       (2.26.1, head, variant-stack-putall)
```

Each was run through `~/apache/log4j-wt/mvn1` (one build or Java run at a time on this machine).

## Results

### What stays in an idle pool thread (reflection), default map

4 threads, 1000 requests per workload, read after the work while the pool is still alive. The same on the plain and the inheritable `ThreadLocal` (the inheritable entry is in `inheritableThreadLocals`).

| Workload, per request | 2.26.1 and base | head `3851634013` | head + stack and `putAll` change |
|---|---|---|---|
| `put`, log, `remove` in `finally` | map `Object[1]{0}` in 4 of 4 | map entry absent in 4 of 4 | absent |
| the same, then one more log event | map `Object[1]{0}` | map entry present, value `null` | present, value `null` |
| `try (CloseableThreadContext.put(..).push(..))` and a log event | map `Object[3]{0,null,null}`; stack `MutableThreadContextStack([])` | map absent; stack `MutableThreadContextStack([])` | map absent; stack absent |

Log file, every label: 4001 lines, 3000 request lines with the right `requestId`, 0 with a wrong one, 1000 lines written after the `remove`, 0 of them with a `requestId`.

One operation on a fresh thread (2.26.1 = base; "same" = same as 2.26.1):

| Operation | 2.26.1 | head | head + stack and `putAll` change |
|---|---|---|---|
| m01 `put`, `remove` (last key) | `Object[1]{0}` | absent | absent |
| m02 two `put`s, `removeAll` (both) | `Object[5]{0,null,null,null,null}` | absent | absent |
| m03 `put`, `clearMap` | absent | same | same |
| m04 `putAll(emptyMap)` on an unused thread | `Object[1]{0}` | same | absent |
| m05 `CloseableThreadContext.put`, `close` | `Object[3]{0,null,null}` | absent | absent |
| m06 `put`, `remove`, `isEmpty()` | `Object[1]{0}` | present, value `null` | present, value `null` |
| m07 `put`, `remove`, one log event | `Object[1]{0}` | present, value `null` | present, value `null` |
| m08 `put`, `remove`, `remove` again | `Object[1]{0}` | present, value `null` | present, value `null` |
| m09 `remove` on an unused thread · m10 `get` on an unused thread | present, value `null` | same | same |
| m11–m13 map not empty afterwards | `Object[3]{1,k,v}`, `Object[5]{1,k2,v2,null,null}`, `Object[3]{1,k,v}` | same | same |
| s01 `push`, `pop` · s03 `CloseableThreadContext.push`, `close` · s04 `push`, `trim(0)` · s05–s07 `remove`, `removeAll`, `retainAll` on the stack | stack `MutableThreadContextStack([])` | same | stack absent |
| s02 `push`, `clearStack` | stack absent | same | same |
| s08 `peek` on an unused thread | stack present, value `null` | same | same |

Garbage-free map (`-Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j2.enable.threadlocals=true`), every label: an empty `SortedArrayStringMap` stays after `remove`, `removeAll` and `clearMap`; that map is not touched by the PR.

### Class loader (3 JVMs per mode)

"collected" = the `WeakReference` was cleared after the first `System.gc()`; "reachable" = still set after 30. Controls on every label: `none` collected 3 of 3, `pin-control` (the application's own `ThreadLocal` holding its own class) reachable 3 of 3. A "reachable" result is backed by the reflection line of the same run that shows the strongly held, child-loaded value; a GC result with no such line would be inconclusive.

| Mode | 2.26.1 | base | head | head + stack and `putAll` change | stack change only |
|---|---|---|---|---|---|
| `map-untouched`, `map-put-only`, `map-put-remove`, `map-put-remove-read`, `map-put-removeAll`, `map-put-clear`, `map-putAll-empty`, `closeable-map` | collected 3 of 3 each | same | same | same | same |
| the five map modes with the inheritable `ThreadLocal` | collected 3 of 3 each (the weak key is the Log4j class `DefaultThreadContextMap$1`) | same | same | same | same |
| `stack-push-pop` | reachable 3 of 3, value `MutableThreadContextStack([])` | same | same | collected 3 of 3 | collected 3 of 3 |
| `stack-push-trim` | reachable 3 of 3 | same | same | collected 3 of 3 | collected 3 of 3 |
| `closeable-stack` | reachable 3 of 3 | same | same | collected 3 of 3 | collected 3 of 3 |
| `stack-push-clear`, `stack-peek-only` | collected 3 of 3 | same | same | same | same |

With `-Dlog4j2.isWebapp=true` (2.26.1, head, head + stack and `putAll` change): the same verdicts for `map-put-remove`, `map-put-removeAll`, `stack-push-pop`, `stack-push-trim`, `closeable-stack`, `stack-push-clear` and both controls.

### Allocation, B/request, lowest to highest fork

"without" = 2.26.1, base and the stack-only build; "with" = head and head + stack. Plain and inheritable pooled where both were run. No single-run figure is used.

| Mode | without the map change | with the map change |
|---|---|---|
| `put`, `remove` | 64.0–96.0 (56 forks; 96 in 18) | 102.1–128.0 (42 forks; 128 in 22) |
| `put`, log, `remove` | 120.0–176.0 (70 forks) | 152.0–208.0 (49 forks) |
| `put`, log, `remove`, log | 152.0–200.0 (14) | 182.4–232.0 (7) |
| `put`, log, `clearMap` | 127.4–176.0 (14) | 152.0–176.0 (7) |
| outer key stays; `put`, log, `remove` | 213.3–288.0 (14) | 265.4–288.0 (7) |
| two `put`s, log, `removeAll` | 424.0–576.0 (28; two outcomes about 128 B apart on the same 2.26.1 jar) | 512.1–576.0 (14) — no conclusion |
| `try (CloseableThreadContext.put)` and a log event | 635.2–826.8 (21) | 672.8–798.5 (14) — no difference visible |

| Mode | stack unchanged (head) | stack change |
|---|---|---|
| `push`, log, `pop` | 232.0–256.0 (7 forks) | 272.0–312.0 (14 forks) |

Elapsed time per `put`/`remove` pair over the same forks: 65–123 ns without, 149–196 ns with. Laptop figures; only the allocation is used in the review.

### Behaviour of an emptied map

`behave`, 2.26.1 against base against head, plain and inheritable: the outputs differ in one field, `getImmutableMapOrNull` after `put`/`remove` and after `put`/`put`/`removeAll`: "non-null, size 0" on 2.26.1 and base, `null` at the head. Everything else is the same line for line: `isEmpty`, `size`, `get`, `containsKey`, `getCopy`, `toMap`, `toString`, `hashCode`, `equals`, `forEach`, a `put` and a `putAll` afterwards, a child thread started after the parent was emptied (empty), after the parent put again (plain: empty; inheritable: the new value), a child removing its inherited key (parent unchanged), `CloseableThreadContext` restoring an empty and a non-empty outer state, `ThreadContext.getThreadContextMap()` (`null` with the default map).

Seen on every label and not caused by the PR: two `DefaultThreadContextMap` instances holding the same `{k=v}` are not `equals` (same `hashCode`).

## Mechanism

`DefaultThreadContextMap` keeps an `Object[]` in a `ThreadLocal`: element 0 is the entry count, then keys and values. On 2.26.1 `remove` and `removeAll` always `set` the result, so the last removal stores the array of an empty map: `Integer` 0 and nulls, JDK types only, which is why no class loader is pinned. The head calls `ThreadLocal.remove()` instead when the result is empty. `ThreadLocal.get()` on a thread without an entry creates one with a `null` value (`setInitialValue`), so the next read restores an entry, and the next `put` on an emptied thread allocates a new `ThreadLocalMap.Entry`: the 32 B per cycle.

`DefaultThreadContextStack` keeps a frozen `MutableThreadContextStack` in a static `ThreadLocal` and `set`s a copy after `pop`, `remove`, `removeAll`, `retainAll` and `trim`, also when the copy is empty. That value is a `log4j-api` class, so the thread keeps the class, its class loader and everything the loader loaded.
