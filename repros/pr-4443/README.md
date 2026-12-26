# PR #4443 — Narrow adapter annotation dependencies in Gradle metadata

workout: not applicable: build metadata only: `log4j-iostreams/pom.xml` configures `gradle-module-metadata-maven-plugin` (`compileOnlyApiDependencies`), which changes the published `.module` file, plus a changelog entry; no main or test code.

- State: CLOSED without merge, base `2.x`, head `77026cf1f9`
- Merge commit: none
- Release: not merged
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4443

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the PR diff. No repro project and no `output/`: there is no runtime behaviour to run.
