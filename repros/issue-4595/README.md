# Issue #4595 — `JsonTemplateLayout` not found on the module path unless its module is added as a root module

**Verdict: reproduced on 2.26.1. It is a docs gap.** With the three jars on `--module-path` and an application module that requires only `org.apache.logging.log4j`, the configuration fails with `Console contains an invalid element or attribute "JsonTemplateLayout"`. Adding `--add-modules org.apache.logging.log4j.layout.template.json` fixes it, and so does running on the class path. The manual says adding the dependency "is enough".

Issue: https://github.com/apache/logging-log4j2/issues/4595 · no PR.
Run on 2026-12-25T07:03:43Z, macOS (`Darwin arm64`), `openjdk version "17.0.14" 2025-01-21`. Review: the maintainer's private review notes.

## Layout

- `log4j-issue-4595-repro/pom.xml`: `log4j-api`, `log4j-core` and `log4j-layout-template-json` of one version. It is used only to resolve a release that is not in `~/.m2` yet
- `log4j-issue-4595-repro/run.sh <version> [label]`: copies the three jars into a gitignored `target/work-*/lib`, compiles the module with `javac`, and runs the three rows
- `log4j-issue-4595-repro/src/main/java/module-info.java`, `src/main/java/example/Main.java` and `src/main/resources/log4j2.xml`: the reporter's three files from the issue. The only change is `static void main()` → `public static void main(String[] args)`, because JDK 17 has no instance main
- `output/<label>/result.txt`: what each row printed
- `output/<label>/modules.txt`: `--show-module-resolution` (log4j lines) and `jar --describe-module` of each jar

Written by hand. The reporter's build is Gradle `application` with `mainModule`. The same module path is driven here with plain `javac`/`java`.

## Scenarios

| Row | Command (in `target/work-*/`) |
|---|---|
| M1 | `java --module-path lib:out -m example/example.Main` |
| M2 | `java --module-path lib:out --add-modules org.apache.logging.log4j.layout.template.json -m example/example.Main` |
| C1 | `java -cp 'lib/*:out' example.Main` |

## Results

| Row | 2.26.1 |
|---|---|
| M1 | `main ERROR Console contains an invalid element or attribute "JsonTemplateLayout"`, then `Hello!` without the JSON layout |
| M2 | `{"@timestamp":…,"ecs.version":"1.2.0","log.level":"INFO","message":"Hello!",…}` |
| C1 | `{"@timestamp":…,"ecs.version":"1.2.0","log.level":"INFO","message":"Hello!",…}` |

Deterministic: every run gives the same result.

## Why (from `output/2.26.1/modules.txt`)

- `example requires org.apache.logging.log4j`. Then `org.apache.logging.log4j binds org.apache.logging.log4j.core` through `uses org.apache.logging.log4j.spi.Provider`
- `org.apache.logging.log4j.core` has `uses` only for `ContextDataProvider` and `WatchEventService`
- `org.apache.logging.log4j.layout.template.json` has no `provides` clause, and no resolved module requires it, so it is not in the module graph. Log4j's plugin scan cannot see a module that is not resolved

## What the docs say

- `src/site/antora/modules/ROOT/pages/manual/json-template-layout.adoc:42` on `origin/2.x` `ea152e344e`: "Adding `log4j-layout-template-json` artifact to your list of dependencies is enough to enable access to JSON Template Layout in your Log4j configuration:"
- The same sentence is at `:40` on `origin/main` `f8fe2dedd2`
- `git grep -il "module-path\|add-modules" -- src/site` finds no match on either branch

## Commands

```bash
cd log4j-issue-4595-repro
./run.sh 2.26.1
```

## Not covered here

- 3.x (`main`, `3.0.0-SNAPSHOT`): not run, although the docs sentence is the same
- `2.27.0-SNAPSHOT` from `origin/2.x`: not built (no `mvn install`). Only the 2.26.1 release jars were run
- The reporter's Gradle `application` plugin and JDK 25: not run. JDK 17 with plain `javac`/`java` was used
- Other plugin-only modules on the module path (e.g. other layouts or appenders in their own artifacts): not checked
