# PR #4532 — Skip Docker containers when tests are skipped

workout: not applicable: build wiring only: `log4j-parent/pom.xml` adds two profiles that set `docker.skip=true` when `skipTests` or `maven.test.skip` is `true`; no main or test code. What it changes is whether `docker-maven-plugin` starts containers, and no `docker` command is run on this machine.

- State: OPEN against `2.x`, head `60036d18af`
- Merge commit: none
- Release: not merged
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4532

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the PR diff. No repro project and no `output/`: there is no runtime behaviour to run.
