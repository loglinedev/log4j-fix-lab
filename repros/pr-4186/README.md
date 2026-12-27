# PR #4186 — JSON Template Layout `key: {allowed, disallowed}` MDC filter; `EcsLayout.json` stops MDC overwriting ECS fields

https://github.com/apache/logging-log4j2/pull/4186

`ReadOnlyStringMapResolver` (behind the `mdc` and `map` resolvers) now accepts `key` as an object with literal `allowed` / `disallowed` lists, with `disallowed` winning. `EcsLayout.json`'s flattened `labels` MDC resolver disallows `@timestamp`, `message`, `log.logger`, `log.level`, `event.dataset`, `process.thread.name`, `process.thread.id` and `ecs.version`. Before this, a flattened MDC entry named `message` or `log.level` produced a duplicate JSON key next to the real one (#4166).

The MDC holds `message=forged-by-mdc`, `log.level=FATAL`, `user=alice` and `secret=s3cr3t`. One appender uses `classpath:EcsLayout.json`, and a second uses an inline template with `"key":{"allowed":["user"]}`. The oracle counts keys in the written JSON.

## Commands

```bash
cd log4j-pr-4186-repro
./run.sh 2.26.1 2.26.1
./run.sh /tmp/work/jars-2x 2.x-HEAD
```

`2.x-HEAD` is the local 2.x build of 2026-12-23/24 with the clone at `ea152e344e` (`log4j-api`, `log4j-core` and `log4j-layout-template-json` jars in `/tmp/work/jars-2x`, `2.27.0-SNAPSHOT`); `run.sh` resolves the rest with 2.26.1 and swaps every `log4j-*` jar.
Output: `output/<label>/result.txt`.

## Results

| Version | Case | Expected | Observed | Verdict |
|---|---|---|---|---|
| 2.26.1 | ECS, MDC `message` / `log.level` | one `message`, one `log.level` | 2 and 2: `"log.level":"INFO","message":"real-message",…,"log.level":"FATAL","message":"forged-by-mdc"` | FAIL |
| 2.26.1 | `key.allowed=[user]` | `{"message":"real-message","ctx":{"user":"alice"}}` | layout not created (`IllegalArgumentException`); appender fell back to `real-message` plain text | FAIL |
| 2.x HEAD ea152e344e | ECS, MDC `message` / `log.level` | one each, `user` kept | 1 and 1, forged values absent, `user` and `secret` kept | PASS |
| 2.x HEAD ea152e344e | `key.allowed=[user]` | as above | `{"message":"real-message","ctx":{"user":"alice"}}` | PASS |

Re-run on 2026-12-26 and 2026-12-27 with the same four verdicts.

## Workaround on released versions

The `key` object form needs the release that contains this pull request. On a released version such as 2.26.1, the existing `pattern` option of the `mdc` resolver gives the same result, because the regex must match the whole key.

To keep MDC entries from repeating the ECS fields, copy `EcsLayout.json` into your application and add a `pattern` that rejects exactly those names. This is [`EcsLayoutWorkaround.json`](log4j-pr-4186-repro/src/main/resources/EcsLayoutWorkaround.json):

```json
"labels": {
  "$resolver": "mdc",
  "flatten": true,
  "stringified": true,
  "pattern": "(?!(?:@timestamp|message|log\\.logger|log\\.level|event\\.dataset|process\\.thread\\.name|process\\.thread\\.id|ecs\\.version)$).*"
}
```

```xml
<JsonTemplateLayout eventTemplateUri="classpath:EcsLayoutWorkaround.json"/>
```

To write only the keys you list, which is the stricter choice when the MDC is filled from request headers:

```json
"ctx": { "$resolver": "mdc", "pattern": "user|requestId" }
```

`run.sh` runs both on every version. The MDC holds one more entry for these two cases, `messageId=m-1`, to show that a key which only starts with a reserved name is kept.

| Version | Case | Observed | Verdict |
|---|---|---|---|
| 2.26.1 | `pattern` rejecting the ECS field names | one `message`, one `log.level`; `messageId`, `user` and `secret` kept | PASS |
| 2.26.1 | `pattern` `user\|requestId` | `{"message":"real-message","ctx":{"user":"alice"}}` | PASS |
| 2.x HEAD ea152e344e | `pattern` rejecting the ECS field names | same as 2.26.1 | PASS |
| 2.x HEAD ea152e344e | `pattern` `user\|requestId` | same as 2.26.1 | PASS |

Run on 2026-12-27. Outputs: `output/<label>/workaround-ecs.json` and `output/<label>/workaround-allow.json`. The regex costs more per event than the key lists; see the benchmark below.

## Benchmark

```bash
java -jar ~/apache/logging-log4j2/log4j-perf-test/target/log4j-perf-test-2.27.0-SNAPSHOT-uber.jar MdcKeyFilterBenchmark
```

`MdcKeyFilterBenchmark` serializes one event whose MDC holds six entries, three of them disallowed, through two `JsonTemplateLayout` instances: one with `key.disallowed`, one with the equivalent negative-lookahead `pattern`.
Run on 2026-12-26, JDK 17.0.14, Apple M2, on battery with low power mode off. Output: `output/2.x-HEAD/benchmark.txt`.

| Filter | Score | Error |
|---|---|---|
| `key.disallowed` | 4.047 ops/us | ± 0.022 |
| `pattern` | 1.766 ops/us | ± 0.028 |
