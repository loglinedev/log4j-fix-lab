# PR #4518 — Truncate oversized UDP datagrams instead of dropping them

Issue #4517 · regression from #4336 (on `2.x` only) · head `e74ac772fe` · 2026-11-23

## Command

```bash
log4j-pr-4518-repro/run.sh            # release 2.26.1, 2.x base, PR head × JDK 8 and 17
probe/UdpProbe.java                   # JDK-only: macOS loopback receive limits
```

Written by hand, not with `oss run --pack`: three builds have to be compared side by side
(release jar, `2.x` jar with the `origin/2.x` `DatagramOutputStream` swapped in, PR-head jar
from the local checkout), and the pack's `--checkout` would have switched the clone while
the Maven verification was running.

App: `<Syslog protocol="UDP" format="RFC5424">` to a local receiver; logs one 80,000-char
event, then `small-after`.

## Results (`output/run.txt`)

| Build | JDK 8 | JDK 17 |
|---|---|---|
| release 2.26.1 | big event lost, `Message too long (sendto failed)`; small arrives | same, `SocketException: Message too long` |
| `2.x` base (#4336) | big event dropped, `WARN … 80082 bytes exceeds … will be dropped`; small arrives | same |
| PR head | **65,507 bytes received**, `WARN UDP datagram truncated from 80082 to 65507 bytes`; small arrives | same |

## macOS probe (`output/udp-probe-macos.txt`)

JDK 8 on macOS gives a new `DatagramSocket` `SO_RCVBUF = 65507`; a 65,507-byte datagram
then never arrives (receive timed out). With `setReceiveBufferSize(262144)` it arrives.
JDK 17/21 default to 786,896 and pass. This is why the PR's `DatagramOutputStreamTest`
fails on `macos-latest` (Java 8 tests), not a product bug: the sender is fine.

## Mechanism

`copy()` keeps `min(length, 65507 - size)` bytes and counts the rest; `flush()` always sends
and warns with the original length; the footer is appended last, so it is cut first.

## 2026-12-04 — rerun on the same head `e74ac772fe` (follow-up 1)

The head did not move. `run.sh` above reads its PR-head jars from the main checkout's `target/`,
which no longer holds this PR, so it was not rerun. The 2026-12-04 run uses jars kept in this
folder, `log4j-pr-4518-repro/target/head-e74ac772fe/` (built in the review worktree at
`e74ac772fe`: `./mvnw -pl log4j-core,log4j-layout-template-json -am package -DskipTests`), and the
thirteen cases of `../issue-4517/log4j-issue-4517-repro` (source, configs and the results table
are in `../issue-4517/README.md`).

```bash
cd ../issue-4517/log4j-issue-4517-repro
export OUT_DIR=$PWD/../../pr-4518/output/20261204
./run.sh head ../../pr-4518/log4j-pr-4518-repro/target/head-e74ac772fe pr-head-e74ac772fe-jdk17
JAVA_HOME=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home \
  ./run.sh head ../../pr-4518/log4j-pr-4518-repro/target/head-e74ac772fe pr-head-e74ac772fe-jdk8
./run.sh 2.26.1 release-2.26.1-jdk17
```

| Build | Result (`output/20261204/<label>/run.txt`, datagrams as `.bin` beside it) |
|---|---|
| PR head, JDK 17 | 8 oversized cases truncated to exactly 65,507 bytes, one `WARN` each; `small-after` arrives after each |
| PR head, JDK 8 (Zulu 1.8.0_504) | identical to JDK 17 line for line, apart from one byte in the size of the compressed GELF datagram |
| release 2.26.1, JDK 17 | the same 8 events lost (`Message too long`); `failover` case: the fallback file gets the full event |

New in this run, beyond the 2026-11-23 table: where the cut falls for UTF-8 (inside a character in
2 of 3 alignments), for RFC 5424 structured data (element not closed, can end on a lone `\`), for
GELF (plain JSON does not parse, GZIP does not inflate), for `JsonTemplateLayout` (valid by default
because the layout caps strings at 16,384; unparseable with the cap raised), that nothing is printed
at the default status level, and that the 2.26.1 exception which fed a `Failover` appender is gone.
Limit hit on this Mac: the IPv4 payload limit of 65,507 bytes (`net.inet.udp.maxdgram` is 9216 but
the JDK sets `SO_SNDBUF` to 65527). Linux not run.

