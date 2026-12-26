# Issue #4538 — Cassandra `contactPoints` with a host that does not resolve yet fail the configuration

**reproduced on 2.26.1 and on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT)**, Java 8, 17 and 22
**real issue: yes — class `log4j-bug`** (`log4j-core`, `org.apache.logging.log4j.core.net.SocketAddress.Builder`; its one user is `log4j-cassandra` `CassandraAppender`)
**What "fail the configuration" is in a run:** the Cassandra appender is dropped; the rest of the configuration loads and the other appenders work. A later `reconfigure()` builds the appender once the name resolves.
**The fix the issue proposes, tried as a prototype:** it keeps the appender, but the appender never connects afterwards, not even after `reconfigure()`, because the failed DataStax `Cluster` is kept and reused. The fix needs the manager half too.
**Sibling found by the sweep and reproduced here:** a Kafka appender whose `bootstrap.servers` do not resolve throws out of `start()` and the whole configuration is lost (case 7).

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · Zulu 8u504, JBR 17.0.14, Temurin 22.0.2 · loopback only, no Cassandra node, no Docker, no DNS query leaves the JVM

https://github.com/apache/logging-log4j2/issues/4538

## Reporter's input

The issue has no configuration, no command and no output. It states the mechanism: "`SocketAddress.Builder`
declares `host` as an `InetAddress`. The `InetAddress` type converter (`TypeConverters.InetAddressConverter`)
calls `InetAddress.getByName` before `@ValidHost` runs, so a host name that is not in DNS yet turns into
`null` and the `SocketAddress` is rejected. Its only user is `CassandraAppender` `contactPoints`."

So the reproduction is a configuration built from that sentence, `src/configs/1-cassandra-late.xml`: a `File`
appender and a `Cassandra` appender with one `<SocketAddress host="late.cassandra.test" …/>`, both on the
root logger. The other files are the corners the issue does not mention, the control, and the `Socket`
appender for the before/after of #4462.

Written by hand in the standard layout. `oss run --pack ~/apache/log4j-fix-lab repro 4538` stops with
`scenario source not found: …/ExceptionScenario.java`.

## How a name is made to "not resolve yet" without touching the machine

Nothing on this Mac is changed: no `/etc/hosts`, no DNS settings, no sudo. Every lookup is answered inside
the JVM from `repro.NameTable`, which starts with `localhost` only. Half-way through a run the test adds
`late.cassandra.test`, `late.collector.test` and `late.kafka.test` as `127.0.0.1`. `never.cassandra.invalid`
(RFC 2606) is never added. The JDK address cache is off (`networkaddress.cache.ttl=0`,
`networkaddress.cache.negative.ttl=0` through `-Djava.security.properties`).

| Java | Path that answers the lookups |
|---|---|
| 8 (Zulu 8u504) | `sun.net.spi.nameservice.NameService` provider, `-Dsun.net.spi.nameservice.provider.1=dns,table` (`src/java8`). Java 8 has no `jdk.net.hosts.file`. |
| 17 (JBR 17.0.14) | `-Djdk.net.hosts.file=target/hosts-<version>`, rewritten by the test |
| 22 (Temurin 22.0.2) | `java.net.spi.InetAddressResolverProvider` (`src/java18`) |

The port of every contact point is a loopback port that was bound and closed again, so a connection attempt
is refused at once. Each JVM has three caps: `perl -e 'alarm 90'`, a 60 s halt thread, and a check that the
JVM exits within 8 s of `main` returning (a driver that keeps retrying must not hang the run).

## Commands

```sh
cd ~/apache/log4j-fix-lab/repros/issue-4538/log4j-issue-4538-repro
./run.sh 2.26.1                                                   # Java 17, cases 1-6 and the driver probe
JAR_DIR=$PWD/target/head-4a6005db8f ./run.sh 2.x-4a6005db8f
JAVA=8  CONFIGS="1-cassandra-late.xml 5-socket-late.xml" ./run.sh 2.26.1     # and JAVA=22, and with JAR_DIR
JAR_DIR=$PWD/target/proto-string-host ./run.sh prototype-string-host
EXTRA_CP=~/.m2/repository/org/apache/kafka/kafka-clients/3.9.2/kafka-clients-3.9.2.jar CONFIGS=7-kafka-late.xml ./run.sh 2.26.1
```

- `2.26.1`: `log4j-api`, `log4j-core`, `log4j-cassandra` 2.26.1 and what `log4j-cassandra` 2.26.1 pulls in
  (`cassandra-driver-core` 3.11.5, Netty 4.1.94), resolved by `mvn dependency:build-classpath` on `pom.xml`.
- `2.x-4a6005db8f`: the three jars built in the worktree `~/apache/log4j-wt/issue4538` at `4a6005db8f` with
  `./mvnw -o -pl log4j-cassandra -am package -DskipTests`, copied to `target/head-4a6005db8f/`, plus the
  module's own third-party class path (`deps.txt`, driver 3.11.5, Guava 33.7.1-jre). No SNAPSHOT jar from
  `~/.m2` is on the class path.
- `prototype-string-host`: the same build with the issue's proposed fix applied to the worktree
  (`target/proto-string-host/prototype.diff`: `SocketAddress.Builder.host` as a `String`,
  `InetSocketAddress.createUnresolved` when the name does not resolve, and `convertAndAddDefaultPorts`
  adjusted). The worktree was restored with `git checkout --` afterwards. It is a probe, not a patch.
- Every run on this machine went through `~/apache/log4j-wt/mvn1` (one build at a time).

## Results — Cassandra, Java 17 (`output/<version>/java17/`)

| Case | 2.26.1 | `2.x` `4a6005db8f` | prototype of the proposed fix |
|---|---|---|---|
| 1 `late.cassandra.test`, first load | `CASSANDRA` MISSING | `CASSANDRA` MISSING | present, `manager.isRunning=false` |
| 1, other appender in the same file | `FILE` works, 5 of 5 | `FILE` works, 5 of 5 | `FILE` works, 5 of 5 |
| 1, 3 s after the name exists, no reconfigure | still MISSING (`FILE` 25 of 25) | still MISSING | present, not running |
| 1, after `reconfigure()` | present; connects to `late.cassandra.test/127.0.0.1:<port>` (refused: closed port) | the same | present, **`IllegalStateException: Can't use this cluster instance because it encountered an error in its initialization`**; never connects |
| 2 `never.cassandra.invalid` | MISSING, before and after `reconfigure()` | the same | present, not running; same `IllegalStateException` after `reconfigure()` |
| 3 two contact points, `127.0.0.1` and `late.cassandra.test` | present with **one** contact point; the other is dropped with the same errors | the same | present with both |
| 4 control, `127.0.0.1` and a closed port | present, `Could not perform database startup operations: NoHostAvailableException … Cannot connect`; every write then throws an NPE (#4241) | present, same startup error; writes skipped with one WARN (#4246) | as `2.x` |
| 4, after `reconfigure()` | `Can't use this cluster instance …` | the same | the same |
| 6 `<SocketAddress port="…"/>`, no `host` | MISSING, `The hostname is invalid` | the same | the same |
| JVM exit | exit 0 in every case | exit 0 | exit 0 |

Status logger output of case 1, first load, on `2.x` `4a6005db8f` (identical on 2.26.1 but for the file name):

```
main WARN Error while converting string [late.cassandra.test] to type [class java.net.InetAddress]. Using default value [null].
java.net.UnknownHostException: Unable to resolve host late.cassandra.test in hosts file <repro>/target/hosts-2.x-4a6005db8f
main ERROR The hostname is invalid
main ERROR Could not create plugin of type class org.apache.logging.log4j.core.net.SocketAddress for element SocketAddress
org.apache.logging.log4j.core.config.ConfigurationException: Arguments given for element SocketAddress are invalid: field 'host' has invalid value 'null'
main ERROR Null object returned for SocketAddress in Cassandra.
main ERROR No Cassandra servers provided
main ERROR Could not create plugin of type class org.apache.logging.log4j.cassandra.CassandraAppender for element Cassandra
org.apache.logging.log4j.core.config.ConfigurationException: Arguments given for element Cassandra are invalid: field 'contactPoints' has invalid value '[Lorg.apache.logging.log4j.core.net.SocketAddress;@353d0772'
main ERROR Null object returned for Cassandra in Appenders.
main ERROR Unable to locate appender "CASSANDRA" for logger config "root"
```

## Results — the same file with a `Socket` appender (case 5), the before/after of #4462

| | 2.26.1 | `2.x` `4a6005db8f` |
|---|---|---|
| first load | `SOCKET` MISSING: `The hostname is invalid`, `field 'host' has invalid value 'late.collector.test'` | present: `WARN Host 'late.collector.test' cannot be resolved yet; it will be resolved when connecting` |
| lines at the loopback TCP listener, of the 20 events after the name exists | 0 | 16 (the first ones go before the 500 ms reconnect) |
| after `reconfigure()`, of 5 more | 5 | 5 (21 in total) |

So #4462 fixed the `Socket` appender (and `Syslog`, which extends it) and left Cassandra exactly as it was.

## Results — Java 8 and Java 22 (cases 1 and 5, both columns)

The same as Java 17 in every cell: `CASSANDRA` MISSING on both columns until `reconfigure()`; `SOCKET`
MISSING on 2.26.1 and present on `2.x` with 16 of 20 lines after the name exists. The only difference is the
text of the `UnknownHostException` (`late.cassandra.test: not in the repro name table`).
`output/<version>/java8/`, `output/<version>/java22/`.

## The DataStax driver alone (`driver.txt`, both columns identical, driver 3.11.5)

```
Cluster.build(): ok, nothing resolved or connected yet
connect() while the name does not exist: NoHostAvailableException: … late.cassandra.test/<unresolved>:<port> … Cannot connect   · TCP connections at the listener: 0
=== name table changed: late.cassandra.test -> 127.0.0.1 ===
connect() on the same Cluster after the name exists: IllegalStateException: Can't use this cluster instance because it encountered an error in its initialization   · TCP connections: 0
connect() on a new Cluster after the name exists: … Connection has been closed   · TCP connections: 1
addContactPoint(never.cassandra.invalid): IllegalArgumentException: Failed to add contact point: never.cassandra.invalid <- UnknownHostException
```

- The driver accepts `InetSocketAddress.createUnresolved(…)` and resolves it when it connects.
- A `Cluster` whose first `connect()` failed is dead; only a new `Cluster` connects.
- The driver's own `addContactPoint(String)` resolves at once and throws.

## Sibling: Kafka appender (case 7, `kafka-clients` 3.9.2, both columns identical)

`<Kafka>` with `bootstrap.servers=late.kafka.test:<port>` beside the same `File` appender:

```
LogManager.getContext THREW: KafkaException: Failed to construct kafka producer <- ConfigException: No resolvable bootstrap urls given in bootstrap.servers
=== after the first configuration (DefaultConfiguration) ===
  appender FILE: MISSING
  appender KAFKA: MISSING
  20 more events logged after the name exists: FILE lines total=0
=== after reconfigure() (XmlConfiguration) ===
  appender FILE: present · appender KAFKA: present
```

The exception leaves `KafkaAppender.start()`, the first `LogManager.getContext` call throws, and the context
runs on `DefaultConfiguration`: the `File` appender is gone too, and 25 events never reach it.

## Mechanism

- `SocketAddress.Builder.host` is typed `InetAddress` (`SocketAddress.java:76-77`). The attribute visitor
  converts the string with `TypeConverters.InetAddressConverter` (`TypeConverters.java:272`,
  `InetAddress.getByName`). On `UnknownHostException`, `TypeConverters.convert` logs the WARN and returns the
  default, `null`.
- `ValidHostValidator.isValid` gets `null` and rejects it (`ValidHostValidator.java:49-52`); the branch
  #4462 added (accept a well-formed name that does not resolve) only runs for a `String` value.
- `PluginElementVisitor` skips the null child (`:63`), so `contactPoints` is an empty array, or a shorter one
  when other contact points resolve. An empty array fails `@Required` (`CassandraAppender.java:69-70`) and
  the appender is not created.
- Nothing retries: the appender does not exist, so only a new configuration can create it.
- With the proposed fix alone: `CassandraManagerFactory.createManager` builds one `Cluster`
  (`CassandraManager.java:178-194`), `startupInternal` calls `cluster.connect` once (`:85`), and
  `AbstractManager.getManager` hands the same manager, by name, to the next configuration, so the dead
  `Cluster` is reused.

## Not run

- A write to a live Cassandra node. Not needed for a configuration-time failure; the module's
  `CassandraAppenderIT` starts an embedded `cassandra-all` 3.11.19 and was left alone on this 8 GB machine:
  `./mvnw -pl log4j-cassandra -am verify -Dit.test=org.apache.logging.log4j.cassandra.CassandraAppenderIT`.
- Cases 2, 3, 4, 6, the driver probe and case 7 on Java 8 and 22 (Java 17 only).
- A 3.x column: `log4j-cassandra` is not on `main`.
