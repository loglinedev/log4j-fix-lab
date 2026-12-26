# PR #4245 — treat null parameters as empty in `CsvParameterLayout`

**bug shown on 2.26.1, gone on 2.x `4a6005db8f` (2.27.0-SNAPSHOT):** a message whose `getParameters()` is `null` makes `CsvParameterLayout` throw `NullPointerException` and the event is lost on 2.26.1; on the head it writes an empty record.
**PR state:** MERGED into `2.x` on 2026-08-27, merge commit `abcb38f9ccbe52542b660f939cef4066b6012c66`
**First release with it:** unreleased (`git tag --contains abcb38f9c` is empty; the merge commit is an ancestor of `origin/2.x` `4a6005db8f`)
**Review file:** the maintainer's private review notes
**Linked issue:** #4243, folder `../issue-4243/` (existed; completed with the verdict lines and the head column)

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · commons-csv 1.14.1

https://github.com/apache/logging-log4j2/pull/4245

Written by hand in the standard layout; the generated `../issue-4243/` project runs one scenario through Maven and has no per-message output.

## What runs

`src/main/resources/pr4245.xml` has two `File` appenders on the root logger: `<CsvParameterLayout format="Default"/>`
and `<CsvParameterLayout format="Default" nullString="NULL"/>`. `src/main/java/repro/Repro.java` logs 14 messages
one after the other and, after each, prints the bytes that were added to each file (`\r\n` made visible) and what the
status logger reported. `2.x-4a6005db8f` is `log4j-api` and `log4j-core` built in the worktree at `origin/2.x`
(`./mvnw -t <scratch toolchains> -pl log4j-1.2-api -am clean package -DskipTests`), copied to
`log4j-pr-4245-repro/target/jars/2.x-4a6005db8f/`; nothing installed.

## Commands

```bash
cd log4j-pr-4245-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
JAR_DIR=target/jars/2.x-4a6005db8f ~/apache/log4j-wt/mvn1 ./run.sh 2.x-4a6005db8f
RESULT=result-threadlocals-off JAVA_OPTS=-Dlog4j2.enableThreadlocals=false ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
RESULT=result-threadlocals-off JAVA_OPTS=-Dlog4j2.enableThreadlocals=false JAR_DIR=target/jars/2.x-4a6005db8f ~/apache/log4j-wt/mvn1 ./run.sh 2.x-4a6005db8f
```

## Results

Line written, as `default format` / `nullString="NULL"`. "NPE" means nothing was written to either file and the status
logger printed `ERROR An exception occurred processing Appender … <- java.lang.NullPointerException: Cannot read the array length because "values" is null`; nothing is thrown to the caller.

| # | Message | 2.26.1 | 2.x `4a6005db8f` |
|---|---|---|---|
| 01 | `logger.info("plain text")`, default `ReusableMessageFactory` | `\r\n` / `\r\n` | `\r\n` / `\r\n` |
| 01 | the same with `-Dlog4j2.enableThreadlocals=false` (`ParameterizedMessageFactory`) | **NPE** | `\r\n` / `\r\n` |
| 02 | `new SimpleMessage("plain text")` | **NPE** | `\r\n` / `\r\n` |
| 03 | `logger.info("{} {} {}", 1, 2, "Bob")` | `1,2,Bob\r\n` / `1,2,Bob\r\n` | same |
| 04 | `logger.info("{} {} {}", 1, null, "Bob")` | `1,,Bob\r\n` / `1,NULL,Bob\r\n` | same |
| 05 | `logger.info("{}", (Object) null)` | `\r\n` / `NULL\r\n` | same |
| 06 | `new ParameterizedMessage("{} {} {}", 1, null, "Bob")` | `1,,Bob\r\n` / `1,NULL,Bob\r\n` | same |
| 07 | `new ParameterizedMessage("text", (Object[]) null)` | **NPE** | `\r\n` / `\r\n` |
| 08 | `new ParameterizedMessage("text", new Object[0])` | `\r\n` / `\r\n` | same |
| 09 | `new ObjectArrayMessage(1, 2, "Bob")` | `1,2,Bob\r\n` / `1,2,Bob\r\n` | same |
| 10 | `new ObjectArrayMessage(1, null, "Bob")` | `1,,Bob\r\n` / `1,NULL,Bob\r\n` | same |
| 11 | `new ObjectArrayMessage((Object[]) null)` | `\r\n` / `\r\n` | same |
| 12 | `new ObjectArrayMessage()` | `\r\n` / `\r\n` | same |
| 13 | custom `Message` with `getParameters() == null` | **NPE** | `\r\n` / `\r\n` |
| 14 | `logger.info("{} {} {}", 4, 5, "after")`, after the failures | `4,5,after\r\n` | same |

Full output in `output/<version>/result.txt` and `output/<version>/result-threadlocals-off.txt`. With thread locals off
only row 01 differs from the default run, on 2.26.1; the head output is identical in both runs.

What the table shows besides the fix:

- A `null` **element** was never the problem: rows 04, 05, 06 and 10 are the same on both versions, and `nullString`
  applies to them only. The fix is about a `null` **array**.
- On the head a message without a parameter array writes an empty record (the record separator alone), with and
  without `nullString`; `nullString` is not applied to it.
- The appender keeps working after an NPE on 2.26.1 (row 14).

## Mechanism

`CsvParameterLayout.toSerializable` passed `message.getParameters()` straight to `CSVFormat.printRecord(Appendable, Object...)`,
which reads `values.length`. The head passes `Constants.EMPTY_OBJECT_ARRAY` when the array is `null`. `SimpleMessage`,
`ParameterizedMessage` built with a `null` array and any custom `Message` return `null`; `ReusableSimpleMessage` and
`ObjectArrayMessage` return an empty array, which is why rows 01 (default factory) and 11 never failed.

## Against the review file

One point differs. The review says the bug is reachable because "`logger.info("hello")` produces a `SimpleMessage`,
whose `getParameters()` returns `null`". In this run, with default settings, `logger.info("plain text")` goes through
`ReusableMessageFactory` and already writes an empty record on 2.26.1 (row 01). It fails only with
`-Dlog4j2.enableThreadlocals=false` (or wherever thread locals are off, such as a web application), or with a
message object that returns `null`. The fix itself and the empty-record output are as the review describes.

## Not run

- `main` (3.x): the review says the `log4j-csv` copy has the same unguarded call; not checked here, this folder is the 2.x PR.
- Other CSV formats (`Excel`, `MySQL`, …) and other commons-csv versions.
