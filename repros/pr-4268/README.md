# PR #4268 — Update Guava to 33.7.1 on 2.26.x

workout: not applicable: dependency metadata only: `log4j-parent/pom.xml` moves `guava.version` 33.4.8-jre to 33.7.1-jre and `jspecify.version` 1.0.0 to 1.0.1; Guava is a build and test dependency and JSpecify is annotations only, no main code.

- State: MERGED into `2.26.x`
- Merge commit: `3e6ffeeadf1910f4510fdcb59112505e236a7379`
- Release: unreleased (no `rel/` tag contains it; not an ancestor of `origin/2.x`, it is on the `2.26.x` line)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4268

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.
