# PR #4482: keep the active composite configuration when a child reload fails

**Verdict: the `NullPointerException` is reproduced on 2.26.1 (S1, S2, S3, S7) and is gone on the PR head
`d154067742`: the active configuration is kept, one warning is logged, and the next reload works when the file is
back. Three neighbouring cases (S4, S5, S6) are not exceptions and are unchanged by the PR; they are fixed when
#4493 is merged on top of it.**

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4482` stopped with
`scenario source not found: …/apps/core-java/…/ExceptionScenario.java`, so the pack's generator did not fit.

```bash
log4j-pr-4482-repro/run.sh 2.26.1
log4j-pr-4482-repro/run.sh head log4j-pr-4482-repro/target/head-jars-d154067742 pr-4482-head-d154067742
log4j-pr-4482-repro/run.sh head log4j-pr-4482-repro/target/with-pr-4493-jars pr-4482-plus-pr-4493
log4j-pr-4482-repro/run.sh head log4j-pr-4482-repro/target/pr-4493-head-jars-a34c6a7b20 pr-4493-head-alone-a34c6a7b20
SCENARIOS="S1 S2 S3 S8" log4j-pr-4482-repro/run.sh head log4j-pr-4482-repro/target/alt-keep-old-child-jars alt-keep-old-child
SCENARIOS="S1 S2 S3 S8" log4j-pr-4482-repro/run.sh head log4j-pr-4482-repro/target/alt-drop-failed-child-jars alt-drop-failed-child
COMPILE_VERSION=2.26.1 SCENARIOS="S1 S2 S3 S8" log4j-pr-4482-repro/run.sh 2.8.2
COMPILE_VERSION=2.26.1 SCENARIOS="S1 S2 S3 S8" log4j-pr-4482-repro/run.sh 2.9.1
```

Each scenario writes `first.xml` and `second.xml` (one logger each, named after the file) into a new directory
under `target/work/`, starts a `LoggerContext` on a composite of the two, changes or removes files, and calls
`LoggerContext.onChange(configuration)`, the call the file watcher makes. Nothing sleeps: file timestamps are set
with `setLastModified`, and S7 asks each watcher `isModified()` instead of waiting for the timer. After every
reload it prints what was thrown, whether the active configuration was replaced, the child classes and the two
logger levels. The last step of every scenario writes both files again (`first=WARN`, `second=TRACE`) and reloads.

| Scenario | 2.26.1 | PR head `d154067742` | #4482 + #4493 | #4493 alone |
|---|---|---|---|---|
| S1 factory installed with `setConfigurationFactory`, second file deleted | `NullPointerException` in `DefaultMergeStrategy.mergeRootProperties`; configuration kept | warning, configuration kept, recovers | same as head | `NullPointerException` |
| S2 same, first file deleted | `NullPointerException` in `CompositeConfiguration.<init>`; kept | warning, kept, recovers | same as head | `NullPointerException` |
| S3 same, both deleted | `NullPointerException`; kept | warning (names the first file only), kept, recovers | same as head | `NullPointerException` |
| S4 same factory, second file is not XML any more | new composite without the `second` logger; recovers | same as 2.26.1 | warning, kept, recovers | `NullPointerException` |
| S5 default factory (`log4j2.configurationFile=first.xml,second.xml`), second file deleted | new composite, child replaced by `DefaultConfiguration`, `second` logger gone and **not back** after the file is restored | same as 2.26.1 | warning, kept, recovers | `NullPointerException` |
| S6 default factory, second file is not XML any more | new composite without the `second` logger; recovers | same as 2.26.1 | warning, kept, recovers | `NullPointerException` |
| S7 `monitorInterval="1"`, second file deleted, watchers asked | watcher of `second.xml` reports modified before and after the failed reload; reload throws | watcher still reports modified after the failed reload, so the timer retries; reload after the file is back works and the watchers are clean | same as head | `NullPointerException` |
| S8 control, both files changed | both levels applied | same | same | same |

Alternatives to the PR's `return null`, and the releases before 2.10.0:

| Run | S1 | S2 | S3 | S8 |
|---|---|---|---|---|
| `alt-keep-old-child` (`currentConfig = config;`, the 2.6 to 2.8.2 line) | `first` reloaded, `second` kept | **`first` logger lost** | **`first` logger lost** | fine |
| 2.8.2 (released, has that line) | same | same | same | fine, with a false "Unable to determine URI" warning per child |
| `alt-drop-failed-child` (`continue;`) | child dropped, **stays dropped** after the file is back | same | `IndexOutOfBoundsException` | fine |
| 2.9.1 (released) | no child is ever reloaded: even S8 loses `first` and keeps `second` at the old level | | | broken |

Mechanism: `CompositeConfiguration.reconfigure()` asks `ConfigurationFactory.getInstance()` for a new child per
source URI and added the answer to the list without looking at it. A plain factory answers `null` for a file it
cannot open, and the constructor of the new composite dereferenced it. The default meta-factory never answers
`null`; it falls back to a `DefaultConfiguration`, which has no URI and is therefore never reloaded (S5). The PR
returns `null` from `reconfigure()`, which `LoggerContext.onChange()` already treats as "keep the active
configuration".

Jars, all built from the worktree `~/apache/log4j-wt/pr4482` (or `pr4493`) with
`./mvnw -pl log4j-core -am package -DskipTests`, API and core from the same build, kept under
`log4j-pr-4482-repro/target/`: `head-jars-d154067742/` (the PR head), `with-pr-4493-jars/` (head plus the main-code
hunk of #4493 `a34c6a7b20`), `pr-4493-head-jars-a34c6a7b20/` (#4493 alone), `alt-keep-old-child-jars/` and
`alt-drop-failed-child-jars/` (line 171 of `CompositeConfiguration.java` replaced). To rebuild after a `mvn clean`:
check out the head, build, copy `log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and
`log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar` into the folder.

2.8.2 and 2.9.1 are compiled against 2.26.1 (`COMPILE_VERSION`) and run with the old jars; only S1, S2, S3 and S8
run there, because S7 uses `Watcher` and `Source`, which those releases do not have.

Outputs: one `result.txt` per label under `output/`.
