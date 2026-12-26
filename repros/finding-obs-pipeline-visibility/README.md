# finding-obs-pipeline-visibility: can an operator see that Log4j is dropping events?

Status: not filed upstream. Measured 2026-12-02.

## What it checks

Log4j's public threat model says: "By default, Log4j should deliver log events to the appropriate resource even during a reconfiguration event or will log an error." The same list says of the discard options: "Using these options invalidates the reliability guarantees." So the losses below are not a defect: the run opts into `Discard`. What it shows is that the loss cannot be read. This run overloads an async logger and breaks an appender, then asks from outside the logging code, as a metrics agent would, how many events were lost.

- `queue-full-default`: `AsyncRoot`, ring buffer of 128, `File` appender flushing every event, 200000 INFO events from one thread, default queue-full policy.
- `queue-full-discard`: same, with the `Discard` policy and threshold INFO.
- `queue-full-discard-jmx-on`: same, with `-Dlog4j2.disableJmx=false`.
- `failing-appender`: synchronous logger, `Http` appender pointed at a closed port, 1000 events.

Routes tried: JMX MBeans under `org.apache.logging.log4j2:*`, Micrometer 1.18.0 `Log4j2Metrics`, a status listener at TRACE, and reflection into the private `asyncQueueFullPolicy` field.

## Commands

```
cd log4j-finding-obs-pipeline-visibility-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

Java 17.0.14, macOS arm64. `output/<version>/summary.txt` holds the lines the table is built from. The lost count varies between runs with timing; the visibility does not.

## Results

| Scenario | Version | Sent | Delivered | Lost | Micrometer `log4j2.events{level=info}` | Log4j MBeans | Lost count visible |
|---|---|---|---|---|---|---|---|
| queue-full-default | 2.26.1 | 200000 | 200000 | 0 | 200000 | 0 | n/a |
| queue-full-discard | 2.26.1 | 200000 | 32896 | 167104 | 200000 | 0 | one WARN "This message will only appear once"; the number only at TRACE, on shutdown |
| queue-full-discard-jmx-on | 2.26.1 | 200000 | 34706 | 165294 | 200000 | 6 (`RingBuffer`: `BufferSize`, `RemainingCapacity`; `Appenders`: `Layout`, `IgnoreExceptions`, `ErrorHandler`, `Name`, `Filter`) | same; no MBean attribute carries it; reflection returns 165294 |
| failing-appender | 2.26.1 | 1000 | 0 | 1000 | 1000 | 0 | 4 ERROR status lines, no counter |
| queue-full-default | 3.0.0-SNAPSHOT | 200000 | 200000 | 0 | 200000 | 0 | n/a |
| queue-full-discard | 3.0.0-SNAPSHOT | 200000 | 49292 | 150708 | 200000 | 0 | same as 2.26.1 |
| queue-full-discard-jmx-on | 3.0.0-SNAPSHOT | 200000 | 33151 | 166849 | 200000 | 0 (JMX is gone from 3.x) | same; the 2.x reflection path does not exist |
| failing-appender | 3.0.0-SNAPSHOT | 1000 | 0 | 1000 | 1000 | 0 | 4 ERROR status lines, no counter |

## Reading

- With the `Discard` policy Log4j drops four events in five here (162973 to 168328 of 200000 over three runs; none with `immediateFlush="false"` or a 262144-slot buffer) and tells the operator once, at WARN, with no number, and only if the status level was lowered: with the default level (`ERROR`) nothing is printed. The number exists (`DiscardingAsyncQueueFullPolicy.getDiscardCount`) and is printed at TRACE when the logger stops.
- Micrometer's binder counts events at a filter on the logger configuration. With `AsyncRoot`, `AsyncLogger` and the `Async` appender that is in front of the queue, so it reports 200000 logged while 32896 reached the file, and 1000 logged while none left the process. With the all-async context selector it sits behind the queue and reports the delivered count. Either way it has no discard number.
- On 2.x, JMX is off by default since 2.24 and, when on, shows the ring buffer's remaining capacity but no discard count and no appender error count. On 3.x there is no JMX at all.
- A user is not locked out: `log4j2.asyncQueueFullPolicy` accepts a class name on 2.x (and the policy is injectable on 3.x), so a subclass of `DiscardingAsyncQueueFullPolicy` can count for itself. What is missing is a shipped surface that a metrics binder can read. On 3.0.0-SNAPSHOT a DI post-processor of about 20 lines reads the live count (`VERIFY.md`).
- Logback's `AsyncAppenderBase` exposes queue size and elements in queue and no discarded count either, so this is a gap of the whole ecosystem, not a Log4j regression (qos-ch/logback pull request #905 for a dropped-events counter is open since 2025-01-09).

## The record

- `apache/logging-log4j2#1927` "Expose disruptor discard count in AsyncLoggerContext", pull request by adamthom-amzn, 2023-10-30: "the discard count is only published in a trace log when the logger is stopped". vy, 2023-11-16: the change touches code "a majority of the active maintainers don't have expertise on". Closed unmerged by ppkarwasz on 2024-08-16: "#2469 seems to have a larger consensus. The latter unfortunately is stack at the end of a long TODO list."
- `#2469` "Add service to attach metrics to Log4j Core", draft pull request by ppkarwasz against 2.x, open since 2024-04-12, changes requested by vy on 2024-04-14 (one entry point instead of `instrumentX()` methods; go through the plugin system), rgoers objects to wrapping components. adamthom-amzn there: "I was already reflectively pulling out AsyncQueueFullPolicies".
- `#2027` "Add support for defining internal metrics", by jvz, open, milestone 3.0.0-beta5 (moved there by ramanathan1504 on 2026-11-12; ppkarwasz had put it on `3.0.0`, now `3.x`, on 2023-12-04). ppkarwasz, 2024-04-23: "This should be fixed by #2469".
- `#1943` "Create metrics API proof of concept", by jvz, closed unmerged 2024-04-05.
- `spring-projects/spring-boot#40273`: wilkinsona, 2024-04-17, learned "that Log4j 3.0 won't have any JMX support at all".
- `micrometer-metrics/micrometer#5756` (rebind after `reconfigure`, fixed 2025-02-06) and `#5901` (programmatic `LoggerConfig`, fixed 2025-02-18) were bugs in the filter-based binder; `#6233` (exclude loggers) is an open feature request.
- dev list, "Monitoring discards from async logging", 13 mails, 2024-04-09 to 2024-04-12 (`lists.apache.org/thread/9t82p9d7wrj255bnhbzl850tf8kwnmmp`). Adam Thomas (Amazon): "By default, our users use async logging and use the Discard asyncQueueFullPolicy." Volkan, 2024-04-11: "This is time consuming hard work ... you can contract a maintainer". Piotr, 2024-04-10: metrics come after "a definitive Log4j Core 3.x version"; 2024-04-12: "adding metrics to Log4j is not covered by our clients. So we cannot afford to deliver it ourselves in our spare time".
- `#3880`, ppkarwasz, 2025-08-18, asked whether the queue-full warning is hidden at the default status level: "Unfortunately, yes!"
- `#4357` (open, P1) has to land before any discard counter can be trusted: on the `#4356` path events are lost with a discard count of 0 (`VERIFY.md`).
