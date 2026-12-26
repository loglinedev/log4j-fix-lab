# PR #4261 — Migrate log4j-iostreams to use JUnit 5 APIs and compatible helper classes

workout: not applicable: test-only: 23 test classes under `log4j-iostreams/src/test/java/org/apache/logging/log4j/io/` moved to JUnit 5, and `log4j-iostreams/pom.xml` drops the test-scoped `junit-vintage-engine`; no main code.

- State: MERGED into `2.x`
- Merge commit: `8df5a0c7f5c000fb57b8d78f5035b9eb90dbdb54`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4261

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.

Test class: the 23 classes of package `org.apache.logging.log4j.io` in `log4j-iostreams` (`IoBuilderTest`, `LoggerPrintStreamTest`, `LoggerPrintWriterJdbcH2Test`, the `*CallerInfoTest` classes and the rest).

```bash
./mvnw -pl log4j-iostreams -am package -Dtest='org.apache.logging.log4j.io.*Test' -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
```

The command was not run in this backfill; on this machine prefix it with `~/apache/log4j-wt/mvn1`.
