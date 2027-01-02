# Issue #4026: `SslConfig` is null when a Syslog appender uses `protocol="SSL"` without an `<Ssl>` element

https://github.com/apache/logging-log4j2/issues/4026

Issue description: #4026 · last edited never

Module: `log4j-core`, `org.apache.logging.log4j.core.net.SslSocketManager.getSocketManager` called from `SocketAppender.createSocketManager` (the `Syslog` and `Socket` appenders).

Written by hand in the layout of the other folders: the pack's `repro` command has no TLS receiver.

## Reporter's input, unchanged

- `log4j-issue-4026-repro/src/main/resources/reporter-minimal-config.xml` is the issue's attachment `minimal config.xml`.
- `log4j-issue-4026-repro/src/main/resources/reporter-basic-TLS-test.txt` is the issue's attachment `basic TLS test.txt` (Kotlin, not compiled here).

The reporter's file has no `<Loggers>` element, so no logger references the `Syslog` appender. `reporter-with-root.xml` is the same file plus a `Root` logger with an `AppenderRef`, so that delivery can be counted.

Not taken from the issue, because the issue does not give it: the `TestSyslogContainer` class, the `test.crt` certificate, the JDK 21 vendor and build. The receiver here is a `javax.net.ssl.SSLServerSocket` in the same JVM with a self-signed certificate that `keytool` creates for each script run. The reporter's `balabit/syslog-ng:4.4.0` container was not used.

## Real configuration, settings (2026-12-29)

```bash
cd log4j-issue-4026-repro
~/apache/log4j-wt/mvn1 ./tls-reach.sh target/release-2.26.1 2.26.1 100 5
~/apache/log4j-wt/mvn1 ./tls-reach.sh target/release-2.25.3 2.25.3 100 5
```

`target/release-<version>/` holds the two release jars copied from `~/.m2/repository` (downloaded from Maven Central per `_remote.repositories`).

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-api-2.25.3.jar` | `e886682920fa0fb9d6eb6395dcb4de088443f8646c89c5e5846e168e327f406f` |
| `log4j-core-2.25.3.jar` | `362b7fcb65b73aa46cc4bc53abf4eb216f444a83b5d1a037cb6fdfff0ae9f0f9` |

Each run is its own JVM (`-Xmx256m`, OpenJDK 21.0.12.1, macOS). `src/main/java/TlsReach.java` starts the receiver, loads one XML configuration file through `log4j2.configurationFile`, logs 100 events through `Logger.info`, calls `LogManager.shutdown()` and counts the events the receiver read. The two `reporter-*` TLS settings and `reporter-tcp` follow the reporter's test: the context starts first, then the system properties are set and `Configurator.reconfigure()` is called. There is no sleep and no test hook. The receiver's accept loop has a one-second timeout so that it ends after the shutdown.

Five runs a cell. "loses" means the receiver read 0 of 100 events, the appender is not in the configuration, and the status output has `Cannot invoke "…SslConfiguration.getKeyStoreConfig()" because "sslConfig" is null`. "delivers" means 100 of 100 events and no status error from the appender. Outputs: `output/reach-<version>/result.txt` and one file per run.

| Setting | Appender | 2.26.1 | 2.25.3 (reporter's) |
|---|---|---|---|
| Reporter's file unchanged, `protocol=SSL` from a system property, `javax.net.ssl.trustStore` set, `Configurator.reconfigure()` (`reporter-unchanged`) | `Syslog` | 5 of 5: the `NullPointerException`, the appender is not created. Delivery is not countable: the file has no `<Loggers>` | 5 of 5 the same |
| Same file plus a `Root` logger (`reporter-with-root`) | `Syslog` | 5 of 5 lose | 5 of 5 lose |
| Same file plus a `Root` logger, `protocol=TCP`, plain receiver (`reporter-tcp`) | `Syslog` | 5 of 5 deliver | 5 of 5 deliver |
| `protocol="SSL"`, no `<Ssl>`, `javax.net.ssl.trustStore` set, plain start (`syslog-protocol-ssl-jvm-truststore`) | `Syslog` | 5 of 5 lose | 5 of 5 lose |
| `protocol="SSL"`, no `<Ssl>`, `log4j2.trustStoreLocation`, `log4j2.trustStorePassword`, `log4j2.trustStoreType` set (`syslog-protocol-ssl-log4j-properties`) | `Syslog` | 5 of 5 lose | 5 of 5 lose |
| `protocol="SSL"` and `<Ssl><TrustStore/></Ssl>` (`syslog-ssl-truststore`) | `Syslog` | 5 of 5 deliver | 5 of 5 deliver |
| `<Ssl><TrustStore/></Ssl>`, no `protocol` attribute (`syslog-ssl-truststore-no-protocol`) | `Syslog` | 5 of 5 deliver | 5 of 5 deliver |
| `protocol="SSL"` and an empty `<Ssl/>`, `javax.net.ssl.trustStore` set (`syslog-ssl-empty-jvm-truststore`) | `Syslog` | 5 of 5 deliver | 5 of 5 deliver |
| `protocol="SSL"`, no `<Ssl>`, `javax.net.ssl.trustStore` set (`socket-protocol-ssl-jvm-truststore`) | `Socket` | 5 of 5 lose | 5 of 5 lose |
| `protocol="SSL"`, no `<Ssl>`, `log4j2.trustStore*` set (`socket-protocol-ssl-log4j-properties`) | `Socket` | 5 of 5 lose | 5 of 5 lose |
| `protocol="SSL"` and `<Ssl><TrustStore/></Ssl>` (`socket-ssl-truststore`) | `Socket` | 5 of 5 deliver | 5 of 5 deliver |

In the `reporter-tcp` runs the one status error is `Unable to locate appender "LogToSyslog"` from the first start, before `logging.syslog.enabled` is set.

Not run: the manual's example with a `<KeyStore>` (the receiver asks for no client certificate), `verifyHostName="true"`, JSON, YAML and properties configuration files, JDK 17, Windows 11, a release older than 2.25.3. Which trust material the empty `<Ssl/>` run used was not checked.

## Workaround on released versions

A nested `<Ssl>` element with a `<TrustStore>` delivers 100 of 100 events in 5 of 5 runs on 2.26.1 and on 2.25.3, with and without the `protocol` attribute:

```xml
<Syslog name="LogToSyslog" appName="SSL BUG" format="RFC5424"
        host="${sys:logging.syslog.host}" newLine="true"
        port="${sys:logging.syslog.port}" protocol="SSL">
  <Ssl>
    <TrustStore location="${sys:repro.truststore}" password="changeit" type="PKCS12"/>
  </Ssl>
</Syslog>
```

## Mechanism

With no `<Ssl>` element the builder's `sslConfiguration` is `null`. `SocketAppender.createSocketManager` passes it to `SslSocketManager.getSocketManager`, which calls `createSslConfigurationId(sslConfig)` and `sslConfig.getProtocol()` without a null check (`SslSocketManager.java:227-228` on `origin/2.x`, `:150-151` on `origin/main`). The plugin builder reports the exception, the appender is `null`, and every event for it is dropped.
