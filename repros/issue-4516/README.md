# Issue #4516 — Log4j 1 XML configuration creates appenders that no logger references

**reproduced on 2.26.1 and on `origin/2.x` `4a6005db8f` (2.27.0-SNAPSHOT)**
**real issue: yes — class `log4j-bug`** (`log4j-1.2-api`, `org.apache.log4j.xml.XmlConfiguration`)
**PR #4537 at head `52b3824d11` fixes it:** unreferenced appenders are not created, and an appender referenced only from an `AsyncAppender` or `RewriteAppender` is still created and still receives the event.

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · loopback only

https://github.com/apache/logging-log4j2/issues/4516

## Reporter's input

The issue has no configuration file and no command. It states the behaviour ("creates every top-level
`<appender>` element, whether or not a logger references it"), three consequences (a `FileAppender` creates its
file and a `SocketAppender` opens its connection; an unreferenced appender with an unloadable class logs
errors; an `<appender>` without `name` is registered under `""`) and the reference behaviour (Log4j 1
`DOMConfigurator` and the bridge's `PropertiesConfiguration` create by reference only).

So the reproduction is a configuration built from those sentences, `src/configs/1-unreferenced.xml`, and
the same content in properties format, `src/configs/1-unreferenced.properties`. The other files are the
minimal cases for the corners the issue does not mention.

Written by hand in the standard layout. `oss run --pack ~/apache/log4j-fix-lab repro 4516` stops with
`scenario source not found: …/ExceptionScenario.java`.

## What runs

`src/main/java/repro/Repro.java` uses the Log4j 1 API only (`org.apache.log4j.Logger`) and is compiled once
against `log4j:log4j:1.2.17`. The same classes then run in separate JVMs:

- `1.2.17`: real Log4j 1.2.17 from Maven Central, nothing of Log4j 2 on the classpath
- `2.26.1`: `log4j-api`, `log4j-core`, `log4j-1.2-api` 2.26.1, `-Dlog4j1.compatibility=true`
- `2.x-4a6005db8f`: the three jars built in the worktree at `origin/2.x`
- `pr4537-52b3824d11`: the same build with the diff of PR #4537 applied

`Repro` opens a listening socket on the loopback address, copies the configuration to a work directory with
the directory and the port filled in, points `log4j.configuration` at it, logs one INFO event and prints what
exists afterwards: the files in the work directory, the connections accepted, the instances of
`repro.CountingAppender` (a Log4j 1 `AppenderSkeleton` that records its own construction), and the appender
names in the Log4j 2 `Configuration`.

```bash
cd ~/apache/log4j-fix-lab/repros/issue-4516/log4j-issue-4516-repro
~/apache/log4j-wt/mvn1 ./run.sh 1.2.17
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
JAR_DIR=target/jars/2.x-4a6005db8f      ~/apache/log4j-wt/mvn1 ./run.sh 2.x-4a6005db8f
JAR_DIR=target/jars/pr4537-52b3824d11   ~/apache/log4j-wt/mvn1 ./run.sh pr4537-52b3824d11
FACTORY=1 CONFIGS=1-unreferenced.properties ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
```

`JAR_DIR` must hold exactly the three jars. They were copied from `log4j-api/target`, `log4j-core/target` and
`log4j-1.2-api/target` of the worktree after
`./mvnw -t <scratch toolchains> -pl log4j-1.2-api -am package -DskipTests`; nothing was installed into `~/.m2`.
Every JVM has a 60 s cap, output is cut at 20 kB.

## Results

Outputs: `output/<column>/<config>.txt`.

### `1-unreferenced.xml`: the issue's case

Root references `FILE_USED`. Not referenced: `FILE_UNUSED`, `ROLLING_UNUSED`, `SOCKET_UNUSED` (with a layout),
`CUSTOM_UNUSED` (`repro.CountingAppender`), `MISSING_CLASS_UNUSED` (a class that does not exist).

| | Log4j 1.2.17 | 2.26.1 | `2.x` `4a6005db8f` | PR #4537 |
|---|---|---|---|---|
| `unused-file.log` created | no | yes | yes | no |
| `unused-rolling.log` created | no | yes | yes | no |
| loopback connections | 0 | 1 | 1 | 0 |
| `CountingAppender` instances | 0 | 1 | 1 | 0 |
| error for the missing class | none | `ClassNotFoundException`, then NPE `Could not parse` | `ClassNotFoundException` | none |
| the event in `used-file.log` | yes | **no, 0 bytes** | yes | yes |
| appenders in the `Configuration` | n/a | 5 | 5 | `FILE_USED` |

On 2.26.1 the unreferenced missing class discards the configuration (the NPE that #4172 fixed, not yet in a
release), so the application's event is lost.

### `1-unreferenced.properties`: same content, properties format

| | Log4j 1.2.17 | 2.26.1 | `2.x` | PR #4537 |
|---|---|---|---|---|
| unused files, connections, instances | none | none | none | none |
| appenders in the `Configuration` | n/a | `FILE_USED` | `FILE_USED` | `FILE_USED` |

The properties bridge already matches Log4j 1. The XML bridge is the one that differs.

### `7-unreferenced-socket-no-layout.xml`: the same, with a `SocketAppender` as Log4j 1 users write it

A Log4j 1 `SocketAppender` has no layout. Root references `FILE_USED` only.

| | Log4j 1.2.17 | 2.26.1 | `2.x` | PR #4537 |
|---|---|---|---|---|
| status output | none | `No layout provided for SocketAppender`, `Could not parse`, NPE | the same | none |
| the event in `used-file.log` | yes | **no, 0 bytes** | **no, 0 bytes** | yes |

On `2.x` the NPE is `AppenderWrapper.getName()` called from `XmlConfiguration.parse`; the `appender == null`
guard of #4172 does not catch it because the wrapper is not null, its delegate is. The root logger is parsed
after the appenders, so it ends up with no appender. An appender nobody references takes the whole
configuration down.

### `2-async-rewrite-only.xml`, `3-target-before-wrapper.xml`: referenced only by another appender

Root references `ASYNC` and `REWRITE`; `FILE_VIA_ASYNC`, `CUSTOM_VIA_ASYNC` and `FILE_VIA_REWRITE` are
referenced only from those two. In file 2 the wrappers come first, in file 3 the targets come first.

| | Log4j 1.2.17 | 2.26.1 | `2.x` | PR #4537 |
|---|---|---|---|---|
| file 2: event in `via-async.log` and `via-rewrite.log` | yes | yes | yes | yes |
| file 2: `CUSTOM_VIA_ASYNC` instances | 1 | **2** (one gets no event) | **2** | 1 |
| file 2: unreferenced `CUSTOM_UNUSED` created | no | yes | yes | no |
| file 3: event delivered, instances | yes, 1 | yes, 1 | yes, 1 | yes, 1 |

With the PR the appenders referenced only by `AsyncAppender` and `RewriteAppender` are still created,
registered and reached by the event. The second instance on `2.x` comes from `findAppenderByName` creating the
target for the wrapper without registering it, and the top-level `<appender>` branch creating it again.

`2-async-only.properties` (the bridge's `appender-ref` property): event delivered and `FILE_UNUSED` not
created on 2.26.1, `2.x` and the PR. Log4j 1.2.17 has no such property (`No such property [appender-ref]`).

### `6-logger-before-appender.xml`: `<root>` before the `<appender>` it names

| | Log4j 1.2.17 | 2.26.1 | `2.x` | PR #4537 |
|---|---|---|---|---|
| result | DTD warning, event delivered | NPE `appender`, configuration discarded | the same | event delivered |

### `5-unnamed.xml`: `<appender>` without `name`

| | Log4j 1.2.17 | 2.26.1 | `2.x` | PR #4537 |
|---|---|---|---|---|
| result | NPE in `DOMConfigurator.findAppenderByName`, whole file rejected | created, registered as `0x…` (hash) | the same | not created, event delivered |

The issue says the unnamed appender is registered under `""`. In the `Configuration` the key is the hash name
`AppenderAdapter` gives an empty name (`0x71c8becc` in one run); the Log4j 1 appender's own name is `""`.
Log4j 1 does not ignore the element, it fails on it.

### `4-errorhandler-backup.xml`: appender referenced only from an `<errorHandler>`

| | Log4j 1.2.17 | 2.26.1 | `2.x` | PR #4537 |
|---|---|---|---|---|
| `BACKUP` instances | 1 | 1 | 1 | **0** |

`XmlConfiguration.parseErrorHandler` reads only `<param>` children, so the bridge never attached the backup
appender; before the PR it existed only because every `<appender>` was created. After the PR it is gone. Log4j 1
creates it and hands it to the `FallbackErrorHandler`.

### Other things the runs showed (not this issue)

- `9-referenced-socket-no-layout.xml`: a *referenced* layout-less `SocketAppender` works in Log4j 1.2.17 (one
  connection) and aborts the parse in every bridge column (`No layout provided for SocketAppender`). On 2.26.1
  and `2.x` the event is lost; with the PR the appenders referenced before it survive.
- `8-rewrite-no-policy.xml`: a `RewriteAppender` without `<rewritePolicy>` passes events through in Log4j 1.2.17
  and throws an NPE per event in every bridge column (`RewritePolicyAdapter.rewrite`, `this.policy` is null);
  `via-rewrite.log` stays empty.
- `output/*-Log4j1ConfigurationFactory/`: with
  `-Dlog4j.configurationFactory=org.apache.log4j.config.Log4j1ConfigurationFactory`, the properties file
  creates `unused-file.log` and `unused-rolling.log` in all three bridge columns. `Log4j1ConfigurationParser`
  builds every `log4j.appender.*`; PR #4537 does not touch it.

## Mechanism

`XmlConfiguration.parse` has a `case APPENDER_TAG` that calls `parseAppender` and `addAppender` for every
top-level `<appender>` (`XmlConfiguration.java:799-817` on `4a6005db8f`). The by-reference path,
`findAppenderByName` (`:341-371`), creates the appender too but only puts it in `appenderMap`, never in the
`Configuration`. So today the eager branch is what registers appenders, and a reference that is resolved
before the eager branch reaches the element gives a second instance (wrapper before target) or a `null` from
`getAppender(refName)` (logger before appender).

PR #4537 registers in `findAppenderByName` and empties the `case APPENDER_TAG`. Full `log4j-1.2-api` suite with
the PR applied: `Tests run: 349, Failures: 0, Errors: 0, Skipped: 0`.

## Not run

Nothing was left out. No container was needed.

## Real configuration, settings (2026-12-29)

Issue description: #4516 · last edited never

`log4j-issue-4516-repro/reach.sh <version> [runs] [events]` runs `src/main/java/repro/ReachApp.java`: an application that uses the
Log4j 1 API only, logs 100 numbered INFO events through `org.apache.log4j.Logger` and calls `LogManager.shutdown()`. No
sleep, no test hook, no call into a Log4j 2 class. After the JVM exits the script counts the events in `used.log`, the
file of the one appender the root logger references, and checks whether `unused.log` exists. Each run is its own JVM with
`-Xmx256m`, a 60 s cap and console output cut at 20 kB.

```bash
cd log4j-issue-4516-repro
SETTINGS="xml-property" ~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 1
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 5
~/apache/log4j-wt/mvn1 ./reach.sh 1.2.17 5
```

Jars, downloaded from Maven Central into `target/reach-lib` and checked against the `.sha1` Maven Central serves
(`output/reach-<version>/jars.txt`), JBR 17.0.14:

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-1.2-api-2.26.1.jar` | `6f063c9c533788cb548d88ddb4bc7c59fbdb830182fc23d19e8d16ed0d8e2986` |
| `log4j-1.2.17.jar` (reference column) | `1d31696445697720527091754369082a6651bd49781b6005deb94e56753406f9` |

The issue gives no configuration file, no property and no version. The settings are the ones the manual documents for
Log4j 1 configuration files (`properties-log4j-12-api.adoc`: `log4j.configuration`, `log4j1.compatibility` with the
classpath scan, and `DOMConfigurator` / `PropertyConfigurator` in code), each in both formats:

| Setting | How the file is loaded |
|---|---|
| `xml-property` | `-Dlog4j.configuration=file:<work>/conf/app-log4j.xml` |
| `xml-classpath` | `-Dlog4j1.compatibility=true`, `log4j.xml` on the classpath |
| `xml-domconfigurator` | `-Dlog4j1.compatibility=true`, `DOMConfigurator.configure(<file>)` before the first logger |
| `properties-property` | `-Dlog4j.configuration=file:<work>/conf/app-log4j.properties` |
| `properties-classpath` | `-Dlog4j1.compatibility=true`, `log4j.properties` on the classpath |
| `properties-propertyconfigurator` | `-Dlog4j1.compatibility=true`, `PropertyConfigurator.configure(<file>)` before the first logger |

The files are in `src/configs-reach/`. Every file has `FILE_USED` referenced by the root logger. The cases add one
appender that nothing references: cases 1 to 3 are the three consequences the issue lists, case 4 is the layout-less
`SocketAppender` from the runs of 2026-12-04, case 0 has no unreferenced appender.

Events delivered to `used.log`, of 100, five runs a cell. Every run of a cell gave the same number
(`output/reach-<version>/summary.txt`, 135 lines each).

| Case | Setting | 2.26.1 | Log4j 1.2.17 |
|---|---|---|---|
| 0 no unreferenced appender | `xml-property`, `xml-classpath`, `xml-domconfigurator` | 100, 5 of 5 each | 100, 5 of 5 each |
| 0 no unreferenced appender | the three `properties-*` settings | 100, 5 of 5 each | 100, 5 of 5 each |
| 1 unreferenced `FileAppender` | the three `xml-*` settings | 100, 5 of 5 each. `unused.log` created in 15 of 15 | 100, 5 of 5 each. `unused.log` never created |
| 1 unreferenced `FileAppender` | the three `properties-*` settings | 100, 5 of 5 each. `unused.log` never created | 100, 5 of 5 each. `unused.log` never created |
| 2 unreferenced appender, class cannot be loaded | the three `xml-*` settings | **0, 5 of 5 each** | 100, 5 of 5 each |
| 2 unreferenced appender, class cannot be loaded | the three `properties-*` settings | 100, 5 of 5 each | 100, 5 of 5 each |
| 3 `<appender>` without `name` | the three `xml-*` settings | **0, 5 of 5 each** | 100, 5 of 5 each |
| 3 `<appender>` without `name` | the three `properties-*` settings | not run: the properties format has no appender without a name | not run: same reason |
| 4 unreferenced `SocketAppender` without a layout | the three `xml-*` settings | **0, 5 of 5 each** | 100, 5 of 5 each |
| 4 unreferenced `SocketAppender` without a layout | the three `properties-*` settings | 100, 5 of 5 each | 100, 5 of 5 each |

Console of the losing cells on 2.26.1 (`output/reach-2.26.1/xml-*__<case>.txt`):

- case 2: `ERROR Could not create an Appender`, `java.lang.ClassNotFoundException: repro.DoesNotExistAppender`, then `ERROR Could not parse <file>`, `NullPointerException ... "appender" is null` (the saved file stops at 40 lines, before the second error)
- case 3: `ERROR No appender name provided`, `ERROR FileAppender '': field 'name' has invalid value ''`, `ERROR Could not parse <work>/conf/app-log4j.xml`, `NullPointerException ... "this.appender" is null`
- case 4: `ERROR No layout provided for SocketAppender`, `ERROR Could not parse <work>/conf/app-log4j.xml`, `NullPointerException ... "this.appender" is null`

Log4j 1.2.17 prints two `log4j:WARN` lines for case 3 (`Attribute "name" is required`) and delivers the events.

Workaround on 2.26.1, from the same table:

- remove the unreferenced `<appender>` element: case 0, 100 of 100 in 15 of 15 runs over the three `xml-*` settings
- the same content in the properties format: cases 1, 2 and 4, 100 of 100 in 45 of 45 runs over the three `properties-*` settings, and `unused.log` is not created

Not run in this section: `2.x` and PR #4537. This pass ran released jars only. The columns for `2.x` `4a6005db8f` and
PR #4537 head `52b3824d11` are in the tables above, from 2026-12-04, with `Repro.java` (which waits 1.5 s before it reads
the result). The PR head was still `52b3824d11` on 2026-12-29.
