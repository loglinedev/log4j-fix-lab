# Issue #4225 — Consider making plugin builds less chatty

**reproduced on 2.26.1**: compiling one `@Plugin` class prints the reporter's two lines, `Note: GraalVmProcessor: writing GraalVM metadata for 1 Java classes to …` and `Note: PluginProcessor: writing plugin descriptor for 1 Log4j Plugins to …`, with nothing in them that names Log4j, and `-Alog4j.plugin.processor.minAllowedMessageKind=WARNING` removes only the second.
**real issue: yes**: both halves of the request are visible in the compiler output. With PR #4228 (merge commit `bf873ae58e`) every message starts with `[Log4j] ` and the option silences both processors, but the default still prints the same lines; on the 2.x head `4a6005db8f`, which also has #4256, a default compile prints nothing.

Issue: https://github.com/apache/logging-log4j2/issues/4225 (closed as completed on 2026-09-26) · PR: https://github.com/apache/logging-log4j2/pull/4228 (merged, `bf873ae58e`, unreleased)
Run on 2026-12-04, macOS, javac 17.0.14. Review of the PR: the maintainer's private review notes.

This folder is made from the reproduction of `../pr-4228/`: the same `run.sh`, source and outputs, copied. The head jars are in `../pr-4228/target/`; how they were built is in that README.

## Command

```bash
cd log4j-issue-4225-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../../pr-4228/target/merge-jars-bf873ae58e merge-commit-bf873ae58e
~/apache/log4j-wt/mvn1 ./run.sh ../../pr-4228/target/head-jars-4a6005db8f 2x-head-4a6005db8f
```

The reporter's build is Gradle with 12 plugin classes; this is `javac` with one, which prints the same two diagnostics.

## Results

Lines of compiler output for a compile with the GraalVM ids set (case B) and without any option (case A):

| | 2.26.1 | merge commit `bf873ae58e` (#4228) | 2.x head `4a6005db8f` (#4228 and #4256) |
|---|---|---|---|
| B, default | 2 notes, no `[Log4j]` | 2 notes, both `[Log4j]` | 0 |
| A, default, no GraalVM ids | 7 lines (ids warning and 2 notes), no `[Log4j]` | 7 lines, 3 with `[Log4j]` | 0 |
| D, `minAllowedMessageKind=WARNING` | 1: the `GraalVmProcessor` note stays | 0 | 0 |
| C, `minAllowedMessageKind=NOTE` | 2 notes | 2 notes, both `[Log4j]` | 2 notes, both `[Log4j]` |

The full seven-case table and the mechanism are in `../pr-4228/README.md`; the outputs are in `output/<label>/result.txt`.
