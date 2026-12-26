# Issue #4492 — composite reload replaces a custom child configuration with a plain `XmlConfiguration`

**Verdict: reproduced on 2.26.1** from the reporter's exact steps (prints `true` then `false`).
**PR #4493 head `a34c6a7b20` fixes it** (prints `true` then `true`).

Issue: https://github.com/apache/logging-log4j2/issues/4492 · PR: https://github.com/apache/logging-log4j2/pull/4493
Run on 2026-12-04, macOS, Java 17. Review: the maintainer's private review notes.

## Layout

- `log4j-issue-4492-repro/pom.xml` — `log4j-api` and `log4j-core` of the same version
- `log4j-issue-4492-repro/run.sh <version> [label]` — a released version; `run.sh head <jar dir> <label>` — jars built from a branch
- `log4j-issue-4492-repro/src/main/java/Main.java`, `CustomXmlConfiguration.java`, `src/main/resources/base.xml`, `overlay.xml` — the reporter's files, as written in the issue
- `log4j-issue-4492-repro/src/main/java/Repro.java` — the smaller cases
- `output/<label>/result.txt` — what each run printed
- `log4j-issue-4492-repro/target/head-jars-a34c6a7b20/` — the PR head jars (`log4j-api` and `log4j-core` 2.27.0-SNAPSHOT). To rebuild: in a checkout of the PR head, `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true`, then copy the two jars from `log4j-api/target` and `log4j-core/target`.

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4492` has no `--version` form and the pack's `repro` verb stops with "scenario source not found … ExceptionScenario.java".

## Scenarios

No scenario sleeps. The reload is `ctx.onChange((Reconfigurable) ctx.getConfiguration())`, the call a file watcher makes.

| Scenario | What it does |
|---|---|
| R1 | the reporter's `Main`: two `CustomXmlConfiguration` children built with `new`, print `from.setup` trace before and after the reload |
| R2 | the same, with the reload a watcher would make: `overlay.xml` is edited, its modification time moved forward, the registered watchers are asked `isModified()`, then `onChange` |
| R3 | the reporter's control: one `CustomXmlConfiguration`, no composite |
| M1 | minimal: one custom child and one plain `XmlConfiguration` child |

## Results

| Scenario | 2.26.1 | PR #4493 head `a34c6a7b20` |
|---|---|---|
| R1 | `true`, `false` | `true`, `true` |
| R2 | after reload: children `[XmlConfiguration, XmlConfiguration]`, `from.setup` gone, `from.xml` WARN (the edit was read) | children `[CustomXmlConfiguration, CustomXmlConfiguration]`, `from.setup` TRACE, `from.xml` WARN |
| R3 | PASS before and after (a single configuration reloads through its own `reconfigure()`) | same |
| M1 | after reload: `[XmlConfiguration, XmlConfiguration]`, `from.setup` gone | `[CustomXmlConfiguration, XmlConfiguration]`, `from.setup` TRACE |

## Commands

```bash
cd log4j-issue-4492-repro
./run.sh 2.26.1
./run.sh head target/head-jars-a34c6a7b20 pr-4493-head-a34c6a7b20
```

## Not covered here

The cases the PR changes besides the reported one (a child made by a registered `ConfigurationFactory`, a deleted or broken child file) are in `../pr-4493/`.
