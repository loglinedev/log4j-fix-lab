# Issue #4279 — `ThrowableStackTraceRenderer` throws `NullPointerException` when `Throwable.getCause()` returns different instances

**reproduced on 2.26.1**: `logger.error("Error", e)` with an exception whose `getCause()` returns a new `Throwable` on each call fails in `%ex`, `%xEx` and `%rEx` with `NullPointerException: Cannot read field "stackTrace" because "metadata" is null` at `ThrowableStackTraceRenderer.renderStackTraceElements(ThrowableStackTraceRenderer.java:154)`.
**real issue: yes** — fixed by PR #4303 "Fix Pattern Layout's stack trace rendering for non-idempotent `Throwable::getCause`" (merge commit `9bcbf7e1603e9e1b50a0fcc489f065f001d7c1c7`, 2026-09-17, unreleased: no tag contains it); gone on `origin/2.x` `4a6005db8f`.

Issue: https://github.com/apache/logging-log4j2/issues/4279 (CLOSED 2026-09-17, closed by #4303) · reporter's versions: 2.25.3, 2.26.0, 2.26.1, Java 25, Windows 11
Run on 2026-12-04, macOS, Java 17.0.14. No issue review file exists under the maintainer's private review notes; the fix has a note there, `pr-04303-fix-nullpointerexception-in-throwablestacktracerenderer-for.md`.

## Layout

- `log4j-issue-4279-repro.zip` — the archive that was in this folder since 2026-09-01, kept as it is
- `from-zip/log4j-issue-4279-repro/` — the archive unpacked, untouched. Its four files were read before anything ran; its `run.sh` (an unbounded `mvn compile exec:exec`) was not run
- `log4j-issue-4279-repro/` — the standard layout: `src/` copied from the archive unchanged, a `pom.xml` without the exec plugin, and a `run.sh <version-or-jar-dir> [label]` with caps (60 s, `-Xmx256m -Xss512k`, 100 MB file-size limit, 20 kB of output kept)
- `output/<label>/result.txt` — what each run printed; `out-<conv>.head.txt` — the first lines each appender wrote, without the `at` frames
- `target/head-jars/` — `log4j-api`, `log4j-core`, `log4j-layout-template-json` `2.27.0-SNAPSHOT` built from `origin/2.x` `4a6005db8f`
  (`git merge-base --is-ancestor 9bcbf7e160 4a6005db8f` is true) with
  `./mvnw -pl log4j-layout-template-json -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true`

## Commands

```bash
cd log4j-issue-4279-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars 2.x-head-4a6005db8f
```

## Scenarios

`Main` logs six exceptions through five `File` appenders: `%ex` (`EX`, `ignoreExceptions="false"`), `%ex` with the default
`ignoreExceptions` (`EXQ`), `%xEx`, `%rEx`, and `JsonTemplateLayout` with `EcsLayout.json`. `THROWN` means the logging call threw
to the caller, `FAIL` means a status logger `ERROR` was recorded, `PASS` means neither.

| Case | The exception |
|---|---|
| `stable-cause` | control: `new Exception("Exception", new Throwable("Throwable"))` |
| `unstable-cause` | the reporter's case: `getCause()` returns `new Throwable("Throwable")` on every call |
| `wrapped-unstable` | the same, as the cause of a normal exception |
| `late-cause` | `getCause()` returns `null` on the first call and a new `Throwable` afterwards |
| `unstable-stacktrace` | `getStackTrace()` returns a new array on every call |
| `unstable-cause-chain` | `getCause()` returns a new exception of the same kind on every call, at every depth: a chain with no end |

## Results

| Case | Converter | 2.26.1 | `origin/2.x` `4a6005db8f` |
|---|---|---|---|
| `stable-cause` | all five | PASS | PASS |
| `unstable-cause` | `%ex`, `%xEx`, `%rEx` | **THROWN** `NullPointerException: Cannot read field "stackTrace" because "metadata" is null` at `ThrowableStackTraceRenderer.renderStackTraceElements(ThrowableStackTraceRenderer.java:154)` | PASS |
| `unstable-cause` | `%ex`, default `ignoreExceptions` | **FAIL**, the same `NullPointerException` on the status logger; the event is lost | PASS |
| `wrapped-unstable` | `%ex` (both), `%xEx`, `%rEx` | the same `NullPointerException` | PASS |
| `late-cause` | `%ex` (both), `%xEx`, `%rEx` | the same `NullPointerException` | PASS |
| `unstable-stacktrace` | all five | PASS | PASS |
| `unstable-cause`, `wrapped-unstable`, `late-cause` | `JsonTemplateLayout` | PASS | PASS |
| `unstable-cause-chain` | `%ex` | THROWN `StackOverflowError` (FAIL with the default `ignoreExceptions`) | the same |
| `unstable-cause-chain` | `%xEx`, `%rEx` | THROWN `OutOfMemoryError: Java heap space` | the same |
| `unstable-cause-chain` | `JsonTemplateLayout` | THROWN `StackOverflowError` | the same |
| lines written by `EX` / `EXQ` / `XEX` / `REX` | | 12 / 12 / 12 / 12 | 92 / 92 / 98 / 92 |

On `origin/2.x` the reporter's exception is written as `org.apache.logging.repro.Main$1: Exception` followed by
`Caused by: java.lang.Throwable: Throwable` (`output/2.x-head-4a6005db8f/out-ex.head.txt`).

The reporter's trace names line 158 and the field `stackLength`; on 2.26.1 it is line 154 and `stackTrace`, the same method.

## Mechanism

The renderer walks the cause chain twice: once to collect per-throwable metadata into a map keyed by the throwable, once to
render. When `getCause()` hands out a new object on the second walk, the lookup finds no metadata and the `null` is
dereferenced. On `origin/2.x` the three unstable-cause cases render.

## Left as it is on both versions

`unstable-cause-chain`: a cause chain that never ends still exhausts the stack or the heap (here 512 kB and 256 MB) on 2.26.1
and on `origin/2.x`, in the Pattern Layout converters and in `JsonTemplateLayout`. It is not the reporter's case.

## Not run

Java 25 and Windows (the reporter's platform); 2.24.3, which the reporter says logs the exception; the 3.x column.
