# PR #4506 — Warn when local hostname resolution delays startup

**Verdict: the warning works as written, and it is not printed in the reporter's case.** With the status level at its default (`ERROR`) the PR head `2b10ebc724` behaves exactly like 2.26.1: the first `LogManager.getLogger` waits for the whole lookup and prints nothing. The new `WARN` appears with `-Dlog4j2.debug`, `-Dlog4j2.statusLoggerLevel=WARN` or `status="WARN"`.

PR: https://github.com/apache/logging-log4j2/pull/4506 · Issue: https://github.com/apache/logging-log4j2/issues/2111
Run on 2026-12-04, macOS (arm64), Java 8 (Zulu 1.8.0_504), 17 (JBR 17.0.14), 21 (21.0.12.1), 22 (Temurin 22.0.2).
Review: the maintainer's private review notes.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4506` stopped with "scenario source not found … ExceptionScenario.java".

## Layout

- `log4j-pr-4506-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version (for an IDE; `run.sh` compiles with `javac`)
- `log4j-pr-4506-repro/run.sh <version> [label]` — a released version from `~/.m2`; `run.sh head <jar dir> <label>` — jars built from a branch. `JAVAS="8 17 21 22"` and `SCENARIOS="A B C D E F G H"` narrow a run
- `src/main/java/Main.java` — the reporter's program from #2111, unchanged
- `src/main/java/Repro.java` — times the first and second `getLogger`, prints `${hostName}`, optionally waits 5.5 s and reconfigures
- `src/main/java8/`, `src/main/java18/` — the slow resolvers (below)
- `src/main/resources/status-warn.xml`, `hostname-property.xml`, `layouts.xml`
- `output/<label>/java<N>.txt` — what each run printed; `output/2.26.1/java21-scenario-C-debug-full.txt` — one full `-Dlog4j2.debug` output
- `log4j-pr-4506-repro/target/head-jars/` — the PR head jars (2.27.0-SNAPSHOT, built from `2b10ebc724`). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core -am package -DskipTests` on JDK 17, then copy `log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar`
- `target/lazy-jars/` and `target/lazy-prototype.diff` — the lazy-resolution prototype (alternative 5 of the review); `target/suggested-test-seam.diff` — the test seam the review suggests

## How the lookup is made slow, per Java version

Nothing on the machine is changed: no `/etc/hosts`, no DNS setting, no `sudo`.

| Java | Path exercised | Mechanism |
|---|---|---|
| 8 | `InetAddress.getLocalHost()` → `NameService.lookupAllHostAddr` | a `sun.net.spi.nameservice.NameServiceDescriptor` on the class path (`src/main/java8`), selected with `-Dsun.net.spi.nameservice.provider.1=slow,repro`; it sleeps, then answers `127.0.0.1` |
| 17 | `InetAddress.getLocalHost()` → `HostsFileNameService` | `-Djdk.net.hosts.file=target/hosts.fifo`; the file is a named pipe, and a shell loop in `run.sh` holds each read for the delay before writing `127.0.0.1 <hostname>`. In-process SPI does not exist on 9–17; this is local to the run and removed with `target/` |
| 21, 22 | `InetAddress.getLocalHost()` → `InetAddressResolver.lookupByName` | a `java.net.spi.InetAddressResolverProvider` on the class path (`src/main/java18`); it sleeps, then answers `127.0.0.1`; reverse lookups sleep too |

Java 11 is not installed here: not run on Java 11. It would take the Java 17 path.

## Scenarios

| | What it does |
|---|---|
| A | the reporter's `Main`, no configuration, no flags, lookup delayed 5000 ms |
| B | `Repro`, no configuration, no flags, 1500 ms |
| C | `Repro`, `-Dlog4j2.debug=true` |
| D | `Repro`, `-Dlog4j2.statusLoggerLevel=WARN` |
| E | `Repro`, configuration with `status="WARN"` |
| F | `Repro`, configuration with `<Property name="hostName" value="fixed-by-config"/>` |
| G | `Repro reconfigure`, `status="WARN"`, `SyslogLayout` + `Rfc5424Layout` + `GelfLayout`; waits 5.5 s (the JDK caches `getLocalHost()` for 5 s), then `ctx.reconfigure()` |
| H | control: `Repro` with the normal resolver |

## Results (ms for the first `getLogger`; "warn" = lines `Local hostname resolution took … ms`)

| Version | Java | A | A/B warn | C warn (of lines) | D warn | E warn | F first `getLogger` | G start / reconfigure | G warn | H |
|---|---|---:|---:|---|---:|---:|---:|---|---:|---:|
| 2.26.1 | 8 | 5195 | 0 | 0 of 168 | 0 | 0 | 1727 | 4771 / 3053 | 0 | 152 |
| 2.26.1 | 17 | 5143 | 0 | 0 of 167 | 0 | 0 | 1699 | 3510 / 3365 | 0 | 120 |
| 2.26.1 | 21 | 5160 | 0 | 0 of 168 | 0 | 0 | 1692 | 4745 / 3052 | 0 | 119 |
| 2.26.1 | 22 | 5190 | 0 | 0 of 168 | 0 | 0 | 1712 | 4775 / 3046 | 0 | 135 |
| head `2b10ebc724` | 8 | 5177 | 0 | 1 of 169 | 1 | 1 | 1731 | 4786 / 3034 | 4 | 153 |
| head `2b10ebc724` | 17 | 5140 | 0 | 1 of 168 | 1 | 1 | 1685 | 3499 / 3368 | 4 | 116 |
| head `2b10ebc724` | 21 | 5138 | 0 | 1 of 169 | 1 | 1 | 1696 | 4757 / 3045 | 4 | 117 |
| head `2b10ebc724` | 22 | 5195 | 0 | 1 of 169 | 1 | 1 | 1731 | 4800 / 3042 | 4 | 142 |
| lazy prototype | 8 / 17 / 21 / 22 | 175 / 107 / 117 / 150 | — | — | — | (B: 139 / 107 / 105 / 125) | — | 4782 / 3521 / 4745 / 4788 at start | 4 | — |

## What the runs say

- A, B: on the head, as on 2.26.1, the delay is silent with default settings. `StatusLogger` prints only `ERROR` and above unless told otherwise.
- C: with `-Dlog4j2.debug`, 2.26.1 shows no line about the hostname, only a jump in the timestamps; the head adds one `WARN` line with the duration.
- F: a `hostName` property in the configuration file changes what `${hostName}` gives, and the lookup still runs (2.26.1 and head). The property is not in the context map that `LoggerContext.setConfiguration` checks.
- G: the warning is not printed once. `Rfc5424Layout` asks for the canonical name (a reverse lookup), so one start prints two warnings; after the JDK's 5 s cache has expired a reconfigure prints two more.
- Lazy prototype: with the lookup moved to first use of `${hostName}`, the reporter's program starts in 107–175 ms. Layouts that need the name (G) still wait.

## Mechanism

`LoggerContext.setConfiguration` runs `map.computeIfAbsent("hostName", s -> NetUtils.getLocalHostname())` for every configuration, on the thread that asked for the first logger. `NetUtils.getHostname` calls `InetAddress.getLocalHost()`. The PR times that method with `System.nanoTime()` and logs a `StatusLogger` `WARN` when it took more than 100 ms; it does not change when or whether the lookup happens.
