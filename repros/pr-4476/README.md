# PR #4476 — Limit JSON reader nesting depth

https://github.com/apache/logging-log4j2/pull/4476 (vitoriabentes, base `2.x`, head `56c98404d4`), for issue #4463. The issue's own repro is in `../issue-4463/`; this folder runs the same cases plus three that belong to the review.

`JsonReader`, the parser JSON Template Layout uses for its templates, recursed with no depth count, so a template nested a few thousand levels deep ended in `StackOverflowError`. The PR counts the levels in `readArray()` / `readObject()` and throws `IllegalArgumentException("maximum JSON nesting depth of 128 exceeded")` at level 129.

## Commands


Written by hand in the standard layout. The pack commands (`oss run --pack ... repro` / `pr --checkout --install`) were not used: this run shares an 8 GB machine with another review, every Maven and Java call goes through the one-at-a-time lock `~/apache/log4j-wt/mvn1`, and `mvn install` is not allowed in it.

```bash
cd log4j-pr-4476-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1                         # last release
~/apache/log4j-wt/mvn1 ./run.sh ../target/head-jars 2.x-PR4476-56c98404d4
```

`run.sh <version | jars dir> [label] [quick]`. With a directory, third-party jars resolve at 2.26.1 and `log4j-api`, `log4j-core` and `log4j-layout-template-json` are replaced by the jars in the directory; the script stops if one of the three is missing. `output/<label>/classpath.txt` lists the Log4j jars actually used. Standard error is cut at 20 000 bytes into `status.txt`.

Head jars: `target/head-jars/` holds the three `2.27.0-SNAPSHOT` jars built from the PR head. `target/` is git-ignored; rebuild with `gh pr checkout 4476` in a clone, `./mvnw -pl log4j-layout-template-json -am package -DskipTests`, then copy `log4j-api/target/`, `log4j-core/target/` and `log4j-layout-template-json/target/` `*-2.27.0-SNAPSHOT.jar` there.

The short pass was run once, in `../issue-4463/` (`run.sh 2.26.1 2.26.1-quick quick`), before the full runs here.

## Results


JDK 17.0.14, macOS aarch64, default thread stack; every case runs in a new thread. "Depth" is the total nesting of the document.

| Case | 2.26.1 | PR head `56c98404d4` |
|---|---|---|
| `JsonReader.read`, arrays or objects, depth 128 | parsed | parsed |
| depth 129 | parsed | `IllegalArgumentException: maximum JSON nesting depth of 128 exceeded` |
| depth 1000 | parsed | same `IllegalArgumentException` |
| depth 5000 ("a few thousand levels") | **`StackOverflowError`** | same `IllegalArgumentException` |
| depth 100000 | **`StackOverflowError`** | same `IllegalArgumentException` |
| `JsonTemplateLayout.newBuilder().setEventTemplate(...)`, depth 128 | layout built | layout built |
| same, depth 129 | layout built | `RuntimeException: failed parsing template`, root cause the `IllegalArgumentException` |
| same, depth 5000 and 100000 | **`StackOverflowError`** thrown to the caller | same `RuntimeException` |
| `log4j2.xml` with that template, depth 128 | JSON line printed, 0 status errors | JSON line printed, 0 status errors |
| same, depth 129 | JSON line printed, 0 status errors | 2 status errors ("Could not create plugin of type class ...JsonTemplateLayout", cause "maximum JSON nesting depth of 128 exceeded"); the appender falls back to its default layout and prints `hello at depth 129` |
| same, depth 100000 | 2 status errors with `java.lang.StackOverflowError`; the appender falls back to its default layout | 2 status errors with the `IllegalArgumentException`; same fallback |

Extra cases, this folder only:

| Case | 2.26.1 | PR head `56c98404d4` | Reads as |
|---|---|---|---|
| `JsonReader.read`, 1000 sibling containers at depth 4 | parsed | parsed | the limit counts depth, not the number of containers; this is the case the PR's own tests do not have |
| `JsonWriter.writeValue`, nested `List` depth 128 and 129 | written | written | the writer has no limit and the PR does not add one |
| `JsonWriter.writeValue`, nested `List` depth 100000 | `StackOverflowError` | `StackOverflowError` | unchanged by the PR; the writer's input is an object the application logs, not configuration |
| JDK `List.toString()` on the same object | `StackOverflowError` | `StackOverflowError` | the JDK behaves the same on that object |

The two writer rows are a lead for the maintainers recorded in the review file; they are not for a public comment or issue.

## Mechanism


`readToken()` calls `readArray()` or `readObject()` for `[` or `{`, and those call `readToken()` for every element: two Java frames per nesting level, with nothing counting the levels. On this JVM the default stack holds between 1000 and 5000 levels. The PR adds a counter that both methods raise on entry and lower on exit, and throws `IllegalArgumentException` at level 129.

Through a configuration file the `StackOverflowError` does not reach the application on 2.26.1: the plugin builder reports it on the status logger and the appender carries on with its default layout. Through the builder API it does reach the caller, because `TemplateResolvers.ofTemplate` catches `Exception`, not `Error`.
