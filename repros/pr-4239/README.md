# PR #4239 — Fix `Log4j1SyslogLayout` builder javadoc attributes

workout: not applicable: Javadoc only: `git show --stat 668c0ccaa3` is one file, `log4j-1.2-api/src/main/java/org/apache/log4j/layout/Log4j1SyslogLayout.java`, +8 −3, and every changed line is inside the `/** … */` block above `Log4j1SyslogLayout.Builder` (the attribute list and one `{@link}`); no statement changes.

- State: MERGED into `2.x`
- Merge commit: `668c0ccaa358b1afa4b5fcaa8004370a0fa95c7c`
- Release: unreleased (no `rel/` tag contains it)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4239

Kind confirmed on 2026-12-04 from the file list of `gh pr view --json state,baseRefName,mergeCommit,files` and the commit itself. No repro project and no `output/`: there is no runtime behaviour to run.
