# PR #4462: keep socket appenders when the host is not resolvable yet (#4309)

Written by hand, in the same layout as the other `repros/pr-*` folders. `oss run --pack` was not used because the scenario needs a DNS name that appears while the JVM is running. That is done with `-Djdk.net.hosts.file` (JDK 9+) and `-Djava.security.properties` setting `networkaddress.cache.ttl=0` / `networkaddress.cache.negative.ttl=0`. Java 8 has no `jdk.net.hosts.file`, so only Java 17 runs.

## Command

```sh
~/apache/log4j-fix-lab/repros/pr-4462/log4j-pr-4462-repro/run.sh
```

`pr-head` uses `~/apache/logging-log4j2/log4j-{api,core}/target/*-2.27.0-SNAPSHOT.jar`, built from PR head `e6b153bb77` with `./mvnw -o -pl log4j-core -am package -DskipTests`.

## What it does

1. The hosts file holds only `localhost`, so `collector.test` does not resolve.
2. Config: `<Socket protocol="TCP" host="collector.test" reconnectionDelayMillis="1000">`, `<Syslog protocol="UDP" host="collector.test">`, and `<Syslog protocol="UDP" host="localhost">` as a control.
3. It logs 5 events, then adds `127.0.0.1 collector.test` to the hosts file and logs 40 more at 100 ms intervals.
4. An in-process TCP server and UDP receiver count what arrives.

## Results (`output/run.txt`, 2026-11-30)

| | release 2.26.1 | PR head e6b153bb |
|---|---|---|
| `TCP` appender | MISSING (`field 'host' has invalid value`) | present |
| `UDP` appender | MISSING | present |
| TCP lines after DNS appears (of 40) | 0 | 30 (the first ~1 s goes before the first reconnect; `immediateFail=true` default) |
| UDP packets after DNS appears (of 40) | 0 | 40 |
| `UDP_LOCALHOST` `getContentFormat()` `address` | `127.0.0.1` | `localhost` (finding F2) |
| `TCP` `address` after reconnect | n/a | `collector.test` (finding F2: never updated) |
| first log call | 1 ms | 3 ms (no blocking with the default `immediateFail=true`) |

## Mechanism

- 2.26.1: `ValidHostValidator` calls `InetAddress.getByName`, so the builder fails and the appender is never created.
- PR head: the validator accepts a well-formed name. `TcpSocketManagerFactory` keeps a manager with no socket, and `Reconnector.reconnect` re-resolves the name every `reconnectionDelayMillis`. `DatagramOutputStream.flush` resolves the name on every send until the lookup succeeds.

The first run used `-Dsun.net.inetaddr.negative.ttl=0` and showed 0/0 on the PR head. The JDK security property `networkaddress.cache.negative.ttl=10` wins over that system property, so the run waited out the negative cache. That run is not counted.

## Follow-up run on head af8b0eba51 (2026-11-30)

Saved as `output/run-af8b0eba.txt`; the first-review run is kept as `output/run-e6b153bb.txt`.

| | release 2.26.1 | PR head af8b0eba |
|---|---|---|
| `TCP` / `UDP` appender | MISSING / MISSING | present / present |
| TCP lines after DNS appears (of 40) | 0 | 30 |
| UDP packets after DNS appears (of 40) | 0 | 40 |
| `UDP_LOCALHOST` `address` | `127.0.0.1` | `127.0.0.1` (fixed; was `localhost` at e6b153bb) |
| `TCP` `address` after reconnect | n/a | `collector.test` (expected: the host did not resolve when the manager was built, and the field is `final`) |
