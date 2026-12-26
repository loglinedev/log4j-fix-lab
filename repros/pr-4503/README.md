# PR #4503 — Restore missing Tim Fennell and Quartz copyright attributions

Issue #3644 · base `2.x` · head `a3d6f76a4e` · 2026-12-04

## Command

```bash
log4j-pr-4503-repro/run.sh 2.26.1     # release jar and sources jar from ~/.m2
log4j-pr-4503-repro/run.sh head       # jar and sources under target/head
```

Written by hand, not with `oss run --pack`: the PR changes no behaviour, so there is no
app to run. What a user receives is the `log4j-core` jar and its `META-INF/NOTICE`, so the
check opens the jar and the sources and prints which attribution lines are present.
`src/main/java/AttributionCheck.java` runs as a single-file Java program (JDK 17); the
`pom.xml` only records the artefact under test.

Head jar: `target/head/log4j-core-2.27.0-SNAPSHOT.jar`, built in the review worktree at
`a3d6f76a4e` with `./mvnw -pl log4j-core -am package -DskipTests -Dmaven.javadoc.skip=true`
and copied here. `target/head/sources/` holds `ResolverUtil.java`, `CronExpression.java`
and `CommandLine.java` from the same commit, `target/head/root-NOTICE.txt` the root file.
To rebuild: `gh pr checkout 4503`, the command above, copy the jar and the three files.

## Results (`output/release-2.26.1.txt`, `output/pr-4503-head.txt`, the two `*-NOTICE.txt`)

| Check | release 2.26.1 | PR head |
|---|---|---|
| jar has `CronExpression.class` | present | present |
| jar `META-INF/NOTICE` names Tim Fennell | present | present |
| jar `META-INF/NOTICE` names Terracotta / CronExpression | **absent** | **absent** |
| jar NOTICE first copyright line | `1999-2012 Apache Software Foundation` | `1999-2026 The Apache Software Foundation` (#4170, not this PR) |
| `ResolverUtil.java` has a Tim Fennell copyright line | absent | present |
| `ResolverUtil.java` says it originated from Log4j 1.x | absent | present (wrong: it came from Stripes) |
| `ResolverUtil.java` names Stripes as its origin (Javadoc) | present | present |
| `CronExpression.java` has `Copyright Terracotta, Inc.` | present | present |
| `CronExpression.java` has the original Quartz header line | absent | absent |
| jar has `META-INF/DEPENDENCIES` | present | present |
| picocli `CommandLine.java` sample footer copyright | present | present |

## Mechanism

The PR adds the Quartz entry to the root `NOTICE.txt`. The jar's `META-INF/NOTICE` is
built from `log4j-core/src/main/resources/META-INF/NOTICE`, which the PR does not touch,
so the published jar is unchanged for Quartz. Adding the same two lines to the module file
in the worktree and rebuilding puts them in the jar (review file, *Verified in this
session*, run 5). The only change a jar user sees from this PR is the new comment in
`ResolverUtil.java` in the sources jar.

Nothing here is committed or pushed. Nothing was added to `~/.m2`: the 2.26.1 jars were
already there.
