# Finding: masking secrets in log output with configuration only

Status: not filed upstream. Measured 2026-12-09.

## What it checks

`probe.Main` writes five events that each carry a made-up secret in a different place: the message text, a message parameter, the thread context, an exception message and a field of a `StringMapMessage`. Four configurations write them to a file, and the file is searched for the secrets.

- `plain`: `PatternLayout` `%d %p %X %m%n`.
- `replace-message`: `%replace{%m}{regex}{$1=***}`, the documented way.
- `replace-line`: `%replace` around the whole line, with `%ex` inside and `alwaysWriteExceptions="false"`.
- `json-ecs`: `JsonTemplateLayout` with the stock `EcsLayout.json`.

A second mode writes 500,000 events on one thread and records allocation and time.

## Command

```bash
cd log4j-finding-sensitive-data-masking-repro
./run.sh 2.26.1
```

## Results (2.26.1, JDK 21.0.12, macOS arm64 laptop)

| config | message text | message parameter | thread context | exception message | map message field |
|---|---|---|---|---|---|
| plain | LEAKED | LEAKED | LEAKED | LEAKED | LEAKED |
| replace-message | masked | masked | LEAKED | LEAKED | masked |
| replace-line | masked | masked | masked | masked | masked |
| json-ecs | LEAKED | LEAKED | LEAKED | LEAKED | LEAKED |

allocation and time, 500000 events on one thread, ranges over 5 JVM runs

| config | B/event | elapsed ms |
|---|---|---|
| plain | 100-103 | 239-378 |
| replace-message | 820-845 | 626-759 |
| replace-line | 1265-1291 | 952-1097 |

## Reading

- `%replace` on the message leaves the thread context and the exception message unmasked.
- `%replace` around the whole line masks all five places and allocates about 12 times more per event than `plain`.
- The stock ECS JSON template writes all five secrets and has no masking option.
- The built-in rewrite policies are `MapRewritePolicy`, `PropertiesRewritePolicy` and `LoggerNameLevelRewritePolicy`; none masks.
- A regular expression that contains `}` cannot be written inside `%replace`: the first pass of this repro had one, the converter failed to load and the lines came out as the raw pattern text.

## Limits

- One regular expression, one message shape, one thread. A custom template with a `pattern` resolver was not tried.
- Laptop: time is a range, not a ranking.
