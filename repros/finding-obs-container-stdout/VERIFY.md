# VERIFY: finding-obs-container-stdout, independent re-run

Verification pass of 2026-12-02 23:49 to 2026-12-03 00:20 IST (parent ). Nothing in `README.md`, `run.sh`, `cfg/` or `src/` was changed. `output/<version>/` now holds this re-run; the results recorded by the first run (22:21 to 22:44) are copied under the session scratchpad, `obs-verify-container-stdout/recorded/`.

## Machine, as found

- Apple M2, 4 performance and 4 efficiency cores, 8 GB (3.1 GB in the compressor), on battery (40 % falling to 36 %), IntelliJ, Slack and a second agent session open, load average 2.2 to 3.7.
- `java -version`: JetBrains Runtime `17.0.14+1-b1367.22`, not a stock OpenJDK build.
- `2.27.0-SNAPSHOT` is a mixed local install, not the 2.x head `4a6005db8f`: `log4j-core` installed 2026-11-17 (6 `log4j-core` commits behind, none on the console path), `log4j-layout-template-json` installed 2026-09-03, `log4j-api` the Apache snapshot of 2026-11-30.
- The three columns do not run the same ECS template: the 2.27.0-SNAPSHOT jar has the `key.disallowed` filter of #4186, the 2.26.1 and 3.0.0-SNAPSHOT jars do not.

## 1. The three recorded runs, repeated

```
./run.sh 2.26.1 ; ./run.sh 2.27.0-SNAPSHOT ; ./run.sh 3.0.0-SNAPSHOT
```

About one minute each, one after the other, nothing else started. Events per millisecond, median (min..max) of 5 JVMs; every run put 256100000 bytes on the pipe.

| Configuration | 2.26.1 recorded | 2.26.1 re-run | 2.27.0-SNAPSHOT recorded | 2.27.0-SNAPSHOT re-run | 3.0.0-SNAPSHOT recorded | 3.0.0-SNAPSHOT re-run |
|---|---|---|---|---|---|---|
| defaults | 594 (551..624) | 592 (550..672) | 558 (542..564) | 606 (563..639) | 560 (539..584) | 571 (554..612) |
| `direct="true"` | 567 (560..594) | 595 (551..670) | 580 (550..644) | 601 (557..673) | 559 (559..579) | 587 (580..589) |
| `immediateFlush="false"` | 576 (549..600) | 570 (547..613) | 1235 (1184..1484) | **1030 (1006..1042)** | 942 (868..1064) | 933 (914..952) |
| `direct` and `immediateFlush="false"` | 615 (574..636) | 575 (542..664) | 1254 (1085..1407) | **1068 (1018..1233)** | 934 (887..975) | 877 (834..929) |
| `File` on `/dev/stdout`, buffered | 1063 (1034..1132) | 1043 (1034..1078) | 1056 (1021..1229) | 1081 (991..1085) | 901 (836..1053) | 971 (856..1048) |

Thirteen of fifteen medians are within 9 % of the recorded ones. The two buffered console cells on 2.27.0-SNAPSHOT are 17 % and 15 % lower: the recorded range 1184..1484 and the re-run range 1006..1042 do not overlap, for the same jars. In 28 further JVMs of that configuration (sections 2 and 3: RUNS=9, the alternating pairs, the warm-up check, the buffer check) the rate stayed between 935 and 1130. Min..max of five JVMs in one sitting is not an error bar.

Lines for one error event: 5 with Pattern Layout, 1 with JSON, on all three versions (reproduced).

## 2. `RUNS=9`, the unmodified script in a scratch copy

| Configuration | 2.27.0-SNAPSHOT | 3.0.0-SNAPSHOT |
|---|---|---|
| defaults | 580 (553..628) | 576 (543..612) |
| `direct="true"` | 582 (568..621) | 587 (561..613) |
| `immediateFlush="false"` | 1026 (935..1095) | 906 (815..967) |
| `direct` and `immediateFlush="false"` | 1016 (949..1103) | 911 (862..1048) |
| `File` on `/dev/stdout`, buffered | 1026 (941..1193) | 946 (873..1038) |

Per JVM, `immediateFlush="false"`: 2.27.0-SNAPSHOT 1095 935 1051 1039 1002 977 968 1026 1083; 3.0.0-SNAPSHOT 893 815 830 906 942 827 925 967 955. The ranges overlap (935..967).

Nine alternating pairs of the same configuration (2.27, then main, then 2.27 ...), same classes and flags:

- 2.27.0-SNAPSHOT 994 1017 1033 1041 1048 1053 1063 1089 1130, median 1048
- 3.0.0-SNAPSHOT 817 879 882 913 917 933 944 978 989, median 917
- 2.27 was faster in 9 of 9 pairs; the ranges miss each other by 5 events per millisecond.

`main` buffered against 2.27.0-SNAPSHOT buffered: 9.4 % slower (section 1), 11.7 % (RUNS=9), 12.5 % (alternating), 10.4 % with a ten times longer warm-up. Not 24 %. The 24 % comes from the recorded 1235, which did not reproduce. The JMH figure already in `finding-3x-throughput` for the same layout on a buffered `File` appender is 968 ± 101 against 881 ± 57, which is 9 %.

The factor from `immediateFlush="false"`: 1.70 and 1.77 on 2.27.0-SNAPSHOT (recorded 2.2), 1.63 and 1.57 on `main` (recorded 1.7).

## 3. Method checks

**Is `wc -c` the bottleneck?** No. The same 256100000 bytes written by a small Java program without Log4j, same pipe, same reader, 3 runs each:

| Writer | Lines per millisecond |
|---|---|
| one `write` per 197-byte line, `FileOutputStream(FileDescriptor.out)` | 1754, 1760, 1762 |
| one `write` per 197-byte line, `System.out` | 1592, 1696, 1711 |
| 8 KB chunks, `FileDescriptor.out` | 18125, 18560, 18674 |
| 8 KB chunks through `System.out` | 15764, 15912, 15987 |

The pipe and reader carry 3 times the unbuffered rows and 15 times the buffered ones.

**But the sink sets the size of the gain.** Standard output to `/dev/null`, nine alternating rounds:

| Configuration | 2.27.0-SNAPSHOT | 3.0.0-SNAPSHOT |
|---|---|---|
| defaults | 561 (537..578) | 502 (476..515) |
| `immediateFlush="false"` | 1379 (1296..1439) | 1120 (1017..1192) |

The default row is the same with or without the pipe. The buffered row loses a quarter through the pipe (1379 against 1026..1048). With `bufferSize="65536"` through the pipe, five alternating runs: 1341 (1245..1367) against 1031 (991..1109) for the default 8192. So the gain is 1.7 to 1.8 times with the default buffer through this pipe, 2.3 times with a 64 KB buffer, 2.5 times into `/dev/null`.

**Warm-up.** 3000000 instead of 300000 warm-up events, five alternating runs: 2.27 buffered 1043 → 1088, 2.27 defaults 571 → 605, `main` buffered 919 → 975. Every row is 4 to 6 % low with the short warm-up; the ratios do not move.

**One thread, 197-byte lines.** 2.27.0-SNAPSHOT, three runs each, defaults against `immediateFlush="false"`:

| Case | defaults | buffered | factor |
|---|---|---|---|
| 1 thread, 201-byte lines | 591 (576..598) | 1023 (1010..1101) | 1.7 |
| 1 thread, 1201-byte lines | 207 (207..208) | 251 (246..252) | 1.2 |
| 4 threads, 201-byte lines | 812 (788..832) | 2497 (2430..2515) | 3.1 |

**`direct="true"` on other sinks.** 2.27.0-SNAPSHOT, five runs each: standard output redirected to a file 313 (305..331) default against 322 (314..323) direct; to `/dev/null` 570 (565..580) against 584 (572..592). No difference on a pipe, a file or `/dev/null`.

## 4. The caveat, measured

```java
package probe;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Quiet {
    public static void main(String[] args) throws Exception {
        String mode = args[0];
        int lines = Integer.parseInt(args[1]);
        Logger logger = LogManager.getLogger("probe.Orders");
        ThreadContext.put("user", "alice");
        for (int i = 0; i < lines; i++) {
            logger.info("order {} for customer {}", "A-42", "alice");
        }
        System.err.println("WRITER logged " + lines + " line(s) at " + System.currentTimeMillis());
        if (mode.equals("println")) {
            System.out.println("PLAIN LINE FROM System.out.println");
        }
        Thread.sleep(2000);
        System.err.println("WRITER woke at " + System.currentTimeMillis() + ", ending with " + mode);
        if (mode.equals("halt")) {
            Runtime.getRuntime().halt(137);
        }
        LogManager.shutdown();
    }
}
```

Standard output piped into a Python reader that stamps each line on arrival and tries `json.loads` on it. Synchronous root logger, the repro's own `cfg/` files.

| Version, configuration | Ending | When the line reached the pipe |
|---|---|---|
| 2.26.1, `immediateFlush="false"` | shutdown | 0 ms after it was logged (attribute ignored) |
| 2.27.0-SNAPSHOT, defaults | shutdown | 0 ms |
| 2.27.0-SNAPSHOT, `immediateFlush="false"` | shutdown after 2 s | 2021 ms, at shutdown |
| 3.0.0-SNAPSHOT, `immediateFlush="false"` | shutdown after 2 s | 2020 ms, at shutdown |
| 2.27.0-SNAPSHOT and 3.0.0-SNAPSHOT, `immediateFlush="false"` | `SIGTERM` after 1 s | when the signal arrived (shutdown hook) |
| 2.27.0-SNAPSHOT and 3.0.0-SNAPSHOT, `immediateFlush="false"` | `SIGKILL` after 1 s, or `Runtime.halt` | never: 0 lines on the pipe |
| 2.27.0-SNAPSHOT, defaults | `Runtime.halt` | 0 ms, 1 line |

Second effect, not in the README: the buffer is written every 8192 bytes, not at line ends. 60 JSON lines (11.8 KB), then one `System.out.println` from the application:

| Version, configuration | Result on the pipe |
|---|---|
| 2.27.0-SNAPSHOT, defaults | 60 valid JSON lines, then the plain line |
| 2.27.0-SNAPSHOT, `immediateFlush="false"` | line 42 cut in two by the plain line: 2 of 61 lines are not JSON |
| 3.0.0-SNAPSHOT, `immediateFlush="false"` | the same |
| 2.27.0-SNAPSHOT, `direct` and `immediateFlush="false"` | the same |
| 2.27.0-SNAPSHOT, `immediateFlush="false"`, 30 lines | the plain line arrives first, the 30 log lines 2 s later |

## 5. Source and record

- `ConsoleAppender` on 2.x and `main`: `direct` writes to `new FileOutputStream(FileDescriptor.out)`, otherwise to `System.out`; the builder passes `!bufferedIo || isImmediateFlush()`; the manager name carries `bufferSize`, default `Constants.ENCODER_BYTE_BUFFER_SIZE` = 8192 (about 41 lines of 197 bytes).
- `rel/2.26.1` and `rel/2.25.6` (released 2026-11-30): `super(name, layout, filter, ignoreExceptions, true, properties, manager)`. The heads of `2.26.x` and `2.25.x` are the same. `git tag --contains d631e827ff` and `ed1c451fdb`: no tag.
- `AbstractOutputStreamAppender.directEncodeEvent`: `if (this.immediateFlush || event.isEndOfBatch()) manager.flush()`. `setEndOfBatch` is called only by `AsyncAppender`, `AsyncAppenderEventDispatcher`, `AsyncLoggerConfigDisruptor` and the ring buffer handler, on both branches.
- #4325 merged 2026-09-24 into 2.x, #4327 merged 2026-09-24 into `main`, #4341 merged 2026-10-06 into 2.x, #4342 merged 2026-10-06 into `main`; all by abhinav-phi. Milestones: #4341 and issue #4262 carry **2.26.2** (open, due 2026-10-09), #4325, #4327 and #4342 carry none; #4325 and #4341 are labelled `port-to-2.26.x` and the port has not been made.
- The manual says it in three places on 2.x, not one: `soa.adoc:100` "for the maximum efficiency" (2024-07-08, #2715), `manual/appenders.adoc:222` "This mode gives the best performance" and `:283` "might provide a performance comparable to a file appender" (both 2024-08-06). `main` has `manual/appenders.adoc:220` and no `soa.adoc`.
- LOG4J2-1395 (2016, status Reopened): the 5 times (Linux) and 10 times (Windows) for `direct` were JMH runs with standard output redirected to a file. A JMH fork replaces `System.out` with its own forwarding stream (`ForkedMain` calls `System.setOut`; checked in `jmh-core` 1.37, not in the 2016 version). Ralph Goers, 2016-07-02, with a stand-alone test: "I didn't notice any difference"; 2016-09-27: "the issue I found with this has never been resolved".
- Already measured once: branch `repro/issue-4262`, `repros/issue-4262/output/bench-2.26.1.txt` (2026-09-07), 2.26.1 into `/dev/null`: console 996145 events/s, with the flush switched off reflectively 2154528, `direct` 988206.

## Not done

Linux, a real container runtime, Logback, async loggers, a profile of why `main` is slower.
