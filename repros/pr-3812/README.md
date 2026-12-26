# PR #3812: Respect `log4j1.compatibility` for programmatic configuration

Issue: apache/logging-log4j2#3667. Run on 2026-12-23.

## Command

```bash
cd log4j-pr-3812-repro
./run.sh 2.26.1
COMPAT=true ./run.sh 2.26.1
JAR_DIR=target/jars/2.x-3f259a78c5 ./run.sh 2.x-3f259a78c5
JAR_DIR=target/jars/pr3812-dcf3076824 ./run.sh pr3812-dcf3076824
```

`JAR_DIR` holds the `log4j-api`, `log4j-core` and `log4j-1.2-api` jars copied from the `target/` folders of the
`logging-log4j2` checkout: `2.x` at `3f259a78c5` (no commit on `log4j-1.2-api` between it and `origin/2.x`
`639272a156`) and the PR head `dcf3076824`. `COMPAT` sets `-Dlog4j1.compatibility`, default `false`.
The `issue-3667` scenario runs with no configuration file, as the reporter's project does; the others use
`src/main/resources/repro-log4j2.xml` (root at `INFO`).

Written by hand in the `pr-4571` layout: the scenarios call the Log4j 1 API and read the result from Log4j Core.

## Results, `log4j1.compatibility=false`

| Scenario | 2.26.1 | 2.x `3f259a78c5` | PR head `dcf3076824` |
|---|---|---|---|
| `issue-3667`: events recorded, 2 expected | 1 | 1 | 2 |
| `first-touch-config`: `LoggerConfig` named `root` after the first `org.apache.log4j.LogManager` call | present at `DEBUG` | present at `DEBUG` | absent |
| `set-level`: `Logger.setLevel(DEBUG)` reaches Core | yes | yes | no |
| `add-appender`: events in the appender | 1 | 1 | 0 |
| `set-additivity`: Core logger additive, before `false` | `true` | `true` | `false` |
| `reset-configuration`: `LogManager.resetConfiguration()` | context stopped | configuration reloaded, context started | nothing happens |
| `shutdown`: `LogManager.shutdown()` | context stopped | context stopped | context started |
| `category-shutdown`: `Category.shutdown()` | context stopped | context stopped | context stopped |
| `repository-shutdown`: `LogManager.getLoggerRepository().shutdown()` | context stopped | context stopped | context stopped |
| `basic-reset-configuration`: `BasicConfigurator.resetConfiguration()` | context stopped | configuration reloaded | context stopped (PR base is older than #4571) |
| `basic-configure`: `BasicConfigurator.configure()` | configuration reloaded | configuration reloaded | configuration reloaded |

With `log4j1.compatibility=true` the PR head gives the same lines as 2.26.1, `issue-3667` included (1 event).

## Mechanism

The static initializer of `org.apache.log4j.LogManager` runs `new RootLogger(Level.DEBUG)`. Its constructor calls
`Category.setLevel`, which since #2282 (2.23.0) goes through `Configurator.setLevel` and `updateLoggers()`. That
resets the level set on the Core `Logger` in the reporter's code. The PR returns early from `Category.setLevel`
when the flag is off.

Raw output per run is under `output/<label>-compat-<flag>/`.

## Trial, 2026-12-24: flag check in the adapters

`trial-adapters.diff` puts the `log4j1.compatibility` check in `CategoryUtil.setLevel`, `CategoryUtil.setAdditivity`,
`CategoryUtil.addAppender` and `ContextUtil.shutdown` on `2.x` `3f259a78c5`, with nothing in `Category` or
`LogManager`. Jars: `target/jars/trial-adapters-on-3f259a78c5`.

```bash
JAR_DIR=target/jars/trial-adapters-on-3f259a78c5 ./run.sh trial-adapters-on-3f259a78c5
COMPAT=true JAR_DIR=target/jars/trial-adapters-on-3f259a78c5 ./run.sh trial-adapters-on-3f259a78c5
```

| Scenario, flag off | PR head `dcf3076824` | trial |
|---|---|---|
| `issue-3667` | 2 | 2 |
| `reset-configuration` | nothing happens | configuration reloaded, context started |
| `shutdown` | context started | context started |
| `category-shutdown` | context stopped | context started |
| `repository-shutdown` | context stopped | context started |
| `basic-reset-configuration` | context stopped | configuration reloaded, context started |

The other flag-off lines equal the PR head. With the flag on the trial equals `2.x` `3f259a78c5`.
The bridge's own tests on the trial: 345 run, 8 failed, all in tests that call a Log4j 1 setter without the property.

## Workaround on a release

`issue-3667-configurator` is the reporter's code with `Configurator.setLevel(logger, Level.INFO)` in place of Core's
`Logger.setLevel`. 2.26.1: 2 of 2 events with the flag off and with it on.
