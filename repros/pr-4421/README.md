# PR #4421 — Add escaping tests for `GelfLayout` and `JsonUtils`

workout: not applicable: test-only: two test classes in `log4j-core-test`; no main code.

- State: MERGED into `2.x`
- Merge commit: `286b60c1586abe0b289df176937b6bce5934b27d`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4421

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.

Test class: `org.apache.logging.log4j.core.layout.GelfLayoutTest` and `org.apache.logging.log4j.core.util.JsonUtilsTest` (`log4j-core-test`).

```bash
./mvnw -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.layout.GelfLayoutTest,org.apache.logging.log4j.core.util.JsonUtilsTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
```

The command was not run in this backfill; on this machine prefix it with `~/apache/log4j-wt/mvn1`.
