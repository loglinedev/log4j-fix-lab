# PR #4434 — Migrate remaining log4j-api-test unit tests to JUnit 5

workout: not applicable: test-only: two test classes in `log4j-api-test` and a changelog entry; no main code.

- State: CLOSED without merge, base `2.x`, head `7c1709afb2`
- Merge commit: none
- Release: not merged
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4434

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the PR diff. No repro project and no `output/`: there is no runtime behaviour to run.

Test class: `org.apache.logging.log4j.message.MessageFormatMessageSerializationTest` and `org.apache.logging.log4j.util.LoaderUtilSecurityManagerTest` (`log4j-api-test`), on the PR head (`git fetch origin pull/4434/head && git checkout --detach FETCH_HEAD`).

```bash
./mvnw -pl log4j-api-test -am package -Dtest=org.apache.logging.log4j.message.MessageFormatMessageSerializationTest,org.apache.logging.log4j.util.LoaderUtilSecurityManagerTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
```

The command was not run in this backfill; on this machine prefix it with `~/apache/log4j-wt/mvn1`.
