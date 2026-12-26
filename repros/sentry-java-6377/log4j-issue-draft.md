## Description

Since 2.24.0 a `RegexFilter` with `useRawMsg="true"` on an appender, an `AppenderRef` or a logger matches the formatted text instead of the pattern for `logger.info(String, Object...)` on the default garbage-free setup, so the event is dropped silently. #2773 limited the raw path to `ParameterizedMessage`, `StringFormattedMessage`, `MessageFormatMessage` and `StructuredDataMessage`, but in those positions the filter receives the reusable log event (`MutableLogEvent`, or `RingBufferLogEvent` with async loggers) as the message, which is none of them. A context-wide filter, an explicit `ParameterizedMessage` and `-Dlog4j2.enableThreadlocals=false` still work.

Result for `info("user {} did {}", "a", 1)` with regex `user \{\} did \{\}`:

| Version | Appender | AppenderRef | Logger | Context-wide |
|---|---|---|---|---|
| 2.20.0 | passes | passes | passes | passes |
| 2.24.0 | dropped | dropped | dropped | passes |
| 2.26.1 | dropped | dropped | dropped | passes |
| 2.26.1, async loggers | dropped | dropped | dropped | passes |
| `2.x` at `4a6005db8f` | dropped | dropped | dropped | passes |
| 2.26.1, `-Dlog4j2.enableThreadlocals=false` | passes | passes | passes | passes |

## Configuration

**Version:** 2.24.0, 2.26.1, `2.x` at `4a6005db8f`

**Operating system:** macOS

**JDK:** OpenJDK 17.0.14

## Logs

```
log4j-core 2.26.1 messageFactory ReusableMessageFactory logger Logger
PASSED FILTER: user b did 2
```

## Reproduction

```xml
<Console name="Console">
  <RegexFilter regex="user \{\} did \{\}" useRawMsg="true" onMatch="ACCEPT" onMismatch="DENY"/>
  <PatternLayout pattern="PASSED FILTER: %m%n"/>
</Console>
```

```java
Logger log = LogManager.getLogger(RegexRepro.class);
log.info("user {} did {}", "a", 1);
log.info(new ParameterizedMessage("user {} did {}", "b", 2));
```
