# Finding: virtual threads and structured concurrency, Log4j 3.x against 2.x

Status: not filed upstream. Measured 2026-12-02. Related upstream: #1401 (Recycler API), #1532, #2494 (scoped context, merged then reverted by `d01da4e7ef`).

## What it checks

- `VT`: starts 100,000 virtual threads; each puts one `ThreadContext` entry, logs one line to a file and then parks. Heap in use is read after four `System.gc()` calls, before and while the threads are alive.
- `Scoped` (JDK 25, preview): logs from a `StructuredTaskScope` fork, once with `ThreadContext` and once with a `ScopedValue` read through a `ContextDataProvider`.

## Commands

```bash
cd log4j-finding-3x-virtual-threads-repro
export JAVA25_HOME=/path/to/jdk-25      # optional; the structured concurrency part is skipped without it
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

JDK 21 is found with `/usr/libexec/java_home -v 21` or `JAVA21_HOME`. `THREADS=10000 ./run.sh ...` changes the count. Output: `output/<version>/result.txt`.

## Results (JDK 21.0.12, 100,000 threads, 2026-12-02)

| Run | Heap held | Per thread |
|---|---|---|
| 2.26.1, no logging | 179 MB | 1.9 KB |
| 2.26.1, default | 1,573–1,581 MB | 16.5 KB |
| 2.26.1, `-Dlog4j2.enableThreadlocals=false` | 1,451–1,452 MB | 15.2 KB |
| 3.0.0-SNAPSHOT, no logging | 138 MB | 1.4 KB |
| 3.0.0-SNAPSHOT, default | 1,845–1,897 MB | 19.3–19.9 KB |
| 3.0.0-SNAPSHOT, `-Dlog4j.recycler.factory=queue` | 506–511 MB | 5.3 KB |

Both lines keep about 15–20 KB per virtual thread that has logged once. 2.x has no setting that changes it. 3.x has one (the queue recycler), and it is not the default.

Structured concurrency on JDK 25.0.5, same on both lines: the fork logs an empty `req` with `ThreadContext`, and the parent's value with the `ScopedValue` provider. Neither line ships a `ScopedContext` class.
