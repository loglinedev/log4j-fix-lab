# PR #4520 — Fix shutdown hook timeout when starting with a configuration

No linked issue · base `main` (Log4j 3) · head `50937477f2` · 2026-12-04

Verdict: reproduced on 3.0.0-beta3 and on `origin/main` `f8fe2dedd2` (7 of 8 start paths
pass timeout 0 to the appenders although the configuration says 5000); fixed by the PR head
on all 7. 2.26.1 does not have the defect.

## Command

```bash
~/apache/log4j-wt/mvn1 log4j-pr-4520-repro/run.sh <label> [path ...]
# label: 2.26.1 | 3.0.0-beta3 | main-base | head | altB | altC
```

Written by hand, not with `oss run --pack`: `oss run --pack ~/apache/log4j-fix-lab repro 4520`
stopped with `scenario source not found: …/apps/core-java/…/ExceptionScenario.java`. Same layout
as the other `pr-*` folders.

- `2.26.1` and `3.0.0-beta3` are resolved from Maven Central into `target/jars/<label>`
  (`log4j-api` and `log4j-core` paired: 2.26.1 + 2.26.1; beta3 brings `log4j-api` 2.24.1).
- `main-base`, `head`, `altB`, `altC` are jars built in the PR worktree
  (`~/apache/log4j-wt/pr4520`, removed after the review) and kept in `target/jars/<label>`,
  each with `log4j-api` 2.26.1, the version `main` pins. To rebuild: check out the PR head,
  `./mvnw -pl log4j-core -am package -DskipTests` on JDK 17, copy `log4j-core`, `log4j-kit`
  and `log4j-plugins` jars. `main-base` is the head with `LoggerContext.java` from `origin/main`.
  `altB` is `origin/main` plus the `2.x` shape of #3508 and #3773 (`setStarting(); reconfigure(config);`
  before the hook). `altC` is `origin/main` with the timeout read when the callback runs.
- 3.x runs set `-Dlog4j.configuration.location`, 2.x runs `-Dlog4j2.configurationFile`. Every
  result line prints the configuration name (`Repro4520A`, `Repro4520B`, `Repro4520Builder`)
  and its `shutdownTimeoutMillis`, which only the real configuration can produce;
  `DefaultConfiguration` would print `Default` and 0.

## App

`ShutdownRepro <path> <record|slow> config-a.xml config-b.xml`. It starts the context through
one path, adds a probe appender, logs one event and calls `System.exit(0)`. The probe's
`stop(timeout, unit)` runs on the shutdown hook thread and prints the timeout it was given.
In `slow` mode a background task needs 2,000 ms; the probe waits for it for at most the
timeout it was given and does not wait when that is 0 (the rule `ExecutorServices.shutdown`
applies). `EXIT_PHASE_MS` is the time from `System.exit` to the end of `stop`; `jvm_wall_ms`
is the whole process measured by `run.sh`.

Hard caps: a daemon watchdog thread halts the JVM after 20 s, and `run.sh` starts every JVM
under `perl -e 'alarm 40; exec @ARGV'`. Output per run is cut at 20,000 bytes, stack frames
dropped. No run hit a cap.

| Path | Entry point | `main` call site |
|---|---|---|
| `auto` | `LogManager.getContext(false)` with the configuration property | `Log4jContextFactory.startContext` → `start(config)` |
| `getcontext-uri` | `LogManager.getContext(loader, false, uri)` | `getContext(.., URI, name)` → `start(config)` |
| `initialize-location` | `Configurator.initialize(name, loader, location)` | same |
| `initialize-source` | `Configurator.initialize(loader, ConfigurationSource)` | `getContext(.., ConfigurationSource)` |
| `initialize-two-uris` | `Configurator.initialize(name, loader, List<URI>, null)` | `start(new CompositeConfiguration(..))` |
| `initialize-builder` | `Configurator.initialize(loader, builder.build())`, `setShutdownTimeout(5000 ms)` | `getContext(.., Configuration)` |
| `restart-noarg` | `auto`, then `ctx.stop(); ctx.start();` | `LoggerContext.start()` |
| `reconfigure-to-b` | `auto` with A (5000), then `ctx.setConfigLocation(B)` (7000) | `reconfigure(URI)` → `setConfiguration` |
| `reconfigure-to-disabled` | `auto` with A, then `setConfigLocation(C)` (`shutdownHook="disable"`, 7000) | same |

## Results, 2026-12-04, JDK 17.0.14 (`output/<label>/summary.txt`, one file per run beside it)

Timeout passed to the appender at JVM exit; configured value in brackets.

| Path | 2.26.1 | 3.0.0-beta3 | `main` base `f8fe2dedd2` | PR head `50937477f2` | altB | altC |
|---|---|---|---|---|---|---|
| `auto` [5000] | 5000 | **0** | **0** | 5000 | 5000 | 5000 |
| `getcontext-uri` [5000] | 5000 | **0** | **0** | 5000 | 5000 | 5000 |
| `initialize-location` [5000] | 5000 | **0** | **0** | 5000 | 5000 | 5000 |
| `initialize-source` [5000] | 5000 | **0** | **0** | 5000 | 5000 | 5000 |
| `initialize-two-uris` [7000, composite] | 7000 | **0** | **0** | 7000 | 7000 | 7000 |
| `initialize-builder` [5000] | 5000 | **0** | **0** | 5000 | 5000 | 5000 |
| `restart-noarg` [5000] | 5000 | 5000 | 5000 | 5000 | 5000 | 5000 |
| `reconfigure-to-b` [7000 after reload] | 5000 | **0** | **0** | 5000 | 5000 | 7000 |
| `reconfigure-to-disabled` [hook disabled after reload] | callback runs, 5000 | not run | callback runs, 0 | callback runs, 5000 | not run | callback runs, 7000 |

`slow` mode, what the user sees at exit (same on every path of a column, values from `auto`):

| | 2.26.1 | 3.0.0-beta3 | `main` base | PR head |
|---|---|---|---|---|
| background work finished (`FLUSHED`) | true | **false** | **false** | true |
| `EXIT_PHASE_MS` | 2010 | 1 | 1 | 2011 |
| `jvm_wall_ms` | 2208 | 299 | 314 | 2395 |

## Mechanism

On `main`, `LoggerContext.start(Configuration)` registers the shutdown callback first and
installs the configuration afterwards. `setUpShutdownHook` copied `this.configuration.getShutdownTimeoutMillis()`
into a local at registration, when the field still held the constructor's `DefaultConfiguration` (0).
The PR passes the configuration argument into `setUpShutdownHook`. On `2.x` #3508 (2.25.0) moved
`reconfigure(config)` before the hook, so the field is already right there.

Left on every build, `2.x` included: after a reload the callback keeps the timeout (and the
enabled state) of the configuration the context was started with (`reconfigure-to-b`,
`reconfigure-to-disabled`). Not part of this PR.
