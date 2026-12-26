# Issue #2111 — Startup on Mac is extremely slow consistently

**Verdict: reproduced on 2.26.1.** With a local-hostname lookup that takes 5 s, the reporter's program prints 5135–5193 ms on Java 8, 17, 21 and 22, and Log4j prints nothing about the cause; with the normal resolver it prints 120–153 ms.
**PR #4506 head `2b10ebc724` does not fix it:** the same program prints 5125–5185 ms and still nothing with default settings. The head adds a `WARN` ("Local hostname resolution took … ms") that shows only with `-Dlog4j2.debug`, `-Dlog4j2.statusLoggerLevel=WARN` or `status="WARN"`.

Issue: https://github.com/apache/logging-log4j2/issues/2111 · PR: https://github.com/apache/logging-log4j2/pull/4506
Run on 2026-12-04, macOS (arm64), Java 8, 17, 21, 22. Review: the maintainer's private review notes.

Written by hand: the pack's `repro` verb stops with "scenario source not found … ExceptionScenario.java".

## The reporter's input

Log4j 2.21.1, macOS Monterey (M1), openjdk-21.0.1:

```java
public static void main(String[] args) {
    long ts = System.currentTimeMillis();
    LogManager.getLogger("test");
    System.out.println(System.currentTimeMillis() - ts); // eg. 5432
}
```

`src/main/java/Main.java` is this program. The reporter's five seconds came from macOS resolving a hostname that is not in `/etc/hosts` (jvz and ppkarwasz on the issue). This machine's resolver answers fast (control H), and the review may not touch `/etc/hosts`, DNS or network settings, so the slow answer is produced inside the JVM instead; see the table in `../pr-4506/README.md`, same sources.

## Layout

- `log4j-issue-2111-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version
- `log4j-issue-2111-repro/run.sh <version> [label]` — a released version from `~/.m2`; `run.sh head <jar dir> <label>` — jars built from a branch
- `src/main/java/Main.java` (the reporter's), `Repro.java` (the minimal case with timings), `src/main/java8` and `src/main/java18` (slow resolvers), `src/main/resources/*.xml`
- `output/2.26.1/java<N>.txt`, `output/pr-4506-head-2b10ebc724/java<N>.txt`
- `log4j-issue-2111-repro/target/head-jars-2b10ebc724/` — the PR head jars; to rebuild, in a checkout of the PR head: `./mvnw -pl log4j-core -am package -DskipTests` on JDK 17

## Commands

```
./run.sh 2.26.1
./run.sh head target/head-jars-2b10ebc724 pr-4506-head-2b10ebc724
```

Scenarios: A the reporter's `Main`, lookup delayed 5000 ms · H control, normal resolver · B `Repro`, 1500 ms · C `Repro` with `-Dlog4j2.debug=true` · F `Repro` with `<Property name="hostName">` in the configuration.

## Results

| Version | Java | A: reporter's `Main` (ms) | Printed by Log4j in A | H: control (ms) | C: `WARN` about the hostname with `-Dlog4j2.debug` |
|---|---|---:|---|---:|---|
| 2.26.1 | 8 | 5193 | nothing | 153 | none |
| 2.26.1 | 17 | 5139 | nothing | 121 | none |
| 2.26.1 | 21 | 5135 | nothing | 124 | none |
| 2.26.1 | 22 | 5188 | nothing | 135 | none |
| PR #4506 head | 8 | 5185 | nothing | 154 | `Local hostname resolution took 1524 ms. …` |
| PR #4506 head | 17 | 5125 | nothing | 120 | `… took 1524 ms. …` |
| PR #4506 head | 21 | 5127 | nothing | 124 | `… took 1523 ms. …` |
| PR #4506 head | 22 | 5163 | nothing | 140 | `… took 1528 ms. …` |

The second `getLogger` takes 0 ms in every run, as the reporter says ("Afterwards … there is no slowdown").

## Mechanism

The first `LogManager.getLogger` starts the `LoggerContext`. `LoggerContext.setConfiguration` (`LoggerContext.java:699` on `2.x`) puts `hostName` into the configuration's context properties with `NetUtils.getLocalHostname()`, which calls `InetAddress.getLocalHost()` on the calling thread, whether or not the configuration uses `${hostName}`. A slow resolver therefore delays the first logger by the full lookup time. A `hostName` property in the configuration file does not skip the lookup (scenario F, both versions).
