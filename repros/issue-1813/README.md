# Issue 1813: SLF4J `addKeyValue` pairs through Log4j

Status: checked 2026-12-04. Upstream: apache/logging-log4j2#1813 (open, filed 2023-09-22 against 2.20.0: "None of the key/value pairs are present").

## What it checks

Two SLF4J 2 fluent calls with `addKeyValue`, and one Log4j `StringMapMessage` for comparison, written through `PatternLayout` (`%m`, `%K`, `%X`), `JsonTemplateLayout` with `EcsLayout.json`, and a template with the `message` and `map` resolvers.

## Command

```bash
cd log4j-issue-1813-repro
./run.sh 2.26.1
```

## Result (2.26.1, SLF4J 2.0.17, JDK 17.0.14)

| Output | SLF4J `addKeyValue` | Log4j `StringMapMessage` |
|---|---|---|
| `%X` (context data) | `{myDocId=doc-42, myReadPageInMs=17}` | `{}` |
| `%K` (map message) | empty | `{message=..., myDocId=doc-44, myReadPageInMs=17}` |
| ECS JSON | `"myDocId":"doc-42","myReadPageInMs":"17"` as top-level fields | the pairs only inside the `message` string |
| `map` resolver | nothing | the pairs as fields |

- The pairs are no longer dropped: on 2.26.1 they travel as context data of the event and reach `%X` and the ECS template.
- They are not a `MapMessage`, which is what the issue asks for, so `%K` and the `map` resolver see nothing.
- The integer `17` is written as the string `"17"`.
