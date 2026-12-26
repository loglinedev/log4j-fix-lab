# PR #4568: build Log4j 2.x with Maven 4

Checks that a Maven 3.9 project can still import `log4j-bom` and resolve `log4j-api` when both are built by the PR head (`905951811b`, Maven 4.0.0-rc-7, POM model 4.1.0).

Written by hand in the pack layout: `oss run repro` builds an application repro, and this PR changes only the build and the published POMs.

## Command

    REPO=<empty dir> MVN3=<path to Maven 3.9 mvn> log4j-pr-4568-repro/run.sh

The script installs `log4j-bom` and `log4j-api` from the clone into `REPO`, then runs `dependency:tree` with Maven 3.9.16 against 2.27.0-SNAPSHOT (PR head) and 2.26.1 (last release).

## Results, 2026-12-13

| Version | Built by | POM at the standard coordinates | Maven 3.9.16 `dependency:tree` |
|---|---|---|---|
| 2.26.1 | Maven 3.9 + Flatten | model 4.0.0, 29 managed entries | `log4j-api:jar:2.26.1:compile` |
| 2.27.0-SNAPSHOT, PR head | Maven 4.0.0-rc-7 | model 4.0.0 consumer POM, 30 managed entries | `log4j-api:jar:2.27.0-SNAPSHOT:compile` |

## Mechanism

- Maven 4 installs the consumer POM (model 4.0.0) as `<artifact>-<version>.pom` and the source POM (model 4.1.0) as `<artifact>-<version>-build.pom`.
- The BOM consumer POM has no parent and a fixed version on every entry.
- `log4j-api` now inherits `log4j` → `log4j-build` → `logging-parent:12.1.1`; in 2.26.1 the chain ended at the flattened `log4j-bom`.
- Only `install` was run. `deploy` was not run; apache/logging-parent#538 changes how the consumer POM is staged.

Outputs: `output/head-install.txt`, `output/head-maven3-tree.txt`, `output/release-maven3-tree.txt`.
