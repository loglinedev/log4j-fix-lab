# Issue #3816 — `InstantPatternLegacyFormatter` computes precision incorrectly

**reproduced on 2.26.1** (the legacy formatter reports `Nanos` for `HH:mm:ss,nnnnnn` and for `HH:mm:ss,nnn`); not reproduced on 2.x `4a6005db8f` (2.27.0-SNAPSHOT), which carries the fix of PR #4220 (`Micros`, `Millis`)
**real issue: yes, for the precision value; the "incorrect cache invalidation" it names was not observable:** in legacy mode `%d` gets the `InstantPatternLegacyFormatter` unwrapped, with no cache in front of it, and every line `%d` prints is identical on both versions.

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · JBR 17.0.14 · `-Duser.timezone=UTC`

https://github.com/apache/logging-log4j2/issues/3816 (closed by PR #4220, merge commit `246fc76eea`, unreleased)

## Reporter's input

The issue has no configuration and no command. It states that `InstantPatternLegacyFormatter` takes the precision of
a legacy pattern from `InstantPatternDynamicFormatter`, so "microseconds are currently classified as nanoseconds",
and that this "causes incorrect cache invalidation". The reproduction is built from those two sentences: print the
precision the formatter reports for legacy `n` patterns, and format instants inside one millisecond through one
layout to see whether any value is stale.

## Reproduction

The same project as `../pr-4220/` (see its README for the full table and the mechanism).

```bash
cd log4j-issue-3816-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
JAR_DIR=target/jars/2.x-4a6005db8f ~/apache/log4j-wt/mvn1 ./run.sh 2.x-4a6005db8f
```

`run.sh` sets `-Dlog4j2.instantFormatter=legacy`. The head jars are `log4j-api` and `log4j-core` built in a worktree
at `origin/2.x` `4a6005db8f`; nothing installed.

## Results

| Legacy pattern | Precision, 2.26.1 | Precision, 2.x `4a6005db8f` | `%d` for five instants in one millisecond, both versions |
|---|---|---|---|
| `HH:mm:ss,nnn` | **Nanos** | Millis | `22:13:20,123` ×4, then `22:13:20,124` |
| `HH:mm:ss,nnnnnn` | **Nanos** | Micros | `…,123456`, `…,123456`, `…,123457`, `…,123999`, `…,124000` |
| `yyyy-MM-dd HH:mm:ss,nnnnnn` | **Nanos** | Micros | the same fractions |
| `yyyy-MM-dd'T'HH:mm:ss.nnnnnn` | **Nanos** | Micros | the same fractions |
| `HH:mm:ss,nnnnnnnnn` | Nanos | Nanos | all five nanosecond values |

Output in `output/2.26.1/result-legacy.txt` and `output/2.x-4a6005db8f/result-legacy.txt`; the two files differ in
the four precision lines only.

## Not run

Throughput. The default-formatter control and the status-logger run are in `../pr-4220/output/`.
