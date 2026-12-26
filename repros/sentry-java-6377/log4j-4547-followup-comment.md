More runs since filing: the same drop happens with the filter on an `AppenderRef` or a logger, and with async loggers, where the message is a `RingBufferLogEvent`. A context-wide filter is not affected, since it is given the raw string. It also reproduces on `2.x` at `4a6005db8f` built from source.

| Version | Appender | AppenderRef | Logger | Context-wide |
|---|---|---|---|---|
| 2.20.0 | passes | passes | passes | passes |
| 2.26.1 | dropped | dropped | dropped | passes |
| 2.26.1, async loggers | dropped | dropped | dropped | passes |
| `2.x` at `4a6005db8f` | dropped | dropped | dropped | passes |
