# sentry-java #6377 — `Message.getFormat()` deprecation as seen by an appender

https://github.com/getsentry/sentry-java/issues/6377

`sentry-log4j2` reads the unformatted template with `LogEvent.getMessage().getFormat()` in `SentryAppender.captureLog` and
`SentryAppender.createEvent`. Log4j 2.24.0 deprecated the interface method. The repro checks each claim in the issue against real
Log4j releases: when the warning starts, whether concrete classes are affected, what a custom `Message` returns, and what an
appender actually receives for each way of logging.

`Repro.java` attaches a programmatic appender to the root logger and prints, for every event, the class of
`event.getMessage()`, `getFormat()`, `getFormattedMessage()`, `getParameters()`, and the value `SentryAppender.captureLog` would
put in `sentry.message.template` (`format != null && !formatted.equals(format)`). `lint/` holds three files compiled on their own
with `javac -Xlint:deprecation -Werror`.

## Commands

```bash
sentry-java-6377-repro/run.sh 2.20.0
sentry-java-6377-repro/run.sh 2.23.1
sentry-java-6377-repro/run.sh 2.24.0
sentry-java-6377-repro/run.sh 2.26.1
```

JDK 17.0.14, Maven 3.9.16, run 2026-12-04.

## Results

| Claim | 2.20.0 | 2.23.1 | 2.24.0 | 2.26.1 | Verdict |
|---|---|---|---|---|---|
| `message.getFormat()` through the `Message` interface fails `-Xlint:deprecation -Werror` | compiles | compiles | `[deprecation] getFormat() in Message has been deprecated` | same warning | Confirmed, starts at 2.24.0 |
| The same call on `ParameterizedMessage`, `ReusableParameterizedMessage`, `StringFormattedMessage`, `MessageFormatMessage`, `SimpleMessage` gives no warning | compiles | compiles | compiles | compiles | Confirmed |
| A `Message` that does not implement `getFormat()` | does not compile (abstract) | does not compile (abstract) | compiles, returns `null` | compiles, returns `null` | Confirmed, the method became a default returning `null` in 2.24.0 |
| Templates are still returned at runtime | yes | yes | yes | yes | Confirmed, identical values on all four versions |

What the appender received on 2.26.1 (the other versions differ only in the message class, see below):

| Logging call | `getMessage()` class | `getFormat()` | Formatted | `sentry.message.template` |
|---|---|---|---|---|
| `info("user {} did {}", "a", 1)` | `MutableLogEvent` | `user {} did {}` | `user a did 1` | `user {} did {}` |
| `info("plain text")` | `MutableLogEvent` | `plain text` | `plain text` | not set |
| `info("braces {} no args")` | `MutableLogEvent` | `braces {} no args` | `braces {} no args` | not set |
| `info("one {}", "a", "b")` | `MutableLogEvent` | `one {}` | `one a` | `one {}` |
| `printf(INFO, "%s-%d", "a", 1)` | `StringFormattedMessage` | `%s-%d` | `a-1` | `%s-%d` |
| `new ParameterizedMessage("pm {}", "a")` | `ParameterizedMessage` | `pm {}` | `pm a` | `pm {}` |
| `new SimpleMessage("simple")` | `SimpleMessage` | `simple` | `simple` | not set |
| `new ObjectMessage(42)` | `ObjectMessage` | `42` | `42` | not set |
| `new StringFormattedMessage("sf %s", "a")` | `StringFormattedMessage` | `sf %s` | `sf a` | `sf %s` |
| `new MessageFormatMessage("mf {0}", "a")` | `MessageFormatMessage` | `mf {0}` | `mf a` | `mf {0}` |
| `new StringMapMessage().with("k", "v")` | `StringMapMessage` | empty string | `k="v"` | empty string |

## What the run adds to the issue

- With the default garbage-free settings the message an appender sees for `logger.info(String, Object...)` is the
  `MutableLogEvent` itself, not a `ParameterizedMessage` (2.20.0, 2.24.0, 2.26.1). On 2.23.1 this JVM got
  `ParameterizedMessageFactory` and the class was `ParameterizedMessage` / `SimpleMessage`. Replacing the interface call with
  `instanceof` checks on the concrete message classes would therefore lose the template on the default path.
- `MapMessage.getFormat()` returns an empty string, which is not equal to the formatted text, so the `captureLog` condition sets
  `sentry.message.template` to `""`, and `createEvent` sets `Message.message` to `""`. This is the "inconsistent implementations"
  the deprecation note refers to, and it is present on every version tested.
- `log4j-core:3.0.0-beta3` depends on `log4j-api:2.24.1` (`mvn dependency:tree`), and Maven Central has no `log4j-api` 3.x after
  `3.0.0-beta2`. The deprecated method lives in the 2.x API that Log4j 3 core also uses.

Raw: `output/<version>/result.txt`.

Not run: async loggers (`RingBufferLogEvent`), `log4j2.enableThreadlocals=false`, Log4j 3 core at runtime, and `sentry-log4j2`
itself; the template column applies the condition copied from `SentryAppender.captureLog`.

## Second run: the real `SentryAppender`, before and after the fix

`sentry-appender-repro/` runs `io.sentry.log4j2.SentryAppender` from a `log4j2.xml`. `beforeSend` and the logs `beforeSend` print
the serialized payload and drop it, so nothing leaves the machine. The app is compiled against Log4j 2.26.1 and run on the version
given, because `CustomMessage` omits `getFormat()` and only compiles from 2.24.0.

- Before: `sentry` and `sentry-log4j2` jars built from sentry-java `main` at `1f96f3d94` (8.67.0).
- After: the same commit with `sentry-java-fix.patch` applied (local branch `fix/log4j2-message-template`, not committed).

```bash
sentry-appender-repro/run.sh 2.26.1 <dir with main jars> main-2.26.1
sentry-appender-repro/run.sh 2.26.1 <dir with fixed jars> fix-2.26.1
sentry-appender-repro/run.sh 2.23.1 <dir with fixed jars> fix-2.23.1
sentry-appender-repro/run.sh 2.20.0 <dir with fixed jars> fix-2.20.0
```

The fix is one private helper, `getMessageTemplate`, that calls `getFormat()` only for `ReusableMessage`, `ParameterizedMessage`,
`StringFormattedMessage`, `MessageFormatMessage`, `FormattedMessage` and `SimpleMessage`, and carries the only
`@SuppressWarnings("deprecation")`. Message parameters are passed on only when there is a template.

| Logging call | Before: template / event `message` / params | After: template / event `message` / params | Verdict |
|---|---|---|---|
| `info("user {} did {}", "a", 1)` | `user {} did {}` / `user {} did {}` / `a`, `1` | same | unchanged |
| `info("plain text")` | absent / `plain text` / none | same | unchanged |
| `info("no placeholder", "x")` | `no placeholder` / `no placeholder` / `x` | same | unchanged |
| `printf(INFO, "%s-%d", "a", 1)` | `%s-%d` / `%s-%d` / `a`, `1` | same | unchanged |
| `new MessageFormatMessage("mf {0}", "a")` | `mf {0}` / `mf {0}` / `a` | same | unchanged |
| custom `Message` without `getFormat()` | absent / absent / none | same | unchanged |
| `info((Object) 42)` | `42` / absent / `42` | absent / absent / none | FAIL before, PASS after |
| `new ObjectMessage(42)` | `42` / `42` / `42` | absent / absent / none | FAIL before, PASS after |
| `new StringMapMessage().with("k", "v")` | `""` / `""` / `v` | absent / absent / none | FAIL before, PASS after |
| `new StructuredDataMessage("id1", "sd text", "audit")` | `sd text` / `sd text` / none | absent / absent / none | FAIL before, PASS after |

The body and `message.formatted` are the same before and after in every row. The fixed jars give identical payloads on Log4j
2.20.0, 2.23.1 and 2.26.1, with `-Dlog4j2.enableThreadlocals=false`, and with async loggers (`RingBufferLogEvent`).
`./gradlew :sentry-log4j2:check` passes: 41 tests, 0 failed, six added for these cases.

Cost of the fix: `sentry.message.parameter.0` (and event `params`) is no longer sent for object and map messages, and a
structured-data event no longer carries `sd text` as `message.message`.

Before the fix, `ObjectMessage` gets its template in Sentry core: `getParameters()` returns `[42]`, and `LoggerApi` adds
`sentry.message.template` from the already formatted body whenever arguments are present and no template was set.

Raw: `output/sentry-appender-main-2.26.1/result.txt`, `output/sentry-appender-fix-<version>/result.txt`.

## Third run: Log4j's own `RegexFilter` has the same gap

`regexfilter-raw-repro/` puts `<RegexFilter regex="user \{\} did \{\}" useRawMsg="true" onMatch="ACCEPT" onMismatch="DENY"/>` in
four positions (`appender.xml`, `appenderref.xml`, `logger.xml`, `context.xml`) and logs the same template two ways. `run.sh`
takes a released version or a directory of jars built from a branch.

```bash
regexfilter-raw-repro/run.sh 2.20.0 2.20.0
regexfilter-raw-repro/run.sh 2.26.1 2.26.1
regexfilter-raw-repro/run.sh 2.26.1 2.26.1-async -Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector
regexfilter-raw-repro/run.sh 2.26.1 2.26.1-threadlocals-off -Dlog4j2.enableThreadlocals=false
regexfilter-raw-repro/run.sh <dir with log4j-api and log4j-core jars built from 2.x> 2.x-HEAD-4a6005db8f
```

Result for `info("user {} did {}", "a", 1)`. `info(new ParameterizedMessage(...))` passes in every cell.

| Version | Message factory | Appender | AppenderRef | Logger | Context-wide | Verdict |
|---|---|---|---|---|---|---|
| 2.20.0 | `ReusableMessageFactory` | passes | passes | passes | passes | PASS |
| 2.20.0, async loggers | `ReusableMessageFactory` | passes | passes | passes | passes | PASS |
| 2.23.1 | `ParameterizedMessageFactory` | passes | passes | passes | passes | PASS |
| 2.24.0 | `ReusableMessageFactory` | dropped | dropped | dropped | passes | FAIL |
| 2.26.1 | `ReusableMessageFactory` | dropped | dropped | dropped | passes | FAIL |
| 2.26.1, async loggers | `ReusableMessageFactory` | dropped | dropped | dropped | passes | FAIL |
| `2.x` at `4a6005db8f`, built from source | `ReusableMessageFactory` | dropped | dropped | dropped | passes | FAIL |
| `2.x` at `4a6005db8f`, async loggers | `ReusableMessageFactory` | dropped | dropped | dropped | passes | FAIL |
| 2.26.1, `-Dlog4j2.enableThreadlocals=false` | `ParameterizedMessageFactory` | passes | passes | passes | passes | PASS |

Since apache/logging-log4j2#2773 (2.24.0) `RegexFilter` calls `getFormat()` only for `ParameterizedMessage`,
`StringFormattedMessage`, `MessageFormatMessage` and `StructuredDataMessage`. In the appender, `AppenderRef` and logger positions
the filter receives the reusable log event (`MutableLogEvent`, `RingBufferLogEvent` with async loggers) as the message, which is
none of those, so `useRawMsg="true"` silently matches the formatted text. A context-wide filter is given the raw string and is
not affected. No existing issue found (searched `RegexFilter useRawMsg`; only #3239, an unrelated NPE).

`2.x` is the local branch at `4a6005db8f` (2026-11-30); it was not fetched before the run.

Raw: `output/regexfilter-<label>/result.txt`. Filed as apache/logging-log4j2#4547 on 2026-12-04 from the first draft (appender
position only); `log4j-4547-followup-comment.md` carries the other positions, async and `2.x` HEAD, not posted.

## Fourth run: getsentry/sentry-java#6973, the maintainers' fix

The comment on #6377 was posted on 2026-12-04. On 2026-12-17 `adinauer` opened getsentry/sentry-java#6973 against `9.x.x`
("Resolves #6377"); `runningcode` approved it on 2026-12-18 and asked about `AsyncAppender`. Run on 2026-12-23 against the PR
head `8c2999a82` (9.0.0-alpha.1), built from source.

`sentry-appender-repro-9x/` is a copy of `sentry-appender-repro/` for `9.x.x`, where `options.getLogs().setEnabled(true)` is
removed: the appender carries `logsEnabled="true"` instead. `log4j2-asyncappender.xml` puts the Sentry appender behind an
`<Async>` appender.

```bash
sentry-appender-repro-9x/run.sh 2.26.1 <dir with PR jars> pr6973-2.26.1
sentry-appender-repro-9x/run.sh 2.26.1 <dir with PR jars> pr6973-2.26.1-async -Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector
sentry-appender-repro-9x/run.sh 2.26.1 <dir with PR jars> pr6973-2.26.1-threadlocals-off -Dlog4j2.enableThreadlocals=false
sentry-appender-repro-9x/run.sh 2.23.1 <dir with PR jars> pr6973-2.23.1
sentry-appender-repro-9x/run.sh 2.20.0 <dir with PR jars> pr6973-2.20.0
sentry-appender-repro-9x/run.sh 2.26.1 <dir with PR jars> pr6973-2.26.1-asyncappender -Dlog4j2.configurationFile=$PWD/sentry-appender-repro-9x/src/main/resources/log4j2-asyncappender.xml
```

Template / event `message` / params per setup:

| Logging call | 2.26.1, 2.26.1 async loggers, 2.20.0 | 2.23.1, thread-locals off | 2.26.1 behind `AsyncAppender` | Verdict |
|---|---|---|---|---|
| `StringMapMessage`, `StructuredDataMessage`, `ObjectMessage(42)`, `info((Object) 42)` | absent / absent / none | same | same | PASS, the rows from the comment are fixed |
| `printf`, `MessageFormatMessage` | kept | kept | kept | PASS |
| custom `Message` without `getFormat()` | absent / absent / none | same | same | PASS |
| `info("user {} did {}", "a", 1)` | `user {} did {}` / `user {} did {}` / `a`, `1` | same | absent / absent / none | FAIL behind `AsyncAppender`: template and params lost |
| `info("plain text")` | absent / `plain text` / none | same | absent / absent / none | FAIL behind `AsyncAppender`: event `message` lost |
| `info("no placeholder", "x")` | absent / absent / none | `no placeholder` / `no placeholder` / `x` | absent / absent / none | differs by message factory; `main` and the local fix send `no placeholder` / `x` everywhere |

The body and `message.formatted` are correct in every row. The `AsyncAppender` rows confirm the reviewer's point on the PR. In
the `AsyncAppender` output the payload lines are printed by the appender thread, so they follow the headers out of place; they
are in logging order.

## Fifth run: every variant behind `AsyncAppender` (2026-12-23)

Six jar sets, eight setups each (the five above plus 2.26.1 and 2.20.0 behind `AsyncAppender`, and 2.26.1 behind
`AsyncAppender` with thread-locals off). 8.x jars run with `sentry-appender-repro/`, 9.x jars with
`sentry-appender-repro-9x/`; both have `log4j2-asyncappender.xml`.

| Label | Jars |
|---|---|
| `main` | sentry-java `main` at `1f96f3d94` (8.67.0) |
| `fix` | `main` + `sentry-java-fix.patch` (the local fix) |
| `9xbase` | `9.x.x` at `7f89bdcab`, the parent of the PR |
| `pr6973` | PR head `8c2999a82` |
| `pr6973alt` | PR head + `pr-6973-reviewer-alternative.patch` (the helper pasted in the approving review) |
| `pr6973memento` | PR head + `pr-6973-memento.patch` (`MementoMessage` handled like `ReusableMessage`) |

Result per call; "all" means all eight setups. AA = 2.26.1 and 2.20.0 behind `AsyncAppender` with the default reusable path.

| Logging call | `main`, `9xbase` | `fix` | `pr6973` | `pr6973alt` | `pr6973memento` |
|---|---|---|---|---|---|
| map, structured-data, object messages, `info((Object) 42)` | wrong template, all | none, all | none, all | none, all | none, all |
| `info("user {} did {}", "a", 1)` | kept, all | lost in AA | lost in AA | kept, all | kept, all |
| `info("plain text")` event `message` | kept, all | lost in AA | lost in AA | lost, all | kept, all |
| `info("no placeholder", "x")` | kept, all | lost in AA | lost on the reusable path, kept with `ParameterizedMessage` | lost, all | same as `pr6973` |
| `printf`, `MessageFormatMessage` | kept, all | kept, all | kept, all | kept, all | kept, all |

- `pr6973` and the local fix both regress against their base behind `AsyncAppender`: the message is a `MementoMessage` there,
  which neither allowlist names.
- The reviewer's alternative keeps the parameterized template everywhere, but drops the event `message` of every plain-text
  call in every setup.
- `pr6973memento` (one condition and one import) is the only variant with no loss against base for parameterized and
  plain-text calls in all eight setups, and it keeps the wrong rows fixed. It ran on Log4j 2.20.0, 2.23.1 and 2.26.1.
- On `main` and `9xbase` with Log4j 2.20.0 / 2.23.1 the custom-message row throws `AbstractMethodError`; that is the repro
  compiling `CustomMessage` against 2.26.1, not a Sentry result.

Decision: the local fix is superseded by #6973; what #6973 still needs is the `MementoMessage` condition, not the reviewer's
alternative.

Raw: `output/sentry-appender-<label>-<setup>/result.txt`.
