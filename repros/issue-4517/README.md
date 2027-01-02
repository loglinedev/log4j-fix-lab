# Issue #4517 — Truncate oversized UDP datagrams instead of dropping them

**Reproduced on `2.x` at `140ff0af9c` (2.27.0-SNAPSHOT), the only line that has #4336: an oversized UDP event is dropped whole, with one status `WARN`.**
On the last release, 2.26.1, the event is lost as well, but in another way (`Message too long`, two status `ERROR`s): the drop the issue describes is not in any release.
**PR #4518 at head `e74ac772fe` fixes it:** the receiver gets the first 65,507 bytes.

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64) · JDK 17.0.14 · loopback only (`127.0.0.1`, ephemeral port)

## Reporter's input

The issue gives no configuration or program; it describes the mechanism in `DatagramOutputStream`
(`copy()` stops appending, `flush()` discards the buffer and logs a `WARN`) and names the case:
RFC 5424 syslog over UDP, an event written in several `write` calls, longer than 65,507 bytes.
`syslog-ascii` below is that case through the real appender: `<Syslog protocol="UDP" format="RFC5424">`
and one 80,000-character message (the encoder writes it in 8 KiB chunks).
Written by hand in the standard layout, not with `oss run --pack`: three builds are compared and
two of them are local jars.

## Command

```bash
cd log4j-issue-4517-repro
./run.sh 2.26.1                                   # release jars from ~/.m2
./run.sh head target/base 2.x-base-140ff0af9c     # 2.x at the PR's merge base (#4336, the bug)
./run.sh head target/head pr-head-e74ac772fe      # PR #4518 head
```

`run.sh <version>` compiles `src/main/java/UdpCase.java` with `javac` against the three jars
(`log4j-api`, `log4j-core`, `log4j-layout-template-json`, same version each) and runs one JVM per
case with `src/main/resources/cfg/<case>.xml`. `pom.xml` names the same three dependencies.
Each case logs one or more events and then `small-after`; the receiver saves every datagram to
`output/<label>/<case>-<n>.bin` and prints one line per datagram to `output/<label>/run.txt`.

The local jars are kept in the folder: `target/head/` (built from the PR head `e74ac772fe`) and
`target/base/` (same tree with `DatagramOutputStream.java` taken from `140ff0af9c`). To rebuild:
`./mvnw -pl log4j-core,log4j-layout-template-json -am package -DskipTests` in a checkout of the
PR head, then copy the three `target/*-2.27.0-SNAPSHOT.jar` files.

## Which limit the run hit

`sysctl -n net.inet.udp.maxdgram` is `9216` on this Mac (read, never changed). The JDK sets the
send buffer of a new `DatagramSocket` to `65527` itself (printed by every case), so 9,216 is not
the limit here: `syslog-mid` (20,085 bytes) arrives whole on every build. The limit hit is the
IPv4 UDP payload limit, 65,507 bytes. Linux was not run.

## Results

| Case | Encoded size | 2.26.1 | `2.x` base (#4336) | PR head |
|---|---:|---|---|---|
| `syslog-mid` | 20,085 | whole | whole | whole |
| `syslog-ascii` | 80,085 | lost, 2 `ERROR` | lost, `WARN … will be dropped` | 65,507 bytes, MSG keeps 65,440 chars, `WARN truncated from 80085 to 65507 bytes` |
| `syslog-utf8` (30,000 × `€`, with 0, 1, 2 ASCII characters in front) | 90,067 / 90,068 / 90,069 | lost | lost | 65,507 bytes each; invalid UTF-8 at the end in 2 of 3 (`…e2`, `…e2 82`), valid in 1 |
| `syslog-sd` (`StructuredDataMessage`, one value of 70,000 `"`) | 140,159 | lost | lost | 65,507 bytes; SD-ELEMENT not closed, last byte is the `\` of an escaped quote; `a_user` kept, `z_ip` and MSG gone |
| `syslog-sd-escape` (same, shifted one byte) | 140,118 | lost | lost | 65,507 bytes; ends after a full `\"`, still inside the PARAM-VALUE |
| `gelf-off` (`GelfLayout`, `compressionType="OFF"`) | 80,186 | lost | lost | 65,507 bytes, JSON does not parse (`premature end of input`) |
| `gelf-gzip` (default GZIP, 120,000 random characters) | 90,403 | lost | lost | 65,507 bytes, GZIP fails with `EOFException` after 87,052 inflated bytes |
| `gelf-gzip-compressible` (default GZIP, 80,000 × `x`) | 255 or 256 | whole, valid | whole, valid | whole, valid |
| `jtl-ecs` (`JsonTemplateLayout`, default `maxStringLength` 16,384) | 16,554 | whole, valid JSON | same | same |
| `jtl-ecs-maxlen` (`maxStringLength="1000"`) | 1,153 | whole, valid | same | same |
| `jtl-ecs-unbounded` (`maxStringLength="200000"`) | 80,194 | lost | lost | 65,507 bytes, JSON does not parse; the trailing `\n` is cut |
| `failover` (`Failover` over a UDP `Syslog` with `ignoreExceptions="false"`, fallback `File`) | 80,085 | UDP lost, **fallback file holds the full event (80,018 chars)** | UDP lost, fallback file empty | UDP 65,507 bytes, fallback file empty |
| `status-default` (no `status` attribute, no listener) | 80,085 | two `ERROR`s with stack trace on the console | nothing printed | nothing printed |

`small-after` arrives complete after every truncated or lost event, on every build.

## Mechanism

- 2.26.1: `DatagramOutputStream` buffers the whole event and `DatagramSocket.send` fails with
  `Message too long`; the manager throws `AppenderLoggingException`.
- `2.x` since #4336: `copy()` stops appending once a write does not fit, `flush()` discards the
  buffer and logs `WARN`. No exception.
- PR #4518: `copy()` keeps `min(length, 65507 - size)` bytes and counts the rest; `flush()` always
  sends and logs `WARN UDP datagram truncated from N to 65507 bytes`. No exception. The cut is at a
  byte offset: it knows nothing of characters, escapes, JSON or GZIP.
- The `WARN` is below the default status level (`ERROR`), so it is seen only with `status="WARN"`
  or lower, or a status listener.

## Real configuration, settings (2026-12-29)

Issue description: #4517 · last edited never

```bash
cd log4j-issue-4517-repro
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 5 2>&1 | head -c 20000
```

`reach.sh <released version> [runs]` compiles `src/main/java/ReachCase.java` against the three
release jars in `~/.m2/repository` and runs one JVM per run with `-Xmx256m` and one configuration
from `src/main/resources/cfg/reach/`. The program logs one large event (`BIG-START … BIG-END`) and
then `small-after` through the Log4j API, and prints what a receiver on `127.0.0.1` got. It also
registers a `StatusListener` at `WARN` to print the status messages. No sleep, no call into an
internal class. Output: `output/reach-2.26.1/run.txt`.

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-layout-template-json-2.26.1.jar` | `91783f86db7f17700e4c4b4c2a1ea14132485d4faee91a11ff62fb6320eb26f7` |

macOS (Darwin 27.0.0, arm64) · JDK 17.0.14 · loopback only. Five runs a cell, and the five runs
of every cell gave the same line.

No release carries the drop that #4517 describes: `MAX_DATAGRAM_LENGTH` is absent from
`rel/2.26.1`, `2.26.x`, `2.25.x` and `main`, and present only on `2.x` (read at `48da08cf3d`).
So the table below shows what a user of the last release gets for the same input.

| Setting (`cfg/reach/<name>.xml`), 80,000-character message unless noted | 2.26.1 | `2.x` with #4336 |
|---|---|---|
| `syslog-rfc5424`: `Syslog` `protocol="UDP"` `format="RFC5424"` (the case the issue names) | 5 of 5 lost, `small-after` arrives, 2 status `ERROR` | not run: no released jar, see below |
| `syslog-bsd`: `format="BSD"` | 5 of 5 lost, 2 `ERROR` | not run |
| `syslog-rfc5424-unbuffered`: `bufferedIo="false"` | 5 of 5 lost, 2 `ERROR` | not run |
| `syslog-rfc5424-buffer128k`: `bufferSize="131072"` | 5 of 5 lost, 2 `ERROR` | not run |
| `syslog-rfc5424-immediatefail-false`: `immediateFail="false"` | 5 of 5 lost, 2 `ERROR` | not run |
| `syslog-rfc5424-timeouts`: `connectTimeoutMillis="1000"` `readTimeoutMillis="1000"` | 5 of 5 lost, 3 `ERROR` (one is `Syslog contains an invalid element or attribute "readTimeoutMillis"`) | not run |
| `syslog-rfc5424-noflush`: `immediateFlush="false"` | 5 of 5 both events lost, no status message, `LoggerContext.stop()` throws `AppenderLoggingException` (`Message too long`) | not run |
| `syslog-rfc5424-throw`: `ignoreExceptions="false"` | 5 of 5 lost, the logging call throws `AppenderLoggingException` | not run |
| `socket-pattern`: `Socket` UDP, `PatternLayout` `%m%n` | 5 of 5 lost, 2 `ERROR` | not run |
| `socket-gelf-off`: `GelfLayout` `compressionType="OFF"` | 5 of 5 lost, 2 `ERROR` | not run |
| `socket-gelf-gzip`: `GelfLayout` default GZIP, 120,000 random characters | 5 of 5 lost, 2 `ERROR` | not run |
| `socket-jtl-unbounded`: `JsonTemplateLayout` `maxStringLength="200000"` | 5 of 5 lost, 2 `ERROR` | not run |
| `syslog-rfc5424-20k`: the first setting with a 20,000-character message | 5 of 5 whole (20,085 bytes) | not run |
| `socket-pattern-maxlen`: `PatternLayout` `%maxLen{%m}{60000}%n` | 5 of 5 arrive, 60,004 bytes, cut by the layout | not run |
| `socket-jtl-default`: `JsonTemplateLayout`, default `maxStringLength` | 5 of 5 arrive, 16,539 bytes, cut by the layout | not run |
| `failover`: `Failover` over the UDP `Syslog` with `ignoreExceptions="false"`, fallback `File` | 5 of 5 the fallback file holds the whole event (80,018 characters) and `small-after`. Nothing on UDP | not run |
| `syslog-rfc5424-tcp`: `protocol="TCP"` | 5 of 5 whole (stream of 80,163 characters with both events) | not run |
| `protocol="SSL"` | not run: needs a key store and trust store the issue does not give | not run |

`2.x` column: the jars built on 2026-12-04 from `140ff0af9c` are no longer in the folder
(`target/` is ignored), and no released artifact carries #4336. The one-run-a-cell results of
2026-12-04 are in the table under *Results* above (`output/2.x-base-140ff0af9c/`).

What avoids the loss on 2.26.1, each run five times: the `Failover` appender (whole event in the
fallback), `%maxLen` in a `PatternLayout`, the default `maxStringLength` of `JsonTemplateLayout`,
and `protocol="TCP"`. None of `bufferedIo`, `bufferSize`, `immediateFlush`, `immediateFail` or
`ignoreExceptions` on the UDP `Syslog` appender avoided it.
