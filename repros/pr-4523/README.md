# PR #4523 — Run the API serialization filter tests on the build JDK

workout: not applicable: test wiring only: `log4j-api-test/pom.xml` adds a `test-serial-filter` surefire execution for the `serialization` group, and `SerializationUtilTest` gets two `@Tag("serialization")` marks; no main code.

- State: OPEN against `2.x`, head `e60593b894`
- Merge commit: none
- Release: not merged
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4523

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the PR diff. No repro project and no `output/`: there is no runtime behaviour to run.

Test class: `org.apache.logging.log4j.util.internal.SerializationUtilTest` (`log4j-api-test`), on the PR head (`git fetch origin pull/4523/head && git checkout --detach FETCH_HEAD`).

```bash
./mvnw -pl log4j-api-test -am package -Dtest=org.apache.logging.log4j.util.internal.SerializationUtilTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true
```

The command was not run in this backfill; on this machine prefix it with `~/apache/log4j-wt/mvn1`.
