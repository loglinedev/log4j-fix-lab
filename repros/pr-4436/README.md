# PR #4436 — Align Cassandra ASM dependency with JNR for Maven 4

workout: not applicable: build metadata only: `log4j-cassandra/pom.xml` adds an `asm.version` property and a managed `org.ow2.asm:asm` entry so that Maven 4 resolves the same ASM as Maven 3 for the module's own build, plus a changelog entry; no main or test code.

- State: OPEN against `2.x`, head `738f77c5f2`
- Merge commit: none
- Release: not merged
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4436

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the PR diff. No repro project and no `output/`: there is no runtime behaviour to run.
