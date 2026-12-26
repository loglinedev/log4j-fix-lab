# PR #4228 — Extend plugin processor message filtering and add `[Log4j]` prefixes

**Verdict: bug shown on 2.26.1, gone on the merge commit `bf873ae58e` and on the 2.x head `4a6005db8f`: on 2.26.1 `GraalVmProcessor` ignores `-Alog4j.plugin.processor.minAllowedMessageKind` and no processor message says it comes from Log4j; with the PR both processors obey the option and every message starts with `[Log4j] `. The default output is not quieter with this PR alone (same 7 lines); that comes later, from #4256.**
State: MERGED into `2.x`, merge commit `bf873ae58e75cb2296ad29c8df9691793e3f3dcf` (an ancestor of `origin/2.x` `4a6005db8f`, checked with `git merge-base --is-ancestor`).
Release: unreleased (no `rel/` tag contains it).
Review file: the maintainer's private review notes
PR: https://github.com/apache/logging-log4j2/pull/4228 · issue: https://github.com/apache/logging-log4j2/issues/4225 (`../issue-4225/`) · run on 2026-12-04, macOS, javac 17.0.14.

Written by hand in the standard layout: the observable is compiler output, so `run.sh` calls `javac` directly with `log4j-api` and `log4j-core` on the class path, where both processors are found through `META-INF/services/javax.annotation.processing.Processor`.

## Command

```bash
cd log4j-pr-4228-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/merge-jars-bf873ae58e merge-commit-bf873ae58e
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars-4a6005db8f 2x-head-4a6005db8f
```

Three columns, because the 2.x head also contains #4256 (`7f32b34008`, "Switch the default minimum allowed plugin processor message severity from NOTE to ERROR"), which changes the same output. The merge-commit column shows this PR alone.
Both jar directories hold `log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core-2.27.0-SNAPSHOT.jar` built in the worktree, at `bf873ae58e` and at `origin/2.x` `4a6005db8f`
(`./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dcyclonedx.skip=true`, nothing installed).

`run.sh` compiles `src/main/java/repro/TinyPlugin.java` (one `@Plugin` class with a `@PluginFactory`) seven times. Option names, from the diff: `log4j.plugin.processor.minAllowedMessageKind` (now also in `GraalVmProcessor`'s `@SupportedOptions`), `log4j.graalvm.groupId`, `log4j.graalvm.artifactId`.

## Results

Lines of compiler output / lines carrying `[Log4j]`; every compile exits 0 and writes `Log4j2Plugins.dat` and `reflect-config.json` on every version.

| Case | `javac` options | 2.26.1 | merge commit `bf873ae58e` | 2.x head `4a6005db8f` |
|---|---|---|---|---|
| A | none | 7 / 0: the GraalVM ids warning, `Note: GraalVmProcessor: writing…`, `Note: PluginProcessor: writing…` | 7 / 3: the same three messages, each prefixed | 0 / 0 |
| B | GraalVM ids | 2 / 0: the two notes | 2 / 2 | 0 / 0 |
| C | ids, kind `NOTE` | 2 / 0 | 2 / 2 | 2 / 2 |
| D | ids, kind `WARNING` | **1 / 0: `Note: GraalVmProcessor: writing GraalVM metadata…` still printed** | 0 / 0 | 0 / 0 |
| E | no ids, kind `WARNING` | **6 / 0: the ids warning and the `GraalVmProcessor` note** | 5 / 1: the ids warning only, prefixed | 5 / 1 |
| F | no ids, kind `ERROR` | **6 / 0: the ids warning and the `GraalVmProcessor` note** | 0 / 0 | 0 / 0 |
| G | ids, kind `bogus` | 4 / 0: one "unrecognized value" warning, from `PluginProcessor` only, then both notes | 5 / 4: the warning from both processors, default `NOTE`, then both notes | 3 / 2: the warning from both processors, default `ERROR`, no notes |

The two lines of case B on 2.26.1 are the two lines of the issue:

```
Note: GraalVmProcessor: writing GraalVM metadata for 1 Java classes to `META-INF/native-image/log4j-generated/repro/tiny/reflect-config.json`.
Note: PluginProcessor: writing plugin descriptor for 1 Log4j Plugins to `META-INF/org/apache/logging/log4j/core/config/plugins/Log4j2Plugins.dat`.
```

and on the merge commit:

```
Note: [Log4j] GraalVmProcessor: writing GraalVM metadata for 1 Java classes to `META-INF/native-image/log4j-generated/repro/tiny/reflect-config.json`.
Note: [Log4j] PluginProcessor: writing plugin descriptor for 1 Log4j Plugins to `META-INF/org/apache/logging/log4j/core/config/plugins/Log4j2Plugins.dat`.
```

Full output in `output/<label>/result.txt`, one file per case beside it.

## Mechanism

- 2.26.1: only `PluginProcessor` reads `minAllowedMessageKind` and filters through its `printMessage` helper; `GraalVmProcessor` calls `processingEnv.getMessager().printMessage(…)` directly, so its note and its warning are printed whatever the option says (cases D, E, F).
- The PR gives `GraalVmProcessor` the same option, the same `kind.ordinal() <= minAllowedMessageKind.ordinal()` filter and two `printMessage` helpers, and both helpers in both processors prepend `MESSAGE_PREFIX = "[Log4j] "`.
- The default stays `NOTE` in this PR, so cases A and B print the same number of lines as 2.26.1. The head prints nothing in A and B because #4256 moved the default to `ERROR`; case C shows the notes are still there on request.

## Against the review file

Nothing contradicted. The review's finding, "the default verbosity is unchanged", is what the merge-commit column shows in cases A and B. The review predates #4256, which the head column includes.

## Not run

- A Maven or Gradle build of a plugin project (the reporter's is a Gradle build); `javac` alone prints the same diagnostics.
- An `ERROR`-kind processor message (a builder field without a public setter): it fails the compile on every version and is not what the PR changes.
