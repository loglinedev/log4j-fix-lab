# PR #4424 — Add fuzz targets for syslog, GELF and structured-data layouts

workout: not applicable: fuzz harness only: the four files under `src/main` are four new Jazzer targets in `log4j-core-fuzz-test` (`GelfLayoutFuzzer`, `Rfc5424LayoutFuzzer`, `StructuredDataMessageFuzzer`, `SyslogLayoutFuzzer`, +197 lines, all new files). That module sets `maven.deploy.skip`, `maven.install.skip` and `maven.test.skip`, so nothing of it reaches a released jar, and no class of `log4j-api` or `log4j-core` is changed. The only way to execute the new code is to run a fuzzer, which this backfill does not do.

- State: MERGED into `2.x`
- Merge commit: `953933a9b781d6e7400252e1bfe54dda166a9762`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4424

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.
