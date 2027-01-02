# Issue #4309: Syslog/Socket `@ValidHost` discards the appender on a DNS miss at configuration load

**Verdict: reproduced on 2.26.1 through a configuration file and the real `Syslog` and `Socket` appenders.** With a host name that does not resolve when the configuration loads, the appender is never created, and 0 of 30 events reach the collector after the name is published, in 5 of 5 runs for every `Socket` and `Syslog` setting the manual documents.

Issue: https://github.com/apache/logging-log4j2/issues/4309 (closed 2026-11-30) · PR: https://github.com/apache/logging-log4j2/pull/4462 (merged 2026-11-30 as `8082022281`)
Issue description: #4309 · last edited: not read (the skill's call is a GraphQL POST, and this pass used GET calls only)
Run on 2026-12-29, macOS, `openjdk version "17.0.14" 2025-01-21`.
The first check of the fix, on the PR heads `e6b153bb` and `af8b0eba`, is in `../pr-4462/`.

Written by hand: `oss run --pack` was not used because the scenario needs a DNS name that appears while the JVM is running.

## The reporter's steps

From the issue, unchanged:

1. Log4j2 config with Syslog host = a DNS name that does not resolve, protocol=TCP, optional reconnectionDelayMillis=5000.
2. Start the JVM. Confirm the errors above; root logger has no SYSLOG.
3. Publish the DNS name (e.g. create the Kubernetes Service). Do not restart, do not change/touch the config file.
4. Keep logging.

The issue gives the version only as "Log4j2 2.x". It gives no configuration file, no JDK and no statement that this was seen in a production deployment.

## Layout

- `log4j-issue-4309-repro/src/main/java/ReachRepro.java`: the application. It starts a TCP, a TLS and a UDP collector on loopback, gets the `LoggerContext` from the configuration file, logs 5 events, publishes the name, logs 30 more events, shuts Log4j down and counts which events the collector received.
- `log4j-issue-4309-repro/src/main/resources/reach/*.xml`: one configuration per setting.
- `log4j-issue-4309-repro/src/main/resources/dns-cache.security`: `networkaddress.cache.ttl=0` and `networkaddress.cache.negative.ttl=0`.
- `log4j-issue-4309-repro/reach.sh`: `reach.sh <version> <cell label> <config name> [runs] [java -D flags]`. Every `javac` and `java` call goes through `~/apache/log4j-wt/mvn1` with `-Xmx256m`, and the output of each run is cut at 20000 bytes.
- `output/reach-<version>/<cell>/run-<n>.txt`: one file per run.

## Real configuration, settings (2026-12-29)

How the name appears: the JVM runs with `-Djdk.net.hosts.file=<file>`. The file holds only `localhost` at start, and the application adds `127.0.0.1 collector.test` after the fifth event. No Log4j class is called directly, no test hook is used, and nothing in Log4j is delayed. The application waits 100 ms between two events, so the 30 later events span about 3 seconds.

Jars, from `~/.m2/repository/org/apache/logging/log4j/`:

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |

The SHA-1 of both files equals the `.jar.sha1` on Maven Central.

Commands:

```bash
cd log4j-issue-4309-repro
bash -n reach.sh
./reach.sh 2.26.1 syslog-tcp-reporter syslog-tcp-reporter 5
./reach.sh 2.26.1 control-dns-early-syslog-tcp-reporter syslog-tcp-reporter 1 -Drepro.dns=early -Drepro.after=10
./reach.sh 2.26.1 monitorinterval-syslog-tcp-config-touched monitorinterval-syslog-tcp 5 -Drepro.touch=true
./reach.sh 2.26.1 syslog-tcp-reporter-reconfigure-call syslog-tcp-reporter 5 -Drepro.reconfigure=true
JDK_DNS_CACHE=1 ./reach.sh 2.26.1 routing-syslog-tcp-jdk-default-dns-cache routing-syslog-tcp 5 -Drepro.after=150
STACK_FILTER='^$' ./reach.sh 2.26.1 async-syslog-tcp-full-stack async-syslog-tcp 1
```

The other cells use the first form with the cell label equal to the configuration name.

Each cell is 5 runs. "after" is the number of the 30 events logged after the name was published that the collector received.

| Setting (`reach/<name>.xml`) | 2.26.1 | First release with the fix |
|---|---|---|
| `syslog-tcp-reporter`: `Syslog` `protocol="TCP"` `reconnectionDelayMillis="5000"` (the reporter's setting) | 5 of 5 runs lose: after 0 of 30, `Null object returned for Syslog`, `Unable to locate appender "SYSLOG"` | not run: no release contains `8082022281` (the newest 2.x on Maven Central is 2.26.1) |
| `syslog-tcp-default`: `Syslog` `protocol="TCP"`, no other attribute | 5 of 5 lose: 0 of 30 | not run: same reason |
| `syslog-tcp-rfc5424`: `format="RFC5424"` | 5 of 5 lose: 0 of 30 | not run: same reason |
| `syslog-tcp-immediatefail-false`: `immediateFail="false"` | 5 of 5 lose: 0 of 30 | not run: same reason |
| `syslog-tcp-ignoreexceptions-false`: `ignoreExceptions="false"` | 5 of 5 lose: 0 of 30, and the logging call throws nothing | not run: same reason |
| `syslog-udp`: `Syslog` `protocol="UDP"` | 5 of 5 lose: 0 of 30 | not run: same reason |
| `socket-tcp`: `Socket` `protocol="TCP"` with `PatternLayout` | 5 of 5 lose: 0 of 30 | not run: same reason |
| `socket-udp`: `Socket` `protocol="UDP"` | 5 of 5 lose: 0 of 30 | not run: same reason |
| `socket-ssl`: `Socket` `protocol="SSL"` with `Ssl` and `TrustStore` | 5 of 5 lose: 0 of 30 | not run: same reason |
| `async-syslog-tcp`: `Async` with an `AppenderRef` to the `Syslog` | 5 of 5 crash: `LogManager.getContext(false)` throws `ConfigurationException: No appenders are available for AsyncAppender ASYNC` from `AsyncAppender.start` (stack in `async-syslog-tcp-full-stack`) | not run: same reason |
| `failover-syslog-tcp-file`: `Failover` with the `Syslog` as `primary` and a `File` appender as failover | 5 of 5 lose: collector 0 of 30 and the failover file 0 of 30, `FailoverAppender FAILOVER did not start successfully` | not run: same reason |
| `monitorinterval-syslog-tcp`: `monitorInterval="1"`, file not touched | 5 of 5 lose: 0 of 30 | not run: same reason |
| `monitorinterval-syslog-tcp` with the configuration file's modification time set after the name is published | 5 of 5 partial: 25 of 30, the appender `SYSLOG` exists at the end | not run: same reason |
| `syslog-tcp-reporter` with `LoggerContext.reconfigure()` called after the name is published | 5 of 5 deliver: 30 of 30 | not run: same reason |
| `routing-syslog-tcp`: `Routing` with one default `Route` that holds the `Syslog` TCP definition | 5 of 5 deliver: 30 of 30 | not run: same reason |
| `routing-syslog-udp`: the same with `protocol="UDP"` | 5 of 5 deliver: 30 of 30 | not run: same reason |
| `routing-syslog-tcp` with the JDK default name cache (no `dns-cache.security`), 150 later events 100 ms apart | 5 of 5 partial: 63, 64, 64, 63 and 63 of 150 | not run: same reason |
| `ip-literal-syslog-tcp`: `host="127.0.0.1"` | 5 of 5 deliver: 30 of 30 | not run: same reason |

In every cell the 5 events logged before the name was published did not reach the collector.

Control, one run a configuration, the name in the hosts file from the start (`control-dns-early-*`): 10 of 10 for all 14 configurations with `host="collector.test"`.

Not run: the reporter's own version (the issue says only "Log4j2 2.x"), a real DNS server or a Kubernetes cluster, the `Routing` wrapper inside an `Async` appender, and the reconfigure and touched-file cells with the JDK default name cache.

The fix was run once on the PR heads on 2026-11-30, with a different application (`../pr-4462/`): TCP 30 of 40 and UDP 40 of 40 after the name appears.

## Workaround on 2.26.1

- `Routing` with a default `Route` that holds the appender definition: the `Routing` appender tries to build the `Syslog` appender on every event until it succeeds. Delivered 30 of 30 in 5 of 5 runs with the name cache switched off. With the JDK default name cache it delivered 63 or 64 of 150 events logged 100 ms apart. Which of the 150 were missed was not recorded. While the name does not resolve, every event writes `The hostname is invalid` and `Unable to create Appender of type Syslog` to the status logger.
- A call to `LoggerContext.reconfigure()` after the name is published: 30 of 30 in 5 of 5 runs.
- `monitorInterval="1"` and a new modification time on the configuration file after the name is published: 25 of 30 in 5 of 5 runs.
- An IP literal as `host`: 30 of 30 in 5 of 5 runs.

## Mechanism

On 2.26.1 `ValidHostValidator` calls `InetAddress.getByName` when the plugin is built. An `UnknownHostException` makes the builder fail, the configuration keeps no appender under that name, and nothing resolves the name again. `8082022281` makes the validator accept a well-formed name that does not resolve, and the socket managers resolve it when they connect or send.
