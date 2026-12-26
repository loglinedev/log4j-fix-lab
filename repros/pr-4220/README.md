# PR #4220 — `InstantPatternLegacyFormatter` precision for legacy `n` patterns

**bug shown on 2.26.1, gone on 2.x `4a6005db8f` (2.27.0-SNAPSHOT), in the precision the formatter reports only:** `getPrecision()` for `HH:mm:ss,nnnnnn` is `Nanos` on 2.26.1 and `Micros` on the head. **No difference seen in what `%d{...}` prints:** 18 patterns × 9 instants, byte-identical on both versions.
**PR state:** MERGED into `2.x` on 2026-08-13, merge commit `246fc76eea147ea067e0924e92bb85580b90a336`
**First release with it:** unreleased (`git tag --contains 246fc76ee` is empty; the merge commit is an ancestor of `origin/2.x` `4a6005db8f`)
**Review file:** the maintainer's private review notes
**Linked issue:** #3816, folder `../issue-3816/` (created from this reproduction)

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · `-Duser.timezone=UTC`

https://github.com/apache/logging-log4j2/pull/4220

Written by hand in the standard layout, after `Sweep.java` of `repros/pr-4505/`.

## What runs

`src/main/java/Sweep.java`, for each of 18 patterns:

- builds the formatter the way `%d` does, `InstantPatternFormatter.newBuilder().setPattern(…).build()`, and prints its
  class and `getPrecision()`;
- builds `PatternLayout` with `%d{<pattern>}{UTC}` and formats events with an explicit instant: epoch second
  `1700000000` (2023-11-14T22:13:20Z) plus `0`, `1`, `123456789` and `999999999` nanoseconds, a fresh layout each;
- formats five instants inside one millisecond (`…456789`, `…456999`, `…457000`, `123999999`, `124000000`) through
  **one** layout, to catch a stale cached value.

Nothing reads the wall clock. The legacy formatter is selected with `-Dlog4j2.instantFormatter=legacy`, the name read in
`InstantPatternFormatter.LEGACY_FORMATTERS_ENABLED`; the output prints `LEGACY_FORMATTERS_ENABLED : true`.
`2.x-4a6005db8f` is `log4j-api` and `log4j-core` built in the worktree at `origin/2.x`, copied to
`log4j-pr-4220-repro/target/jars/2.x-4a6005db8f/`; nothing installed.

## Commands

```bash
cd log4j-pr-4220-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
JAR_DIR=target/jars/2.x-4a6005db8f ~/apache/log4j-wt/mvn1 ./run.sh 2.x-4a6005db8f
RESULT=result-default-formatter JAVA_OPTS= ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
RESULT=result-default-formatter JAVA_OPTS= JAR_DIR=target/jars/2.x-4a6005db8f ~/apache/log4j-wt/mvn1 ./run.sh 2.x-4a6005db8f
RESULT=result-legacy-status-warn JAVA_OPTS="-Dlog4j2.instantFormatter=legacy -Dlog4j2.statusLoggerLevel=WARN" ~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
diff ../output/2.26.1/result-legacy.txt ../output/2.x-4a6005db8f/result-legacy.txt
```

## Results with `log4j2.instantFormatter=legacy`

The `diff` of the two `result-legacy.txt` files has four changed lines besides the header, all of them the precision:

| Pattern | Precision, 2.26.1 | Precision, 2.x `4a6005db8f` | `%d` output for nanos `123456789`, both versions |
|---|---|---|---|
| `HH:mm:ss,nnn` | **Nanos** | Millis | `22:13:20,123` |
| `HH:mm:ss,nnnnnn` | **Nanos** | Micros | `22:13:20,123456` |
| `yyyy-MM-dd HH:mm:ss,nnnnnn` | **Nanos** | Micros | `2023-11-14 22:13:20,123456` |
| `yyyy-MM-dd'T'HH:mm:ss.nnnnnn` | **Nanos** | Micros | `2023-11-14T22:13:20.123456` |
| `HH:mm:ss,nnnnnnnnn` | Nanos | Nanos | `22:13:20,123456789` |
| `yyyy-MM-dd HH:mm:ss,nnnnnnnnn` | Nanos | Nanos | `2023-11-14 22:13:20,123456789` |
| `n`, `nnn`, `nnnnnn`, `nnnnnnnnn` on their own | builder throws `IllegalArgumentException: Illegal pattern component: n…` | the same | `2023-11-14 22:13:20,123` (`%d` falls back to its default pattern) |
| `HH:mm:ss,SSSnnnnnn` | builder throws `Illegal pattern component: nnnnnn` | the same | `2023-11-14 22:13:20,123` (fallback) |
| `HH:mm:ss 'min'` | Seconds | Seconds | `22:13:20 min` |
| `S`, `SSS`, `HH:mm:ss,SSS` (controls) | Millis | Millis | `123`, `123`, `22:13:20,123` |
| `HH:mm:ss.SSSSSS` (control) | Micros | Micros | `22:13:20.000123` |
| `HH:mm:ss.SSSSSSSSS` (control) | Nanos | Nanos | `22:13:20.000000123` |
| `HH:mm:ss` (control) | Seconds | Seconds | `22:13:20` |

Every rendered line, for all four nanosecond values and for the five-instant sequence through one layout, is the same on
both versions. The sequence shows no stale value on either: `HH:mm:ss,nnnnnn` gives
`123456 | 123456 | 123457 | 123999 | 124000`, `HH:mm:ss,nnnnnnnnn` gives all five nanosecond values.

Full output in `output/<version>/result-legacy.txt`. `output/2.26.1/result-legacy-status-warn.txt` is the same run with
the status logger at `WARN`, which shows the fallback line for the rejected patterns:
`WARN [DatePatternConverter] failed for options: `n`, `UTC`, falling back to the default instance`.

## Control: default formatter

`output/<version>/result-default-formatter.txt` (no `log4j2.instantFormatter`): identical on both versions apart from
the header. There `n` is the `DateTimeFormatter` nano-of-second, so every `n` pattern has precision `Nanos` and
`HH:mm:ss,nnnnnn` prints `22:13:20,123456789`. That is the difference between the two vocabularies the PR is about.

## Mechanism

`InstantPatternLegacyFormatter` asks `InstantPatternDynamicFormatter` for the precision of its pattern. The dynamic
formatter reads `n` as nano-of-second whatever its length, so every legacy `n` pattern reported `Nanos`. The head
computes the precision from `pattern.replace('n', 'S')`, where the length counts, and still formats with the original
pattern, which is why no output changes.

In both versions the builder returns the `InstantPatternLegacyFormatter` itself in legacy mode (the class name printed
in the `formatter / precision` line); `InstantPatternFormatter.Builder.build()` returns it before the switch that wraps
a formatter in `InstantPatternThreadLocalCachedFormatter`. By reading, no other code in `log4j-core`,
`log4j-layout-template-json` or `log4j-1.2-api` calls `getPrecision()` on it.

## Against the review file

- The review says the wrong precision "drives cache invalidation … the cache invalidates more often than needed.
  That is a throughput cost". The run does not support that for `%d`: in legacy mode the formatter is not wrapped in
  the cached formatter on either version, and no output or caching behaviour differs. The precision value is the only
  thing that changed.
- The review's open point, that `HH:mm:ss,SSSnnnnnn` "becomes nine `S` … and therefore resolves to `NANOS`" (marked
  not verified there): the legacy formatter cannot be built for that pattern on either version
  (`Illegal pattern component: nnnnnn`), and `%d` falls back to its default pattern. There is no precision to pin.
- The review's reading that the rewritten pattern is used for the precision only, never for output, is what the
  identical output shows.

## Not run

- Throughput or allocation (no cache is involved, see above).
- `JsonTemplateLayout` and the other layouts with a timestamp; `%d` only.
- `main` (3.x).
