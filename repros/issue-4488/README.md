# Issue #4488 — [main] 3.x plugin validation failure reports valid attributes as invalid

reproduced on 3.0.0-beta3 and on `main` `f8fe2dedd2` (3.0.0-SNAPSHOT built from the worktree); not on 2.26.1, which prints the validation errors only
real issue: yes — `log4j-bug` (3.x only)
PR #4536 head `78cdd003bf` (main-code hunks applied to `f8fe2dedd2`): the extra lines are gone in all three configurations, `bogusAttr` is still reported

https://github.com/apache/logging-log4j2/issues/4488 · run 2026-12-04, JDK 17.0.14, macOS

Written by hand: `oss run --pack ~/apache/log4j-fix-lab repro 4488` stops with `scenario source not found`.
Earlier work on the same finding, before it was filed: `../finding-plugin-validation-unused-attributes/` (2026-11-16, also has a 3.0.0-alpha1 run; alpha1 was not re-run here).

## Commands

```bash
cd log4j-issue-4488-repro
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3
API_VERSION=2.26.1 ~/apache/log4j-wt/mvn1 ./run.sh target/jars-main-f8fe2dedd2 main-f8fe2dedd2
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
API_VERSION=2.26.1 ~/apache/log4j-wt/mvn1 ./run.sh target/jars-pr4536-78cdd003bf pr-4536-78cdd003bf
```

- `run.sh <log4j version | jars dir> [label]` runs three configurations, each as `log4j2.xml` in its own working directory under `target/run-<mode>/`, with one property and nothing else: `-Dlog4j.configuration.location=log4j2.xml` on 3.x, `-Dlog4j2.configurationFile=log4j2.xml` on 2.x. The configuration is not on the classpath.
- 3.0.0-beta3 runs with `log4j-api` 2.24.3, as in the issue. `main` declares `log4j-api` 2.26.1 (`pom.xml`, `log4j-api.version`), so the two snapshot columns use that. 2.26.1 pairs `log4j-api` and `log4j-core` 2.26.1.
- The snapshot jars (`log4j-core`, `log4j-plugins`, `log4j-kit`) were built in the worktree at `f8fe2dedd2` with `./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true` and copied to `target/jars-main-f8fe2dedd2/`. For the PR column the two main-code hunks of `gh pr diff 4536` (`ConfigurationProcessor`, `PluginElementFactoryResolver`) were applied with `git apply --include`, the same build was run, the jars copied to `target/jars-pr4536-78cdd003bf/`, and the two files restored with `git checkout --`. `target/` is ignored by git, so the jars have to be rebuilt after a clean.
- Each Java run is capped at 120 s (`perl -e 'alarm 120; exec @ARGV'`) and 256 MB; stderr is cut at 300 kB.
- On 3.x the status logger writes to stdout, on 2.26.1 to stderr; `Repro` tees both streams and reads the `ERROR`/`WARN` lines from the copy.

## The three configurations

| Mode | File | What is truly wrong in it |
|---|---|---|
| `reporter` | `src/main/config/reporter-log4j2.xml`, the issue's configuration unchanged | `File` without `fileName`, `StringMatchFilter` without `text`, `AppenderRef` without `ref`, and `bogusAttr="1"` on `Console` (the only invalid attribute name) |
| `minimal` | `src/main/config/minimal-log4j2.xml` | one `File` with `fileName=""`; `name`, `append`, `immediateFlush` and its `PatternLayout` are valid |
| `sweep` | `src/main/config/sweep-log4j2.xml` | `Socket` with `port="70000"` (`@ValidPort`), `Socket` with `host="not a host name"` (`@ValidHost`), `Failover` without `Failovers` and `Rewrite` without `AppenderRef` (`@Required` on a factory-method element) |

`Repro` logs one event, shuts down, and checks:

- `config-loaded`: output only the real configuration can produce. `reporter`: `target/host.log` is created by the `RandomAccessFile` appender. `minimal` and `sweep`: the event is in `<mode>-app.log` with the configuration's own prefix (`MIN4488 hello`, `SWP4488 hello`).
- `validation-error-reported`: a status line names the attribute that is truly wrong.
- `control-truly-invalid-reported`: `Console:bogusAttr` is reported (`reporter` only).
- `no-valid-attribute-or-element-reported`: no `contains invalid attributes` / `contains an invalid element or attribute` / `has no field or parameter that matches element` line names anything else.

## Results

| Column | `reporter` | `minimal` | `sweep` |
|---|---|---|---|
| 3.0.0-beta3 | FAIL, 12 status lines, 7 valid names reported | FAIL, 6 lines, 5 reported | FAIL, 21 lines, 13 reported |
| `main` `f8fe2dedd2` | FAIL, 15 status lines, 9 valid names reported | FAIL, 6 lines, 5 reported | FAIL, 21 lines, 13 reported |
| 2.26.1 | PASS, 8 lines, only `Console:bogusAttr` | PASS, 3 lines, none | PASS, 8 lines, none |
| PR #4536 `78cdd003bf` | PASS, 9 lines, only `Console:bogusAttr` | PASS, 3 lines, none | PASS, 12 lines, none |

`config-loaded` passes in all twelve cells. Per-mode files under `output/<column>/`: `<mode>-result.txt` (the checks and the status lines, first line of each), `<mode>-stdout.txt`, `<mode>-status.txt`, `classpath.txt`.

`minimal` on `main` `f8fe2dedd2` (`output/main-f8fe2dedd2/minimal-result.txt`, exception text cut):

```
status: ERROR The parameter is null or empty: fileName
status: ERROR Could not configure plugin element File: ...ConstraintValidationException: Validation failed for fileName (source: private java.lang.String org.apache.logging.log4j.core.appender.FileAppender$Builder.fileName) and value
status: ERROR File contains invalid attributes "name", "append", "immediateFlush"
status: ERROR appender File has no field or parameter that matches element PatternLayout
status: ERROR Skipping null child object with name File in element Appenders
status: ERROR Appenders has no field or parameter that matches element File
reported-as-invalid: [File:name, File:append, File:immediateFlush, File:<PatternLayout>, Appenders:<File>]
PASS config-loaded: 'MIN4488 hello' in minimal-app.log
PASS validation-error-reported: a status line names 'fileName'
FAIL no-valid-attribute-or-element-reported: falsely reported [File:name, File:append, File:immediateFlush, File:<PatternLayout>, Appenders:<File>]
RESULT minimal FAIL
```

The same configuration on 2.26.1 (`output/2.26.1/minimal-result.txt`):

```
status: ERROR The parameter is null: fileName
status: ERROR Could not create plugin of type class org.apache.logging.log4j.core.appender.FileAppender for element File
status: ERROR Null object returned for File in Appenders.
reported-as-invalid: []
RESULT minimal PASS
```

`reporter` on `main` `f8fe2dedd2` prints the 15 lines quoted in the issue, in the same order. On 3.0.0-beta3 it prints 12: the three `StringMatchFilter` lines are missing because `text` became `@Required` on `main` only (#4153). There `target/host.log` is created but stays empty, which is why the `reporter` marker is the file and not its content.

`sweep` on 2.26.1 prints no error for the `Rewrite` appender without an `AppenderRef`; `main` rejects it with `No appender references defined for RewriteAppender`. That is a difference in what is validated, not in what is reported, and is not part of this issue.

## Mechanism

On `main` `f8fe2dedd2`:

- `log4j-plugins`, `DefaultInstanceFactory.injectField` (`:410`) and `getArgumentFactory` (`:224`) validate each field or argument right after it is resolved, and `ConfigurableInstanceFactory.validate` (`:176`) throws `ConstraintValidationException` at the first failure. Attributes are removed from the node only as they are read (`AbstractAttributeFactoryResolver:66`), so every attribute after the failing one stays on the node. Builder fields are visited subclass first (`BeanUtils.getInjectableFields`, `:99-109`), which is why `name` and the layout of a `File` are left over.
- `log4j-core`, `ConfigurationProcessor.instantiate` catches the exception, logs `Could not configure plugin element` and returns `null` (`:111-113`); `processNodeTree` then runs `verifyAttributesConsumed` and `verifyChildrenConsumed` anyway (`:77-78`), which report the leftovers as invalid.
- `log4j-plugins`, `PluginElementFactoryResolver.findChildElements` logs `Skipping null child object` and continues before `iterator.remove()` (`:84-89`), so the parent's `verifyChildrenConsumed` reports the failed element once more.

On 2.x (`4a6005db8f`), `PluginBuilder.injectFields` reads every field first, validates them together (`:204`) and throws before `checkForRemainingAttributes()` and `verifyNodeChildrenUsed()` (`:208-212`).
