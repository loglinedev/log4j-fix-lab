# Issue #3282: `%xEx` calls `loadClass` for generated class names in a stack trace, and the class loader keeps one lock entry per name

https://github.com/apache/logging-log4j2/issues/3282

Issue description: #3282 · last edited never

Module: `log4j-core`, Pattern Layout exception converters. On 2.24.1 the class lookup is in `org.apache.logging.log4j.core.impl.ThrowableProxy`. Since 2.25.0 it is in `org.apache.logging.log4j.core.pattern.ThrowableExtendedStackTraceRenderer` (`loadClass`).

Written by hand in the layout of the other folders: the run needs the Nashorn engine of a JDK 8 and reads the class loader lock table.

## Reporter's input

`log4j-issue-3282-repro/src/main/java/ReachRepro.java` holds the reporter's `TestJsEngine` loop: `nashorn.option.class.cache.size=0`, `engine.eval(content)`, then `invokeFunction("test")`, and `error(message, exception)` on each `ScriptException`.

Changed from the issue:

- The loop ends after a given number of iterations. The reporter's loop is `while (true)`.
- The logger is the Log4j API `Logger`. The reporter logs through `org.slf4j.Logger`, and the issue does not name the SLF4J binding or its version.
- The heap is `-Xmx256m`. The reporter used `-Xms10m -Xmx10m`.

Not taken from the issue, because the issue does not give it: the Log4j configuration file. The pattern `%d [%t] %p %c{1.} - %m%n` is built from the shape of the reporter's log lines.

The reporter ran JDK 1.8.0_331 on Windows 10. The runs here use Zulu 1.8.0_504 on macOS aarch64.

## Layout

- `log4j-issue-3282-repro/reach.sh`: writes one `log4j2.xml` per setting, runs `ReachRepro` in a new JVM per run
- `log4j-issue-3282-repro/src/main/java/ReachRepro.java`: the loop and the measurement
- `output/reach-<version>/result.txt`: one line per run
- `output/reach-<version>/<setting>.log4j2.xml`: the configuration of the setting
- `output/reach-<version>/<setting>.app-log-head.txt`: the first 3000 bytes of the log file of the last run

## Real configuration, settings (2026-12-29)

```bash
cd log4j-issue-3282-repro
export JAVA_HOME=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
WRAP=~/apache/log4j-wt/mvn1 ./reach.sh target/release-2.26.1 2.26.1 1000 5
WRAP=~/apache/log4j-wt/mvn1 ./reach.sh target/release-2.24.1 2.24.1 1000 5
```

`target/release-<version>/` holds the two release jars copied from `~/.m2/repository`. The SHA-1 of each equals the `.jar.sha1` file on Maven Central.

| Jar | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-api-2.24.1.jar` | `6e77bb229fc8dcaf09038beeb5e9030b22e9e01b51b458b0183ce669ebcc92ef` |
| `log4j-core-2.24.1.jar` | `00bcf388472ca80a687014181763b66d777177f22cbbf179fd60e1b1ac9bc9b0` |

Each run: an XML configuration with a `File` appender and a `PatternLayout`, one thread, 1000 iterations of the reporter's loop, no sleeps, no test hooks, `-Xmx256m`. The program reads `ClassLoader.parallelLockMap` of the application class loader and of its parent (the extension class loader, which holds `nashorn.jar`) after iteration 500 and after iteration 1000. The read is by reflection and only measures. Every run wrote 1000 "Script execution exception" events to the file.

"grows" = both lock tables gained 500 or 501 entries in the last 500 iterations, one per iteration, in every run. "flat" = both gained 0 in every run.

| `PatternLayout` setting | 2.26.1 | 2.24.1 (reporter's version) |
|---|---|---|
| `%d [%t] %p %c{1.} - %m%n`, no exception converter (the default) | flat, 5 of 5 | grows, 5 of 5 |
| same pattern, `alwaysWriteExceptions="false"` | flat, 5 of 5 | flat, 5 of 5 |
| `%xEx` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{full}` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{filters(jdk.nashorn.internal.scripts)}` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{short}` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{3}` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{separator(\|)}` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{suffix(%p)}` | grows, 5 of 5 | grows, 5 of 5 |
| `%xEx{none}` | flat, 5 of 5 | grows, 5 of 5 |
| `%xEx{short.message}` | flat, 5 of 5 | grows, 5 of 5 |
| `%ex` | flat, 5 of 5 | flat, 5 of 5 |
| `%rEx` | flat, 5 of 5 | grows, 5 of 5 |

The used heap after three `System.gc()` calls is in `result.txt` as `heapAfterGcKB`. In the "grows" cells it rose by 32 to 270 KB over the last 500 iterations. In the "flat" cells it moved between -200 and +33 KB.

`result.txt` is appended to. The first pass was cut after `xEx-suffix` (run 4 of 5 on 2.26.1, before run 1 on 2.24.1) by an output limit on the calling command, and a second pass ran `xEx-suffix`, `ex` and `rEx` again on both versions. The table counts the second pass for those three.

Workaround on 2.26.1, from the table: leave the exception converter out of the pattern (the default has been `%ex` since 2.25.0), or write `%ex` or `%rEx`. `%xEx{filters(jdk.nashorn.internal.scripts)}` does not avoid it.

Not run:

- A run to `OutOfMemoryError`: not run: every run here has `-Xmx256m` and ends after 1000 iterations.
- The SLF4J binding: not run: the issue does not name it.
- JDK 11 or later with the standalone Nashorn engine: not run.
- JDK 1.8.0_331 on Windows 10: not run: not on this machine.
- Other layouts, `AsyncAppender` and asynchronous loggers: not run.
- 3.x: not run.

## Mechanism

`%xEx` adds the JAR name and version to each stack frame. For a frame whose class it does not find on the execution stack it calls `ClassLoader.loadClass(name)`. Nashorn gives each compiled script a new class name (`jdk.nashorn.internal.scripts.Script$Recompilation$<n>$…`), and `loadClass` adds one entry per name to the lock table of a parallel-capable class loader, which is never removed ([JDK-8037342](https://bugs.openjdk.org/browse/JDK-8037342)).
