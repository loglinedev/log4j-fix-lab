# PR #4515 — Run `test-serial-filter` on Java 8 in CI

workout: not applicable: CI and test wiring only: `log4j-core-test/pom.xml` extends the `java8-tests` profile (active when `env.CI=true`) so the `test-serial-filter` surefire execution uses the Java 8 toolchain; no main or test code.

- State: MERGED into `2.x`
- Merge commit: `c33cc96b26450ae0bf28dc90093a9778edca8762`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4515

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.
