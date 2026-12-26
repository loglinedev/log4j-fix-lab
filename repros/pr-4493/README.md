# PR #4493 — Preserve custom child configurations on reconfigure

PR: https://github.com/apache/logging-log4j2/pull/4493 · issue: #4492 (its own folder: `../issue-4492/`) · head `a34c6a7b208a44fc616ea06b945748dc447babc6`
Run on 2026-12-04, macOS, Java 17. Review: the maintainer's private review notes.

**Verdict:** the head fixes the reported case (P1). It breaks a case that works on 2.26.1 (P4: a child made by a registered `ConfigurationFactory`, class without a `reconfigure()` override), and without PR #4482 it throws a `NullPointerException` when a child file of a default-factory composite is deleted or broken (P10, P11).

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4493` stops with "scenario source not found … ExceptionScenario.java".

## Layout

- `log4j-pr-4493-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version
- `log4j-pr-4493-repro/run.sh <version> [label]` or `run.sh head <jar dir> <label>`; `SCENARIOS="P4 P10"` picks scenarios
- `log4j-pr-4493-repro/src/main/java/` — `Repro.java`, `SetupMarkConfiguration` (adds a `from.setup` logger in `setup()` and a `programmatic` logger in `postConfigure`, no `reconfigure()` override), `ReloadingMarkConfiguration` (the same with a `reconfigure()` override), `MarkFactory` (a `ConfigurationFactory` that makes either)
- `output/<label>/result.txt`
- `log4j-pr-4493-repro/target/*-jars*/` — the jars each `head` run used, `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT:
  - `head-jars-a34c6a7b20` — the PR head
  - `base-jars-7c6ee26686` — the PR head with `CompositeConfiguration.java` from `origin/2.x`
  - `pr-4493-plus-pr-4482-jars` — the PR head's change on top of PR #4482's head `d154067742`
  - `alt-factory-first-jars` — the alternative: ask the factory first, the child only when the factory answers `null` or another class
  - `alt-factory-first-plus-pr-4482-jars` — the alternative with #4482's `return null`
  - Rebuild any of them in a checkout: `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true`, then copy the two jars from `log4j-api/target` and `log4j-core/target`.

No scenario sleeps. A reload is `ctx.onChange((Reconfigurable) ctx.getConfiguration())`, the call a file watcher makes; files are edited and their modification time is moved forward with `setLastModified`.

## Scenarios

| Scenario | Children | Change before the reload |
|---|---|---|
| P1 | two `ReloadingMarkConfiguration` built with `new` (the issue) | `overlay.xml` edited |
| P2 | two `SetupMarkConfiguration` built with `new` (no `reconfigure()` override) | edited |
| P3 | made by `MarkFactory`, installed with `ConfigurationFactory.setConfigurationFactory`, class with override | edited |
| P4 | made by `MarkFactory`, class without override (the shape of the manual's `ExampleConfiguration`) | edited |
| P5 | default factory, `log4j2.configurationFile=base.xml,overlay.xml` | edited |
| P6 | default factory, XML and properties | properties file edited |
| P7 | as P1 | `overlay.xml` deleted |
| P8 | two custom children from streams (no URI) | edited |
| P9 | one `ReloadingMarkConfiguration`, no composite | edited |
| P10 | default factory | `overlay.xml` deleted, reload, put back, reload |
| P11 | default factory | `overlay.xml` made non-XML, reload, put back, reload |

## Results

"kept" = the children keep their class and the `from.setup` logger; "lost" = they come back as plain `XmlConfiguration`.

| Scenario | 2.26.1 | base `7c6ee26686` | PR head | PR head + #4482 | factory first | factory first + #4482 |
|---|---|---|---|---|---|---|
| P1 | lost | lost | kept | kept | kept | kept |
| P2 | lost | lost | lost | lost | lost | lost |
| P3 | kept | kept | kept | kept | kept | kept |
| P4 | kept | kept | **lost** | **lost** | kept | kept |
| P5, P6 | reloaded, edit read | same | same | same | same | same |
| P7 | new composite with a `DefaultConfiguration` child, loggers gone | same | the child's own `UncheckedIOException`, active configuration kept | same | same as head | same as head |
| P8 | children reused | same | same | same | same | same |
| P9 | kept | kept | kept | kept | kept | kept |
| P10 deleted | child replaced by `DefaultConfiguration`; not back after the file is restored | same | **`NullPointerException`**, active configuration kept; reload works when the file is back | no exception, kept, works when back | `NullPointerException`, kept, works when back | no exception, kept, works when back |
| P11 not XML | new composite without the child's logger; back after the file is restored | same | **`NullPointerException`**, kept; works when back | no exception, kept, works when back | as 2.26.1 | as 2.26.1 |

P2 cannot be fixed inside the composite: the class itself answers `new XmlConfiguration` (the same happens to it without a composite).

## Commands

```bash
cd log4j-pr-4493-repro
./run.sh 2.26.1
./run.sh head target/head-jars-a34c6a7b20 pr-4493-head-a34c6a7b20
./run.sh head target/pr-4493-plus-pr-4482-jars pr-4493-plus-pr-4482
SCENARIOS="P4 P10 P11" ./run.sh head target/alt-factory-first-plus-pr-4482-jars alt-factory-first-plus-pr-4482
```

## Not run

- A real `monitorInterval` timer (the watcher's call is made directly instead).
- `http(s)` and `jar` URL children.
- `main`.

## New head `5c7dfd49bd`, run on 2026-12-11

The PR was rebased on #4482 (merged 2026-12-06) and now asks every `Reconfigurable` child, with or without a URI. New scenario P12: two `SetupMarkConfiguration` children from streams (no URI, no `reconfigure()` override).

Jars: `target/head-jars-5c7dfd49bd` (the head), `target/alt-factory-first-jars-5c7dfd49bd` (the head with `../alt-factory-first-5c7dfd49bd.patch`: factory first for a child with a URI, the child when the factory answers `null` or another class, or when there is no URI).

| Scenario | 2.26.1 | PR head `5c7dfd49bd` | factory first on the head |
|---|---|---|---|
| P1 | lost | kept | kept |
| P2 | lost | lost | lost |
| P3 | kept | kept | kept |
| P4 | kept | **lost** | kept |
| P5, P6 | reloaded | reloaded | reloaded |
| P7 | composite with a `DefaultConfiguration` child | the child's own `UncheckedIOException`, active kept | same as head |
| P8 | reused; root and `from.base` loggers missing after the reload | rebuilt, class kept, all loggers present | same as head |
| P9 | kept | kept | kept |
| P10 | child replaced by `DefaultConfiguration` | no exception, active kept, reloads when the file is back | same as head |
| P11 | child content gone until the next good reload | no exception, active kept, reloads when the file is back | as 2.26.1 |
| P12 | reused: class and `from.setup` kept; root and `from.base` loggers missing | **lost**; root and `from.base` present | lost |

Outputs: `output/pr-4493-head-5c7dfd49bd/`, `output/pr-4493-head-5c7dfd49bd-p12/`, `output/2.26.1-redraft-20261211/` (P4, P8, P12), `output/alt-factory-first-5c7dfd49bd/`. The 2.26.1 column for the other scenarios is the 2026-12-04 run.

## New head `96d8261580`, run on 2026-12-21

The author's third commit: for a child with a URI the registered factory is asked first and its result is used when it is the child's own class; otherwise a `Reconfigurable` child reloads itself. Jars: `target/head-jars-96d8261580`. Output: `output/pr-4493-head-96d8261580/`.

| Scenario | 2.26.1 | `5c7dfd49bd` | `96d8261580` |
|---|---|---|---|
| P1 | lost | kept | kept |
| P2 | lost | lost | lost |
| P3 | kept | kept | kept |
| P4 | kept | **lost** | kept |
| P5, P6 | reloaded | reloaded | reloaded |
| P7 | composite with a `DefaultConfiguration` child | the child's own `UncheckedIOException`, active kept | same |
| P8 | reused; root and `from.base` loggers missing | rebuilt, class kept, all loggers present | same |
| P9 | kept | kept | kept |
| P10 | child replaced by `DefaultConfiguration` | no exception, active kept | same |
| P11 | child content gone until the next good reload | no exception, active kept | as 2.26.1 |
| P12 | reused: class and `from.setup` kept; root and `from.base` loggers missing | **lost** | lost |
