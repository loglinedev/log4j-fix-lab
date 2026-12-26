# Finding: plugins built for Log4j 2 on a Log4j 3 core

Status: not filed upstream. Measured 2026-12-02. Related upstream: #1990 "Allow old plugins to work with 3.x".

## What it checks

`plugin/` holds four plugins compiled against `log4j-core` 2.26.1 with the 2.x annotation processor (the jar carries `Log4j2Plugins.dat`): a pattern converter, a lookup, a layout that extends `AbstractStringLayout` with a `@PluginFactory`, and a filter with a `@PluginBuilderFactory` builder. `app/` logs two lines with each of them, on the core version given to `run.sh`. The plugin jar is never recompiled against 3.x.

## Commands

```bash
cd log4j-finding-3x-legacy-plugin-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

Output: `output/<version>/summary.txt` and one file per check.

## Results (JDK 17.0.14, 2026-12-02)

| Plugin built for 2.x | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| Pattern converter | pass | pass |
| Lookup | pass | pass |
| Filter with a builder | pass | pass |
| Layout extending `AbstractStringLayout` | pass | **fail**: `NoSuchMethodError: AbstractStringLayout.<init>(Charset)` |

So 2.x plugins do load on 3.x. What breaks is the layout base class: 3.x removed the `(Charset)` constructor and the static `getStringBuilder()`.

## Experiment: restore the two members

`abstract-string-layout-experiment.patch` (8 lines, against `main` at `f8fe2dedd2`) adds both members back. With a core built from it (`output/3.0.0-SNAPSHOT-patched/`):

- this repro: 5 of 5 pass
- `finding-3x-observability`: Spring Boot 4.2 structured logging passes; Elastic `ecs-layout` moves on to the next missing method, `LogEvent.getContextMap()`; the OpenTelemetry agent still exports nothing

The patch is a probe, not a proposed fix: it builds a `DefaultConfiguration` per layout to get a recycler factory. `main` and the local snapshot were restored afterwards.
