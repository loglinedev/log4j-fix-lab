# PR #4452 — apache/logging-site#48 Fix the license name and the logo in the page footer

workout: not applicable: site and Javadoc footer wording only (`antora-playbook.yaml`, root `pom.xml` `<bottom>`); no main or test code.

- State: MERGED, base `2.x`, head `15f23a6579`
- Merge commit: `eaa9a12ab79c4fcb5354d264bb72b0bf7e323622` (2026-11-04)
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4452

Kind confirmed on 2026-12-04 from the diff at the head. No repro project and no `output/`: there is no runtime behaviour to run. The footer text was checked by parsing the playbook, by the effective pom and on the live site; see the review file.
