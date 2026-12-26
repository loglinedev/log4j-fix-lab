# Issue #3644 — Small licensing and copyright documentation inconsistencies

**reproduced on 2.26.1**: the attributions the issue names are missing from the release
jar and sources jar. **PR #4503 head `a3d6f76a4e` fixes it in part**: the Tim Fennell
copyright line is back in `ResolverUtil.java`; the jar's `META-INF/NOTICE` still has no
Quartz / Terracotta entry.

2026-12-04 · a licensing report has no runtime reproduction; this folder is the jar and
source evidence.

## Reporter's input

"I ran a scancode scan of
https://repo1.maven.org/maven2/org/apache/logging/log4j/log4j-core/2.24.3/log4j-core-2.24.3-sources.jar
using the latest https://github.com/aboutcode-org/scancode.io"

The ScanCode scan itself was not run (the tool is not installed here). The files the
report points at were opened directly instead: in the reporter's 2.24.3 sources jar
(downloaded from Maven Central into `target/release-2.24.3/`, not into `~/.m2`) and in the
last release.

## Command

```bash
log4j-issue-3644-repro/run.sh 2.24.3   # the reporter's version, jars under target/release-2.24.3
log4j-issue-3644-repro/run.sh 2.26.1   # release jar and sources jar from ~/.m2
log4j-issue-3644-repro/run.sh head     # PR #4503 head, jar and sources under target/head
```

Written by hand, not with `oss run --pack`: there is no app to run.
`src/main/java/AttributionCheck.java` opens the jar and the sources and prints each
attribution line as present or absent. The head jar under `target/head` is a copy of the
one in `../pr-4503/log4j-pr-4503-repro/target/head`; see that README for how to rebuild.

## Results (`output/release-2.24.3.txt`, `output/release-2.26.1.txt`, `output/pr-4503-head.txt`)

2.24.3 prints the same present/absent lines as 2.26.1 for every check.

| Point in the issue | release 2.26.1 | PR #4503 head |
|---|---|---|
| NOTICE "is missing" CronExpression (Terracotta) | missing in the jar's `META-INF/NOTICE` | still missing in the jar; added to the root `NOTICE.txt` only |
| CronExpression header "may be not the original one" | ASF header plus `Copyright Terracotta, Inc.` comment; original Quartz line absent | unchanged |
| "author and copyright info from Tim Fennel was stripped" from `ResolverUtil.java` | no Tim Fennell line in the source; present in NOTICE | copyright line restored in the source, beside "originated from Log4j 1.x" (it came from Stripes) |
| NOTICE dates outdated | `Copyright 1999-2012` | `1999-2026` (fixed by #4170, already on `2.x`) |
| sample copyright at `CommandLine.java:1508` | present | present, untouched |
| `META-INF/DEPENDENCIES` in the jar | present | present, untouched |

## Mechanism

`ResolverUtil.java` lost its upstream header in `37f8e9e0f6` (2012-07-20), which moved the
notice to `NOTICE.txt`. `CronExpression.java` arrived in `b87975b675` (2015-11-16) without
the upstream Quartz header and without a NOTICE entry. The jar's `META-INF/NOTICE` comes
from `log4j-core/src/main/resources/META-INF/NOTICE`, not from the root `NOTICE.txt`.

Nothing here is committed or pushed. Nothing was added to `~/.m2`.
