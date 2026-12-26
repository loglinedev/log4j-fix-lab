# PR #4413 — Run RollingAppenderCountTest on 2.x again

workout: not applicable: test-only: one test class in `log4j-core-test`; no main code.

- State: MERGED into `2.x`
- Merge commit: `645e401978e35b7ee09f9d54c7fe9da34cf0761c`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4413

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.

Test class: `org.apache.logging.log4j.core.appender.rolling.RollingAppenderCountTest` (`log4j-core-test`).

```bash
./mvnw -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.appender.rolling.RollingAppenderCountTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
```

The command was not run in this backfill; on this machine prefix it with `~/apache/log4j-wt/mvn1`.
