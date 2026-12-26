# PR #4422 — Add escaping test for `HtmlLayout`

workout: not applicable: test-only: one test class in `log4j-core-test`; no main code.

- State: MERGED into `2.x`
- Merge commit: `561704774f6452e7fe8e1d5137bf90e838360bd5`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4422

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.

Test class: `org.apache.logging.log4j.core.layout.HtmlLayoutTest` (`log4j-core-test`).

```bash
./mvnw -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.layout.HtmlLayoutTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
```

The command was not run in this backfill; on this machine prefix it with `~/apache/log4j-wt/mvn1`.
