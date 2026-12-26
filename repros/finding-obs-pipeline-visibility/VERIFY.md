# VERIFY: re-run of finding-obs-pipeline-visibility (2026-12-02, late evening)

Second run by a reviewer. Java 17.0.14, macOS arm64, 8 cores. Nothing in the repro was edited.
`output/<version>/` now holds this re-run; the first engineer's recorded output was copied to
`/tmp/work/obs-verify-pipeline-visibility/recorded/`
before running (scratchpad: not durable).

## What was run

```
cd log4j-finding-obs-pipeline-visibility-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

## What came out

| Scenario | 2.26.1 recorded | 2.26.1 re-run | 3.0.0-SNAPSHOT recorded | 3.0.0-SNAPSHOT re-run |
|---|---|---|---|---|
| queue-full-default, delivered / lost | 200000 / 0 | 200000 / 0 | 200000 / 0 | 200000 / 0 |
| queue-full-discard, delivered / lost | 32896 / 167104 | 37027 / 162973 | 49292 / 150708 | 31672 / 168328 |
| queue-full-discard-jmx-on, delivered / lost | 34706 / 165294 | 40744 / 159256 | 33151 / 166849 | 27082 / 172918 |
| Micrometer `log4j2.events{level=info}`, every async scenario | 200000 | 200000 | 200000 | 200000 |
| Log4j MBeans, JMX off / on | 0 / 6 | 0 / 6 | 0 / 0 | 0 / 0 |
| failing-appender, sent / ERROR status lines | 1000 / 4 | 1000 / 4 | 1000 / 4 | 1000 / 4 |

Held in the re-run: events are lost under `Discard`; Micrometer reports 200000; no MBean attribute
carries a discard count (`RemainingCapacity`, `BufferSize` only); the count is in one TRACE status
line written on shutdown and equals the lost count exactly; the failing `Http` appender loses 1000
of 1000 with 4 ERROR status lines (`DefaultErrorHandler`: first permit plus 3, then one per 5 minutes).

Did not hold as a comparison: the recorded table reads as if 3.x delivers more than 2.x
(49292 against 32896). In the re-run the order is reversed (31672 against 37027). The lost count is
timing noise and says nothing about the versions.

## Extra runs (scratchpad only, same probe or small variants of it, one or three runs each)

All of these used copies under the scratchpad folder above (`variants.sh`, `variantA/E/H/I/J.sh`, `out/`).

| Variant | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| Default ring buffer size (4096, read from the `BufferSize` MBean on 2.x) instead of 128, `Discard`, 3 runs: lost | 153523, 155002, 158980 | 160398, 149596, 160612 |
| Same, `immediateFlush="false"` on the `File` appender, 1 run: lost | 0 | 24937 |
| Ring buffer 262144 (`-Dlog4j2.enableThreadlocals=false`), 1 run: lost | 0 | not run |
| All-async context selector (`AsyncLoggerContextSelector`), ring 128, `Discard`: Micrometer count / delivered / lost | 10991 / 10991 / 189009 | 32105 / 32105 / 167895 |
| `Async` appender, bufferSize 128, `Discard`: Micrometer / delivered / lost | 200000 / 34349 / 165651 | 200000 / 37295 / 162705 |
| No status listener, no `status` attribute in the configuration (status level default ERROR): stderr lines about the discard, with 158791 / 166518 lost | 0 | 0 |
| No status listener, `status="WARN"`: stderr lines about the discard | 1 | 1 |
| Subclass of `DiscardingAsyncQueueFullPolicy` set by class name: live count through the public static getter / lost | 160194 / 160194 | 165702 / 165702 |
| Same subclass installed by a `log4j2.component.properties` on the class path, no `-D`: live count / lost | 163831 / 163831 | not run |
| Same, but the application sets `-Dlog4j2.asyncQueueFullPolicy=Discard`: subclass instances / lost | 0 / 175137 | not run |
| Stock `Discard` policy captured by a `ServiceLoader` `ConfigurableInstanceFactoryPostProcessor` that registers an `InstancePostProcessor`: live count before shutdown / lost | no such API | 167436 / 167436 |
| `Configuration.getComponent(Key.forClass(AsyncQueueFullPolicy.class))`: count | no such API | 0 (the binding is `@Factory`, a new instance each call) |
| 16 threads x 12500 WARN events, all-async selector, ring 128, Disruptor 4.0.0, `Discard` threshold INFO (WARN must be kept): lost / policy discard count / status lines about it | 175756 / 0 / 0 | 166557 / 0 / 0 |
| `Http` appender to a closed port with `ignoreExceptions="false"`, 1000 events: exceptions seen by the caller | 1000 | 1000 |
| Same appender as primary of a `Failover` appender with a `File` secondary: lines in the secondary | 1000 | 1000 |
| Same `InstancePostProcessor`, all-async context selector: live count / lost | no such API | 177075 / 177075 |
| Same `InstancePostProcessor`, `Async` appender: live count / lost | no such API | 166967 / 166967 |

# VERIFY 2: short re-run (2026-12-03, about 09:03 UTC)

Second independent check, of the investigation result of 2026-12-03 (`output/rerun-2026-12-03/`).
. Java 17.0.14 (JBR), macOS arm64, 8 GB.
One pass, 50000 events, each JVM under a 60 s alarm, output cut at 20000 bytes, offline build.
`log4j-core` 2.26.1 with `log4j-api` 2.26.1; `log4j-core` 3.0.0-SNAPSHOT (local install of 2026-12-02)
with `log4j-api` 2.26.1 and `log4j-async-logger` 3.0.0-SNAPSHOT; Disruptor 4.0.0; Micrometer 1.18.0.
The repro project, `README.md`, the text above and `output/<version>/` were not touched. The probe ran
from a scratch copy with the investigator's two scripts (`output/rerun-2026-12-03/rerun.sh`,
`rerun-nolistener.sh`) and one script of mine (`output/verify-2026-12-03/variant.sh`).
My summaries: `output/verify-2026-12-03/<version>/`.

## Same scenarios as the investigation

| Scenario (ring buffer 128, `File` appender flushing every event, `Discard`, threshold INFO) | 2.26.1 investigation | 2.26.1 mine | 3.0.0-SNAPSHOT investigation | 3.0.0-SNAPSHOT mine |
|---|---|---|---|---|
| No status listener, no `status` attribute: lost of 50000 / lines Log4j printed | 38634 / 0 | 39009 / 0 | 40130 / 0 | 32481 / 0 |
| No status listener, `status="WARN"`: lost / lines printed | 39132 / 1 | 38856 / 1 | 31767 / 1 | 38550 / 1 |
| TRACE listener, Micrometer bound: delivered / lost | 10685 / 39315 | 10507 / 39493 | 18424 / 31576 | 10277 / 39723 |
| Same run: Micrometer `log4j2.events{level=info}` | 50000 | 50000 | 50000 | 50000 |
| Same run: Log4j MBeans (JMX at its default) | 0 | 0 | 0 | 0 |
| Same run: reflection into the private field | 39315 | 39493 | no such method | no such method |
| Same run: number in the TRACE line at shutdown | 39315 | 39493 | 31576 | 39723 |
| Default (blocking) policy: delivered | 50000 | 50000 | 50000 | 50000 |
| `Http` appender to a closed port, 1000 events: ERROR status lines | 4 | 4 | 4 | 4 |

The single printed line is the same text in all four `status="WARN"` runs and carries no number:
"Async queue is full, discarding event with level INFO. This message will only appear once; future
events from INFO are silently discarded until queue capacity becomes available."

What holds: every statement about visibility. With `Discard`, nothing is printed at the default status
level, one line without a number at WARN, the number only in a TRACE line when the logger stops,
no MBean, and Micrometer counts all 50000.

What does not hold as a number: the lost count. On 2.26.1 the five discard runs of the two sittings
lie between 38634 and 39723. On 3.0.0-SNAPSHOT they lie between 31576 and 40130; my first run
differs from the investigation's by 7649 events. The count is timing. It says nothing about
2.x against 3.x and no single figure from it belongs in a document.

## Variants (mine, one run each, no status listener, no `status` attribute, `Discard`)

| Variant | 2.26.1 lost of 50000 | 3.0.0-SNAPSHOT lost of 50000 | Lines printed |
|---|---|---|---|
| Ring buffer 128, `immediateFlush="false"` | 2428 | 395 | 0 |
| Default ring buffer size, `immediateFlush="true"` | 33766 | 34174 | 0 |
| Default ring buffer size, `immediateFlush="false"` | 0 | 5117 | 0 |

Reading: the large loss comes from flushing every event, not from the small ring buffer. With a
buffered file appender and the default ring buffer, one thread in a tight loop lost nothing on 2.26.1
and 5117 on the snapshot in this one run (the record of 2026-12-02 above has 0 and 24937 for the
same variant). Whatever is lost is never printed.

## Not re-run

The all-async selector, the `Async` appender, the 3.x post-processor (167436 of 167436), the 2.x
subclass policy (160194 of 160194) and the #4356 path (175756 lost, count 0) are in the record of
2026-12-02 above and were not run again. Allocation per event and the cost of a hook were not
measured: the probe counts events and no hook exists on 2.x to measure.
