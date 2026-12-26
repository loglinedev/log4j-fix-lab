One thing the deprecation note does not say: apache/logging-log4j2#2773 deprecated `getFormat()` because each message type returns something different, and that already reaches Sentry. Running `SentryAppender` from `main` (`1f96f3d94`) on Log4j 2.26.1, three message types send a wrong template today. A helper that calls `getFormat()` only for `ReusableMessage`, `ParameterizedMessage`, `StringFormattedMessage`, `MessageFormatMessage`, `FormattedMessage` and `SimpleMessage`, with the single suppression, fixes them and leaves all other logging unchanged; happy to send the PR.

| Logging call | `sentry.message.template` / event `message` today | With the helper |
|---|---|---|
| `info(new StringMapMessage().with("k", "v"))` | `""` / `""` | absent / absent |
| `info(new StructuredDataMessage("id1", "sd text", "audit"))` | `sd text` / `sd text` | absent / absent |
| `info(new ObjectMessage(42))` | `42` / `42` | absent / absent |
