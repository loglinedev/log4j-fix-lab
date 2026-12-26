# Idea sheet: log buffering for Log4j

One page for review. Prototype and numbers are in this folder; details are in [README.md](README.md).

## The idea in one line

Keep the DEBUG and INFO lines of each request in memory and write them only when the request fails.

## Why

| Point | Reference |
|---|---|
| .NET shipped it in .NET 9 (June 2025), global and per request | [.NET blog: Emit logs on demand with log buffering](https://devblogs.microsoft.com/dotnet/emit-logs-on-demand-with-log-buffering/), [reference page](https://learn.microsoft.com/dotnet/core/extensions/log-buffering) |
| Logback users asked for it in 2009 and 2011; both tickets are still open | [LOGBACK-216](https://jira.qos.ch/browse/LOGBACK-216) (2 votes), [LOGBACK-515](https://jira.qos.ch/browse/LOGBACK-515) (6 votes, 8 watchers) |
| The same question on the Logback user list in 2017 | [Delaying debug logs until an error occurs](https://mailman.qos.ch/pipermail/logback-user/2017-December/004949.html) |
| Log4j has such a buffer only inside the SMTP appender | [`SmtpManager`](https://github.com/apache/logging-log4j2/blob/2.x/log4j-core/src/main/java/org/apache/logging/log4j/core/net/SmtpManager.java) |
| No issue in apache/logging-log4j2 asks for it | searched 2026-12-04 |

## What was tried

A prototype appender, `RequestBuffer`, of about 130 lines. It wraps another appender, holds events below `WARN` per thread, writes them when a `WARN` or `ERROR` arrives, and drops them when the request ends.

```xml
<RequestBuffer name="B" flushLevel="WARN" capacity="256">
  <AppenderRef ref="F"/>
</RequestBuffer>
```

Test: 200,000 requests on 8 threads, 2 INFO and 8 DEBUG lines each, 1 request in 100 ends with an ERROR. Ranges over 7 JVM runs, JDK 21, laptop.

## Results

| Setup | MB written | Failed requests with full DEBUG trail | B/request on 2.26.1 | B/request on 3.0.0-SNAPSHOT |
|---|---|---|---|---|
| Everything at DEBUG | 137.5 | 2,000 of 2,000 | 1,009–1,053 | 1,328–1,358 |
| INFO only | 22.8 | 0 of 2,000 | 290–589 | 365–647 |
| Buffered | 1.4 | 2,000 of 2,000 | 1,407–2,125 | 1,741–2,253 |

| Other check | Result |
|---|---|
| Spring Boot 3.4.3 on Tomcat, 9-line servlet filter, 2.26.1 | 1.2 MB against 120.7 MB; 1,600 of 1,600 full trails; request rate ranges overlap |
| One virtual thread per request, 2.26.1 | 2,000 of 2,000; 8.0–8.4 KB per request against 16.3–17.1 KB for the other setups |
| Order and timestamps of held lines | 0 of 200 failed requests out of order |
| Behind `AsyncAppender` | Does not work: 486,052–488,283 lines written instead of 20,000, and 100–140 of 2,000 failed requests lost part of their trail |

## 2.x and 3.x

- No breaking change: it is a new appender, nothing changes unless it is configured.
- The 3.x version differs in three places (18 lines): plugin annotations from `log4j-plugins`, no `@PluginConfiguration`, and `MutableLogEvent.moveValuesFrom` in place of `initFrom`.
- The Spring Boot part was run on 2.26.1 only.

## Limits of the prototype

- One buffer per thread, so it does not work behind async loggers or `AsyncAppender`.
- A filter or the application has to mark the end of a request.
- It is not garbage-free.
- `MutableLogEvent` is in `core.impl`.

## Run it

```bash
git clone https://github.com/loglinedev/log4j-fix-lab.git
cd log4j-fix-lab/repros/finding-log-buffering/log4j-finding-log-buffering-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
boot/run.sh 2.26.1
```

| File | Link |
|---|---|
| Appender, 2.x | [RequestBufferAppender.java](https://github.com/loglinedev/log4j-fix-lab/blob/main/repros/finding-log-buffering/log4j-finding-log-buffering-repro/src/main/java/probe/RequestBufferAppender.java) |
| Appender, 3.x | [src-3x/probe/RequestBufferAppender.java](https://github.com/loglinedev/log4j-fix-lab/blob/main/repros/finding-log-buffering/log4j-finding-log-buffering-repro/src-3x/probe/RequestBufferAppender.java) |
| Test | [Main.java](https://github.com/loglinedev/log4j-fix-lab/blob/main/repros/finding-log-buffering/log4j-finding-log-buffering-repro/src/main/java/probe/Main.java) |
| Spring Boot app | [boot/](https://github.com/loglinedev/log4j-fix-lab/tree/main/repros/finding-log-buffering/log4j-finding-log-buffering-repro/boot) |
| Raw results | [output/](https://github.com/loglinedev/log4j-fix-lab/tree/main/repros/finding-log-buffering/output) |
| Full write-up | [README.md](https://github.com/loglinedev/log4j-fix-lab/blob/main/repros/finding-log-buffering/README.md) |

## Questions

1. Should the buffer sit in an appender, or earlier, before the hand-over to the async thread?
2. Should the end of a request come from a servlet filter, from the thread context, or from something else?
3. Is this one for 2.x and 3.x, or for 3.x only?
