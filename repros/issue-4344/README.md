# Issue #4344 — `%m{html}` silently drops the message

**Verdict: reproduced on 2.26.1. The head of the closed PR #4396 (`f329cd84cc`) fixes it. `origin/2.x` (`4a6005db8f`) fixes it too, through #4371 (`79d4a2d5ad`), which is not in any release yet (first release: 2.27.0).**
With the reporter's configuration, `logger.info("Hello")` prints `[INFO] ` on 2.26.1 and `[INFO] Hello` on both builds.

https://github.com/apache/logging-log4j2/issues/4344 · created 2026-12-04 during the retrospective review of PR #4396

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4344` has no scenario source for this issue.

## Reporter's input

Unchanged from the issue, in `log4j-issue-4344-repro/src/main/resources/log4j2.xml`:

```xml
<Console name="CONSOLE">
  <PatternLayout pattern="[%p] %m{html}%n"/>
</Console>
```

and `logger.info("Hello")` in `Repro.java`. Reporter's version: 2.26.1 (and `2.x` at `d631e82`).

## Commands

```bash
cd log4j-issue-4344-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-f329cd84cc pr-4396-head-f329cd84cc
~/apache/log4j-wt/mvn1 ./run.sh head target/jars-2x-4a6005db8f origin-2.x-4a6005db8f
```

`run.sh <version> [label]` resolves a release from Maven Central; `run.sh head <jar dir> <label>` uses the `log4j-api` and `log4j-core` jars of a local build. Outputs: `output/run-<label>.txt`. The jar directories are copies of the ones in `../pr-4396/log4j-pr-4396-repro/target/`; that folder's README says how to rebuild them.

## Results

| Step | Case | 2.26.1 | PR #4396 head `f329cd84cc` | `origin/2.x` `4a6005db8f` |
|---|---|---|---|---|
| 1. reporter's steps (`Repro`) | `[%p] %m{html}%n`, `logger.info("Hello")` | `[INFO] ` FAIL | `[INFO] Hello` PASS | `[INFO] Hello` PASS |
| 2. minimal (`Minimal`) | `%m{html}`, `Hello` | empty FAIL | `Hello` PASS | `Hello` PASS |
| 2. minimal | `%msg{html}`, `%message{html}`, `%m{HTML}` | empty FAIL, all three | PASS | PASS |
| 2. minimal | control `%m` | `Hello` PASS | PASS | PASS |
| 2. minimal | `%m{html}`, `<b>a & b</b>` | empty FAIL | `&lt;b&gt;a &amp; b&lt;/b&gt;` PASS | PASS |

## Mechanism

`MessagePatternConverter.loadMessageRenderer` returns an `HtmlTextRenderer` for the option `html`. Both `render` methods of that class were empty stubs since 2016 (`d7f9d95191`), so `RenderingPatternConverter.format` formatted the message into a working builder and appended nothing to the output. No status message is written.
