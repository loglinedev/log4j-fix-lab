# PR #4567 — Build/3.x/maven4 (`main`)

Does a Maven 3.9 project still resolve Log4j 3.x through the BOM built by Maven 4 from this branch?

Written by hand in the layout of `repros/pr-4568`: `oss run repro` builds an application repro, and this one needs an install into an empty local repository plus a second Maven.

## Command

```sh
REPO=<empty dir> MVN3=~/.m2/wrapper/dists/apache-maven-3.9.16/56ba1f9f/bin/mvn \
  HEAD_VERSION=3.0.0-SNAPSHOT sh log4j-pr-4567-repro/run.sh
```

The clone must be on the PR branch `build/3.x/maven4`. Run on 2026-12-14 at `1a487509ab`, JDK 17.0.14.

## Results

| Version | Built with | Maven 3.9.16 `dependency:tree` of a project importing `log4j-bom` |
|---|---|---|
| `3.0.0-beta3` (Central) | Maven 3 + Flatten | `log4j-core:3.0.0-beta3` → `log4j-api:2.24.1`, `log4j-kit`, `log4j-plugins` |
| `3.0.0-SNAPSHOT` (PR head) | Maven 4.0.0-rc-7 | `log4j-core:3.0.0-SNAPSHOT` → `log4j-api:2.26.1`, `log4j-kit`, `log4j-plugins` |

| Installed BOM | Model | Parent | `${` left | Entries |
|---|---|---|---|---|
| `log4j-bom-3.0.0-beta3.pom` | 4.0.0 | none | 0 | 33 |
| `log4j-bom-3.0.0-SNAPSHOT.pom` (PR head) | 4.0.0 | none | 0 | 33, same artifact names; 25 at `3.0.0-SNAPSHOT`, 8 at `2.26.1` |

## Mechanism

Maven 4 installs two files per module: the source POM as `-build.pom` (model 4.1.0) and a consumer POM as `.pom` (model 4.0.0). The BOM consumer POM has no parent and fixed versions, so Maven 3.9 reads it. The module consumer POMs keep their parent chain: `log4j-core` → `log4j` → `log4j-build` → `logging-parent:12.1.1`.

## Output

`output/head-install.txt`, `output/head-maven3-tree.txt`, `output/release-maven3-tree.txt`, `output/head-log4j-bom-consumer.pom`, `output/log4j-bom-3.0.0-beta3.pom`.
